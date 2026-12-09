package br.com.iarobot

/** Invalidates callbacks from a previous AudioRecord/Vosk session after pause, restart, or close. */
class VoiceCaptureGeneration {
    private var current = 0L

    @Synchronized fun begin(): Long = ++current

    @Synchronized fun invalidate(): Long = ++current

    @Synchronized fun isCurrent(generation: Long): Boolean = generation == current
}
