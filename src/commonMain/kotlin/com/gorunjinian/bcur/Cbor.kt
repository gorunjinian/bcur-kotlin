package com.gorunjinian.bcur

/**
 * Minimal CBOR encode/decode utilities for BC-UR.
 *
 * Only implements the subset needed for UR:
 * - Major type 0: Unsigned integers
 * - Major type 2: Byte strings
 * - Major type 4: Arrays
 *
 * This avoids pulling in a full CBOR library (which would break KMP/watchOS).
 */
object Cbor {

    // --- Encoding ---

    fun encodeUnsignedInt(value: ULong): ByteArray {
        return when {
            value <= 23UL -> byteArrayOf(value.toByte())
            value <= 0xFFUL -> byteArrayOf(0x18, value.toByte())
            value <= 0xFFFFUL -> byteArrayOf(
                0x19,
                (value shr 8).toByte(),
                value.toByte()
            )
            value <= 0xFFFFFFFFUL -> byteArrayOf(
                0x1A.toByte(),
                (value shr 24).toByte(),
                (value shr 16).toByte(),
                (value shr 8).toByte(),
                value.toByte()
            )
            else -> byteArrayOf(
                0x1B.toByte(),
                (value shr 56).toByte(),
                (value shr 48).toByte(),
                (value shr 40).toByte(),
                (value shr 32).toByte(),
                (value shr 24).toByte(),
                (value shr 16).toByte(),
                (value shr 8).toByte(),
                value.toByte()
            )
        }
    }

    fun encodeByteString(data: ByteArray): ByteArray {
        val len = data.size.toULong()
        val header = when {
            len <= 23UL -> byteArrayOf((0x40 + len.toInt()).toByte())
            len <= 0xFFUL -> byteArrayOf(0x58, len.toByte())
            len <= 0xFFFFUL -> byteArrayOf(0x59, (len shr 8).toByte(), len.toByte())
            else -> byteArrayOf(
                0x5A.toByte(),
                (len shr 24).toByte(),
                (len shr 16).toByte(),
                (len shr 8).toByte(),
                len.toByte()
            )
        }
        return header + data
    }

    fun encodeArrayHeader(count: Int): ByteArray {
        val c = count.toULong()
        return when {
            c <= 23UL -> byteArrayOf((0x80 + c.toInt()).toByte())
            c <= 0xFFUL -> byteArrayOf(0x98.toByte(), c.toByte())
            c <= 0xFFFFUL -> byteArrayOf(0x99.toByte(), (c shr 8).toByte(), c.toByte())
            else -> byteArrayOf(
                0x9A.toByte(),
                (c shr 24).toByte(),
                (c shr 16).toByte(),
                (c shr 8).toByte(),
                c.toByte()
            )
        }
    }

    // --- Decoding ---
    //
    // Each function returns what it read and the offset after it. Malformed input, including an item
    // of another major type or one that ends early, throws IllegalArgumentException.

    /** Decode an unsigned integer (major type 0). */
    fun decodeUnsignedInt(data: ByteArray, offset: Int): Pair<ULong, Int> {
        val head = CborHead.read(data, offset, CborHead.UINT)
        return head.argument to head.next
    }

    /** Decode a byte string (major type 2). */
    fun decodeByteString(data: ByteArray, offset: Int): Pair<ByteArray, Int> {
        val head = CborHead.read(data, offset, CborHead.BYTES)
        val end = head.next + head.countWithin(data)
        return data.copyOfRange(head.next, end) to end
    }

    /** Decode an array header (major type 4), returning the item count. */
    fun decodeArrayHeader(data: ByteArray, offset: Int): Pair<Int, Int> {
        val head = CborHead.read(data, offset, CborHead.ARRAY)
        require(head.argument <= Int.MAX_VALUE.toULong()) { "CBOR array too long: ${head.argument} items" }
        return head.argument.toInt() to head.next
    }

    /**
     * Wrap raw bytes in a CBOR byte string (major type 2).
     * This is the CBOR encoding used by UR for raw data payloads.
     */
    fun wrapInByteString(data: ByteArray): ByteArray = encodeByteString(data)

    /**
     * Unwrap a CBOR byte string to get the raw bytes.
     *
     * @throws IllegalArgumentException when [cbor] is not exactly one untagged byte string
     */
    fun unwrapByteString(cbor: ByteArray): ByteArray {
        val (data, end) = decodeByteString(cbor, 0)
        require(end == cbor.size) { "${cbor.size - end} bytes after the CBOR byte string" }
        return data
    }
}
