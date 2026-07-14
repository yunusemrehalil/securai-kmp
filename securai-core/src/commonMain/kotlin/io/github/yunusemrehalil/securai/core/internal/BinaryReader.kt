package io.github.yunusemrehalil.securai.core.internal

/**
 * Sequential little-endian reader over a [ByteArray]. Shared by the model-weights
 * parser (`SCRA1`) and the parity-fixtures parser (`SCFX1`); both formats are defined
 * in `model/README.md`. All multi-byte values are little-endian; `u32` fields are
 * assumed to fit in a non-negative [Int] (counts and dimensions in these formats do).
 */
internal class BinaryReader(
    private val bytes: ByteArray,
) {
    var offset: Int = 0
        private set

    val remaining: Int get() = bytes.size - offset

    fun readI32(): Int {
        require(remaining >= 4) { "unexpected end of data at offset $offset" }
        val b0 = bytes[offset].toInt() and 0xFF
        val b1 = bytes[offset + 1].toInt() and 0xFF
        val b2 = bytes[offset + 2].toInt() and 0xFF
        val b3 = bytes[offset + 3].toInt() and 0xFF
        offset += 4
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    /** Reads a `u32`, failing if it does not fit in a non-negative [Int]. */
    fun readU32(): Int {
        val v = readI32()
        require(v >= 0) { "value $v at offset ${offset - 4} exceeds Int range" }
        return v
    }

    fun readF32(): Float = Float.fromBits(readI32())

    fun readF32Array(count: Int): FloatArray {
        require(count >= 0) { "negative length $count" }
        require(remaining >= 4L * count) { "need ${4L * count} bytes, have $remaining at offset $offset" }
        val result = FloatArray(count)
        var pos = offset
        for (i in 0 until count) {
            val bits =
                (bytes[pos].toInt() and 0xFF) or
                    ((bytes[pos + 1].toInt() and 0xFF) shl 8) or
                    ((bytes[pos + 2].toInt() and 0xFF) shl 16) or
                    ((bytes[pos + 3].toInt() and 0xFF) shl 24)
            result[i] = Float.fromBits(bits)
            pos += 4
        }
        offset = pos
        return result
    }

    fun readBytes(count: Int): ByteArray {
        require(count >= 0) { "negative length $count" }
        require(remaining >= count) { "need $count bytes, have $remaining at offset $offset" }
        val slice = bytes.copyOfRange(offset, offset + count)
        offset += count
        return slice
    }

    fun readUtf8(count: Int): String = readBytes(count).decodeToString()

    /** Reads [magic].length ASCII bytes and fails if they differ from [magic]. */
    fun expectMagic(magic: String) {
        val actual = readUtf8(magic.length)
        require(actual == magic) { "bad magic: expected '$magic', got '$actual'" }
    }
}
