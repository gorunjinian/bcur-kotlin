package com.gorunjinian.bcur.registry

import com.gorunjinian.bcur.CborItem

/**
 * BCR-2020-007: HD key (CBOR tag 303).
 *
 * Open for extension by [URHDKey] which re-tags inner fields with 40xxx tags.
 */
open class CryptoHDKey private constructor(
    val isMaster: Boolean,
    val privateKey: Boolean?,
    val key: ByteArray,
    val chainCode: ByteArray?,
    val useInfo: CryptoCoinInfo?,
    val origin: CryptoKeypath?,
    val children: CryptoKeypath?,
    parentFingerprint: ByteArray?,
    val name: String?,
    val note: String?
) : RegistryItem() {

    val isPrivateKey: Boolean get() = privateKey ?: false

    val parentFingerprint: ByteArray? = parentFingerprint?.let {
        it.copyOfRange(it.size - 4, it.size)
    }

    /** Master key constructor. */
    constructor(key: ByteArray, chainCode: ByteArray) : this(
        isMaster = true,
        privateKey = true,
        key = key,
        chainCode = chainCode,
        useInfo = null,
        origin = null,
        children = null,
        parentFingerprint = null,
        name = null,
        note = null
    )

    /** Derived key constructor. */
    constructor(
        privateKey: Boolean?,
        key: ByteArray,
        chainCode: ByteArray?,
        useInfo: CryptoCoinInfo?,
        origin: CryptoKeypath?,
        children: CryptoKeypath?,
        parentFingerprint: ByteArray?,
        name: String? = null,
        note: String? = null
    ) : this(
        isMaster = false,
        privateKey = privateKey,
        key = key,
        chainCode = chainCode,
        useInfo = useInfo,
        origin = origin,
        children = children,
        parentFingerprint = parentFingerprint,
        name = name,
        note = note
    )

    override val registryType: RegistryType get() = RegistryType.CRYPTO_HDKEY

    override fun toCbor(): CborItem {
        val map = CborItem.Map()
        if (isMaster) {
            map.put(CborItem.UInt(IS_MASTER_KEY), CborItem.Bool(true))
            map.put(CborItem.UInt(KEY_DATA_KEY), CborItem.Bytes(key))
            map.put(CborItem.UInt(CHAIN_CODE_KEY), CborItem.Bytes(chainCode!!))
        } else {
            if (privateKey != null) {
                map.put(CborItem.UInt(IS_PRIVATE_KEY), CborItem.Bool(privateKey))
            }
            map.put(CborItem.UInt(KEY_DATA_KEY), CborItem.Bytes(key))
            if (chainCode != null) {
                map.put(CborItem.UInt(CHAIN_CODE_KEY), CborItem.Bytes(chainCode))
            }
            if (useInfo != null) {
                val useInfoItem = useInfo.toCbor()
                useInfoItem.tagged(RegistryType.CRYPTO_COIN_INFO.tag!!.toULong())
                map.put(CborItem.UInt(USE_INFO_KEY), useInfoItem)
            }
            if (origin != null) {
                val originItem = origin.toCbor()
                originItem.tagged(RegistryType.CRYPTO_KEYPATH.tag!!.toULong())
                map.put(CborItem.UInt(ORIGIN_KEY), originItem)
            }
            if (children != null) {
                val childrenItem = children.toCbor()
                childrenItem.tagged(RegistryType.CRYPTO_KEYPATH.tag!!.toULong())
                map.put(CborItem.UInt(CHILDREN_KEY), childrenItem)
            }
            if (parentFingerprint != null) {
                map.put(
                    CborItem.UInt(PARENT_FINGERPRINT_KEY),
                    CborItem.UInt(fingerprintToULong(parentFingerprint))
                )
            }
            if (name != null) {
                map.put(CborItem.UInt(NAME_KEY), CborItem.Text(name))
            }
            if (note != null) {
                map.put(CborItem.UInt(NOTE_KEY), CborItem.Text(note))
            }
        }
        return map
    }

    companion object {
        const val IS_MASTER_KEY = 1
        const val IS_PRIVATE_KEY = 2
        const val KEY_DATA_KEY = 3
        const val CHAIN_CODE_KEY = 4
        const val USE_INFO_KEY = 5
        const val ORIGIN_KEY = 6
        const val CHILDREN_KEY = 7
        const val PARENT_FINGERPRINT_KEY = 8
        const val NAME_KEY = 9
        const val NOTE_KEY = 10

        fun fromCbor(item: CborItem): CryptoHDKey {
            val fields = item.toFields("HD key", NOTE_KEY, RegistryType.CRYPTO_HDKEY, RegistryType.HDKEY)
            val isMasterKey = fields[IS_MASTER_KEY]?.asBool("HD key is-master") ?: false
            val isPrivateKey = fields[IS_PRIVATE_KEY]?.asBool("HD key is-private")
            val keyData = fields[KEY_DATA_KEY]?.asBytes("HD key data")
            val chainCode = fields[CHAIN_CODE_KEY]?.asBytes("HD key chain code")
            val useInfo = fields[USE_INFO_KEY]?.let { CryptoCoinInfo.fromCbor(it) }
            val origin = fields[ORIGIN_KEY]?.let { CryptoKeypath.fromCbor(it) }
            val children = fields[CHILDREN_KEY]?.let { CryptoKeypath.fromCbor(it) }
            val parentFingerprint = fields[PARENT_FINGERPRINT_KEY]?.asFingerprint("HD key parent fingerprint")
            val name = fields[NAME_KEY]?.asText("HD key name")
            val note = fields[NOTE_KEY]?.asText("HD key note")

            requireNotNull(keyData) { "Key data is null" }

            return if (isMasterKey) {
                requireNotNull(chainCode) { "Chain code is null for master key" }
                CryptoHDKey(keyData, chainCode)
            } else {
                CryptoHDKey(isPrivateKey, keyData, chainCode, useInfo, origin, children, parentFingerprint, name, note)
            }
        }
    }
}
