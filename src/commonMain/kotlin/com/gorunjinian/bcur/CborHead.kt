package com.gorunjinian.bcur

/**
 * The head of a CBOR item: its major type and argument (the value, length, count or tag number).
 *
 * The one place [Cbor] and [CborItem] read heads, so that both refuse the same malformed input.
 *
 * @property next the offset just after the head
 */
internal class CborHead private constructor(
    val majorType: Int,
    val additionalInfo: Int,
    val argument: ULong,
    val next: Int
) {
    /**
     * The argument as the length or count of something that follows the head in [data], where each
     * unit takes at least [minUnitSize] bytes. One that [data] is too short for is refused, which
     * also keeps the 64-bit argument from being cut down to a different [Int].
     */
    fun countWithin(data: ByteArray, minUnitSize: Int = 1): Int {
        val available = (data.size - next) / minUnitSize
        require(argument <= available.toULong()) {
            "CBOR declares a length of $argument before offset $next, where at most $available fit"
        }
        return argument.toInt()
    }

    companion object {
        const val UINT = 0
        const val NINT = 1
        const val BYTES = 2
        const val TEXT = 3
        const val ARRAY = 4
        const val MAP = 5
        const val TAG = 6
        const val SIMPLE = 7

        /** @throws IllegalArgumentException when [data] ends early or the head is not definite-length CBOR */
        fun read(data: ByteArray, offset: Int): CborHead {
            require(offset in data.indices) { "CBOR ends early, at offset $offset" }
            val initial = data[offset].toInt() and 0xFF
            val additionalInfo = initial and 0x1F
            val argumentSize = when (additionalInfo) {
                in 0..23 -> 0
                24 -> 1
                25 -> 2
                26 -> 4
                27 -> 8
                else -> throw IllegalArgumentException(
                    "Unsupported CBOR additional info: $additionalInfo at offset $offset"
                )
            }
            val next = offset + 1 + argumentSize
            require(next <= data.size) { "CBOR ends early, inside the head at offset $offset" }

            var argument = if (argumentSize == 0) additionalInfo.toULong() else 0UL
            for (i in offset + 1 until next) {
                argument = (argument shl 8) or (data[i].toInt() and 0xFF).toULong()
            }
            return CborHead(initial ushr 5, additionalInfo, argument, next)
        }

        /** Like [read], but refuses an item that is not of [majorType]. */
        fun read(data: ByteArray, offset: Int, majorType: Int): CborHead {
            val head = read(data, offset)
            require(head.majorType == majorType) {
                "Expected CBOR major type $majorType at offset $offset, got ${head.majorType}"
            }
            return head
        }
    }
}
