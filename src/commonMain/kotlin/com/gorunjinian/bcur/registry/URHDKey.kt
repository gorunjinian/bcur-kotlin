package com.gorunjinian.bcur.registry

import com.gorunjinian.bcur.CborItem

/**
 * UR variant of [CryptoHDKey] (CBOR tag 40303).
 *
 * Overrides [toCbor] to re-tag inner fields (useInfo, origin, children)
 * with the newer 40xxx tag numbers instead of the 30x tags.
 */
class URHDKey : CryptoHDKey {

    /** Master key constructor. */
    constructor(key: ByteArray, chainCode: ByteArray) : super(key, chainCode)

    /** Derived key constructor. */
    constructor(
        privateKey: Boolean?,
        key: ByteArray,
        chainCode: ByteArray?,
        useInfo: URCoinInfo?,
        origin: URKeypath?,
        children: URKeypath?,
        parentFingerprint: ByteArray?,
        name: String? = null,
        note: String? = null
    ) : super(privateKey, key, chainCode, useInfo, origin, children, parentFingerprint, name, note)

    override val registryType: RegistryType get() = RegistryType.HDKEY

    override fun toCbor(): CborItem {
        val map = super.toCbor() as CborItem.Map

        // Re-tag useInfo from 305 -> 40305
        retagEntry(map, USE_INFO_KEY, RegistryType.COIN_INFO.tag!!.toULong())
        // Re-tag origin from 304 -> 40304
        retagEntry(map, ORIGIN_KEY, RegistryType.KEYPATH.tag!!.toULong())
        // Re-tag children from 304 -> 40304
        retagEntry(map, CHILDREN_KEY, RegistryType.KEYPATH.tag.toULong())

        return map
    }

    private fun retagEntry(map: CborItem.Map, key: Int, newTag: ULong) {
        val keyULong = key.toULong()
        for ((k, v) in map.entries) {
            if (k is CborItem.UInt && k.value == keyULong) {
                v.tags.clear()
                v.tags.add(newTag)
                return
            }
        }
    }

    companion object {
        fun fromCbor(item: CborItem): URHDKey {
            val fields = item.toFields("HD key", NOTE_KEY, RegistryType.CRYPTO_HDKEY, RegistryType.HDKEY)
            val isMasterKey = fields[IS_MASTER_KEY]?.asBool("HD key is-master") ?: false
            val isPrivateKey = fields[IS_PRIVATE_KEY]?.asBool("HD key is-private")
            val keyData = fields[KEY_DATA_KEY]?.asBytes("HD key data")
            val chainCode = fields[CHAIN_CODE_KEY]?.asBytes("HD key chain code")
            val useInfo = fields[USE_INFO_KEY]?.let { URCoinInfo.fromCbor(it) }
            val origin = fields[ORIGIN_KEY]?.let { URKeypath.fromCbor(it) }
            val children = fields[CHILDREN_KEY]?.let { URKeypath.fromCbor(it) }
            val parentFingerprint = fields[PARENT_FINGERPRINT_KEY]?.asFingerprint("HD key parent fingerprint")
            val name = fields[NAME_KEY]?.asText("HD key name")
            val note = fields[NOTE_KEY]?.asText("HD key note")

            requireNotNull(keyData) { "Key data is null" }

            return if (isMasterKey) {
                requireNotNull(chainCode) { "Chain code is null for master key" }
                URHDKey(keyData, chainCode)
            } else {
                URHDKey(isPrivateKey, keyData, chainCode, useInfo, origin, children, parentFingerprint, name, note)
            }
        }
    }
}
