package br.com.iarobot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.os.PowerManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.time.LocalTime
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.sqrt

/** Keeps the single local Vosk microphone stream alive while the screen is off. */
class VoiceForegroundService : Service() {
    private var voice: ContinuousVoice? = null
    private var paused = false
    private var pauseRequested = false
    @Volatile private var suppressVoiceResults = false
    @Volatile private var backgroundSpeechActive = false
    @Volatile private var discardVoiceUntilElapsed = 0L
    private var backgroundTts: TextToSpeech? = null
    private var backgroundTtsReady = false
    private var backgroundTtsUnavailable = false
    private var pendingBackgroundSpeech: String? = null
    private var activeBackgroundUtterance: String? = null
    private var backgroundSpeechSequence = 0L
    private var directListenUntil = 0L
    private val inferenceBusy = AtomicBoolean(false)
    private var stopped = false
    private val handler = Handler(Looper.getMainLooper())
    private val audioManager by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }
    private var audioRecordingCallbackRegistered = false
    private var lastMicSilencedState: Boolean? = null
    private val audioRecordingCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            updateMicrophoneSilencedState(configs)
        }
    }
    private val captureRetryBackoff = VoiceRetryBackoff()
    private val captureRetry = Runnable {
        if (!paused && !sleeping && !stopped && hasMicrophonePermission()) resumeVoiceCapture()
    }
    private val captureStable = Runnable { captureRetryBackoff.reset() }
    private var captureRequestedAtWallMs = 0L
    private val captureWatchdog = object : Runnable {
        override fun run() {
            if (!paused && !sleeping && !stopped && hasMicrophonePermission()) {
                val engine = voice
                if (engine?.isCaptureRequested == true && engine.isModelLoaded &&
                    AudioCaptureHealth.isStale(
                        captureRequestedAtWallMs,
                        AudioCaptureDiagnostics.lastReadAtWallMs,
                        System.currentTimeMillis(),
                        CAPTURE_WATCHDOG_STALE_MS
                    )
                ) recoverStalledCapture()
            }
            handler.postDelayed(this, CAPTURE_WATCHDOG_INTERVAL_MS)
        }
    }
    private val sensorManager by lazy { getSystemService(SENSOR_SERVICE) as SensorManager }
    private var hasLightSensor = false
    private var lightLux = 0f
    private var lastAcceleration = 0f
    private var lastShakeAt = 0L
    private var awakeOverrideUntil = 0L
    private var sleeping = false
    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (isAppVisible()) return
            val now = SystemClock.elapsedRealtime()
            if (event.sensor.type == Sensor.TYPE_LIGHT) {
                lightLux = event.values.firstOrNull() ?: 0f
                if (sleeping && lightLux >= 20f) wakeFromSensor("A luz acendeu")
            } else if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
                val magnitude = sqrt(event.values[0] * event.values[0] + event.values[1] * event.values[1] + event.values[2] * event.values[2])
                val movement = if (lastAcceleration == 0f) 0f else abs(magnitude - lastAcceleration)
                lastAcceleration = magnitude
                if (movement > 6.0f && now - lastShakeAt > 1200L) {
                    lastShakeAt = now
                    if (sleeping) wakeFromSensor("Senti um chacoalhão")
                    else recordBackgroundShake()
                }
            }
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }
    private val sleepTicker = object : Runnable {
        override fun run() {
            if (!isAppVisible() && shouldSleepNow()) setServiceSleeping(true, "Dormindo · luz ou chacoalhão me acordam")
            else if (!isAppVisible() && sleeping && (!isNight() || (hasLightSensor && lightLux >= 20f))) wakeFromSensor("Já amanheceu")
            handler.postDelayed(this, 30_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val prefs = getSharedPreferences("robot", MODE_PRIVATE)
        sleeping = prefs.getBoolean("sleeping", false)
        hasLightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT) != null
        sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)?.let { sensorManager.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_NORMAL) }
        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sensorManager.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_NORMAL) }
        registerAudioRecordingCallback()
        handler.post(sleepTicker)
        handler.postDelayed(captureWatchdog, CAPTURE_WATCHDOG_INTERVAL_MS)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { cancelCaptureRecovery(); stopVoice(); broadcast(ACTION_STOPPED); stopSelf(); return START_NOT_STICKY }
            ACTION_SUPPRESS_RESULTS -> {
                suppressVoiceResults = true
                voice?.resetCurrentUtterance()
            }
            ACTION_ACCEPT_RESULTS -> {
                suppressVoiceResults = false
                discardVoiceUntilElapsed = SystemClock.elapsedRealtime() + SELF_SPEECH_COOLDOWN_MS
                voice?.resetCurrentUtterance()
            }
            ACTION_PAUSE -> {
                cancelCaptureRecovery()
                captureRequestedAtWallMs = 0L
                if (!hasMicrophonePermission()) { stopSelf(); return START_NOT_STICKY }
                stopBackgroundSpeech()
                paused = true
                pauseRequested = true
                ensureForeground("Dormindo ou pensando · microfone pausado")
                voice?.pause()
                getSharedPreferences("robot", MODE_PRIVATE).edit().putBoolean("voiceCapturing", false).apply()
                updateNotification("Dormindo ou pensando · microfone pausado")
            }
            ACTION_SLEEP -> {
                cancelCaptureRecovery()
                captureRequestedAtWallMs = 0L
                if (!hasMicrophonePermission()) { stopSelf(); return START_NOT_STICKY }
                ensureForeground("Dormindo · luz ou chacoalhão me acordam")
                setServiceSleeping(true, "Dormindo · luz ou chacoalhão me acordam")
            }
            ACTION_WAKE -> {
                if (!hasMicrophonePermission()) { stopSelf(); return START_NOT_STICKY }
                ensureForeground("Acordei! Qual é a boa?")
                wakeFromSensor("Acordei! Qual é a boa?", force = true)
            }
            ACTION_RESUME, ACTION_START, null -> {
                handler.removeCallbacks(captureRetry)
                stopped = false
                suppressVoiceResults = false
                if (sleeping || getSharedPreferences("robot", MODE_PRIVATE).getBoolean("sleeping", false)) {
                    cancelCaptureRecovery()
                    captureRequestedAtWallMs = 0L
                    sleeping = true
                    paused = true
                    pauseRequested = true
                    ensureForeground("Dormindo · luz ou chacoalhão me acordam")
                    voice?.pause()
                    return START_STICKY
                }
                if (inferenceBusy.get()) {
                    pauseRequested = false
                    ensureForeground("Preparando uma resposta local…")
                    return START_STICKY
                }
                paused = false
                pauseRequested = false
                ensureForeground("Preparando reconhecimento local…")
                val engine = voice ?: ContinuousVoice(this, object : ContinuousVoice.Listener {
                    override fun onLoading() = updateNotification("Preparando reconhecimento local…")
                    override fun onReady() {
                        captureRequestedAtWallMs = System.currentTimeMillis()
                        handler.removeCallbacks(captureRetry)
                        handler.removeCallbacks(captureStable)
                        handler.postDelayed(captureStable, CAPTURE_STABLE_RESET_MS)
                        val prefs = getSharedPreferences("robot", MODE_PRIVATE)
                        prefs.edit().putBoolean("voiceModelLoaded", true).putBoolean("voiceCapturing", !paused).apply()
                        if (!paused) showListeningNotification(prefs)
                        refreshMicrophoneSilencedState()
                        broadcast(ACTION_READY)
                    }
                    override fun onText(text: String) {
                        if (voiceResultsAreSuppressed()) return
                        broadcast(ACTION_TEXT, text)
                        val prefs = getSharedPreferences("robot", MODE_PRIVATE)
                        val name = prefs.getString("name", "Nilo").orEmpty()
                        val command = if (SystemClock.elapsedRealtime() < directListenUntil) text.trim().takeIf { it.isNotEmpty() }
                            else Behavior.commandForListening(text, name, false)
                        if (!isAppVisible()) {
                            if (command != null) {
                                if (command.isBlank()) {
                                    directListenUntil = SystemClock.elapsedRealtime() + DIRECT_LISTEN_WINDOW_MS
                                    updateNotification("Nilo acordou · diga o que precisa")
                                } else {
                                    handleBackgroundCommand(command)
                                }
                            }
                        } else showListeningNotification(prefs)
                    }
                    override fun onPartial(text: String) {
                        if (!voiceResultsAreSuppressed() && isAppVisible()) broadcast(ACTION_PARTIAL, text)
                    }
                    override fun onAudioHeartbeat(levelPercent: Double) {
                        AudioCaptureDiagnostics.update(levelPercent)
                    }
                    override fun onError(error: String) {
                        captureRequestedAtWallMs = 0L
                        handler.removeCallbacks(captureStable)
                        getSharedPreferences("robot", MODE_PRIVATE).edit().putBoolean("voiceCapturing", false).apply()
                        updateNotification(error)
                        broadcast(ACTION_ERROR, error)
                        scheduleCaptureRetry()
                    }
                }).also { voice = it }
                captureRequestedAtWallMs = System.currentTimeMillis()
                engine.resume()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        sensorManager.unregisterListener(sensorListener)
        unregisterAudioRecordingCallback()
        stopVoice()
        super.onDestroy()
    }

    private fun ensureForeground(text: String, mediaPlayback: Boolean = false) {
        createChannel()
        val notification = notification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val types = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                (if (mediaPlayback) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0)
            startForeground(NOTIFICATION_ID, notification, types)
        } else startForeground(NOTIFICATION_ID, notification)
    }

    private fun updateNotification(text: String) {
        createChannel()
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notification(text))
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, VoiceForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("IA Robot · Nilo")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_pause, "Parar escuta", stop)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Escuta do Nilo", NotificationManager.IMPORTANCE_LOW))
            }
        }
    }

    private fun broadcast(action: String, message: String? = null) {
        val intent = Intent(action).setPackage(packageName)
        if (message != null) intent.putExtra(EXTRA_MESSAGE, message)
        sendBroadcast(intent)
    }

    private fun registerAudioRecordingCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || audioRecordingCallbackRegistered) return
        runCatching {
            audioManager.registerAudioRecordingCallback(audioRecordingCallback, handler)
            audioRecordingCallbackRegistered = true
        }
    }

    private fun unregisterAudioRecordingCallback() {
        if (!audioRecordingCallbackRegistered) return
        runCatching { audioManager.unregisterAudioRecordingCallback(audioRecordingCallback) }
        audioRecordingCallbackRegistered = false
    }

    private fun refreshMicrophoneSilencedState() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        runCatching {
            val configs = audioManager.activeRecordingConfigurations
            val sessionId = voice?.audioSessionId
            val ownRecording = sessionId?.let { id -> configs.firstOrNull { it.clientAudioSessionId == id } }
            if (ownRecording == null) publishMicrophoneSilenced(false)
            else publishMicrophoneSilenced(ownRecording.isClientSilenced)
        }
    }

    private fun updateMicrophoneSilencedState(configs: List<AudioRecordingConfiguration>) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val sessionId = voice?.audioSessionId ?: return
        val ownRecording = configs.firstOrNull { it.clientAudioSessionId == sessionId } ?: return
        publishMicrophoneSilenced(ownRecording.isClientSilenced)
    }

    private fun publishMicrophoneSilenced(silenced: Boolean, force: Boolean = false) {
        if (!force && lastMicSilencedState == silenced) return
        lastMicSilencedState = silenced
        getSharedPreferences("robot", MODE_PRIVATE).edit().putBoolean(KEY_MICROPHONE_SILENCED, silenced).apply()
        val intent = Intent(ACTION_MICROPHONE_STATE).setPackage(packageName)
            .putExtra(EXTRA_MICROPHONE_SILENCED, silenced)
            .putExtra(EXTRA_MICROPHONE_ACTIVE, voice?.isCapturing == true)
        sendBroadcast(intent)
        if (silenced && !isAppVisible()) {
            updateNotification("Microfone silenciado pelo Android · aguardando liberação")
        } else if (!silenced && !paused && !sleeping && !stopped && !isAppVisible()) {
            showListeningNotification(getSharedPreferences("robot", MODE_PRIVATE))
        }
    }

    private fun isAppVisible() = getSharedPreferences("robot", MODE_PRIVATE).getBoolean(KEY_APP_VISIBLE, false)

    private fun voiceResultsAreSuppressed() = suppressVoiceResults || backgroundSpeechActive ||
        SystemClock.elapsedRealtime() < discardVoiceUntilElapsed

    private fun hasMicrophonePermission() = ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun isNight() = LocalTime.now().hour >= 22 || LocalTime.now().hour < 6

    private fun shouldSleepNow() = isNight() && (!hasLightSensor || lightLux < 20f) && SystemClock.elapsedRealtime() >= awakeOverrideUntil

    private fun setServiceSleeping(value: Boolean, message: String) {
        if (value) stopBackgroundSpeech()
        if (sleeping == value) {
            if (value) {
                captureRequestedAtWallMs = 0L
                cancelCaptureRecovery()
                paused = true
                pauseRequested = true
                voice?.pause()
                getSharedPreferences("robot", MODE_PRIVATE).edit().putBoolean("voiceCapturing", false).apply()
                ensureForeground(message)
            }
            return
        }
        sleeping = value
        paused = value
        pauseRequested = value
        getSharedPreferences("robot", MODE_PRIVATE).edit().putBoolean("sleeping", value).apply()
        if (value) {
            captureRequestedAtWallMs = 0L
            cancelCaptureRecovery()
            voice?.pause()
            getSharedPreferences("robot", MODE_PRIVATE).edit().putBoolean("voiceCapturing", false).apply()
            ensureForeground(message)
        } else {
            resumeVoiceCapture()
            updateNotification(message)
        }
    }

    private fun wakeFromSensor(message: String, force: Boolean = false) {
        if (sleeping) {
            val prefs = getSharedPreferences("robot", MODE_PRIVATE)
            val now = SystemClock.uptimeMillis()
            val companion = CompanionState(
                now,
                prefs.getInt("dailyMood", 65),
                prefs.getInt("dailyAnnoyances", 0),
                prefs.getLong("dailyMoodUpdatedAt", System.currentTimeMillis()),
                prefs.getString("dailyMoodEvents", "").orEmpty(),
                prefs.getLong("dailyLastConversationAt", System.currentTimeMillis())
            )
            companion.wakeHappy(now)
            persistMood(prefs, companion)
            awakeOverrideUntil = SystemClock.elapsedRealtime() + 300_000L
            setServiceSleeping(false, message)
            broadcast(ACTION_SENSOR_WAKE, message)
        } else if (force || !isNight() || lightLux >= 20f) {
            awakeOverrideUntil = SystemClock.elapsedRealtime() + 300_000L
            paused = false
            pauseRequested = false
            getSharedPreferences("robot", MODE_PRIVATE).edit().putBoolean("sleeping", false).apply()
            resumeVoiceCapture()
            updateNotification(message)
            broadcast(ACTION_SENSOR_WAKE, message)
        }
    }

    private fun recordBackgroundShake() {
        val prefs = getSharedPreferences("robot", MODE_PRIVATE)
        val now = SystemClock.uptimeMillis()
        val companion = CompanionState(
            now,
            prefs.getInt("dailyMood", 65),
            prefs.getInt("dailyAnnoyances", 0),
            prefs.getLong("dailyMoodUpdatedAt", System.currentTimeMillis()),
            prefs.getString("dailyMoodEvents", "").orEmpty(),
            prefs.getLong("dailyLastConversationAt", System.currentTimeMillis())
        )
        companion.wake(now)
        persistMood(prefs, companion)
        updateNotification("Ops, senti o chacoalhão! Tô acordado")
    }

    private fun resumeVoiceCapture() {
        captureRequestedAtWallMs = System.currentTimeMillis()
        if (voice != null) voice?.resume()
        else onStartCommand(Intent(this, VoiceForegroundService::class.java).setAction(ACTION_RESUME), 0, 0)
    }

    private fun recoverStalledCapture() {
        captureRequestedAtWallMs = 0L
        handler.removeCallbacks(captureStable)
        voice?.stop()
        getSharedPreferences("robot", MODE_PRIVATE).edit().putBoolean("voiceCapturing", false).apply()
        updateNotification("A leitura do microfone parou · tentando retomar")
        scheduleCaptureRetry()
    }

    private fun scheduleCaptureRetry() {
        if (paused || sleeping || stopped || !hasMicrophonePermission()) return
        handler.removeCallbacks(captureRetry)
        val delay = captureRetryBackoff.nextDelayMs()
        handler.postDelayed(captureRetry, delay)
    }

    private fun cancelCaptureRecovery() {
        handler.removeCallbacks(captureRetry)
        handler.removeCallbacks(captureStable)
    }

    private fun showListeningNotification(prefs: android.content.SharedPreferences) {
        val answer = prefs.getString(KEY_PENDING_ANSWER, null)
        val pending = prefs.getString(KEY_PENDING_COMMAND, null)
        val text = when {
            answer != null -> "Nilo: $answer"
            pending != null -> "Ouvi seu pedido · abra o app e importe o GGUF"
            else -> "Escutando offline · diga Ei, ${prefs.getString("name", "Nilo")}"
        }
        updateNotification(text)
    }

    private fun handleBackgroundCommand(command: String) {
        val prefs = getSharedPreferences("robot", MODE_PRIVATE)
        if (!inferenceBusy.compareAndSet(false, true)) {
            prefs.edit().putString(KEY_PENDING_COMMAND, command).apply()
            updateNotification("Nilo ouviu outro pedido · guardado para depois")
            return
        }
        // Keep Vosk capturing during generation. The Activity also leaves the foreground
        // microphone running; pausing here used to release and reopen AudioRecord each reply.
        prefs.edit().putBoolean("voiceCapturing", true).putBoolean(KEY_INFERENCE_BUSY, true)
            .putString(KEY_PENDING_COMMAND, command).apply()
        updateNotification("Nilo ouviu você · pensando localmente…")
        val power = getSystemService(POWER_SERVICE) as PowerManager
        val wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "br.com.iarobot:local-reply")
        wakeLock.acquire(120_000L)
        val memory = LocalMemory(this)
        val modelFile = File(filesDir, "model.gguf")
        LocalBrainRuntime.worker.execute {
            try {
                val now = SystemClock.uptimeMillis()
                val companion = CompanionState(
                    now,
                    prefs.getInt("dailyMood", 65),
                    prefs.getInt("dailyAnnoyances", 0),
                    prefs.getLong("dailyMoodUpdatedAt", System.currentTimeMillis()),
                    prefs.getString("dailyMoodEvents", "").orEmpty(),
                    prefs.getLong("dailyLastConversationAt", System.currentTimeMillis())
                )
                if (companion.ignores(now)) {
                    if (Behavior.isInsult(command)) {
                        companion.insult(now)
                        persistMood(prefs, companion)
                    }
                    prefs.edit().remove(KEY_PENDING_COMMAND).apply()
                    updateNotification("Ainda tô bravo · hoje você vai ter que esperar")
                    return@execute
                }
                MemoryLearning.extractCatchphrase(command)?.let { phrase ->
                    companion.conversation(now)
                    persistMood(prefs, companion)
                    val acknowledgement="Combinado! Quando você disser ‘${phrase.trigger}’, eu respondo ‘${phrase.reply}’."
                    publishBackgroundAnswer(prefs, memory, command, acknowledgement)
                    return@execute
                }
                memory.learnedCatchphraseReply(command)?.let { learnedReply ->
                    companion.conversation(now)
                    persistMood(prefs, companion)
                    publishBackgroundAnswer(prefs, memory, command, learnedReply)
                    return@execute
                }
                if (Behavior.isInsult(command)) {
                    companion.insult(now)
                    persistMood(prefs, companion)
                    clearPendingIfCurrent(prefs, command)
                    updateNotification("Nilo ficou bravo · carinho ajuda a fazer as pazes")
                    return@execute
                }
                memory.learnedFactReply(command)?.let { rememberedAnswer ->
                    companion.conversation(now)
                    persistMood(prefs, companion)
                    publishBackgroundAnswer(prefs, memory, command, rememberedAnswer)
                    return@execute
                }
                Behavior.quickReply(command)?.let { quickAnswer ->
                    companion.conversation(now)
                    persistMood(prefs, companion)
                    publishBackgroundAnswer(prefs, memory, command, quickAnswer)
                    return@execute
                }
                if (!prefs.getBoolean("llmEnabled", true) || !modelFile.isFile) {
                    companion.conversation(now)
                    persistMood(prefs, companion)
                    publishBackgroundAnswer(prefs, memory, command, Behavior.scriptedReply(command))
                    return@execute
                }
                companion.conversation(now)
                persistMood(prefs, companion)
                val history = memory.contextFor(command)
                val prompt = Behavior.prompt(
                    prefs.getString("name", "Nilo").orEmpty(),
                    prefs.getString("style", "papagaio brincalhão, piadas curtas e bordões de vez em quando").orEmpty(),
                    prefs.getString("memory", "").orEmpty(), history, command,
                    prefs.getBoolean("thinkingPrefix", true),
                    companion.dailyView().personalityHint
                )
                LocalBrainRuntime.load(modelFile)
                val brain = LocalBrainRuntime.brain
                brain.resetCancel()
                val result = brain.generate(prompt, 2) { }
                if (stopped) return@execute
                val answer = result.text.substringAfterLast("</think>").trim().take(500)
                if (answer.isNotBlank()) {
                    publishBackgroundAnswer(prefs, memory, command, answer)
                } else updateNotification("Não consegui pensar numa resposta · tente de novo")
            } catch (error: Throwable) {
                if (!stopped) updateNotification("Falha na resposta local: ${error.message ?: error.javaClass.simpleName}")
            } finally {
                memory.close()
                if (wakeLock.isHeld) wakeLock.release()
                inferenceBusy.set(false)
                prefs.edit().putBoolean(KEY_INFERENCE_BUSY, false).apply()
                val pending = prefs.getString(KEY_PENDING_COMMAND, null)
                if (pending == command) clearPendingIfCurrent(prefs, command)
                if (pending != null && pending != command && !stopped) {
                    handler.post { if (!paused && !stopped) handleBackgroundCommand(pending) }
                }
            }
        }
    }

    private fun publishBackgroundAnswer(
        prefs: android.content.SharedPreferences,
        memory: LocalMemory,
        command: String,
        answer: String
    ) {
        memory.remember(command, answer)
        saveAnswerForCommand(prefs, command, answer)
        updateNotification("Nilo: $answer")
        broadcast(ACTION_BACKGROUND_ANSWER, answer)
        speakBackground(answer)
    }

    /** Lazily uses an installed, offline Portuguese Android voice; no custom TARS model is loaded. */
    private fun speakBackground(text: String) {
        val safeText = text.trim().take(260)
        if (safeText.isBlank()) return
        handler.post {
            if (stopped || sleeping) return@post
            if (backgroundTtsUnavailable) return@post
            if (backgroundTts == null) {
                pendingBackgroundSpeech = safeText
                backgroundTts = try {
                    TextToSpeech(applicationContext) { result ->
                        handler.post { onBackgroundTtsInitialized(result) }
                    }
                } catch (_: Exception) {
                    backgroundTtsUnavailable = true
                    pendingBackgroundSpeech = null
                    updateNotification("Nilo: $safeText · voz offline indisponível")
                    null
                }
                return@post
            }
            if (!backgroundTtsReady) {
                pendingBackgroundSpeech = safeText
                return@post
            }
            playBackgroundSpeech(safeText)
        }
    }

    private fun onBackgroundTtsInitialized(result: Int) {
        val engine = backgroundTts ?: return
        if (result != TextToSpeech.SUCCESS) {
            backgroundTtsReady = false
            backgroundTtsUnavailable = true
            backgroundTts = null
            runCatching { engine.shutdown() }
            val queued = pendingBackgroundSpeech
            pendingBackgroundSpeech = null
            updateNotification(queued?.let { "Nilo: $it · voz offline indisponível" } ?: "Voz offline indisponível · resposta ficou no texto")
            return
        }
        val localPortugueseVoice = engine.voices
            ?.filter {
                !it.isNetworkConnectionRequired && it.locale.language == "pt" &&
                    !it.features.orEmpty().contains("notInstalled")
            }
            ?.sortedByDescending { it.locale.country == "BR" }
            ?.firstOrNull()
        if (localPortugueseVoice == null || engine.setVoice(localPortugueseVoice) != TextToSpeech.SUCCESS) {
            backgroundTtsReady = false
            backgroundTtsUnavailable = true
            val queued = pendingBackgroundSpeech
            pendingBackgroundSpeech = null
            engine.shutdown()
            backgroundTts = null
            updateNotification(queued?.let { "Nilo: $it · voz portuguesa offline não instalada" } ?: "Voz portuguesa offline não instalada · resposta ficou no texto")
            return
        }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = finishBackgroundSpeech(utteranceId)
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = finishBackgroundSpeech(utteranceId)
            override fun onStop(utteranceId: String?, interrupted: Boolean) = finishBackgroundSpeech(utteranceId)
        })
        backgroundTtsReady = true
        val queued = pendingBackgroundSpeech
        pendingBackgroundSpeech = null
        if (queued != null && !stopped && !sleeping) playBackgroundSpeech(queued)
    }

    private fun playBackgroundSpeech(text: String) {
        val engine = backgroundTts ?: return
        val id = "background-reply-${++backgroundSpeechSequence}"
        activeBackgroundUtterance = id
        backgroundSpeechActive = true
        try {
            ensureForeground("Nilo falando…", mediaPlayback = true)
        } catch (_: SecurityException) {
            finishBackgroundSpeech(id)
            return
        }
        val parameters = Bundle().apply { putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, id) }
        if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, parameters, id) != TextToSpeech.SUCCESS) {
            finishBackgroundSpeech(id)
        }
    }

    private fun finishBackgroundSpeech(utteranceId: String?) {
        if (utteranceId == null) return
        handler.post {
            if (activeBackgroundUtterance != utteranceId) return@post
            activeBackgroundUtterance = null
            backgroundSpeechActive = false
            discardVoiceUntilElapsed = SystemClock.elapsedRealtime() + SELF_SPEECH_COOLDOWN_MS
            voice?.resetCurrentUtterance()
            if (!stopped && !sleeping) {
                val name = getSharedPreferences("robot", MODE_PRIVATE).getString("name", "Nilo")
                ensureForeground("Escutando offline · diga Ei, $name")
            }
        }
    }

    private fun stopBackgroundSpeech() {
        backgroundSpeechActive = false
        pendingBackgroundSpeech = null
        activeBackgroundUtterance = null
        val engine = backgroundTts
        backgroundTts = null
        backgroundTtsReady = false
        runCatching { engine?.stop() }
        runCatching { engine?.shutdown() }
    }

    private fun saveAnswerForCommand(prefs: android.content.SharedPreferences, command: String, answer: String) {
        val edit = prefs.edit().putString(KEY_PENDING_ANSWER, answer)
        if (prefs.getString(KEY_PENDING_COMMAND, null) == command) edit.remove(KEY_PENDING_COMMAND)
        edit.apply()
    }

    private fun clearPendingIfCurrent(prefs: android.content.SharedPreferences, command: String) {
        if (prefs.getString(KEY_PENDING_COMMAND, null) == command) prefs.edit().remove(KEY_PENDING_COMMAND).apply()
    }

    private fun persistMood(prefs: android.content.SharedPreferences, state: CompanionState) {
        val snapshot = state.snapshot(System.currentTimeMillis())
        prefs.edit().putInt("dailyMood", snapshot.score).putInt("dailyAnnoyances", snapshot.annoyances)
            .putLong("dailyMoodUpdatedAt", snapshot.updatedAt).putString("dailyMoodEvents", snapshot.eventLedger)
            .putLong("dailyLastConversationAt", snapshot.lastConversationAt).apply()
    }

    private fun stopVoice() {
        stopped = true
        captureRequestedAtWallMs = 0L
        stopBackgroundSpeech()
        if (inferenceBusy.get()) runCatching { LocalBrainRuntime.brain.cancel() }
        voice?.close()
        voice = null
        publishMicrophoneSilenced(false)
        getSharedPreferences("robot", MODE_PRIVATE).edit().putBoolean("voiceCapturing", false).apply()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE)
        else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    companion object {
        const val ACTION_START = "br.com.iarobot.voice.START"
        const val ACTION_RESUME = "br.com.iarobot.voice.RESUME"
        const val ACTION_PAUSE = "br.com.iarobot.voice.PAUSE"
        const val ACTION_SUPPRESS_RESULTS = "br.com.iarobot.voice.SUPPRESS_RESULTS"
        const val ACTION_ACCEPT_RESULTS = "br.com.iarobot.voice.ACCEPT_RESULTS"
        const val ACTION_SLEEP = "br.com.iarobot.voice.SLEEP"
        const val ACTION_WAKE = "br.com.iarobot.voice.WAKE"
        const val ACTION_STOP = "br.com.iarobot.voice.STOP"
        const val ACTION_READY = "br.com.iarobot.voice.READY"
        const val ACTION_TEXT = "br.com.iarobot.voice.TEXT"
        const val ACTION_PARTIAL = "br.com.iarobot.voice.PARTIAL"
        const val ACTION_ERROR = "br.com.iarobot.voice.ERROR"
        const val ACTION_MICROPHONE_STATE = "br.com.iarobot.voice.MICROPHONE_STATE"
        const val ACTION_STOPPED = "br.com.iarobot.voice.STOPPED"
        const val ACTION_BACKGROUND_ANSWER = "br.com.iarobot.voice.BACKGROUND_ANSWER"
        const val ACTION_SENSOR_WAKE = "br.com.iarobot.voice.SENSOR_WAKE"
        const val EXTRA_MESSAGE = "message"
        const val EXTRA_MICROPHONE_SILENCED = "microphoneSilenced"
        const val EXTRA_MICROPHONE_ACTIVE = "microphoneActive"
        const val KEY_APP_VISIBLE = "voiceAppVisible"
        const val KEY_PENDING_COMMAND = "voicePendingCommand"
        const val KEY_PENDING_ANSWER = "voicePendingAnswer"
        const val KEY_INFERENCE_BUSY = "voiceInferenceBusy"
        const val KEY_MICROPHONE_SILENCED = "voiceMicSilenced"
        private const val CHANNEL_ID = "voice_service"
        private const val NOTIFICATION_ID = 1401
        private const val CAPTURE_STABLE_RESET_MS = 30_000L
        private const val CAPTURE_WATCHDOG_INTERVAL_MS = 5_000L
        private const val CAPTURE_WATCHDOG_STALE_MS = 8_000L
        private const val SELF_SPEECH_COOLDOWN_MS = 1_200L
        private const val DIRECT_LISTEN_WINDOW_MS = 15_000L

        fun send(context: android.content.Context, action: String) {
            val intent = Intent(context, VoiceForegroundService::class.java).setAction(action)
            if (action == ACTION_START || action == ACTION_RESUME) ContextCompat.startForegroundService(context, intent)
            else context.startService(intent)
        }
    }
}

