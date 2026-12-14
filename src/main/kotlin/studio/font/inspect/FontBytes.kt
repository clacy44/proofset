package io.github.clacy44.creative.studio.font.inspect

/**
 * A window of [length] bytes of [bytes] from [offset], read big-endian. Every read is checked against the window, so a
 * table that claims more than it holds is a refusal and never an out-of-range read.
 */
internal class FontBytes(
    private val bytes: ByteArray,
    private val offset: Int,
    val length: Int
) {

    /** The unsigned 16-bit number at [at] in the window. */
    fun u16(at: Int): Int {
        within(at, 2)
        val start = offset + at

        return ((bytes[start].toInt() and 0xFF) shl 8) or (bytes[start + 1].toInt() and 0xFF)
    }

    /** The unsigned 32-bit number at [at] in the window. */
    fun u32(at: Int): Long = (u16(at).toLong() shl 16) or u16(at + 2).toLong()

    /** The [count] bytes at [at] in the window. */
    fun slice(at: Int, count: Int): ByteArray {
        within(at, count)

        return bytes.copyOfRange(offset + at, offset + at + count)
    }

    private fun within(at: Int, count: Int) {
        if (at < 0 || count < 0 || at.toLong() + count > length)
            throw unreadableFont("outside_table")
    }
}
