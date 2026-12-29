package com.gorunjinian.bcur.fountain

import com.gorunjinian.bcur.CRC32
import com.gorunjinian.bcur.ResultType
import com.gorunjinian.bcur.TestUtils
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the decoder makes of parts that repeat, contradict or never complete one another. */
class FountainDecoderPartsTest {

    /** A message of [seqLen] fragments of 10 bytes, and any part of it. */
    private class Message(val seqLen: Int) {
        val bytes = TestUtils.makeMessage(seqLen * 10, "Wolf")
        val checksum = CRC32.compute(bytes)
        private val fragments = FountainEncoder.partitionMessage(bytes, 10)

        fun part(seqNum: Long): FountainEncoder.Part {
            val data = FountainUtils.chooseFragments(seqNum, seqLen, checksum)
                .fold(ByteArray(10)) { acc, i -> FountainEncoder.xor(acc, fragments[i]) }
            return FountainEncoder.Part(seqNum, seqLen, bytes.size, checksum, data)
        }

        /** The first mixed part that mixes [indexes], in that order. */
        fun partMixing(vararg indexes: Int): FountainEncoder.Part =
            part(mixedSeqNums().first { FountainUtils.chooseFragments(it, seqLen, checksum) == indexes.toList() })

        fun mixedSeqNums(): Sequence<Long> = generateSequence(seqLen + 1L) { it + 1 }
    }

    private fun FountainEncoder.Part.damaged() =
        copy(data = data.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() })

    private fun decode(vararg parts: FountainEncoder.Part) =
        FountainDecoder().also { decoder -> parts.forEach { decoder.receivePart(it) } }

    @Test
    fun theSameFragmentsMixedInAnotherOrderAreTheSamePart() {
        val message = Message(3)
        val (a, b) = message.partMixing(0, 2) to message.partMixing(2, 0)
        assertContentEquals(a.data, b.data)

        for (parts in listOf(listOf(a, b), listOf(b, a))) {
            val decoder = decode(*parts.toTypedArray(), message.part(1), message.part(2))
            assertEquals(ResultType.SUCCESS, decoder.result?.type)
            assertContentEquals(message.bytes, decoder.result?.data)
        }
    }

    /** The difference between the two was mixed into every other part. */
    @Test
    fun aMixedPartThatContradictsAnotherFailsTheScan() {
        val message = Message(3)
        val decoder = decode(message.partMixing(0, 2))
        assertNull(decoder.result)
        assertTrue(decoder.receivePart(message.partMixing(2, 0).damaged()))
        assertEquals(ResultType.FAILURE, decoder.result?.type)
        assertEquals("Inconsistent parts", decoder.result?.error)
        assertFalse(decoder.receivePart(message.part(1)))
    }

    /** The first one won, and the other was dropped. */
    @Test
    fun aRepeatedFragmentWithOtherDataFailsTheScan() {
        val message = Message(3)
        assertNull(decode(message.part(1), message.part(1)).result)
        assertEquals("Inconsistent parts", decode(message.part(1), message.part(1).damaged()).result?.error)
    }

    @Test
    fun aMixedPartThatContradictsTheFragmentsItMixesFailsTheScan() {
        val message = Message(3)
        val good = message.partMixing(0, 2)
        val parts = listOf(message.part(1), good, good.damaged())
        for (order in listOf(listOf(0, 1, 2), listOf(1, 2, 0), listOf(2, 0, 1), listOf(2, 1, 0))) {
            assertEquals("Inconsistent parts", decode(*order.map { parts[it] }.toTypedArray()).result?.error)
        }
    }

    /** No part here is contained in another, so taking one part out of another got nowhere. */
    @Test
    fun theMessageIsDecodedAsSoonAsThePartsDetermineIt() {
        val message = Message(4)
        val triples = message.mixedSeqNums().map { message.part(it) }
            .filter { FountainUtils.chooseFragments(it.seqNum, 4, message.checksum).size == 3 }
            .distinctBy { FountainUtils.chooseFragments(it.seqNum, 4, message.checksum).toSet() }
            .take(4).toList()

        val decoder = decode(*triples.take(3).toTypedArray())
        assertNull(decoder.result)
        assertTrue(decoder.receivePart(triples[3]))
        assertContentEquals(message.bytes, decoder.result?.data)
        assertEquals(setOf(0, 1, 2, 3), decoder.receivedPartIndexes)
    }

    /** Every part of an animation that leaves one fragment out used to be kept. */
    @Test
    fun anAnimationThatNeverCompletesIsNotCountedForever() {
        val message = Message(5)
        val decoder = FountainDecoder()
        message.mixedSeqNums()
            .filter { 0 !in FountainUtils.chooseFragments(it, 5, message.checksum) }
            .take(200)
            .forEach { assertTrue(decoder.receivePart(message.part(it))) }

        assertNull(decoder.result)
        assertEquals(setOf(1, 2, 3, 4), decoder.receivedPartIndexes)
        assertEquals(50, decoder.processedPartsCount)
        assertEquals(0.99, decoder.estimatedPercentComplete)

        decoder.receivePart(message.part(1))
        assertContentEquals(message.bytes, decoder.result?.data)
    }

    @Test
    fun aRepeatedPartIsCountedOnce() {
        val message = Message(3)
        assertEquals(2, decode(message.part(1), message.part(1), message.part(2), message.part(2)).processedPartsCount)
    }

    /** The decoder XORs in place, which must not reach the caller's arrays. */
    @Test
    fun thePartsPassedInAreNotChanged() {
        val message = Message(20)
        val parts = message.mixedSeqNums().take(100).map { message.part(it) }.toList()
        val before = parts.map { it.data.copyOf() }
        assertEquals(ResultType.SUCCESS, decode(*parts.toTypedArray()).result?.type)
        parts.forEachIndexed { i, part -> assertContentEquals(before[i], part.data) }
    }
}
