package dev.fs1x.companion

/** What the watch says about today. A field is null when the watch has no value, so nothing is ever made up. */
data class Readings(
    val steps: Int, val calories: Int, val distance: Int,
    val heartRate: Int?, val heartMax: Int?, val heartMin: Int?, val oxygen: Int?, val sleepMinutes: Int?,
) {
    companion object {
        /** Decodes the body of an `8102` reply, laid out as in docs/FS1X_BLE_PROTOCOL.md. Null if it is too short. */
        fun decode(body: ByteArray): Readings? {
            if (body.size < 142) return null
            fun byte(i: Int) = body[i].toInt() and 0xFF
            fun int(i: Int) = byte(i) or (byte(i + 1) shl 8) or (byte(i + 2) shl 16) or (byte(i + 3) shl 24)
            fun rate(i: Int) = byte(i).takeIf { it in 1..254 }
            val steps = int(4); val calories = int(8); val distance = int(12)
            if (steps < 0 || calories < 0 || distance < 0) return null
            return Readings(
                steps, calories, distance, rate(26), rate(28), rate(29),
                byte(62).takeIf { it in 1..100 },
                (byte(140) * 60 + byte(141)).takeIf { it in 1..1440 },
            )
        }
    }
}

/** Joins a reply that arrives as a 20-byte header and then pieces, each starting with a 2-byte running total. */
class ReplyJoiner(private val wanted: Int) {
    private var body = ByteArray(0)
    private var length = -1

    /** Returns the whole body once it has all arrived, otherwise null. A wrong header or a gap drops the reply. */
    fun add(piece: ByteArray): ByteArray? {
        fun u16(i: Int) = ((piece[i].toInt() and 0xFF) shl 8) or (piece[i + 1].toInt() and 0xFF)
        val header = piece.size == 20 && u16(0) == 0xFFFF && piece[2] == 'B'.code.toByte() && piece[3] == 'G'.code.toByte()
        if (header) {
            val sum = piece.take(18).sumOf { it.toInt() and 0xFF }
            body = ByteArray(0)
            length = if (u16(6) == wanted && u16(18) == (sum.inv() and 0xFFFF)) u16(8) else -1
            return null
        }
        if (length < 0 || piece.size < 3) return null
        val next = body + piece.copyOfRange(2, piece.size)
        if (u16(0) != next.size || next.size > length) { length = -1; return null }
        body = next
        return if (body.size == length) body.also { length = -1 } else null
    }
}
