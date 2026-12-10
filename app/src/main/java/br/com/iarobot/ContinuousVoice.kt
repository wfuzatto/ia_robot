package br.com.iarobot

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

/** A single local AudioRecord stream; unlike Android SpeechRecognizer, silence never ends it. */
class ContinuousVoice(context: Context, private val listener: Listener) {
    interface Listener {
        fun onLoading()
        fun onReady()
        fun onText(text: String)
        fun onPartial(text: String)
        fun onError(error: String)
    }

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var speech: SpeechService? = null
    private var preparing = false
    private var requested = false
    private var closed = false
    private val captureGeneration = VoiceCaptureGeneration()
    private var activeCaptureGeneration = 0L
    private var lastPartialAt = 0L
    private var lastPartialText = ""

    val isModelLoaded: Boolean get() = model != null
    val isCapturing: Boolean get() = speech != null && requested

    @Synchronized fun start() {
        if (closed) return
        requested = true
        speech?.let {
            val generation = activeCaptureGeneration
            it.setPause(false)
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
        // SpeechService.setPause() only stops decoding; its AudioRecord keeps capturing.
        // Release the stream for inference and sleep while retaining the loaded Vosk model.
        releaseCapture()
    }

    @Synchronized fun resume() {
        if (closed) return
        requested = true
        val active = speech
        if (active != null) {
            val generation = activeCaptureGeneration
            active.setPause(false)
            main.post { if (isCurrentRequest(generation)) listener.onReady() }
        } else start()
    }

    @Synchronized fun stop() {
        requested = false
        captureGeneration.invalidate()
        releaseCapture()
    }

    @Synchronized fun close() {
        if (closed) return
        closed = true
        requested = false
        captureGeneration.invalidate()
        releaseCapture()
        model?.close()
        model = null
    }

    private fun startCapture(loadedModel: Model) {
        if (!requested || closed || speech != null) return
        val generation = captureGeneration.begin()
        activeCaptureGeneration = generation
        try {
            val rec = Recognizer(loadedModel, SAMPLE_RATE)
            val capture = SpeechService(rec, SAMPLE_RATE)
            recognizer = rec
            speech = capture
            if (!capture.startListening(object : RecognitionListener {
                override fun onResult(hypothesis: String) = deliver(hypothesis, generation)
                override fun onFinalResult(hypothesis: String) = deliver(hypothesis, generation)
                override fun onPartialResult(hypothesis: String) = deliverPartial(hypothesis, generation)
                override fun onError(error: Exception) = fail("Microfone local falhou: ${error.message ?: error.javaClass.simpleName}", generation)
                override fun onTimeout() = Unit
            })) {
                fail("O fluxo contínuo já estava ativo.", generation)
                return
            }
            main.post { if (isCurrentRequest(generation)) listener.onReady() }
        } catch (error: Exception) {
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

    private fun fail(message: String, generation: Long) {
        synchronized(this) {
            if (!isCurrentRequest(generation)) return
            requested = false
            releaseCapture()
        }
        main.post {
            synchronized(this) {
                if (!closed && !requested && captureGeneration.isCurrent(generation)) listener.onError(message)
            }
        }
    }

    private fun isCurrentRequest(generation: Long): Boolean = synchronized(this) {
        !closed && requested && activeCaptureGeneration == generation && captureGeneration.isCurrent(generation)
    }

    private fun releaseCapture() {
        val active = speech
        speech = null
        activeCaptureGeneration = 0L
        val rec = recognizer
        recognizer = null
        try { active?.cancel() } catch (_: Exception) { }
        try { active?.shutdown() } catch (_: Exception) { }
        try { rec?.close() } catch (_: Exception) { }
    }

    companion object {
        const val MODEL_ASSET = "vosk-model-pt"
        const val MODEL_FOLDER = "voice-models"
        private const val SAMPLE_RATE = 16_000f
    }
}
