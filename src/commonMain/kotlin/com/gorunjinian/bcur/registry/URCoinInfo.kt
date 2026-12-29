package com.gorunjinian.bcur.registry

import com.gorunjinian.bcur.CborItem

/** UR variant of [CryptoCoinInfo] (CBOR tag 40305). */
class URCoinInfo : CryptoCoinInfo {

    constructor(type: Int?, network: Int?) : super(type, network)
    constructor(type: Type?, network: Network?) : super(type, network)

    override val registryType: RegistryType get() = RegistryType.COIN_INFO

    companion object {
        fun fromCbor(item: CborItem): URCoinInfo {
            val fields = item.toFields("coin info", NETWORK_KEY, RegistryType.CRYPTO_COIN_INFO, RegistryType.COIN_INFO)
            val type = fields[TYPE_KEY]?.asInt("coin type")
            val network = fields[NETWORK_KEY]?.asInt("coin network")

            return URCoinInfo(type, network)
        }
    }
}
