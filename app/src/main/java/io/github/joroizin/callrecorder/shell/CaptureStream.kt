package io.github.joroizin.callrecorder.shell

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Wire format of the pipe from [ShellCaptureService] to the app: a 16-byte little-endian header
 * (magic, sample rate, channel count, layout) followed by interleaved 16-bit PCM until the pipe
 * closes.
 */
object CaptureStream {
    const val HEADER_BYTES = 16
    private const val MAGIC = 0x43455243 // "CREC"

    /** A call on the mobile network: read from the phone's telephony audio. */
    const val MODE_PHONE = 1

    /** A call inside an app such as WhatsApp: your microphone plus what the app plays. */
    const val MODE_INTERNET = 2

    /**
     * The same, for a phone on which the usual way delivers the other party on both sides: read
     * from the whole call opened in stereo, where the phone has that.
     */
    const val MODE_PHONE_STEREO = 3

    /** Two channels: 0 is what this phone sends (you), 1 is what it receives (the other party). */
    const val LAYOUT_SPLIT = 1

    /** One channel with both sides already mixed by the phone. */
    const val LAYOUT_MIXED = 2

    /** As [LAYOUT_SPLIT], but both channels come from one stereo recorder of the whole call. */
    const val LAYOUT_SPLIT_STEREO = 3

    data class Format(val sampleRate: Int, val channels: Int, val layout: Int) {
        val describe: String
            get() = when (layout) {
                LAYOUT_SPLIT -> "both sides separately"
                LAYOUT_SPLIT_STEREO -> "both sides separately, from stereo call audio"
                else -> "mixed call audio"
            } + " @ $sampleRate Hz"
    }

    fun header(format: Format): ByteArray =
        ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(MAGIC)
            .putInt(format.sampleRate)
            .putInt(format.channels)
            .putInt(format.layout)
            .array()

    /** Returns null unless [bytes] is a header this version understands. */
    fun parse(bytes: ByteArray): Format? {
        if (bytes.size < HEADER_BYTES) return null
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (b.int != MAGIC) return null
        val format = Format(sampleRate = b.int, channels = b.int, layout = b.int)
        val valid = format.sampleRate in 8_000..96_000 && when (format.layout) {
            LAYOUT_SPLIT, LAYOUT_SPLIT_STEREO -> format.channels == 2
            LAYOUT_MIXED -> format.channels == 1
            else -> false
        }
        return format.takeIf { valid }
    }

    /**
     * Turns the first [frames] frames of stereo call audio into the order of [LAYOUT_SPLIT], in
     * place. The phone puts the other party on the left and you on the right (seen on a Xiaomi
     * 14T Pro); the stream carries you first.
     */
    fun putYouFirst(stereo: ShortArray, frames: Int) {
        for (i in 0 until frames) {
            val other = stereo[2 * i]
            stereo[2 * i] = stereo[2 * i + 1]
            stereo[2 * i + 1] = other
        }
    }
}
