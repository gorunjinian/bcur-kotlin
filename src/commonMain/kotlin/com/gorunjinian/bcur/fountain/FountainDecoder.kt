package com.gorunjinian.bcur.fountain

import com.gorunjinian.bcur.CRC32
import com.gorunjinian.bcur.ResultType

/**
 * Fountain Decoder for Multipart UR (MUR).
 *
 * Reassembles a message from fountain-coded parts, supporting both
 * pure fragments and mixed (XOR) fragments for error recovery.
 *
 * Each part is an equation: the XOR of the fragments it names is its data. The decoder keeps the
 * equations solved for as many fragments as they determine (Gauss-Jordan elimination), so
 * - it stores at most one part per fragment, however many are received,
 * - it has the message as soon as the parts received determine it, in whatever order they came, and
 * - it notices a part that contradicts the ones before it, and fails.
 *
 * @param maxPartCount the most fragments a message may declare. The first part's count sizes the
 *   decoder and every mixed part costs work in proportion to it, so a part declaring two billion
 *   fragments is refused rather than allowed to exhaust the memory.
 */
class FountainDecoder(val maxPartCount: Int) {
    /** A decoder that accepts up to [DEFAULT_MAX_PART_COUNT] fragments. */
    constructor() : this(DEFAULT_MAX_PART_COUNT)

    init {
        require(maxPartCount > 0) { "maxPartCount must be positive, got $maxPartCount" }
    }

    /** What the first part says about the message, which every other part must repeat. */
    private var expected: FountainEncoder.Part? = null
    private var fragmentChooser: FragmentChooser? = null

    /** The fragments that are known, by index. */
    private var fragments: Array<ByteArray?> = emptyArray()

    /**
     * The parts that still mix several unknown fragments, by their lowest index. No other mixed part
     * has that index, and none has the index of a known fragment.
     */
    private var mixedParts: Array<MixedPart?> = emptyArray()

    private val processedSeqNums: MutableSet<Long> = mutableSetOf()
    private val _receivedPartIndexes: MutableSet<Int> = mutableSetOf()

    val receivedPartIndexes: Set<Int> get() = _receivedPartIndexes

    var lastPartIndexes: Set<Int>? = null
        private set

    /** How many different parts were processed. Stops at [MAX_COUNTED_PARTS_PER_FRAGMENT] times [expectedPartCount]. */
    val processedPartsCount: Int
        get() = processedSeqNums.size

    var result: Result? = null
        private set

    val expectedPartCount: Int
        get() = expected?.seqLen ?: 0

    val estimatedPercentComplete: Double
        get() {
            if (processedPartsCount == 0) return 0.0
            val estimatedInputParts = expectedPartCount * 1.75
            return minOf(0.99, processedPartsCount / estimatedInputParts)
        }

    /**
     * Process a part. Returns true if it was accepted, which a part that belongs to another message
     * or comes after the [result] is not. A part that belongs to the message but contradicts the
     * ones before it is accepted, and makes the result a failure: one of them is wrong, and there is
     * no telling which.
     */
    fun receivePart(encoderPart: FountainEncoder.Part): Boolean {
        if (result != null) return false
        if (!validatePart(encoderPart)) return false

        val chooser = fragmentChooser ?: FragmentChooser(encoderPart.seqLen, encoderPart.checksum)
            .also { fragmentChooser = it }
        val indexes = chooser.choose(encoderPart.seqNum)
        lastPartIndexes = indexes.toSet()
        process(MixedPart(IndexSet(encoderPart.seqLen, indexes), encoderPart.data.copyOf()))

        if (processedSeqNums.size < expectedPartCount.toLong() * MAX_COUNTED_PARTS_PER_FRAGMENT) {
            processedSeqNums.add(encoderPart.seqNum)
        }

        return true
    }

    private fun process(part: MixedPart) {
        // Take out every fragment that is known, and every one that a stored part is solved for.
        // Taking out the latter only adds indexes that nothing is solved for.
        for (i in fragments.indices) {
            if (i !in part.indexes) continue
            fragments[i]?.let { part.removeFragment(i, it) }
            mixedParts[i]?.let { part.xor(it) }
        }

        val lowest = part.indexes.lowest()
        if (lowest == null) {
            // The parts before this one determine its data already
            if (part.data.any { it != 0.toByte() }) {
                result = Result(ResultType.FAILURE, null, "Inconsistent parts")
            }
            return
        }

        // Solve the stored parts for the new index as well, which can leave them with a single one
        for (i in mixedParts.indices) {
            val stored = mixedParts[i] ?: continue
            if (lowest in stored.indexes) {
                stored.xor(part)
                store(i, stored)
            }
        }
        store(lowest, part)

        if (_receivedPartIndexes.size == expectedPartCount) {
            finish()
        }
    }

    private fun store(index: Int, part: MixedPart) {
        if (part.indexes.isSingle()) {
            mixedParts[index] = null
            fragments[index] = part.data
            _receivedPartIndexes.add(index)
        } else {
            mixedParts[index] = part
        }
    }

    private fun finish() {
        val message = joinFragments(fragments.map { it!! }, expected!!.messageLen)
        result = if (CRC32.compute(message) == expected!!.checksum) {
            Result(ResultType.SUCCESS, message, null)
        } else {
            Result(ResultType.FAILURE, null, "Invalid checksum")
        }
    }

    private fun validatePart(part: FountainEncoder.Part): Boolean {
        // Sequence numbers start at 1; 0 or a negative one names no fragment
        if (part.seqNum < 1) return false
        val first = expected
        if (first == null) {
            // The first part sizes the decoder, so check it before anything is allocated: a
            // fragment count within the limit, and a message that fits in that many fragments of
            // this part's length, which joinFragments relies on once every fragment is in
            if (part.seqLen !in 1..maxPartCount) return false
            if (part.data.isEmpty() || part.messageLen < 1) return false
            if (part.messageLen.toLong() > part.seqLen.toLong() * part.data.size) return false
            expected = part
            fragments = arrayOfNulls(part.seqLen)
            mixedParts = arrayOfNulls(part.seqLen)
            return true
        }

        return first.seqLen == part.seqLen &&
                first.messageLen == part.messageLen &&
                first.checksum == part.checksum &&
                first.data.size == part.data.size
    }

    /** The XOR of the fragments at [indexes] is [data]. Changes in place, so it owns both. */
    private class MixedPart(val indexes: IndexSet, val data: ByteArray) {
        fun xor(other: MixedPart) {
            indexes.xor(other.indexes)
            xorData(other.data)
        }

        fun removeFragment(index: Int, fragment: ByteArray) {
            indexes.remove(index)
            xorData(fragment)
        }

        private fun xorData(other: ByteArray) {
            for (i in data.indices) {
                data[i] = (data[i].toInt() xor other[i].toInt()).toByte()
            }
        }
    }

    /** A set of the integers below [size], one bit each. */
    private class IndexSet(size: Int, indexes: List<Int>) {
        private val words = LongArray((size + Long.SIZE_BITS - 1) / Long.SIZE_BITS)

        init {
            for (index in indexes) {
                words[index / Long.SIZE_BITS] = words[index / Long.SIZE_BITS] or (1L shl (index % Long.SIZE_BITS))
            }
        }

        operator fun contains(index: Int): Boolean =
            (words[index / Long.SIZE_BITS] ushr (index % Long.SIZE_BITS)) and 1L != 0L

        fun remove(index: Int) {
            words[index / Long.SIZE_BITS] = words[index / Long.SIZE_BITS] and (1L shl (index % Long.SIZE_BITS)).inv()
        }

        fun xor(other: IndexSet) {
            for (i in words.indices) {
                words[i] = words[i] xor other.words[i]
            }
        }

        fun isSingle(): Boolean = words.sumOf { it.countOneBits() } == 1

        fun lowest(): Int? {
            val word = words.indexOfFirst { it != 0L }
            return if (word < 0) null else word * Long.SIZE_BITS + words[word].countTrailingZeroBits()
        }
    }

    class Result(
        val type: ResultType,
        val data: ByteArray?,
        val error: String?
    )

    companion object {
        /**
         * The fragment count a decoder accepts unless told otherwise. Scanning that many animated
         * QR frames takes the better part of an hour, and at 100 bytes a fragment (a common size)
         * it is a 1 MB message.
         */
        const val DEFAULT_MAX_PART_COUNT = 10_000

        /** Far more parts than a message takes, so that counting them doesn't take memory forever. */
        private const val MAX_COUNTED_PARTS_PER_FRAGMENT = 10

        fun joinFragments(fragments: List<ByteArray>, messageLen: Int): ByteArray {
            val totalSize = fragments.sumOf { it.size }
            val concatenated = ByteArray(totalSize)
            var offset = 0
            for (fragment in fragments) {
                fragment.copyInto(concatenated, offset)
                offset += fragment.size
            }
            return concatenated.copyOfRange(0, messageLen)
        }
    }
}
