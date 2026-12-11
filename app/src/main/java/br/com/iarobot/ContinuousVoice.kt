package br.com.iarobot

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.StorageService

/** A single local AudioRecord stream; unlike Android SpeechRecognizer, silence never ends it. */
class ContinuousVoice(context: Context, private val listener: Listener) {
    interface Listener {
        fun onLoading()
        fun onReady()
        fun onText(text: String)
        fun onPartial(text: String)
        fun onAudioHeartbeat(levelPercent: Double)
        fun onError(error: String)
    }

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var model: Model? = null
    private var capture: RecoverableAudioCapture? = null
    private var preparing = false
    @Volatile private var reopenModel: Model? = null
    @Volatile private var reopenScheduled = false
    @Volatile private var requested = false
    @Volatile private var closed = false
    private val captureGeneration = VoiceCaptureGeneration()
    @Volatile private var activeCaptureGeneration = 0L
    private var lastPartialAt = 0L
    private var lastPartialText = ""

    val isModelLoaded: Boolean get() = model != null
    val isCapturing: Boolean get() = capture?.isActive == true && requested
    val isCaptureRequested: Boolean get() = requested && !closed
    val audioSessionId: Int? get() = capture?.audioSessionId

    @Synchronized fun start() {
        if (closed) return
        requested = true
        capture?.takeIf { it.isActive }?.let {
            val generation = activeCaptureGeneration
            main.post { if (isCurrentRequest(generation)) listener.onReady() }
            return
        }
        if (preparing) return
        val loaded = model
        if (loaded != null) {
            startCapture(loaded)
            return
        }
        preparing = true
        main.post { listener.onLoading() }
        StorageService.unpack(
            appContext,
            MODEL_ASSET,
            MODEL_FOLDER,
            { loadedModel ->
                synchronized(this) {
                    preparing = false
                    if (closed) loadedModel.close()
                    else {
                        model = loadedModel
                        if (requested) startCapture(loadedModel)
                    }
                }
            },
            { error ->
                synchronized(this) { preparing = false; requested = false }
                main.post { listener.onError("Não consegui preparar o ouvido local: ${error.message ?: "erro de leitura"}") }
            }
        )
    }

    @Synchronized fun pause() {
        requested = false
        captureGeneration.invalidate()
        main.removeCallbacksAndMessages(CAPTURE_REOPEN_TOKEN)
        reopenScheduled = false
        reopenModel = null
        // Release AudioRecord for sleep or shutdown while retaining the loaded Vosk model.
        releaseCapture()
    }

    @Synchronized fun resume() {
        if (closed) return
        requested = true
        start()
    }

    @Synchronized fun resetCurrentUtterance() {
        if (!closed) capture?.resetRecognizerOnAudioThread()
    }

    @Synchronized fun stop() {
        requested = false
        captureGeneration.invalidate()
        main.removeCallbacksAndMessages(CAPTURE_REOPEN_TOKEN)
        reopenScheduled = false
        reopenModel = null
        releaseCapture()
    }

    @Synchronized fun close() {
        if (closed) return
        closed = true
        requested = false
        captureGeneration.invalidate()
        main.removeCallbacksAndMessages(CAPTURE_REOPEN_TOKEN)
        reopenScheduled = false
        reopenModel = null
        if (releaseCapture()) closeModel()
    }

    private fun startCapture(loadedModel: Model) {
        if (!requested || closed) return
        val previous = capture
        if (previous != null) {
            if (previous.isAlive) {
                if (previous.isActive) {
                    val currentGeneration = activeCaptureGeneration
                    main.post { if (isCurrentRequest(currentGeneration)) listener.onReady() }
                    return
                }
                scheduleCaptureReopen(loadedModel)
                return
            }
            capture = null
        }
        val generation = captureGeneration.begin()
        activeCaptureGeneration = generation
        var rec: Recognizer? = null
        var active: RecoverableAudioCapture? = null
        try {
            val createdRecognizer = Recognizer(loadedModel, SAMPLE_RATE)
            rec = createdRecognizer
            val createdCapture = RecoverableAudioCapture.create(
                createdRecognizer,
                SAMPLE_RATE.toInt(),
                onFinal = { deliver(it, generation) },
                onPartial = { deliverPartial(it, generation) },
                onHeartbeat = { deliverHeartbeat(it, generation) },
                onError = { fail("Microfone local falhou: ${it.message ?: it.javaClass.simpleName}", generation) },
                onStopped = { stopped -> onCaptureStopped(stopped) }
            )
            active = createdCapture
            capture = createdCapture
            createdCapture.start {
                main.post { if (isCurrentRequest(generation)) listener.onReady() }
            }
        } catch (error: Exception) {
            if (active == null) runCatching { rec?.close() }
            else if (active.stopAndJoin()) {
                if (capture === active) capture = null
            }
            fail("Não consegui abrir o microfone: ${error.message ?: error.javaClass.simpleName}", generation)
        }
    }

    private fun deliver(hypothesis: String, generation: Long) {
        if (!isCurrentRequest(generation)) return
        val text = try { JSONObject(hypothesis).optString("text").trim() } catch (_: Exception) { "" }
        if (text.isNotBlank()) main.post { if (isCurrentRequest(generation)) listener.onText(text) }
    }

    private fun deliverPartial(hypothesis: String, generation: Long) {
        if (!isCurrentRequest(generation)) return
        val text = try { JSONObject(hypothesis).optString("partial").trim() } catch (_: Exception) { "" }
        if (text.isBlank() || text == lastPartialText) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastPartialAt < 400L) return
        lastPartialAt = now
        lastPartialText = text
        main.post { if (isCurrentRequest(generation)) listener.onPartial(text) }
    }

    private fun deliverHeartbeat(levelPercent: Double, generation: Long) {
        if (!isCurrentRequest(generation)) return
        main.post { if (isCurrentRequest(generation)) listener.onAudioHeartbeat(levelPercent) }
    }

    private fun onCaptureStopped(stopped: RecoverableAudioCapture) {
        main.post {
            synchronized(this) {
                if (capture === stopped) capture = null
                if (closed && capture == null) closeModel()
            }
        }
    }

    private fun scheduleCaptureReopen(loadedModel: Model) {
        reopenModel = loadedModel
        if (reopenScheduled) return
        reopenScheduled = true
        main.postDelayed({
            synchronized(this) {
                reopenScheduled = false
                val waitingModel = reopenModel
                reopenModel = null
                if (requested && !closed && waitingModel != null) startCapture(waitingModel)
            }
        }, CAPTURE_REOPEN_TOKEN, CAPTURE_REOPEN_DELAY_MS)
    }

    private fun fail(message: String, generation: Long) {
        main.post {
            var notify = false
            synchronized(this) {
                if (isCurrentRequest(generation)) {
                    requested = false
                    releaseCapture()
                    notify = !closed && !requested && captureGeneration.isCurrent(generation)
                }
            }
            if (notify) listener.onError(message)
        }
    }

    private fun isCurrentRequest(generation: Long): Boolean =
        !closed && requested && activeCaptureGeneration == generation && captureGeneration.isCurrent(generation)

    private fun releaseCapture(): Boolean {
        val active = capture ?: run { activeCaptureGeneration = 0L; return true }
        activeCaptureGeneration = 0L
        val stopped = active.stopAndJoin()
        if (stopped && capture === active) capture = null
        return stopped
    }

    private fun closeModel() {
        model?.close()
        model = null
    }

    companion object {
        const val MODEL_ASSET = "vosk-model-pt"
        const val MODEL_FOLDER = "voice-models"
        private const val SAMPLE_RATE = 16_000f
        private const val CAPTURE_REOPEN_DELAY_MS = 250L
        private val CAPTURE_REOPEN_TOKEN = Any()
    }
}

