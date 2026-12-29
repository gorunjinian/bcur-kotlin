package com.gorunjinian.bcur.registry

import com.gorunjinian.bcur.CborItem

/**
 * BCR-2020-010: Output descriptor (CBOR tag 308).
 *
 * Contains a list of [ScriptExpression] tags wrapping a key (EC, HD, or multi).
 * Uses CBOR tag chaining: script expression tags are stacked outermost-first
 * before the key type tag and the map data.
 */
class CryptoOutput private constructor(
    val scriptExpressions: List<ScriptExpression>,
    val ecKey: CryptoECKey?,
    val hdKey: CryptoHDKey?,
    val multiKey: MultiKey?
) : RegistryItem() {

    constructor(scriptExpressions: List<ScriptExpression>, ecKey: CryptoECKey) :
            this(scriptExpressions, ecKey, null, null)

    constructor(scriptExpressions: List<ScriptExpression>, hdKey: CryptoHDKey) :
            this(scriptExpressions, null, hdKey, null)

    constructor(scriptExpressions: List<ScriptExpression>, multiKey: MultiKey) :
            this(scriptExpressions, null, null, multiKey)

    override val registryType: RegistryType get() = RegistryType.CRYPTO_OUTPUT

    override fun toCbor(): CborItem {
        // Build the inner item with its type tag
        val item: CborItem = when {
            multiKey != null -> multiKey.toCbor()
            ecKey != null -> ecKey.toCbor().apply {
                tagged(RegistryType.CRYPTO_ECKEY.tag!!.toULong())
            }
            hdKey != null -> hdKey.toCbor().apply {
                tagged(RegistryType.CRYPTO_HDKEY.tag!!.toULong())
            }
            else -> throw IllegalStateException("No key set")
        }

        // Prepend script expression tags (outermost first)
        // Current tags: e.g., [303] (from hdKey)
        // After: [sh, wpkh, 303] = script expressions outermost, key tag innermost
        val existingTags = item.tags.toList()
        item.tags.clear()
        for (expr in scriptExpressions) {
            item.tags.add(expr.tagValue.toULong())
        }
        item.tags.addAll(existingTags)

        return item
    }

    companion object {
        /** @throws IllegalArgumentException when the tags do not nest into a script around one key or multi-key */
        fun fromCbor(cbor: CborItem): CryptoOutput {
            // What is left is the script expressions, outermost first, then the key tag. A multi-key
            // has no tag of its own: multi and sortedmulti stand for it.
            val tags = withoutOutputTag(cbor.tags)
            val keyType = when (tags.lastOrNull()) {
                RegistryType.CRYPTO_HDKEY.tag!!.toULong() -> RegistryType.CRYPTO_HDKEY
                RegistryType.CRYPTO_ECKEY.tag!!.toULong() -> RegistryType.CRYPTO_ECKEY
                else -> null
            }
            val scriptTags = if (keyType == null) tags else tags.dropLast(1)
            val expressions = scriptTags.map { ScriptExpression.fromTagValue(it.toLong()) }
            for ((outer, inner) in expressions.zipWithNext()) {
                require(canContain(outer, inner)) {
                    "${outer.expression}(${inner.expression}(...)) is not a valid output, tags: ${cbor.tags}"
                }
            }

            require(cbor is CborItem.Map) { "Key in CryptoOutput must be a CBOR map" }
            val key = CborItem.Map(cbor.entries) // the same map without the tags, which are dealt with
            return when (expressions.lastOrNull()) {
                ScriptExpression.MULTISIG, ScriptExpression.SORTED_MULTISIG -> {
                    require(keyType == null) { "Single key in a multisig CryptoOutput, tags: ${cbor.tags}" }
                    CryptoOutput(expressions, MultiKey.fromCbor(key))
                }
                ScriptExpression.ADDRESS, ScriptExpression.RAW_SCRIPT ->
                    throw IllegalArgumentException("CryptoOutput without a key is not supported, tags: ${cbor.tags}")
                else -> when (keyType) {
                    RegistryType.CRYPTO_HDKEY -> CryptoOutput(expressions, CryptoHDKey.fromCbor(key))
                    RegistryType.CRYPTO_ECKEY -> CryptoOutput(expressions, CryptoECKey.fromCbor(key))
                    else -> throw IllegalArgumentException("Unknown key type in CryptoOutput, tags: ${cbor.tags}")
                }
            }
        }

        /**
         * An output inside another structure, such as an account, is wrapped in its own tag. Versions
         * up to 1.1.0 of this library wrote that tag innermost, so it is accepted there as well.
         */
        private fun withoutOutputTag(tags: List<ULong>): List<ULong> {
            val outputTag = RegistryType.CRYPTO_OUTPUT.tag!!.toULong()
            return when (outputTag) {
                tags.firstOrNull() -> tags.drop(1)
                tags.lastOrNull() -> tags.dropLast(1)
                else -> tags
            }
        }

        /** Whether [outer] may hold the script [inner]. Everything but `sh` and `wsh` holds a key. */
        private fun canContain(outer: ScriptExpression, inner: ScriptExpression): Boolean = when (inner) {
            ScriptExpression.PUBLIC_KEY, ScriptExpression.PUBLIC_KEY_HASH, ScriptExpression.MULTISIG,
            ScriptExpression.SORTED_MULTISIG, ScriptExpression.COSIGNER ->
                outer == ScriptExpression.SCRIPT_HASH || outer == ScriptExpression.WITNESS_SCRIPT_HASH
            ScriptExpression.WITNESS_SCRIPT_HASH, ScriptExpression.WITNESS_PUBLIC_KEY_HASH ->
                outer == ScriptExpression.SCRIPT_HASH
            else -> false
        }
    }
}
