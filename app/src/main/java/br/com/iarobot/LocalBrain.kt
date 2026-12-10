package br.com.iarobot

import java.io.ByteArrayOutputStream
import java.io.File
import android.os.SystemClock
import java.util.concurrent.Executors

/** One JNI-backed model and one inference queue shared by the screen and the voice service. */
object LocalBrainRuntime {
    val worker = Executors.newSingleThreadExecutor()
    val brain: LocalBrain by lazy { LocalBrain() }
    @Volatile private var loadedPath: String? = null

    @Synchronized fun load(file: File, forceReload: Boolean = false) {
        val path = file.canonicalPath
        if (!forceReload && loadedPath == path) return
        loadedPath = null
        brain.load(file)
        loadedPath = path
    }

    fun isLoaded(file: File): Boolean = loadedPath == runCatching { file.canonicalPath }.getOrNull()

    @Synchronized fun close() {
        if (loadedPath != null) brain.close()
        loadedPath = null
    }
}

class LocalBrain {
    companion object { init { System.loadLibrary("iarobot") } }
    private external fun loadNative(path: ByteArray)
    private external fun generateNative(prompt: ByteArray, threads: Int, context: Int, limit: Int): Int
    private external fun closeNative()
    private external fun cancelNative()
    private external fun resetCancelNative()
    private var callback: ((ByteArray) -> Unit)? = null
    @Suppress("unused") fun onNativePiece(bytes: ByteArray) { callback?.invoke(bytes) }
    fun load(file: File) = loadNative(file.absolutePath.toByteArray(Charsets.UTF_8))
    fun cancel() = cancelNative()
    fun resetCancel() = resetCancelNative()
    fun close() = closeNative()
    data class Result(val text: String, val tokens: Int, val firstMs: Long, val totalMs: Long)
    fun generate(prompt: String, threads: Int, onText: (String) -> Unit): Result {
        val out = ByteArrayOutputStream()
        val start = SystemClock.elapsedRealtime()
        var first = -1L
        callback = { bytes ->
            if (first < 0) first = SystemClock.elapsedRealtime()-start
            out.write(bytes)
            onText(out.toString("UTF-8"))
        }
        return try {
            val tokens = generateNative(prompt.toByteArray(Charsets.UTF_8), threads.coerceIn(1, 2), 512, 48)
            Result(out.toString("UTF-8"),tokens,first,SystemClock.elapsedRealtime()-start)
        } finally { callback=null }
    }
}
