package com.gorunjinian.bcur.registry

import com.gorunjinian.bcur.CborItem

/**
 * BCR-2020-015: Crypto account (CBOR tag 311).
 *
 * Contains a master fingerprint and a list of output descriptors.
 */
class CryptoAccount(
    masterFingerprint: ByteArray,
    val outputDescriptors: List<CryptoOutput>
) : RegistryItem() {

    val masterFingerprint: ByteArray =
        masterFingerprint.copyOfRange(masterFingerprint.size - 4, masterFingerprint.size)

    override val registryType: RegistryType get() = RegistryType.CRYPTO_ACCOUNT

    override fun toCbor(): CborItem {
        val map = CborItem.Map()
        map.put(
            CborItem.UInt(MASTER_FINGERPRINT_KEY),
            CborItem.UInt(fingerprintToULong(masterFingerprint))
        )

        val array = CborItem.Array()
        for (output in outputDescriptors) {
            // The output tag goes outermost, around the script expressions
            array.items.add(output.toCbor().tagged(RegistryType.CRYPTO_OUTPUT.tag!!.toULong()))
        }
        map.put(CborItem.UInt(OUTPUT_DESCRIPTORS_KEY), array)

        return map
    }

    companion object {
        const val MASTER_FINGERPRINT_KEY = 1
        const val OUTPUT_DESCRIPTORS_KEY = 2

        fun fromCbor(cbor: CborItem): CryptoAccount {
            val fields = cbor.toFields("account", OUTPUT_DESCRIPTORS_KEY, RegistryType.CRYPTO_ACCOUNT)
            val masterFingerprint = fields[MASTER_FINGERPRINT_KEY]?.asFingerprint("account master fingerprint")
            val descriptors = fields[OUTPUT_DESCRIPTORS_KEY]?.asItems("account output descriptors")

            requireNotNull(masterFingerprint) { "Missing master fingerprint" }
            requireNotNull(descriptors) { "Missing output descriptors" }
            return CryptoAccount(masterFingerprint, descriptors.map { CryptoOutput.fromCbor(it) })
        }
    }
}
