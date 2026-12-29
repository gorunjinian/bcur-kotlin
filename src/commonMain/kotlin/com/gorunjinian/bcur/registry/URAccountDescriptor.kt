package com.gorunjinian.bcur.registry

import com.gorunjinian.bcur.CborItem

/**
 * UR account descriptor (CBOR tag 40311).
 *
 * Contains a master fingerprint and a list of [UROutputDescriptor] items.
 */
class URAccountDescriptor(
    masterFingerprint: ByteArray,
    val outputDescriptors: List<UROutputDescriptor>
) : RegistryItem() {

    val masterFingerprint: ByteArray =
        masterFingerprint.copyOfRange(masterFingerprint.size - 4, masterFingerprint.size)

    override val registryType: RegistryType get() = RegistryType.ACCOUNT_DESCRIPTOR

    override fun toCbor(): CborItem {
        val map = CborItem.Map()
        map.put(
            CborItem.UInt(MASTER_FINGERPRINT_KEY),
            CborItem.UInt(fingerprintToULong(masterFingerprint))
        )

        val array = CborItem.Array()
        for (descriptor in outputDescriptors) {
            val item = descriptor.toCbor()
            // Append OUTPUT_DESCRIPTOR tag at the innermost position
            item.tags.add(RegistryType.OUTPUT_DESCRIPTOR.tag!!.toULong())
            array.items.add(item)
        }
        map.put(CborItem.UInt(OUTPUT_DESCRIPTORS_KEY), array)

        return map
    }

    companion object {
        const val MASTER_FINGERPRINT_KEY = 1
        const val OUTPUT_DESCRIPTORS_KEY = 2

        fun fromCbor(cbor: CborItem): URAccountDescriptor {
            val fields = cbor.toFields("account", OUTPUT_DESCRIPTORS_KEY, RegistryType.ACCOUNT_DESCRIPTOR)
            val masterFingerprint = fields[MASTER_FINGERPRINT_KEY]?.asFingerprint("account master fingerprint")
            val descriptors = fields[OUTPUT_DESCRIPTORS_KEY]?.asItems("account output descriptors")

            requireNotNull(masterFingerprint) { "Missing master fingerprint" }
            requireNotNull(descriptors) { "Missing output descriptors" }
            return URAccountDescriptor(masterFingerprint, descriptors.map { UROutputDescriptor.fromCbor(it) })
        }
    }
}
