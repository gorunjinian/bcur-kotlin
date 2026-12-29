package com.gorunjinian.bcur.registry

import com.gorunjinian.bcur.CborItem

/**
 * Multi-signature key container for output descriptors.
 *
 * Implements [CborSerializable] but NOT [RegistryItem] — it cannot be
 * independently serialized to a UR, only used within [CryptoOutput].
 *
 * @param keys the keys in script order, each a [CryptoHDKey] or a [CryptoECKey]. Build a descriptor
 *   from this list: the order matters to `multi(...)`, and one output may mix both kinds.
 * @throws IllegalArgumentException when [threshold] is not between 1 and the number of keys
 */
class MultiKey(
    val threshold: Int,
    keys: List<RegistryItem>
) : CborSerializable {

    /** All the keys, in script order. */
    val keys: List<RegistryItem> = keys.toList()

    /** Only the EC keys. When [hdKeys] is not empty as well, neither list is the whole multisig; see [keys]. */
    val ecKeys: List<CryptoECKey> = this.keys.filterIsInstance<CryptoECKey>()

    /** Only the HD keys. When [ecKeys] is not empty as well, neither list is the whole multisig; see [keys]. */
    val hdKeys: List<CryptoHDKey> = this.keys.filterIsInstance<CryptoHDKey>()

    init {
        require(ecKeys.size + hdKeys.size == this.keys.size) { "All keys must be one of CryptoHDKey or CryptoECKey" }
        require(threshold in 1..this.keys.size) { "Invalid threshold of $threshold for ${this.keys.size} keys" }
    }

    /** The [ecKeys] followed by the [hdKeys]. To mix them in another order, pass a single list. */
    constructor(threshold: Int, ecKeys: List<CryptoECKey>, hdKeys: List<CryptoHDKey>) :
            this(threshold, ecKeys + hdKeys)

    override fun toCbor(): CborItem {
        val map = CborItem.Map()
        map.put(CborItem.UInt(THRESHOLD_KEY), CborItem.UInt(threshold))

        val array = CborItem.Array()
        for (key in keys) {
            val type = if (key is CryptoECKey) RegistryType.CRYPTO_ECKEY else RegistryType.CRYPTO_HDKEY
            array.items.add(key.toCbor().tagged(type.tag!!.toULong()))
        }
        map.put(CborItem.UInt(KEYS_KEY), array)
        return map
    }

    companion object {
        const val THRESHOLD_KEY = 1
        const val KEYS_KEY = 2

        /** @throws IllegalArgumentException when any part of [item] is not understood, a key above all */
        fun fromCbor(item: CborItem): MultiKey {
            val fields = item.toFields("multi-key", KEYS_KEY)
            val threshold = requireNotNull(fields[THRESHOLD_KEY]) { "Multi-key threshold is null" }
            val keys = requireNotNull(fields[KEYS_KEY]) { "Multi-key keys are null" }

            return MultiKey(threshold.asInt("multi-key threshold"), keys.asItems("multi-key keys").map(::keyFromCbor))
        }

        private fun keyFromCbor(item: CborItem): RegistryItem = when (item.tags.singleOrNull()) {
            RegistryType.CRYPTO_ECKEY.tag!!.toULong() -> CryptoECKey.fromCbor(item)
            RegistryType.CRYPTO_HDKEY.tag!!.toULong() -> CryptoHDKey.fromCbor(item)
            // Leaving the key out would describe a different wallet than the one that was sent
            else -> throw IllegalArgumentException(
                "Each multi-key key must be tagged as either an HD key or an EC key, got tags: ${item.tags}"
            )
        }
    }
}
