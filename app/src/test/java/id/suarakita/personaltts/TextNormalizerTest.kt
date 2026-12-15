package id.suarakita.personaltts

import org.junit.Assert.assertEquals
import org.junit.Test

class TextNormalizerTest {
    private fun read(text: String) = normalizeText(text, parseDictionary(DEFAULT_DICTIONARY))

    @Test fun money() = assertEquals(
        "Harga sepuluh ribu rupiah, diskon dua puluh lima persen.",
        read("Harga Rp10.000, diskon 25%.")
    )

    @Test fun millions() = assertEquals("satu koma lima juta rupiah", read("Rp1,5 juta"))

    @Test fun abbreviations() = assertEquals(
        "dokter Ana di Jalan Mawar nomor lima dan lain-lain. Lalu",
        read("dr. Ana di Jl. Mawar No. 5 dll. Lalu")
    )

    @Test fun numbers() = assertEquals(
        "ketiga, tiga koma lima kilogram, nol delapan satu dua",
        read("ke-3, 3,5 kg, 0812")
    )

    @Test fun timeAndRange() = assertEquals(
        "jam delapan tiga puluh, sepuluh sampai dua puluh",
        read("jam 08.30, 10-20")
    )

    @Test fun dictionaryWholeWordsOnly() = assertEquals("toko onlain, onlineshop", read("toko Online, onlineshop"))
}
