// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.model

/*
 * The other recognition models of the pinned TinyASR commit (GPL-3.0-or-later, like the library). Sizes and SHA-256
 * values were computed from the files of that commit (the .gz verified against its git blob id); the language codes
 * were read from each model with that commit's library. Regenerate all of it when the commit changes.
 */
private fun pack(id: String, size: Long, download: Long, sha256: String, vararg codes: String) = ModelPack(
    id = id,
    asr = ModelFile(name = "$id.tzf", remote = "$id.tzf.gz", sha256 = sha256, size = size, download = download),
    downloadMb = Math.round(download / 1_000_000.0).toInt(),
    langCodes = codes.toList(),
)

internal val OTHER_PACKS: List<ModelPack> = listOf(
    pack(
        "am", 41_182_851, 36_730_123,
        "a055c0c0e7b50a5ee20f1a7185f8da096138e3f6f863abac93cb2eae8f4b59e6",
        "am",
    ),
    pack(
        "ar", 47_732_701, 31_288_207,
        "9d7104277ee5cb5e6e2b66ad135ea1eea841ea43b1eb4108227e1ad47bcfaf41",
        "ar", "ar-EG", "ar-Levantine", "ar-Gulf", "ar-IQ", "ar-MA", "ar-DZ", "ar-TN", "ar-LY", "ar-SD", "ar-YE", "ar-MR",
    ),
    pack(
        "be", 41_182_431, 36_771_925,
        "9a7deed4e0a6d5e9a6c700b4f50a450fccd0866c13aebea8cd6600aca3491e40",
        "be",
    ),
    pack(
        "bg-sr-hr-bs-sl-mk", 41_178_617, 36_792_926,
        "e368b3d48c6cf6d33f7b601eda3eed32c29240ac84ee03950daedcc41e4f9eb3",
        "bg", "sr", "sr_latn", "hr", "bs", "sl", "mk",
    ),
    pack(
        "bn", 40_115_488, 35_834_382,
        "4ffebaba81f6b29ea4a17e36c7027469b582ef53bd813c640176db3418bb8d04",
        "bn",
    ),
    pack(
        "el", 40_113_843, 35_845_004,
        "1812d4438bf59356ffc03658f2a6889b59a7dec00269f3735a0c7465e55c5c6a",
        "el",
    ),
    pack(
        "en-es-it-pt", 36_923_569, 32_201_841,
        "93d31b5893148bc52012611ad0075fd84d1b51eee5b32bac8fca39fa1c8afdf3",
        "en", "es", "it", "pt",
    ),
    pack(
        "en-fa", 34_619_127, 30_111_631,
        "35464d05b0f542c898a1194fb7d5abcb99f2743760abcf4dc48934e08a0583c8",
        "en", "fa",
    ),
    pack(
        "en-km", 34_618_350, 30_127_841,
        "5ab914b9d8e694ebfbb97483e732b0988ba2921baf4d36ce65f75182ca8d92d1",
        "en", "km",
    ),
    pack(
        "fa", 40_114_515, 35_815_700,
        "a80a02ad9ebf8d07b44ab748f7117a76406dab060b4db24d919095e4aab18d8e",
        "fa",
    ),
    pack(
        "fr-de", 37_013_290, 32_274_593,
        "18d414e8063fc51930fde88790432d1072043f8a23962c494371471d3cdbb4dc",
        "fr", "de",
    ),
    pack(
        "gu-bn-pa-si-or-as", 42_788_832, 38_290_793,
        "51e11a0bd0b8f4d5ca1f5fd30211fb9f5f06e9de6a19a7a14af079e7c96bbab1",
        "gu", "bn", "pa", "si", "or", "as",
    ),
    pack(
        "he", 42_249_722, 37_799_563,
        "5e31c234cc34fa53237b0064ddf077f2d82379948b7897390817b63c9e6e02bf",
        "he",
    ),
    pack(
        "hi-mr-ur", 42_916_681, 31_845_599,
        "8b936c34c4aa1857425c016e5e304db87419129d3509835fd539ade5ddd4a133",
        "hi", "hi-Deva", "mr", "mr-Deva", "ur",
    ),
    pack(
        "hu-fi-et", 42_240_304, 37_774_766,
        "0195c174615b8ebf537631b4d7e701afccb4267fbca371d0db6b58ab89790566",
        "hu", "fi", "et",
    ),
    pack(
        "id-ms", 37_020_915, 31_307_751,
        "6cf71c6dff66da4e56b82cba4aa1b2042674cd3da3ba599e84e9fdf9b3533b3b",
        "id", "ms",
    ),
    pack(
        "ja", 43_302_166, 38_764_152,
        "a26b9d0a81371d26fd8bb53feff6488051496d9843da86a74f5838dc560b6da8",
        "ja", "ja-Hira", "ja-Kana",
    ),
    pack(
        "ka-hy", 41_183_471, 36_813_389,
        "597b4283e5d0656afa6442e6e01d080370b4706e089fc518c429cc75a971d2df",
        "ka", "hy",
    ),
    pack(
        "kk-ky", 42_249_763, 37_766_871,
        "10a4794ec58ad81a25be9e41e15c06f7a0e8fb567091730cdf69309a50a094fd",
        "kk", "ky",
    ),
    pack(
        "ko", 42_241_406, 37_771_646,
        "e35c44fd5da9f41daed7a7a2f18ef5cf3c00946a828de698258a28dce367dc4b",
        "ko",
    ),
    pack(
        "ku", 41_178_347, 36_787_172,
        "0c0a05fb7876b20ebe3abbe58ccddf56f2294561bd75ee175e4a8939f26d20ca",
        "ku-Kurmanji", "ku-Sorani",
    ),
    pack(
        "lt-lv", 41_175_992, 36_807_639,
        "6b9cd898258b9e7eef85879e0b41a2af56e91ca6975aa5a570ef3e5f3b388148",
        "lt", "lv",
    ),
    pack(
        "mn", 41_184_009, 36_715_471,
        "499b413f1e53cedb90c535c62ed024622130e67bfe0762fcf4b8a075b583d32d",
        "mn",
    ),
    pack(
        "my", 40_117_529, 35_838_550,
        "98a6517d220300f8fe9ff2a40b54097a0157149f2efbdf3bc453377b4c65ea09",
        "my",
    ),
    pack(
        "nl-sv-no-da-is-af", 42_774_575, 38_278_216,
        "e1e95c3cee91f2c3f812ef772588260b91312858924b791976af831baa1604be",
        "nl", "sv", "no-Bokmål", "no-Nynorsk", "da", "is", "af",
    ),
    pack(
        "pl-cs-sk", 39_697_123, 31_813_790,
        "85fe86f3c4dd21c290d8e564def1b3c0b45c92590a39f17baf3205d16189ca84",
        "pl", "cs", "sk",
    ),
    pack(
        "ro-sq", 41_175_750, 36_809_390,
        "4e87e1938a0ec5c6e709c9e8188cb206e70c85abaa02097ce4ea2d7e6da335bf",
        "ro", "sq",
    ),
    pack(
        "ta-te-kn-ml", 43_324_246, 38_749_394,
        "f00f25e36f8c93b2fa5dc013551082da6084efc23154eab9f60aaf35500659e4",
        "ta", "te", "kn", "ml",
    ),
    pack(
        "tg", 41_182_427, 36_742_404,
        "1b08f1e609a6d5f92e7f1e38ef9177318736edba49846278df07078a0ae0fd21",
        "tg",
    ),
    pack(
        "th-lo", 41_183_271, 36_804_890,
        "2d80ed75a6ac3e7e7bf7a584f8ec3c879e82f100e5d0a5559147623e1764a42e",
        "th", "lo",
    ),
    pack(
        "tk", 41_178_490, 36_778_359,
        "949368e54cf9627e7efb169359b4efbc371a05f72db30a0065d5cb939d579fac",
        "tk",
    ),
    pack(
        "tr-az", 37_020_527, 31_313_514,
        "7026d94521e77c9a85daa14a24a5b255cb27fce9455de2bb4d1c92a3ff2cd3e6",
        "tr", "az",
    ),
    pack(
        "tt-ba", 42_248_672, 37_754_690,
        "ec7282b816c9a8f2086b3ca97ee88a585f14b576c27fed3679b79039700b326c",
        "tt", "ba",
    ),
    pack(
        "vi", 41_179_177, 36_794_081,
        "6c4f2ad58ad6444bae8c636c98d0ed6ef8305f266bac5769d948dcb366ade31f",
        "vi",
    ),
    pack(
        "yue", 44_359_429, 39_728_127,
        "a1976fee77ded43003a17bfd6c77645b264c79b3d09543e2bb07d26fa648132c",
        "yue",
    ),
    pack(
        "zh", 49_852_403, 37_248_441,
        "77e634e6b16298862169df056b9f279dc9d4fd13f982eccc4f690c86a35e1bdd",
        "zh-Hans", "zh-Hant",
    ),
)
