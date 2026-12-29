package com.gorunjinian.bcur

import com.gorunjinian.bcur.fountain.FountainEncoder
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The same bytes must not be read one way here and another way by the next reader. */
class StrictCborTest {

    private fun hex(hex: String) = TestUtils.hexToBytes(hex)
    private fun assertRefused(block: () -> Unit) {
        assertFailsWith<IllegalArgumentException> { block() }
    }

    // ========== Transport CBOR ==========

    @Test
    fun aURsBytesMustBeExactlyOneByteString() {
        assertContentEquals(hex("707362"), UR("psbt", hex("43707362")).toBytes())
        // A text string, an array, a tagged byte string, trailing bytes, a short string, nothing
        for (cbor in listOf("63707362", "8301020304", "d9013643707362", "417000ff", "4370", "")) {
            assertRefused { UR("psbt", hex(cbor)).toBytes() }
        }
    }

    @Test
    fun theMinimalDecodersCheckTheMajorType() {
        assertRefused { Cbor.decodeUnsignedInt(hex("63"), 0) }
        assertRefused { Cbor.decodeArrayHeader(hex("a3"), 0) }
        assertRefused { Cbor.decodeByteString(hex("63707362"), 0) }
        assertRefused { Cbor.decodeUnsignedInt(hex("19ff"), 0) }
        assertRefused { Cbor.decodeUnsignedInt(hex("00"), 1) }
        assertEquals(ULong.MAX_VALUE to 9, Cbor.decodeUnsignedInt(hex("1bffffffffffffffff"), 0))
        assertEquals(3 to 1, Cbor.decodeArrayHeader(hex("83"), 0))
    }

    // ========== CborItem ==========

    @Test
    fun lengthsAndCountsTheDataIsTooShortForAreRefused() {
        val refused = listOf(
            "9a80000001",             // an array of 2^31+1 items, was empty
            "ba80000001",             // a map of 2^31+1 pairs, was empty
            "5b0000000100000003010203", // 2^32+3 bytes, was 3
            "7b0000000100000003616263",
            "9b000000010000000100",
            "5bffffffffffffffff",
            "4401", "64", "82", "8201", "a101", "19", "c1", ""
        )
        for (cbor in refused) assertRefused { CborItem.decode(hex(cbor)) }
    }

    @Test
    fun bytesAfterTheItemAreRefused() {
        assertRefused { CborItem.decode(hex("0100")) }
        // decodeItem is for reading one item out of many
        assertEquals(CborItem.UInt(1) to 1, CborItem.decodeItem(hex("0100"), 0))
    }

    @Test
    fun invalidUtf8IsRefused() {
        assertRefused { CborItem.decode(hex("62c328")) }
        assertEquals(CborItem.Text("é"), CborItem.decode(hex("62c3a9")))
    }

    /** Null is one object, so a tag read once stayed on it for every later decode. */
    @Test
    fun aTagOnNullIsRefusedAndDoesNotStick() {
        assertRefused { CborItem.decode(hex("c1f6")) }
        assertTrue(CborItem.Null.tags.isEmpty())
        assertEquals(CborItem.Null, CborItem.decode(hex("f6")))
    }

    // ========== URDecoder ==========

    private fun part(cbor: ByteArray, seq: String = "1-2", type: String = "bytes") =
        "ur:$type/$seq/" + Bytewords.encode(cbor, Bytewords.Style.MINIMAL)

    private val validPart = FountainEncoder.Part(1, 2, 20, 0L, ByteArray(10))

    @Test
    fun receivePartReturnsFalseForAnythingThatIsNotAPart() {
        val refused = listOf(
            "", "ur:", "ur:bytes", "ur:bytes/", "ur:bytes/zzzz", "ur:bytes/1-2/", "ur:bytes/1-2/zzzz",
            "ur:bytes/1-2/aeaeaeaeae",                          // bad bytewords checksum
            "ur:bytes/1-2/a", "ur:bytes/x/y", "ur:bytes/1-2/3/4",
            "ur:bytes/99999999999999999999-2/aeaeaeaeae",
            part(validPart.toCborBytes().copyOf(2)),            // cut short
            part(validPart.toCborBytes() + 0),                  // bytes after the part
            part(hex("a501020a0040")),
            part(ByteArray(0))
        )
        for (string in refused) {
            val decoder = URDecoder()
            assertFalse(decoder.receivePart(string), string)
            assertNull(decoder.result)
            assertEquals(0, decoder.expectedPartCount)
        }
    }

    /** 2^32+2 fragments were read as 2. */
    @Test
    fun aPartWithNumbersOutOfRangeIsRefused() {
        fun cbor(seqNum: ULong = 1UL, seqLen: ULong = 2UL, messageLen: ULong = 20UL, checksum: ULong = 0UL) =
            Cbor.encodeArrayHeader(5) + Cbor.encodeUnsignedInt(seqNum) + Cbor.encodeUnsignedInt(seqLen) +
                    Cbor.encodeUnsignedInt(messageLen) + Cbor.encodeUnsignedInt(checksum) +
                    Cbor.encodeByteString(ByteArray(10))

        assertEquals(validPart, FountainEncoder.Part.fromCborBytes(cbor()))
        val tooFar = 0x1_0000_0002UL
        for (bytes in listOf(cbor(seqNum = tooFar), cbor(seqLen = tooFar), cbor(messageLen = tooFar), cbor(checksum = tooFar))) {
            assertRefused { FountainEncoder.Part.fromCborBytes(bytes) }
        }
    }

    @Test
    fun aRefusedFirstPartDoesNotTieTheDecoderToItsType() {
        val decoder = URDecoder()
        assertFalse(decoder.receivePart("ur:psbt/1-2/zzzz"))
        assertFalse(decoder.receivePart("ur:psbt/zzzz"))
        assertTrue(decoder.receivePart(part(validPart.toCborBytes())))
        // An accepted one does
        assertFalse(decoder.receivePart(part(validPart.toCborBytes(), type = "psbt")))
    }

    @Test
    fun aSinglePartURHasNothingAfterItsBody() {
        val single = UR.fromBytes(ByteArray(4)).encode()
        assertEquals(UR.parse(single), URDecoder.decode(single))
        assertFailsWith<UR.InvalidURException> { URDecoder.decode("$single/aeaeaeae") }
    }
}
