package com.gorunjinian.bcur.registry

import com.gorunjinian.bcur.CborItem

/**
 * BCR-2020-006: BIP39 mnemonic words (CBOR tag 301).
 */
class CryptoBip39(
    val words: List<String>,
    val language: String? = null
) : RegistryItem() {

    override val registryType: RegistryType get() = RegistryType.CRYPTO_BIP39

    override fun toCbor(): CborItem {
        val map = CborItem.Map()
        val wordsArray = CborItem.Array()
        for (word in words) {
            wordsArray.items.add(CborItem.Text(word))
        }
        map.put(CborItem.UInt(WORDS_KEY), wordsArray)
        if (language != null) {
            map.put(CborItem.UInt(LANG_KEY), CborItem.Text(language))
        }
        return map
    }

    companion object {
        const val WORDS_KEY = 1
        const val LANG_KEY = 2

        fun fromCbor(item: CborItem): CryptoBip39 {
            val fields = item.toFields("BIP39 words", LANG_KEY, RegistryType.CRYPTO_BIP39)
            val words = fields[WORDS_KEY]?.asItems("BIP39 word list")?.map { it.asText("BIP39 word") }
            val language = fields[LANG_KEY]?.asText("BIP39 language")

            require(!words.isNullOrEmpty()) { "No BIP39 words" }
            return CryptoBip39(words, language)
        }
    }
}
