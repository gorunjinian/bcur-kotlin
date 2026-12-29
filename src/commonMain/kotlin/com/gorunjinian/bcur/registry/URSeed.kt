package com.gorunjinian.bcur.registry

import com.gorunjinian.bcur.CborItem

/** UR variant of [CryptoSeed] (CBOR tag 40300). */
class URSeed(
    seed: ByteArray,
    birthdate: Long?,
    name: String? = null,
    note: String? = null
) : CryptoSeed(seed, birthdate, name, note) {

    override val registryType: RegistryType get() = RegistryType.SEED

    companion object {
        fun fromCbor(item: CborItem): URSeed {
            val fields = item.toFields("seed", NOTE_KEY, RegistryType.CRYPTO_SEED, RegistryType.SEED)
            val seed = fields[PAYLOAD_KEY]?.asBytes("seed payload")
            val birthdate = fields[BIRTHDATE_KEY]?.let { birthdateFromCbor(it) }
            val name = fields[NAME_KEY]?.asText("seed name")
            val note = fields[NOTE_KEY]?.asText("seed note")

            requireNotNull(seed) { "Seed is null" }
            return URSeed(seed, birthdate, name, note)
        }
    }
}
