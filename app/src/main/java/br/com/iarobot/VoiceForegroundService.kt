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
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/** Keeps the single local Vosk microphone stream alive while the screen is off. */
class VoiceForegroundService : Service() {
    private var voice: ContinuousVoice? = null
    private var paused = false
    private var directListenUntil = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopVoice(); broadcast(ACTION_STOPPED); stopSelf(); return START_NOT_STICKY }
            ACTION_PAUSE -> {
                paused = true
                ensureForeground("Dormindo ou pensando · microfone pausado")
                voice?.pause()
                getSharedPreferences("robot", MODE_PRIVATE).edit().putBoolean("voiceCapturing", false).apply()
                updateNotification("Dormindo ou pensando · microfone pausado")
            }
            ACTION_RESUME, ACTION_START, null -> {
                paused = false
                ensureForeground("Preparando reconhecimento local…")
                val engine = voice ?: ContinuousVoice(this, object : ContinuousVoice.Listener {
                    override fun onLoading() = updateNotification("Preparando reconhecimento local…")
                    override fun onReady() {
                        val prefs = getSharedPreferences("robot", MODE_PRIVATE)
                        prefs.edit().putBoolean("voiceModelLoaded", true).putBoolean("voiceCapturing", !paused).apply()
                        if (!paused) updateNotification("Escutando offline · toque para abrir")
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
                                    prefs.edit().putString(KEY_PENDING_COMMAND, command).apply()
                                    updateNotification("Nilo ouviu você · toque para responder")
                                }
                            }
                        } else updateNotification("Escutando offline · toque para abrir")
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

    private fun stopVoice() {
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
        const val EXTRA_MESSAGE = "message"
        const val KEY_APP_VISIBLE = "voiceAppVisible"
        const val KEY_PENDING_COMMAND = "voicePendingCommand"
        private const val CHANNEL_ID = "voice_service"
        private const val NOTIFICATION_ID = 1401

        fun send(context: android.content.Context, action: String) {
            val intent = Intent(context, VoiceForegroundService::class.java).setAction(action)
            if (action == ACTION_START || action == ACTION_RESUME) ContextCompat.startForegroundService(context, intent)
            else context.startService(intent)
        }
    }
}
