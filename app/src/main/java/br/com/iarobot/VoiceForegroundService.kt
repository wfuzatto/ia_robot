package br.com.iarobot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** Keeps the single local Vosk microphone stream alive while the screen is off. */
class VoiceForegroundService : Service() {
    private var voice: ContinuousVoice? = null
    private var paused = false
    private var pauseRequested = false
    private var directListenUntil = 0L
    private val inferenceBusy = AtomicBoolean(false)
    private var stopped = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopVoice(); broadcast(ACTION_STOPPED); stopSelf(); return START_NOT_STICKY }
            ACTION_PAUSE -> {
                paused = true
                pauseRequested = true
                ensureForeground("Dormindo ou pensando · microfone pausado")
                voice?.pause()
                getSharedPreferences("robot", MODE_PRIVATE).edit().putBoolean("voiceCapturing", false).apply()
                updateNotification("Dormindo ou pensando · microfone pausado")
            }
            ACTION_RESUME, ACTION_START, null -> {
                stopped = false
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
                        val prefs = getSharedPreferences("robot", MODE_PRIVATE)
                        prefs.edit().putBoolean("voiceModelLoaded", true).putBoolean("voiceCapturing", !paused).apply()
                        if (!paused) showListeningNotification(prefs)
                        broadcast(ACTION_READY)
                    }
                    override fun onText(text: String) {
                        broadcast(ACTION_TEXT, text)
                        val prefs = getSharedPreferences("robot", MODE_PRIVATE)
                        val name = prefs.getString("name", "Nilo").orEmpty()
                        val command = if (SystemClock.elapsedRealtime() < directListenUntil) text.trim().takeIf { it.isNotEmpty() }
                            else Behavior.commandForListening(text, name, false)
                        if (!isAppVisible()) {
                            if (command != null) {
                                if (command.isBlank()) {
                                    directListenUntil = SystemClock.elapsedRealtime() + 8_000L
                                    updateNotification("Nilo acordou · diga o que precisa")
                                } else {
                                    handleBackgroundCommand(command)
                                }
                            }
                        } else showListeningNotification(prefs)
                    }
                    override fun onError(error: String) {
                        getSharedPreferences("robot", MODE_PRIVATE).edit().putBoolean("voiceCapturing", false).apply()
                        updateNotification(error)
                        broadcast(ACTION_ERROR, error)
                    }
                }).also { voice = it }
                engine.resume()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopVoice()
        super.onDestroy()
    }

    private fun ensureForeground(text: String) {
        createChannel()
        val notification = notification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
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

    private fun isAppVisible() = getSharedPreferences("robot", MODE_PRIVATE).getBoolean(KEY_APP_VISIBLE, false)

    private fun showListeningNotification(prefs: android.content.SharedPreferences) {
        val answer = prefs.getString(KEY_PENDING_ANSWER, null)
        val pending = prefs.getString(KEY_PENDING_COMMAND, null)
        val text = when {
            answer != null -> "Nilo: $answer"
            pending != null -> "Ouvi seu pedido · abra o app e importe o GGUF"
            else -> "Escutando offline · toque para abrir"
        }
        updateNotification(text)
    }

    private fun handleBackgroundCommand(command: String) {
        val prefs = getSharedPreferences("robot", MODE_PRIVATE)
        if (!inferenceBusy.compareAndSet(false, true)) {
            prefs.edit().putString(KEY_PENDING_COMMAND, command).apply()
            return
        }
        val resumeAfter = !paused
        paused = true
        voice?.pause()
        prefs.edit().putBoolean("voiceCapturing", false).putBoolean(KEY_INFERENCE_BUSY, true)
            .putString(KEY_PENDING_COMMAND, command).apply()
        updateNotification("Nilo ouviu você · pensando localmente…")
        val power = getSystemService(POWER_SERVICE) as PowerManager
        val wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "br.com.iarobot:local-reply")
        wakeLock.acquire(120_000L)
        val memory = LocalMemory(this)
        val modelFile = File(filesDir, "model.gguf")
        LocalBrainRuntime.worker.execute {
            var keepPendingCommand = false
            try {
                if (!modelFile.exists()) {
                    keepPendingCommand = true
                    updateNotification("Ouvi seu pedido · abra o app e importe o GGUF")
                    return@execute
                }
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
                if (Behavior.isInsult(command)) {
                    companion.insult(now)
                    persistMood(prefs, companion)
                    prefs.edit().remove(KEY_PENDING_COMMAND).apply()
                    updateNotification("Nilo ficou bravo · carinho ajuda a fazer as pazes")
                    return@execute
                }
                companion.conversation(now)
                persistMood(prefs, companion)
                val history = memory.contextFor(command)
                val prompt = Behavior.prompt(
                    prefs.getString("name", "Nilo").orEmpty(),
                    prefs.getString("style", "papagaio brincalhão, piadas curtas e bordões de vez em quando").orEmpty(),
                    prefs.getString("memory", "").orEmpty(), history, command,
                    prefs.getBoolean("thinkingPrefix", true)
                )
                LocalBrainRuntime.load(modelFile)
                val brain = LocalBrainRuntime.brain
                brain.resetCancel()
                val result = brain.generate(prompt, 2) { }
                if (stopped) return@execute
                val answer = result.text.substringAfterLast("</think>").trim().take(500)
                if (answer.isNotBlank()) {
                    memory.remember(command, answer)
                    prefs.edit().putString(KEY_PENDING_ANSWER, answer).remove(KEY_PENDING_COMMAND).apply()
                    updateNotification("Nilo: $answer")
                    broadcast(ACTION_BACKGROUND_ANSWER, answer)
                } else updateNotification("Não consegui pensar numa resposta · tente de novo")
            } catch (error: Throwable) {
                if (!stopped) updateNotification("Falha na resposta local: ${error.message ?: error.javaClass.simpleName}")
            } finally {
                memory.close()
                if (wakeLock.isHeld) wakeLock.release()
                inferenceBusy.set(false)
                prefs.edit().putBoolean(KEY_INFERENCE_BUSY, false).apply()
                if (resumeAfter && !pauseRequested && !stopped) {
                    paused = false
                    voice?.resume()
                    prefs.edit().putBoolean("voiceCapturing", true).apply()
                }
                if (!keepPendingCommand) prefs.edit().remove(KEY_PENDING_COMMAND).apply()
            }
        }
    }

    private fun persistMood(prefs: android.content.SharedPreferences, state: CompanionState) {
        val snapshot = state.snapshot(System.currentTimeMillis())
        prefs.edit().putInt("dailyMood", snapshot.score).putInt("dailyAnnoyances", snapshot.annoyances)
            .putLong("dailyMoodUpdatedAt", snapshot.updatedAt).putString("dailyMoodEvents", snapshot.eventLedger)
            .putLong("dailyLastConversationAt", snapshot.lastConversationAt).apply()
    }

    private fun stopVoice() {
        stopped = true
        if (inferenceBusy.get()) runCatching { LocalBrainRuntime.brain.cancel() }
        voice?.close()
        voice = null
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
        const val ACTION_STOP = "br.com.iarobot.voice.STOP"
        const val ACTION_READY = "br.com.iarobot.voice.READY"
        const val ACTION_TEXT = "br.com.iarobot.voice.TEXT"
        const val ACTION_ERROR = "br.com.iarobot.voice.ERROR"
        const val ACTION_STOPPED = "br.com.iarobot.voice.STOPPED"
        const val ACTION_BACKGROUND_ANSWER = "br.com.iarobot.voice.BACKGROUND_ANSWER"
        const val EXTRA_MESSAGE = "message"
        const val KEY_APP_VISIBLE = "voiceAppVisible"
        const val KEY_PENDING_COMMAND = "voicePendingCommand"
        const val KEY_PENDING_ANSWER = "voicePendingAnswer"
        const val KEY_INFERENCE_BUSY = "voiceInferenceBusy"
        private const val CHANNEL_ID = "voice_service"
        private const val NOTIFICATION_ID = 1401

        fun send(context: android.content.Context, action: String) {
            val intent = Intent(context, VoiceForegroundService::class.java).setAction(action)
            if (action == ACTION_START || action == ACTION_RESUME) ContextCompat.startForegroundService(context, intent)
            else context.startService(intent)
        }
    }
}
