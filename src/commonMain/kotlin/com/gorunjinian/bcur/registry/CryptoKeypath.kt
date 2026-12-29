package com.gorunjinian.bcur.registry

import com.gorunjinian.bcur.CborItem
import com.gorunjinian.bcur.registry.pathcomponent.PathComponent

/**
 * BCR-2020-007: Key derivation path (CBOR tag 304).
 */
open class CryptoKeypath(
    val components: List<PathComponent>,
    sourceFingerprint: ByteArray?,
    val depth: Int? = null
) : RegistryItem() {

    val sourceFingerprint: ByteArray? = sourceFingerprint?.let {
        it.copyOfRange(it.size - 4, it.size)
    }

    val path: String?
        get() = if (components.isEmpty()) null
        else components.joinToString("/")

    override val registryType: RegistryType get() = RegistryType.CRYPTO_KEYPATH

    override fun toCbor(): CborItem {
        val map = CborItem.Map()
        map.put(CborItem.UInt(COMPONENTS_KEY), PathComponent.toCbor(components))
        if (sourceFingerprint != null) {
            map.put(
                CborItem.UInt(SOURCE_FINGERPRINT_KEY),
                CborItem.UInt(fingerprintToULong(sourceFingerprint))
            )
        }
        if (depth != null) {
            map.put(CborItem.UInt(DEPTH_KEY), CborItem.UInt(depth))
        }
        return map
    }

    companion object {
        const val COMPONENTS_KEY = 1
        const val SOURCE_FINGERPRINT_KEY = 2
        const val DEPTH_KEY = 3

        /** BIP32 keeps the depth in one byte. */
        internal const val MAX_DEPTH = 255

        fun fromCbor(item: CborItem): CryptoKeypath {
            val fields = item.toFields("keypath", DEPTH_KEY, RegistryType.CRYPTO_KEYPATH, RegistryType.KEYPATH)
            val components = fields[COMPONENTS_KEY]?.let { PathComponent.fromCbor(it) } ?: emptyList()
            val sourceFingerprint = fields[SOURCE_FINGERPRINT_KEY]?.asFingerprint("keypath source fingerprint")
            val depth = fields[DEPTH_KEY]?.asInt("keypath depth", max = MAX_DEPTH)

            return CryptoKeypath(components, sourceFingerprint, depth)
        }
    }
}
