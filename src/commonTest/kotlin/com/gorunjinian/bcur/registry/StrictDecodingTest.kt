package com.gorunjinian.bcur.registry

import com.gorunjinian.bcur.CborItem
import com.gorunjinian.bcur.TestUtils
import com.gorunjinian.bcur.registry.pathcomponent.IndexPathComponent
import com.gorunjinian.bcur.registry.pathcomponent.PathComponent
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertSame

/**
 * A registry decoder that skips what it does not understand returns something other than what was
 * sent, and says nothing. Each case here is one it used to accept, or to fail on with some other
 * exception.
 */
class StrictDecodingTest {

    private fun uint(value: Int) = CborItem.UInt(value)
    private fun bytes(size: Int, fill: Int = 2) = CborItem.Bytes(ByteArray(size) { fill.toByte() })
    private fun array(vararg items: CborItem) = CborItem.Array(items.toMutableList())
    private fun map(vararg entries: Pair<Int, CborItem>) =
        CborItem.Map(entries.map { (k, v) -> uint(k) to v }.toMutableList())

    /** Tags [item], outermost first. */
    private fun tagged(vararg tags: Int, item: CborItem): CborItem {
        tags.reversed().forEach { item.tagged(it.toULong()) }
        return item
    }

    private fun hdKeyMap(fill: Int = 2) = map(3 to bytes(33, fill), 4 to bytes(32))
    private fun ecKeyMap(fill: Int = 2) = map(3 to bytes(33, fill))
    private fun multi(threshold: Int, vararg keys: CborItem) = map(1 to uint(threshold), 2 to array(*keys))

    /** Through the encoder and back, as it would arrive. */
    private fun output(item: CborItem) = CryptoOutput.fromCbor(CborItem.decode(item.encode()))
    private fun assertRefused(block: () -> Unit) {
        assertFailsWith<IllegalArgumentException> { block() }
    }

    // ========== MultiKey ==========

    @Test
    fun aMultisigThatMixesKeyKindsKeepsEveryKeyInOrder() {
        val multiKey = output(
            tagged(401, 406, item = multi(
                2, tagged(303, item = hdKeyMap(1)), tagged(306, item = ecKeyMap(2)), tagged(303, item = hdKeyMap(3))
            ))
        ).multiKey!!

        assertEquals(3, multiKey.keys.size)
        assertEquals(1, assertIs<CryptoHDKey>(multiKey.keys[0]).key[0])
        assertEquals(2, assertIs<CryptoECKey>(multiKey.keys[1]).data[0])
        assertEquals(3, assertIs<CryptoHDKey>(multiKey.keys[2]).key[0])
        assertEquals(2, multiKey.hdKeys.size)
        assertEquals(1, multiKey.ecKeys.size)
    }

    @Test
    fun aMultisigKeyThatIsNotUnderstoodIsRefusedInsteadOfDropped() {
        val unknown = listOf(
            hdKeyMap(),                              // no tag
            tagged(40303, item = hdKeyMap()),        // the version 2 tag
            tagged(999, item = hdKeyMap()),
            tagged(303, 306, item = hdKeyMap()),
            tagged(303, item = ecKeyMap().apply { put(uint(11), uint(0)) })
        )
        for (key in unknown) {
            assertRefused {
                output(tagged(401, 406, item = multi(
                    2, tagged(303, item = hdKeyMap(1)), key, tagged(303, item = hdKeyMap(3))
                )))
            }
        }
    }

    @Test
    fun theThresholdMustBeBetweenOneAndTheNumberOfKeys() {
        fun keys() = arrayOf(tagged(303, item = hdKeyMap(1)), tagged(303, item = hdKeyMap(3)))
        for (threshold in listOf(1, 2)) {
            assertEquals(threshold, output(tagged(401, 407, item = multi(threshold, *keys()))).multiKey!!.threshold)
        }
        for (threshold in listOf(0, 3, 5)) {
            assertRefused { output(tagged(401, 407, item = multi(threshold, *keys()))) }
        }
        assertRefused { output(tagged(401, 407, item = map(2 to array(*keys())))) }
        assertRefused { output(tagged(401, 407, item = map(1 to uint(1)))) }
        assertRefused { output(tagged(401, 407, item = multi(1))) }
        assertRefused { MultiKey(3, emptyList(), listOf(CryptoHDKey(ByteArray(33), ByteArray(32)))) }
    }

    /** With keys in both lists, the HD keys were left out. */
    @Test
    fun encodingAMultiKeyWritesEveryKeyInOrder() {
        val ec = CryptoECKey(null, null, ByteArray(33) { 1 })
        val hd = CryptoHDKey(null, ByteArray(33) { 2 }, ByteArray(32), null, null, null, null)

        val fromTwoLists = MultiKey(1, ecKeys = listOf(ec), hdKeys = listOf(hd))
        assertSame(ec, fromTwoLists.keys[0])
        assertEquals(2, (((fromTwoLists.toCbor() as CborItem.Map).get(2)) as CborItem.Array).items.size)

        val restored = MultiKey.fromCbor(CborItem.decode(MultiKey(2, listOf(hd, ec, hd)).toCbor().encode()))
        assertEquals(listOf(true, false, true), restored.keys.map { it is CryptoHDKey })
    }

    // ========== Output tags ==========

    @Test
    fun outputTagsMustNestIntoAScriptAroundAKey() {
        val refused = listOf(
            tagged(404, 404, 404, 303, item = hdKeyMap()),
            tagged(303, 404, item = hdKeyMap()),
            tagged(404, 303, 303, item = hdKeyMap()),
            tagged(401, 400, 303, item = hdKeyMap()),    // wsh(sh())
            tagged(401, 404, 303, item = hdKeyMap()),    // wsh(wpkh())
            tagged(404, item = hdKeyMap()),              // no key tag
            tagged(404, 306, item = hdKeyMap()),         // an HD key said to be an EC key
            tagged(307, 303, item = hdKeyMap()),         // addr() holds no key
            tagged(308, 404, 303, 308, item = hdKeyMap()),
            tagged(401, 406, 303, item = multi(1, tagged(303, item = hdKeyMap()))),
            tagged(406, 401, 303, item = hdKeyMap()),
            hdKeyMap(),
            tagged(404, 303, item = uint(1))
        )
        for (item in refused) {
            assertRefused { output(item) }
        }
        assertEquals(
            listOf(ScriptExpression.SCRIPT_HASH, ScriptExpression.WITNESS_PUBLIC_KEY_HASH),
            output(tagged(400, 404, 303, item = hdKeyMap())).scriptExpressions
        )
    }

    /** Up to 1.1.0 the library wrote the output tag on the inside. */
    @Test
    fun anAccountWrittenByAnEarlierVersionStillDecodes() {
        val outputs = array(tagged(404, 303, 308, item = hdKeyMap()), tagged(308, 404, 303, item = hdKeyMap()))
        val account = CryptoAccount.fromCbor(map(1 to uint(7), 2 to outputs))
        for (output in account.outputDescriptors) {
            assertEquals(listOf(ScriptExpression.WITNESS_PUBLIC_KEY_HASH), output.scriptExpressions)
        }
    }

    // ========== Maps ==========

    @Test
    fun repeatedAndUnknownMapKeysAreRefused() {
        assertRefused { CryptoHDKey.fromCbor(map(3 to bytes(33, 1), 3 to bytes(33, 2))) }
        assertRefused { CryptoHDKey.fromCbor(map(3 to bytes(33), 11 to uint(1))) }
        assertRefused { CryptoHDKey.fromCbor(map(3 to bytes(33), 0 to uint(1))) }
        assertRefused { CryptoAccount.fromCbor(map(1 to uint(1), 1 to uint(2), 2 to array())) }
        assertRefused { URAccountDescriptor.fromCbor(map(1 to uint(1), 1 to uint(2), 2 to array())) }
    }

    /** 2^32+3 was cut down to 3. */
    @Test
    fun numbersAboveTheRangeOfTheirFieldAreRefused() {
        val above32Bits = 0x1_0000_0003UL
        assertRefused { CryptoHDKey.fromCbor(CborItem.Map(mutableListOf(CborItem.UInt(above32Bits) to bytes(33)))) }
        assertRefused { CryptoHDKey.fromCbor(map(3 to bytes(33), 8 to CborItem.UInt(above32Bits))) }
        assertRefused { CryptoKeypath.fromCbor(map(1 to array(), 2 to CborItem.UInt(above32Bits))) }
        assertRefused { CryptoKeypath.fromCbor(map(1 to array(), 3 to uint(256))) }
        assertRefused { CryptoCoinInfo.fromCbor(map(2 to CborItem.UInt(above32Bits))) }
        assertRefused { CryptoAddress.fromCbor(map(2 to uint(3), 3 to bytes(20))) }
        assertRefused { PathComponent.fromCbor(array(CborItem.UInt(above32Bits), CborItem.Bool(true))) }
        assertRefused { PathComponent.fromCbor(array(CborItem.UInt(0x8000_0000UL), CborItem.Bool(true))) }
        assertRefused { CryptoSeed.fromCbor(map(1 to bytes(16), 2 to CborItem.UInt(ULong.MAX_VALUE))) }
        // The largest fingerprint is fine
        assertContentEquals(
            ByteArray(4) { -1 },
            CryptoKeypath.fromCbor(map(1 to array(), 2 to CborItem.UInt(0xFFFF_FFFFUL))).sourceFingerprint
        )
    }

    // ========== Inner tags ==========

    @Test
    fun innerTagsMustMatchTheField() {
        fun hdKey(origin: CborItem) = CryptoHDKey.fromCbor(map(3 to bytes(33), 6 to origin))
        fun keypath() = map(1 to array(uint(84), CborItem.Bool(true)))

        assertEquals("84'", hdKey(tagged(304, item = keypath())).origin?.path)
        assertEquals("84'", hdKey(tagged(40304, item = keypath())).origin?.path)
        assertEquals("84'", hdKey(keypath()).origin?.path)
        assertRefused { hdKey(tagged(305, item = keypath())) }
        assertRefused { hdKey(tagged(304, 304, item = keypath())) }
        assertRefused { CryptoHDKey.fromCbor(map(3 to bytes(33), 5 to tagged(304, item = map()))) }
        assertRefused { CryptoHDKey.fromCbor(map(3 to tagged(304, item = bytes(33)))) }
    }

    /** Tag 1 counts seconds, and was read as that many days. */
    @Test
    fun aSeedBirthdateMustBeInDays() {
        assertEquals(18394L, CryptoSeed.fromCbor(map(1 to bytes(16), 2 to tagged(100, item = uint(18394)))).birthdate)
        assertRefused { CryptoSeed.fromCbor(map(1 to bytes(16), 2 to tagged(1, item = uint(1_589_155_200)))) }
    }

    // ========== Path components ==========

    @Test
    fun pathItemsThatAreNotUnderstoodAreRefusedInsteadOfSkipped() {
        val yes = CborItem.Bool(true)
        assertRefused { PathComponent.fromCbor(array(uint(44), yes, CborItem.Text("x"), uint(0), yes)) }
        assertRefused { PathComponent.fromCbor(array(uint(44), yes, yes, uint(0), yes)) }
        assertRefused { PathComponent.fromCbor(array(array(uint(0), uint(1), uint(2)), yes)) }
        assertRefused { PathComponent.fromCbor(array(uint(44))) }
        assertRefused { PathComponent.fromCbor(array(array())) }
        assertEquals(
            listOf<PathComponent>(IndexPathComponent(44, true), IndexPathComponent(0, true)),
            PathComponent.fromCbor(array(uint(44), yes, uint(0), yes))
        )
    }

    // ========== Exceptions ==========

    /** They came as six different exceptions, half of them not mentioned anywhere. */
    @Test
    fun everyDecoderRefusesTheWrongStructureWithTheSameException() {
        val wrong = listOf(
            uint(1), CborItem.NInt(0UL), CborItem.Bytes(ByteArray(0)), CborItem.Text("x"), array(uint(1)), map(),
            CborItem.Bool(true), CborItem.Null, map(1 to CborItem.Null), map(1 to uint(1)), map(3 to uint(1)),
            CborItem.Map(mutableListOf(CborItem.Text("k") to uint(1))), tagged(999, item = hdKeyMap()),
            tagged(999, item = bytes(4))
        )
        // An empty map is a valid keypath and coin info, 1 a valid depth and coin type
        val valid = mapOf(
            "keypath" to setOf(5, 10), "crypto-keypath" to setOf(5, 10),
            "coininfo" to setOf(5, 9), "crypto-coininfo" to setOf(5, 9),
            // Any byte string is a PSBT as far as the registry goes
            "psbt" to setOf(2), "crypto-psbt" to setOf(2)
        )
        for (type in RegistryType.entries) {
            val decoder = type.decoder ?: continue
            wrong.forEachIndexed { i, item ->
                if (i !in valid[type.type].orEmpty()) {
                    assertFailsWith<IllegalArgumentException>("$type of item $i, $item") { decoder(item) }
                }
            }
        }
    }

    @Test
    fun aMissingFieldIsRefusedWithTheSameException() {
        assertRefused { CryptoAccount.fromCbor(map(1 to uint(1))) }
        assertRefused { CryptoAccount.fromCbor(map(2 to array())) }
        assertRefused { CryptoOutput.fromCbor(CborItem.decode(TestUtils.hexToBytes("d90194a0"))) }
    }
}
