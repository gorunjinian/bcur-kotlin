package com.gorunjinian.bcur.registry

import com.gorunjinian.bcur.CborItem

/**
 * BCR-2020-007: Cryptocurrency address (CBOR tag 307).
 */
open class CryptoAddress(
    val info: CryptoCoinInfo?,
    val type: Type?,
    val data: ByteArray
) : RegistryItem() {

    override val registryType: RegistryType get() = RegistryType.CRYPTO_ADDRESS

    override fun toCbor(): CborItem {
        val map = CborItem.Map()
        if (info != null) {
            map.put(CborItem.UInt(INFO_KEY), info.toCbor())
        }
        if (type != null) {
            map.put(CborItem.UInt(TYPE_KEY), CborItem.UInt(type.ordinal))
        }
        map.put(CborItem.UInt(DATA_KEY), CborItem.Bytes(data))
        return map
    }

    enum class Type {
        P2PKH, P2SH, P2WPKH
    }

    companion object {
        const val INFO_KEY = 1
        const val TYPE_KEY = 2
        const val DATA_KEY = 3

        fun fromCbor(item: CborItem): CryptoAddress {
            val fields = item.toFields("address", DATA_KEY, RegistryType.CRYPTO_ADDRESS, RegistryType.ADDRESS)
            val info = fields[INFO_KEY]?.let { CryptoCoinInfo.fromCbor(it) }
            val type = fields[TYPE_KEY]?.let { Type.entries[it.asInt("address type", max = Type.entries.lastIndex)] }
            val data = fields[DATA_KEY]?.asBytes("address data")

            requireNotNull(data) { "Address data is null" }
            return CryptoAddress(info, type, data)
        }
    }
}
