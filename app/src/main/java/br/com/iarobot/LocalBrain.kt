package br.com.iarobot

import java.io.ByteArrayOutputStream
import java.io.File
import android.os.SystemClock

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
            val tokens = generateNative(prompt.toByteArray(Charsets.UTF_8), threads, 1024, 48)
            Result(out.toString("UTF-8"),tokens,first,SystemClock.elapsedRealtime()-start)
        } finally { callback=null }
    }
}
