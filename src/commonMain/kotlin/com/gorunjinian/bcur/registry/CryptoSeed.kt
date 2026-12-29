package com.gorunjinian.bcur.registry

import com.gorunjinian.bcur.CborItem

/**
 * BCR-2020-006: Cryptographic seed (CBOR tag 300).
 *
 * Birthdate is stored as days since Unix epoch (1970-01-01), matching
 * the CBOR tag 100 encoding. This avoids java.util.Date for KMP compatibility.
 */
open class CryptoSeed(
    val seed: ByteArray,
    val birthdate: Long?,
    val name: String? = null,
    val note: String? = null
) : RegistryItem() {

    override val registryType: RegistryType get() = RegistryType.CRYPTO_SEED

    override fun toCbor(): CborItem {
        val map = CborItem.Map()
        map.put(CborItem.UInt(PAYLOAD_KEY), CborItem.Bytes(seed))
        if (birthdate != null) {
            val dateItem = CborItem.UInt(birthdate.toULong())
            dateItem.tags.add(BIRTHDATE_TAG.toULong())
            map.put(CborItem.UInt(BIRTHDATE_KEY), dateItem)
        }
        if (name != null) {
            map.put(CborItem.UInt(NAME_KEY), CborItem.Text(name))
        }
        if (note != null) {
            map.put(CborItem.UInt(NOTE_KEY), CborItem.Text(note))
        }
        return map
    }

    companion object {
        const val PAYLOAD_KEY = 1
        const val BIRTHDATE_KEY = 2
        const val NAME_KEY = 3
        const val NOTE_KEY = 4
        const val BIRTHDATE_TAG = 100L

        fun fromCbor(item: CborItem): CryptoSeed {
            val fields = item.toFields("seed", NOTE_KEY, RegistryType.CRYPTO_SEED, RegistryType.SEED)
            val seed = fields[PAYLOAD_KEY]?.asBytes("seed payload")
            val birthdate = fields[BIRTHDATE_KEY]?.let { birthdateFromCbor(it) }
            val name = fields[NAME_KEY]?.asText("seed name")
            val note = fields[NOTE_KEY]?.asText("seed note")

            requireNotNull(seed) { "Seed is null" }
            return CryptoSeed(seed, birthdate, name, note)
        }

        /** Tag 100 counts days. Any other tag, such as 1 for seconds, would give a wrong date. */
        internal fun birthdateFromCbor(item: CborItem): Long {
            require(item is CborItem.UInt && item.value <= Long.MAX_VALUE.toULong()) {
                "Seed birthdate must be a CBOR unsigned integer"
            }
            require(item.tags.isEmpty() || item.tags.singleOrNull() == BIRTHDATE_TAG.toULong()) {
                "Unexpected CBOR tags on seed birthdate: ${item.tags}"
            }
            return item.toLong()
        }
    }
}
