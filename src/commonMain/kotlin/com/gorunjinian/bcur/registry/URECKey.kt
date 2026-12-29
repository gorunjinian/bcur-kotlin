package com.gorunjinian.bcur.registry

import com.gorunjinian.bcur.CborItem

/** UR variant of [CryptoECKey] (CBOR tag 40306). */
class URECKey(
    curve: Int?,
    privateKey: Boolean?,
    data: ByteArray
) : CryptoECKey(curve, privateKey, data) {

    override val registryType: RegistryType get() = RegistryType.ECKEY

    companion object {
        fun fromCbor(item: CborItem): URECKey {
            val fields = item.toFields("EC key", DATA_KEY, RegistryType.CRYPTO_ECKEY, RegistryType.ECKEY)
            val curve = fields[CURVE_KEY]?.asInt("EC key curve")
            val privateKey = fields[PRIVATE_KEY]?.asBool("EC key is-private")
            val data = fields[DATA_KEY]?.asBytes("EC key data")

            requireNotNull(data) { "EC key data is null" }
            return URECKey(curve, privateKey, data)
        }
    }
}
