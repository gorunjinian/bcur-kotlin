package com.gorunjinian.bcur.registry

import com.gorunjinian.bcur.CborItem
import com.gorunjinian.bcur.TestUtils
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The test vectors published with the BCR papers. The decoders refuse what they do not understand,
 * so these pin down that they do understand what the specifications describe, and that the encoders
 * write the same bytes back.
 */
class SpecVectorsTest {

    private fun assertRoundTrip(hex: String, fromCbor: (CborItem) -> RegistryItem): RegistryItem {
        val item = fromCbor(CborItem.decode(TestUtils.hexToBytes(hex)))
        assertEquals(hex, TestUtils.bytesToHex(item.toCbor().encode()))
        return item
    }

    /** BCR-2020-010 */
    @Test
    fun cryptoOutputVectors() {
        val scripts = OUTPUTS.map { hex ->
            val output = assertRoundTrip(hex) { CryptoOutput.fromCbor(it) } as CryptoOutput
            output.scriptExpressions.joinToString(" ") { it.expression }
        }
        assertEquals(listOf("pkh", "sh wpkh", "sh multi", "pkh", "wsh multi"), scripts)
    }

    /** BCR-2020-015: each output is wrapped in tag 308, outside its script expressions */
    @Test
    fun cryptoAccountVector() {
        val account = assertRoundTrip(ACCOUNT) { CryptoAccount.fromCbor(it) } as CryptoAccount
        assertEquals(
            listOf("pkh", "sh wpkh", "wpkh", "sh cosigner", "sh wsh cosigner", "wsh cosigner", "tr"),
            account.outputDescriptors.map { output -> output.scriptExpressions.joinToString(" ") { it.expression } }
        )
    }

    /** BCR-2020-007 */
    @Test
    fun hdKeyVectors() {
        HD_KEYS.forEach { hex -> assertRoundTrip(hex) { URHDKey.fromCbor(it) } }
    }

    /** BCR-2020-006 */
    @Test
    fun seedVector() {
        assertRoundTrip(SEED) { URSeed.fromCbor(it) }
    }

    /** BCR-2023-010. The paper shows these with their own tag on the outside. */
    @Test
    fun outputDescriptorVectors() {
        for (hex in OUTPUT_DESCRIPTORS) {
            val descriptor = UROutputDescriptor.fromCbor(CborItem.decode(TestUtils.hexToBytes(hex)))
            val tagged = descriptor.toCbor().tagged(RegistryType.OUTPUT_DESCRIPTOR.tag!!.toULong())
            // URAddress writes its coin info untagged, as hummingbird does; the paper has tag 40305 on it
            val expected = if (descriptor.keys?.first() is URAddress) hex.replace("d99d71", "") else hex
            assertEquals(expected, TestUtils.bytesToHex(tagged.encode()))
        }
    }

    /** BCR-2023-019 */
    @Test
    fun accountDescriptorVector() {
        val account = assertRoundTrip(ACCOUNT_DESCRIPTOR) { URAccountDescriptor.fromCbor(it) } as URAccountDescriptor
        assertEquals(7, account.outputDescriptors.size)
    }

    private companion object {
        val OUTPUTS = listOf(
            "d90193d90132a103582102c6047f9441ed7d6d3045406e95c07cd85c778e4b8cef3ca7abac09b95c709ee5",
            "d90190d90194d90132a103582103fff97bd5755eeea420453a14355235d382f6472f8568a18b2f057a1460297556",
            "d90190d90196a201020282d90132a1035821022f01e5e15cca351daff3843fb70f3c2f0a1bdd05e5af888a67784ef3e10a2a" +
            "01d90132a103582103acd484e2f0c7f65309ad178a9f559abde09796974c57e714c35f110dfc27ccbe",
            "d90193d9012fa503582102d2b36900396c9282fa14628566582f206a5dd0bcc8d5e892611806cafb0301f004582063780703" +
            "0d55d01f9a0cb3a7839515d796bd07706386a6eddf06cc29a65a0e2906d90130a30186182cf500f500f5021ad34db33f0304" +
            "07d90130a1018401f480f4081a78412e3a",
            "d90191d90196a201010282d9012fa403582103cbcaa9c98c877a26977d00825c956a238e8dddfbd322cce4f74b0b5bd6ace4" +
            "a704582060499f801b896d83179a4374aeb7822aaeaceaa0db1f85ee3e904c4defbd968906d90130a20180030007d90130a1" +
            "018601f400f480f4d9012fa403582102fc9e5af0ac8d9b3cecfe2a888e2117ba3d089d8585886c9c826b6b22a98d12ea0458" +
            "20f0909affaa7ee7abe5dd4e100598d4dc53cd709d5a5c2cac40e7412f232f7c9c06d90130a2018200f4021abd16bee507d9" +
            "0130a1018600f400f480f4"
        )

        const val ACCOUNT =
            "a2011a37b5eed40287d90134d90193d9012fa403582103eb3e2863911826374de86c231a4b76f0b89dfa174afb78d7f47819" +
            "9884d9dd320458206456a5df2db0f6d9af72b2a1af4b25f45200ed6fcc29c3440b311d4796b70b5b06d90130a20186182cf5" +
            "00f500f5021a37b5eed4081a99f9cdf7d90134d90190d90194d9012fa403582102c7e4823730f6ee2cf864e2c352060a88e6" +
            "0b51a84e89e4c8c75ec22590ad6b690458209d2f86043276f9251a4a4f577166a5abeb16b6ec61e226b5b8fa11038bfda42d" +
            "06d90130a201861831f500f500f5021a37b5eed4081aa80f7cdbd90134d90194d9012fa403582103fd433450b6924b4f7efd" +
            "d5d1ed017d364be95ab2b592dc8bddb3b00c1c24f63f04582072ede7334d5acf91c6fda622c205199c595a31f9218ed30792" +
            "d301d5ee9e3a8806d90130a201861854f500f500f5021a37b5eed4081a0d5de1d7d90134d90190d9019ad9012fa403582103" +
            "5ccd58b63a2cdc23d0812710603592e7457573211880cb59b1ef012e168e059a04582088d3299b448f87215d96b0c226235a" +
            "fc027f9e7dc700284f3e912a34daeb1a2306d90130a20182182df5021a37b5eed4081a37b5eed4d90134d90190d90191d901" +
            "9ad9012fa4035821032c78ebfcabdac6d735a0820ef8732f2821b4fb84cd5d6b26526938f90c0507110458207953efe16a73" +
            "e5d3f9f2d4c6e49bd88e22093bbd85be5a7e862a4b98a16e0ab606d90130a201881830f500f500f501f5021a37b5eed4081a" +
            "59b69b2ad90134d90191d9019ad9012fa40358210260563ee80c26844621b06b74070baf0e23fb76ce439d0237e87502ebbd" +
            "3ca3460458202fa0e41c9dc43dc4518659bfcef935ba8101b57dbc0812805dd983bc1d34b81306d90130a201881830f500f5" +
            "00f502f5021a37b5eed4081a59b69b2ad90134d90199d9012fa403582102bbb97cf9efa176b738efd6ee1d4d0fa391a97339" +
            "4fbc16e4c5e78e536cd14d2d0458204b4693e1f794206ed1355b838da24949a92b63d02e58910bf3bd3d9c242281e606d901" +
            "30a201861856f500f500f5021a37b5eed4081acec7070c"

        val HD_KEYS = listOf(
            "a301f503582100e8f32e723decf4051aefac8e2c93c9c5b214313817cdb01a1494b917c8436b35045820873dff81c02f5256" +
            "23fd1fe5167eac3a55a049de3d314bb42ee227ffed37d508",
            "a5035821026fe2355745bb2db3630bbc80ef5d58951c963c841f54170ba6e5c12be7fc12a6045820ced155c7245625588179" +
            "3514edc5bd9447e7f74abb88c6d6b6480fd016ee8c8505d99d71a1020106d99d70a1018a182cf501f501f500f401f4081ae9" +
            "181cf3"
        )

        const val SEED =
            "a20150c7098580125e2ab0981253468b2dbc5202d8641947da"

        val OUTPUT_DESCRIPTORS = listOf(
            "d99d74a20166706b284030290281d99d72a103582103e220e776d811c44075a4a260734445c8967865f5357ba98ead3bc6a6" +
            "552c36f2",
            "d99d74a2016861646472284030290281d99d73a301d99d71a10201020203544efd3ded47d967e4122982422c9d84db605039" +
            "72",
            "d99d74a20167706b68284030290281d99d72a202f5035820347c4acb73f7bf2268b958230e215986eda87a984959c4ddbd4d" +
            "62c07de6310e",
            "d99d74a301781c77736828736f727465646d756c746928322c40302c40312c403229290283d99d6fa5035821021c0b479ecf" +
            "6e67713ddf0c43b634592f51c037b6f951fb1dc6361a98b1e5735e0458206b3a4cfb6a45f6305efe6e0e976b5d26ba27f7c3" +
            "44d7fc7abef7be2d06d52dfd06d99d70a201881830f500f500f502f5021adc56727607d99d70a101838400f401f480f4081a" +
            "18f8c2e7d99d6fa50358210397fcf2274abd243d42d42d3c248608c6d1935efca46138afef43af08e9712896045820c887c7" +
            "2d9d8ac29cddd5b2b060e8b0239039a149c784abe6079e24445db4aa8a06d99d70a201881830f500f500f502f5021af245ae" +
            "3807d99d70a101838400f401f480f4081a221eb5a0d99d6fa5035821028342f5f7773f6fab374e1c2d3ccdba26bc0933fc4f" +
            "63828b662b4357e4cc37910458205afed56d755c088320ec9bc6acd84d33737b580083759e0a0ff8f26e429e0b7706d99d70" +
            "a201881830f500f500f502f5021ac5d8729707d99d70a101838400f401f480f4081a1c0ae906036f5361746f736869277320" +
            "5374617368"
        )

        const val ACCOUNT_DESCRIPTOR =
            "a2011a37b5eed40287d99d74a20167706b68284030290281d99d6fa403582103eb3e2863911826374de86c231a4b76f0b89d" +
            "fa174afb78d7f478199884d9dd320458206456a5df2db0f6d9af72b2a1af4b25f45200ed6fcc29c3440b311d4796b70b5b06" +
            "d99d70a20186182cf500f500f5021a37b5eed4081a99f9cdf7d99d74a2016c73682877706b6828403029290281d99d6fa403" +
            "582102c7e4823730f6ee2cf864e2c352060a88e60b51a84e89e4c8c75ec22590ad6b690458209d2f86043276f9251a4a4f57" +
            "7166a5abeb16b6ec61e226b5b8fa11038bfda42d06d99d70a201861831f500f500f5021a37b5eed4081aa80f7cdbd99d74a2" +
            "016877706b68284030290281d99d6fa403582103fd433450b6924b4f7efdd5d1ed017d364be95ab2b592dc8bddb3b00c1c24" +
            "f63f04582072ede7334d5acf91c6fda622c205199c595a31f9218ed30792d301d5ee9e3a8806d99d70a201861854f500f500" +
            "f5021a37b5eed4081a0d5de1d7d99d74a20170736828636f7369676e657228403029290281d99d6fa4035821035ccd58b63a" +
            "2cdc23d0812710603592e7457573211880cb59b1ef012e168e059a04582088d3299b448f87215d96b0c226235afc027f9e7d" +
            "c700284f3e912a34daeb1a2306d99d70a20182182df5021a37b5eed4081a37b5eed4d99d74a2017573682877736828636f73" +
            "69676e65722840302929290281d99d6fa4035821032c78ebfcabdac6d735a0820ef8732f2821b4fb84cd5d6b26526938f90c" +
            "0507110458207953efe16a73e5d3f9f2d4c6e49bd88e22093bbd85be5a7e862a4b98a16e0ab606d99d70a201881830f500f5" +
            "00f501f5021a37b5eed4081a59b69b2ad99d74a2017177736828636f7369676e657228403029290281d99d6fa40358210260" +
            "563ee80c26844621b06b74070baf0e23fb76ce439d0237e87502ebbd3ca3460458202fa0e41c9dc43dc4518659bfcef935ba" +
            "8101b57dbc0812805dd983bc1d34b81306d99d70a201881830f500f500f502f5021a37b5eed4081a59b69b2ad99d74a20166" +
            "7472284030290281d99d6fa403582102bbb97cf9efa176b738efd6ee1d4d0fa391a973394fbc16e4c5e78e536cd14d2d0458" +
            "204b4693e1f794206ed1355b838da24949a92b63d02e58910bf3bd3d9c242281e606d99d70a201861856f500f500f5021a37" +
            "b5eed4081acec7070c"
    }
}
