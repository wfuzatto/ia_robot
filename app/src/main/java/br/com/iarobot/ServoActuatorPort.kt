package br.com.iarobot

/** Hardware-neutral boundary for a future USB/Bluetooth servo driver. No driver is bundled. */
data class ServoPosition(val channel: Int, val degrees: Int)

data class ServoFrame(
    val positions: List<ServoPosition>,
    val durationMillis: Int
)

interface ServoTransport {
    fun send(frame: ServoFrame)
    fun stopAll()
}

/** Validates motion before a future transport is allowed to send anything to hardware. */
class ServoActuatorPort(private val transport: ServoTransport) {
    fun move(frame: ServoFrame) {
        require(frame.positions.isNotEmpty()) { "A servo frame must move at least one channel." }
        require(frame.positions.size <= MAX_CHANNELS) { "Too many servo channels in one frame." }
        require(frame.positions.map { it.channel }.distinct().size == frame.positions.size) { "Servo channels must be unique." }
        require(frame.positions.all { it.channel in 0 until MAX_CHANNELS && it.degrees in 0..180 }) { "Servo channel or angle is outside its safe range." }
        require(frame.durationMillis in MIN_FRAME_MILLIS..MAX_FRAME_MILLIS) { "Motion frame duration is outside its safe range." }
        transport.send(frame)
    }

    fun emergencyStop() = transport.stopAll()

    companion object {
        const val MAX_CHANNELS = 16
        const val MIN_FRAME_MILLIS = 20
        const val MAX_FRAME_MILLIS = 3_000
    }
}
