package com.gorunjinian.bcur.registry

import com.gorunjinian.bcur.CborItem

/**
 * BCR-2020-007: Elliptic curve key (CBOR tag 306).
 */
open class CryptoECKey(
    private val curve: Int?,
    private val privateKey: Boolean?,
    val data: ByteArray
) : RegistryItem() {

    val resolvedCurve: Int get() = curve ?: 0
    val isPrivateKey: Boolean get() = privateKey ?: false

    override val registryType: RegistryType get() = RegistryType.CRYPTO_ECKEY

    override fun toCbor(): CborItem {
        val map = CborItem.Map()
        if (curve != null) {
            map.put(CborItem.UInt(CURVE_KEY), CborItem.UInt(curve))
        }
        if (privateKey != null) {
            map.put(CborItem.UInt(PRIVATE_KEY), CborItem.Bool(privateKey))
        }
        map.put(CborItem.UInt(DATA_KEY), CborItem.Bytes(data))
        return map
    }

    companion object {
        const val CURVE_KEY = 1
        const val PRIVATE_KEY = 2
        const val DATA_KEY = 3

        fun fromCbor(item: CborItem): CryptoECKey {
            val fields = item.toFields("EC key", DATA_KEY, RegistryType.CRYPTO_ECKEY, RegistryType.ECKEY)
            val curve = fields[CURVE_KEY]?.asInt("EC key curve")
            val privateKey = fields[PRIVATE_KEY]?.asBool("EC key is-private")
            val data = fields[DATA_KEY]?.asBytes("EC key data")

            requireNotNull(data) { "EC key data is null" }
            return CryptoECKey(curve, privateKey, data)
        }
    }
}
