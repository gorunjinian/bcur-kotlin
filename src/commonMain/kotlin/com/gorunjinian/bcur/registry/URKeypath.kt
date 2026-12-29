package com.gorunjinian.bcur.registry

import com.gorunjinian.bcur.CborItem
import com.gorunjinian.bcur.registry.pathcomponent.PathComponent

/** UR variant of [CryptoKeypath] (CBOR tag 40304). */
class URKeypath(
    components: List<PathComponent>,
    sourceFingerprint: ByteArray?,
    depth: Int? = null
) : CryptoKeypath(components, sourceFingerprint, depth) {

    override val registryType: RegistryType get() = RegistryType.KEYPATH

    companion object {
        fun fromCbor(item: CborItem): URKeypath {
            val fields = item.toFields("keypath", DEPTH_KEY, RegistryType.CRYPTO_KEYPATH, RegistryType.KEYPATH)
            val components = fields[COMPONENTS_KEY]?.let { PathComponent.fromCbor(it) } ?: emptyList()
            val sourceFingerprint = fields[SOURCE_FINGERPRINT_KEY]?.asFingerprint("keypath source fingerprint")
            val depth = fields[DEPTH_KEY]?.asInt("keypath depth", max = MAX_DEPTH)

            return URKeypath(components, sourceFingerprint, depth)
        }
    }
}
