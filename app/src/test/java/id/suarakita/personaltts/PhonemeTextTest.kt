package id.suarakita.personaltts

import org.junit.Assert.assertEquals
import org.junit.Test

class PhonemeTextTest {
    @Test fun keepsPunctuation() = assertEquals(
        listOf(Clause("Halo", ","), Clause("apa kabar", "?"), Clause("Baik", "")),
        splitClauses("Halo, apa kabar? Baik")
    )

    @Test fun doesNotSplitNumbers() = assertEquals(
        listOf(Clause("Harga 10.000 naik 3,5 persen", ".")),
        splitClauses("Harga 10.000 naik 3,5 persen.")
    )

    @Test fun dropsQuotesButKeepsApostrophe() = assertEquals(
        listOf(Clause("Jum'at", ".")),
        splitClauses("\"Jum'at\"!")
    )

    @Test fun replacesRareMarks() = assertEquals(
        listOf(Clause("Ingat", ","), Clause("serius", "?"), Clause("Ya", ".")),
        splitClauses("Ingat: serius?! Ya!")
    )

    @Test fun splitsBySentence() = assertEquals(
        listOf("Halo semuanya!", "Apa kabar?", "Baik."),
        splitSentences("Halo semuanya! Apa kabar?\nBaik.")
    )

    @Test fun removesLanguageFlags() = assertEquals("faɪl", stripLanguageFlags("(en)faɪl(id)"))
}
