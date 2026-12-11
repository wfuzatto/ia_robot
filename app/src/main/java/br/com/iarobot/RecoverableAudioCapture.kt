package br.com.iarobot

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AudioEffect
import android.media.audiofx.AutomaticGainControl
import android.os.SystemClock
import org.vosk.Recognizer
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/** Owns one microphone stream and converts read failures into recoverable app callbacks. */
internal class RecoverableAudioCapture private constructor(
    private val recorder: AudioRecord,
    private val recognizer: Recognizer,
    private val bufferSamples: Int,
    private val automaticGainControl: AutomaticGainControl?,
    private val onFinal: (String) -> Unit,
    private val onPartial: (String) -> Unit,
    private val onHeartbeat: (Double) -> Unit,
    private val onError: (Exception) -> Unit,
    private val onStopped: (RecoverableAudioCapture) -> Unit
) {
    @Volatile private var running = false
    @Volatile private var worker: Thread? = null
    private val pendingRecognizerReset = VoiceRecognizerResetSignal()
    private val recorderReleased = AtomicBoolean(false)
    private val recognizerClosed = AtomicBoolean(false)
    private val gainControlReleased = AtomicBoolean(false)

    val isActive: Boolean get() = running && worker?.isAlive == true
    val isAlive: Boolean get() = worker?.isAlive == true
    val audioSessionId: Int get() = recorder.audioSessionId

    fun resetRecognizerOnAudioThread() {
        pendingRecognizerReset.request()
    }

    fun start(onStarted: () -> Unit) {
        recorder.startRecording()
        if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            throw IOException("O Android não iniciou a gravação do microfone.")
        }
        running = true
        val thread = Thread({ readLoop() }, "IA-Robot-Vosk-Audio").apply { isDaemon = true }
        worker = thread
        thread.start()
        onStarted()
    }

    /** Stops the blocking AudioRecord read and waits for the recognizer to release its model handle. */
    fun stopAndJoin(): Boolean {
        running = false
        stopRecorder()
        val thread = worker
        if (thread == null) {
            releaseResources()
            return true
        }
        if (thread !== Thread.currentThread()) {
            thread.interrupt()
            try { thread.join(STOP_WAIT_MS) } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            if (thread.isAlive) {
                releaseRecorder()
                try { thread.join(FORCED_STOP_WAIT_MS) } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
        }
        val stopped = !thread.isAlive
        if (stopped) releaseResources()
        return stopped
    }

    private fun readLoop() {
        try {
            val buffer = ShortArray(bufferSamples)
            val meter = AudioRmsAccumulator()
            val adaptiveGain = if (automaticGainControl == null) AdaptivePcmGain() else null
            var lastHeartbeatAt = SystemClock.elapsedRealtime()
            var lastAudioAt = SystemClock.elapsedRealtime()
            while (running) {
                val count = recorder.read(buffer, 0, buffer.size)
                if (!running) break
                if (count < 0) throw IOException(readError(count))
                if (count == 0) {
                    if (SystemClock.elapsedRealtime() - lastAudioAt >= EMPTY_READ_TIMEOUT_MS) {
                        throw IOException("O microfone não está entregando amostras de áudio.")
                    }
                    Thread.sleep(10L)
                    continue
                }
                lastAudioAt = SystemClock.elapsedRealtime()
                meter.add(buffer, count)
                if (lastAudioAt - lastHeartbeatAt >= HEARTBEAT_INTERVAL_MS) {
                    lastHeartbeatAt = lastAudioAt
                    onHeartbeat(meter.rmsPercent())
                    meter.reset()
                }
                pendingRecognizerReset.consume { recognizer.reset() }
                adaptiveGain?.let { gain ->
                    AudioCaptureDiagnostics.updateSoftwareGain(gain.process(buffer, count))
                }
                if (recognizer.acceptWaveForm(buffer, count)) onFinal(recognizer.result)
                else onPartial(recognizer.partialResult)
            }
        } catch (error: Exception) {
            if (running) onError(error)
        } finally {
            running = false
            stopRecorder()
            releaseResources()
            onStopped(this)
        }
    }

    private fun readError(code: Int): String = when (code) {
        AudioRecord.ERROR_DEAD_OBJECT -> "O microfone foi desconectado (AudioRecord $code)."
        AudioRecord.ERROR_BAD_VALUE -> "O Android rejeitou o buffer de áudio (AudioRecord $code)."
        AudioRecord.ERROR_INVALID_OPERATION -> "A leitura do microfone foi interrompida (AudioRecord $code)."
        else -> "Falha ao ler o microfone (AudioRecord $code)."
    }

    private fun stopRecorder() {
        runCatching {
            if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop()
        }
    }

    private fun releaseRecorder() {
        if (recorderReleased.compareAndSet(false, true)) runCatching { recorder.release() }
    }

    private fun closeRecognizer() {
        if (recognizerClosed.compareAndSet(false, true)) runCatching { recognizer.close() }
    }

    private fun releaseResources() {
        stopRecorder()
        if (gainControlReleased.compareAndSet(false, true)) runCatching { automaticGainControl?.release() }
        releaseRecorder()
        closeRecognizer()
    }

    companion object {
        private const val BUFFER_DURATION_MS = 200
        private const val HEARTBEAT_INTERVAL_MS = 1_000L
        private const val EMPTY_READ_TIMEOUT_MS = 2_000L
        private const val STOP_WAIT_MS = 2_000L
        private const val FORCED_STOP_WAIT_MS = 1_000L

        fun create(
            recognizer: Recognizer,
            sampleRate: Int,
            onFinal: (String) -> Unit,
            onPartial: (String) -> Unit,
            onHeartbeat: (Double) -> Unit,
            onError: (Exception) -> Unit,
            onStopped: (RecoverableAudioCapture) -> Unit
        ): RecoverableAudioCapture {
            val minimumBytes = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minimumBytes <= 0) throw IOException("Não consegui reservar o buffer do microfone ($minimumBytes).")
            val bufferSamples = maxOf(sampleRate * BUFFER_DURATION_MS / 1_000, (minimumBytes + 1) / 2)
            val recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSamples * Short.SIZE_BYTES
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                throw IOException("O Android não conseguiu inicializar o microfone.")
            }
            val automaticGainControl = attachAutomaticGainControl(recorder)
            AudioCaptureDiagnostics.updateSoftwareGainStatus(
                if (automaticGainControl == null) "ativo · AGC Android indisponível"
                else "desativado · AGC Android ativo"
            )
            return RecoverableAudioCapture(
                recorder, recognizer, bufferSamples, automaticGainControl,
                onFinal, onPartial, onHeartbeat, onError, onStopped
            )
        }

        private fun attachAutomaticGainControl(recorder: AudioRecord): AutomaticGainControl? {
            if (!runCatching { AutomaticGainControl.isAvailable() }.getOrDefault(false)) {
                AudioCaptureDiagnostics.updateAutomaticGainControlStatus("indisponível neste aparelho")
                return null
            }
            val effect = try {
                AutomaticGainControl.create(recorder.audioSessionId)
            } catch (error: Exception) {
                AudioCaptureDiagnostics.updateAutomaticGainControlStatus(
                    "erro ao ativar (${error.javaClass.simpleName})"
                )
                return null
            }
            if (effect == null) {
                AudioCaptureDiagnostics.updateAutomaticGainControlStatus("disponível, mas não anexado")
                return null
            }
            return try {
                val wasEnabled = effect.getEnabled()
                val result = if (wasEnabled) AudioEffect.SUCCESS else effect.setEnabled(true)
                val enabled = effect.getEnabled()
                AudioCaptureDiagnostics.updateAutomaticGainControlStatus(
                    when {
                        enabled && wasEnabled -> "ativo pelo Android"
                        enabled && result == AudioEffect.SUCCESS -> "ativado pelo IA Robot"
                        else -> "disponível, não ativado (código $result)"
                    }
                )
                effect
            } catch (error: Exception) {
                runCatching { effect.release() }
                AudioCaptureDiagnostics.updateAutomaticGainControlStatus(
                    "erro ao ativar (${error.javaClass.simpleName})"
                )
                null
            }
        }
    }
}

/** RMS meter for diagnostic metadata only; audio samples are never stored. */
internal object AudioSignalLevel {
    fun rmsPercent(samples: ShortArray, count: Int): Double {
        val usable = count.coerceIn(0, samples.size)
        var sumSquares = 0.0
        for (index in 0 until usable) {
            val value = samples[index].toDouble()
            sumSquares += value * value
        }
        return rmsPercent(sumSquares, usable)
    }

    internal fun rmsPercent(sumSquares: Double, sampleCount: Int): Double {
        if (sampleCount <= 0) return 0.0
        val rms = kotlin.math.sqrt(sumSquares / sampleCount)
        return (rms * 100.0 / Short.MAX_VALUE).coerceIn(0.0, 100.0)
    }
}

/** Aggregates signal strength across the heartbeat interval without retaining PCM samples. */
internal class AudioRmsAccumulator {
    private var sumSquares = 0.0
    private var sampleCount = 0

    fun add(samples: ShortArray, count: Int) {
        val usable = count.coerceIn(0, samples.size)
        for (index in 0 until usable) {
            val value = samples[index].toDouble()
            sumSquares += value * value
        }
        sampleCount += usable
    }

    fun rmsPercent(): Double = AudioSignalLevel.rmsPercent(sumSquares, sampleCount)

    fun reset() {
        sumSquares = 0.0
        sampleCount = 0
    }
}

/** Keeps a short rolling window of signal levels only; audio and transcripts are never retained here. */
internal class AudioPeakWindow(private val windowMs: Long = 5_000L) {
    private data class Sample(val atElapsedMs: Long, val percent: Double)
    private val samples = java.util.ArrayDeque<Sample>()

    @Synchronized fun record(level: Double, atElapsedMs: Long) {
        prune(atElapsedMs)
        samples.addLast(Sample(atElapsedMs, level.coerceIn(0.0, 100.0)))
    }

    @Synchronized fun recentPeakPercent(nowElapsedMs: Long): Double {
        prune(nowElapsedMs)
        var peak = 0.0
        for (sample in samples) peak = maxOf(peak, sample.percent)
        return peak
    }

    private fun prune(nowElapsedMs: Long) {
        while (samples.isNotEmpty() && nowElapsedMs - samples.peekFirst().atElapsedMs > windowMs) {
            samples.removeFirst()
        }
    }
}

/** Keeps recent adaptive-gain metadata; PCM samples are never retained. */
internal class AudioGainWindow(private val windowMs: Long = 5_000L) {
    private data class Sample(val atElapsedMs: Long, val factor: Double)
    private val samples = java.util.ArrayDeque<Sample>()

    @Synchronized fun record(factor: Double, atElapsedMs: Long) {
        prune(atElapsedMs)
        samples.addLast(Sample(atElapsedMs, factor.coerceAtLeast(1.0)))
    }

    @Synchronized fun recentPeak(nowElapsedMs: Long): Double {
        prune(nowElapsedMs)
        var peak = 1.0
        for (sample in samples) peak = maxOf(peak, sample.factor)
        return peak
    }

    private fun prune(nowElapsedMs: Long) {
        while (samples.isNotEmpty() && nowElapsedMs - samples.peekFirst().atElapsedMs > windowMs) {
            samples.removeFirst()
        }
    }
}

/** Keeps recent signal-meter metadata only; no audio or transcript is retained here. */
internal object AudioCaptureDiagnostics {
    private val peakWindow = AudioPeakWindow()

    @Volatile var lastReadAtWallMs: Long = 0L
        private set
    @Volatile var levelPercent: Double = 0.0
        private set
    @Volatile var automaticGainControlStatus: String = "não consultado"
        private set
    @Volatile var softwareGainStatus: String = "não consultado"
        private set
    @Volatile var softwareGainFactor: Double = 1.0
        private set
    private val softwareGainPeakWindow = AudioGainWindow()

    fun updateAutomaticGainControlStatus(status: String) {
        automaticGainControlStatus = status
    }

    fun updateSoftwareGainStatus(status: String) {
        softwareGainStatus = status
    }

    fun updateSoftwareGain(factor: Double) {
        val safeFactor = factor.coerceAtLeast(1.0)
        softwareGainFactor = safeFactor
        softwareGainPeakWindow.record(safeFactor, SystemClock.elapsedRealtime())
    }

    fun recentSoftwareGainPeak(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Double =
        softwareGainPeakWindow.recentPeak(nowElapsedMs)

    fun update(level: Double) {
        val now = System.currentTimeMillis()
        levelPercent = level.coerceIn(0.0, 100.0)
        lastReadAtWallMs = now
        peakWindow.record(levelPercent, SystemClock.elapsedRealtime())
    }

    fun recentPeakPercent(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Double = peakWindow.recentPeakPercent(nowElapsedMs)
}

internal object AudioCaptureHealth {
    fun isStale(requestedAt: Long, lastReadAt: Long, now: Long, timeoutMs: Long): Boolean {
        val lastKnownProgress = maxOf(requestedAt, lastReadAt)
        return lastKnownProgress > 0L && now >= lastKnownProgress && now - lastKnownProgress > timeoutMs
    }
}


