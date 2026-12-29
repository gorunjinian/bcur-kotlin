package com.gorunjinian.bcur

/**
 * Full CBOR data model for structured encoding/decoding.
 *
 * Supports all major types needed by the BCR registry:
 * - Major type 0: Unsigned integers
 * - Major type 1: Negative integers
 * - Major type 2: Byte strings
 * - Major type 3: Text strings (UTF-8)
 * - Major type 4: Arrays
 * - Major type 5: Maps (ordered key-value pairs)
 * - Major type 6: Semantic tags (stored as a list on each item)
 * - Major type 7: Simple values (booleans, null)
 *
 * [Cbor] is the smaller encoder and decoder that the UR transport layer uses.
 */
sealed class CborItem {

    /** Semantic tags applied to this item, outermost first. */
    val tags: MutableList<ULong> = mutableListOf()

    /** Fluent helper: adds [tag] at the outermost position and returns this item. */
    fun tagged(tag: ULong): CborItem {
        tags.add(0, tag)
        return this
    }

    // --- Concrete types ---

    /** Major type 0: unsigned integer. */
    class UInt(val value: ULong) : CborItem() {
        constructor(value: Int) : this(value.toULong())

        fun toInt(): Int = value.toInt()
        fun toLong(): Long = value.toLong()

        override fun equals(other: Any?): Boolean =
            other is UInt && value == other.value && tags == other.tags

        override fun hashCode(): Int = value.hashCode() * 31 + tags.hashCode()
        override fun toString(): String = "UInt($value)"
    }

    /** Major type 1: negative integer (encodes -1 - value). */
    class NInt(val value: ULong) : CborItem() {
        fun toLong(): Long = -1L - value.toLong()

        override fun equals(other: Any?): Boolean =
            other is NInt && value == other.value && tags == other.tags

        override fun hashCode(): Int = value.hashCode() * 31 + tags.hashCode()
        override fun toString(): String = "NInt(-${value + 1UL})"
    }

    /** Major type 2: byte string. */
    class Bytes(val value: ByteArray) : CborItem() {
        override fun equals(other: Any?): Boolean =
            other is Bytes && value.contentEquals(other.value) && tags == other.tags

        override fun hashCode(): Int = value.contentHashCode() * 31 + tags.hashCode()
        override fun toString(): String = "Bytes(${value.size} bytes)"
    }

    /** Major type 3: text string (UTF-8). */
    class Text(val value: String) : CborItem() {
        override fun equals(other: Any?): Boolean =
            other is Text && value == other.value && tags == other.tags

        override fun hashCode(): Int = value.hashCode() * 31 + tags.hashCode()
        override fun toString(): String = "Text(\"$value\")"
    }

    /** Major type 4: array of items. */
    class Array(val items: MutableList<CborItem> = mutableListOf()) : CborItem() {
        constructor(vararg elements: CborItem) : this(elements.toMutableList())

        override fun equals(other: Any?): Boolean =
            other is Array && items == other.items && tags == other.tags

        override fun hashCode(): Int = items.hashCode() * 31 + tags.hashCode()
        override fun toString(): String = "Array(${items.size} items)"
    }

    /** Major type 5: ordered map of key-value pairs. */
    class Map(val entries: MutableList<Pair<CborItem, CborItem>> = mutableListOf()) : CborItem() {

        /** Put a key-value pair, appending to the end. */
        fun put(key: CborItem, value: CborItem) {
            entries.add(key to value)
        }

        /** Look up a value by integer key (linear scan). */
        fun get(key: Int): CborItem? {
            val target = key.toULong()
            for ([k, v] in entries) {
                if (k is UInt && k.value == target) return v
            }
            return null
        }

        /** Look up a value by ULong key. */
        fun get(key: ULong): CborItem? {
            for ([k, v] in entries) {
                if (k is UInt && k.value == key) return v
            }
            return null
        }

        override fun equals(other: Any?): Boolean =
            other is Map && entries == other.entries && tags == other.tags

        override fun hashCode(): Int = entries.hashCode() * 31 + tags.hashCode()
        override fun toString(): String = "Map(${entries.size} entries)"
    }

    /** Major type 7: boolean (simple value 20=false, 21=true). */
    class Bool(val value: Boolean) : CborItem() {
        override fun equals(other: Any?): Boolean =
            other is Bool && value == other.value && tags == other.tags

        override fun hashCode(): Int = value.hashCode() * 31 + tags.hashCode()
        override fun toString(): String = "Bool($value)"
    }

    /** Major type 7: null (simple value 22). */
    object Null : CborItem() {
        override fun toString(): String = "Null"
    }

    // ==================== Encoder ====================

    /** Encode this item to CBOR bytes. */
    fun encode(): ByteArray {
        val out = mutableListOf<Byte>()
        encodeTo(out)
        return out.toByteArray()
    }

    private fun encodeTo(out: MutableList<Byte>) {
        // Write tags outermost first
        for (tag in tags) {
            encodeHead(out, CborHead.TAG, tag)
        }
        // Write the item
        when (this) {
            is UInt -> encodeHead(out, CborHead.UINT, value)
            is NInt -> encodeHead(out, CborHead.NINT, value)
            is Bytes -> {
                encodeHead(out, CborHead.BYTES, value.size.toULong())
                for (b in value) out.add(b)
            }
            is Text -> {
                val utf8 = value.encodeToByteArray()
                encodeHead(out, CborHead.TEXT, utf8.size.toULong())
                for (b in utf8) out.add(b)
            }
            is Array -> {
                encodeHead(out, CborHead.ARRAY, items.size.toULong())
                for (item in items) item.encodeTo(out)
            }
            is Map -> {
                encodeHead(out, CborHead.MAP, entries.size.toULong())
                for ([k, v] in entries) {
                    k.encodeTo(out)
                    v.encodeTo(out)
                }
            }
            is Bool -> out.add(if (value) 0xF5.toByte() else 0xF4.toByte())
            is Null -> out.add(0xF6.toByte())
        }
    }

    // ==================== Decoder ====================

    companion object {
        /**
         * How many arrays and maps an item may sit inside. The decoder recurses once per level, and
         * one byte opens a level, so an animated UR can nest deep enough to overflow the stack;
         * deeper input is refused instead. The BCR registry types nest under ten levels deep.
         */
        const val MAX_NESTING_DEPTH = 128

        /**
         * Decode [data], which must hold exactly one CBOR item.
         *
         * Repeated map keys are kept as they are: [Map.entries] shows them all, [Map.get] the first.
         * The `fromCbor` decoders of the registry types refuse them.
         *
         * @throws IllegalArgumentException when [data] is malformed, ends early, holds more than the
         *   one item, or nests arrays and maps more than [MAX_NESTING_DEPTH] levels deep
         */
        fun decode(data: ByteArray): CborItem {
            val [item, end] = decodeItem(data, 0)
            require(end == data.size) { "${data.size - end} bytes after the CBOR item" }
            return item
        }

        /**
         * Decode a CBOR item starting at [offset], returning (item, nextOffset). More data may follow.
         *
         * @throws IllegalArgumentException when the item is malformed, ends early, or nests arrays
         *   and maps more than [MAX_NESTING_DEPTH] levels deep
         */
        fun decodeItem(data: ByteArray, offset: Int): Pair<CborItem, Int> = decodeItem(data, offset, depth = 0)

        private fun decodeItem(data: ByteArray, offset: Int, depth: Int): Pair<CborItem, Int> {
            require(depth <= MAX_NESTING_DEPTH) { "CBOR nested more than $MAX_NESTING_DEPTH levels deep at offset $offset" }
            // Collect tags
            val collectedTags = mutableListOf<ULong>()
            var head = CborHead.read(data, offset)
            var itemOffset = offset
            while (head.majorType == CborHead.TAG) {
                collectedTags.add(head.argument)
                itemOffset = head.next
                head = CborHead.read(data, itemOffset)
            }

            val [item, nextPos] = decodeNonTagItem(data, itemOffset, head, depth)
            if (collectedTags.isNotEmpty()) {
                // Null is one shared object, so a tag put on it would show up on every other null
                require(item !is Null) { "Tagged null is not supported, at offset $offset" }
                item.tags.addAll(collectedTags)
            }
            return item to nextPos
        }

        private fun decodeNonTagItem(data: ByteArray, offset: Int, head: CborHead, depth: Int): Pair<CborItem, Int> {
            return when (head.majorType) {
                CborHead.UINT -> UInt(head.argument) to head.next
                CborHead.NINT -> NInt(head.argument) to head.next
                CborHead.BYTES -> {
                    val end = head.next + head.countWithin(data)
                    Bytes(data.copyOfRange(head.next, end)) to end
                }
                CborHead.TEXT -> {
                    val end = head.next + head.countWithin(data)
                    Text(decodeUtf8(data, head.next, end)) to end
                }
                CborHead.ARRAY -> {
                    val items = mutableListOf<CborItem>()
                    var pos = head.next
                    repeat(head.countWithin(data)) {
                        val [item, nextPos] = decodeItem(data, pos, depth + 1)
                        items.add(item)
                        pos = nextPos
                    }
                    Array(items) to pos
                }
                CborHead.MAP -> {
                    val entries = mutableListOf<Pair<CborItem, CborItem>>()
                    var pos = head.next
                    repeat(head.countWithin(data, minUnitSize = 2)) {
                        val [key, keyNext] = decodeItem(data, pos, depth + 1)
                        val [value, valueNext] = decodeItem(data, keyNext, depth + 1)
                        entries.add(key to value)
                        pos = valueNext
                    }
                    Map(entries) to pos
                }
                else -> when (head.additionalInfo) { // CborHead.SIMPLE: tags were taken off already
                    20 -> Bool(false) to head.next
                    21 -> Bool(true) to head.next
                    22 -> Null to head.next
                    else -> throw IllegalArgumentException(
                        "Unsupported simple value: ${head.additionalInfo} at offset $offset"
                    )
                }
            }
        }

        /** Refuses invalid UTF-8, which would otherwise come out as replacement characters. */
        private fun decodeUtf8(data: ByteArray, start: Int, end: Int): String = try {
            data.decodeToString(start, end, throwOnInvalidSequence = true)
        } catch (e: CharacterCodingException) {
            throw IllegalArgumentException("Invalid UTF-8 in the CBOR text at offset $start", e)
        }

        /** Encode a CBOR head (major type + argument) into the output list. */
        private fun encodeHead(out: MutableList<Byte>, majorType: Int, argument: ULong) {
            val mt = (majorType shl 5)
            when {
                argument <= 23UL -> {
                    out.add((mt or argument.toInt()).toByte())
                }
                argument <= 0xFFUL -> {
                    out.add((mt or 24).toByte())
                    out.add(argument.toByte())
                }
                argument <= 0xFFFFUL -> {
                    out.add((mt or 25).toByte())
                    out.add((argument shr 8).toByte())
                    out.add(argument.toByte())
                }
                argument <= 0xFFFFFFFFUL -> {
                    out.add((mt or 26).toByte())
                    out.add((argument shr 24).toByte())
                    out.add((argument shr 16).toByte())
                    out.add((argument shr 8).toByte())
                    out.add(argument.toByte())
                }
                else -> {
                    out.add((mt or 27).toByte())
                    out.add((argument shr 56).toByte())
                    out.add((argument shr 48).toByte())
                    out.add((argument shr 40).toByte())
                    out.add((argument shr 32).toByte())
                    out.add((argument shr 24).toByte())
                    out.add((argument shr 16).toByte())
                    out.add((argument shr 8).toByte())
                    out.add(argument.toByte())
                }
            }
        }
    }
}
