package com.gorunjinian.bcur.fountain

/**
 * Fountain Code utilities for Multipart UR (MUR).
 *
 * Ported from https://github.com/sparrowwallet/hummingbird
 */
object FountainUtils {

    /** The fragments mixed into part [seqNum]. For many parts of one message, use a [FragmentChooser]. */
    fun chooseFragments(seqNum: Long, seqLen: Int, checksum: Long): List<Int> =
        FragmentChooser(seqLen, checksum).choose(seqNum)

    /** Samples a degree, less one: how many fragments to mix, out of [seqLen]. */
    internal fun degreeSampler(seqLen: Int): RandomSampler = RandomSampler((1..seqLen).map { 1.0 / it })

    /** The first [count] elements of [indexes] once shuffled. */
    internal fun shuffled(indexes: List<Int>, rng: Xoshiro256StarStar, count: Int = indexes.size): List<Int> {
        val remaining = indexes.toIntArray()
        var size = remaining.size
        return List(count) {
            val index = rng.nextInt(0, size)
            val chosen = remaining[index]
            remaining.copyInto(remaining, index, index + 1, size)
            size--
            chosen
        }
    }
}

/** Chooses the fragments mixed into each part of one message, building what the parts share only once. */
internal class FragmentChooser(private val seqLen: Int, private val checksum: Long) {
    private val indexes = 0 until seqLen
    private val degreeSampler by lazy(LazyThreadSafetyMode.NONE) { FountainUtils.degreeSampler(seqLen) }

    fun choose(seqNum: Long): List<Int> {
        if (seqNum <= seqLen) {
            return listOf((seqNum - 1).toInt())
        }

        val seed = ByteArray(8)
        for (i in 0 until 4) {
            seed[i] = (seqNum shr (24 - 8 * i)).toByte()
            seed[i + 4] = (checksum shr (24 - 8 * i)).toByte()
        }

        val rng = Xoshiro256StarStar(seed)
        val degree = degreeSampler.next(rng) + 1
        return FountainUtils.shuffled(indexes.toList(), rng, degree)
    }
}
