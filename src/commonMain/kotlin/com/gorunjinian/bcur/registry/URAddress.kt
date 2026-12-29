package com.gorunjinian.bcur.registry

import com.gorunjinian.bcur.CborItem

/** UR variant of [CryptoAddress] (CBOR tag 40307). */
class URAddress(
    info: CryptoCoinInfo?,
    type: Type?,
    data: ByteArray
) : CryptoAddress(info, type, data) {

    override val registryType: RegistryType get() = RegistryType.ADDRESS

    companion object {
        fun fromCbor(item: CborItem): URAddress {
            val fields = item.toFields("address", DATA_KEY, RegistryType.CRYPTO_ADDRESS, RegistryType.ADDRESS)
            val info = fields[INFO_KEY]?.let { URCoinInfo.fromCbor(it) }
            val type = fields[TYPE_KEY]?.let { Type.entries[it.asInt("address type", max = Type.entries.lastIndex)] }
            val data = fields[DATA_KEY]?.asBytes("address data")

            requireNotNull(data) { "Address data is null" }
            return URAddress(info, type, data)
        }
    }
}
