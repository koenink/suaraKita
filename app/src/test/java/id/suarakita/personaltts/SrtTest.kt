package id.suarakita.personaltts

import org.junit.Assert.assertEquals
import org.junit.Test

class SrtTest {
    @Test fun formatsTime() = assertEquals("01:01:01,500", srtTime(3661.5))

    @Test fun buildsCues() = assertEquals(
        "1\n00:00:00,000 --> 00:00:01,000\nHalo\n\n2\n00:00:01,500 --> 00:00:02,000\nApa kabar\n",
        buildSrt(listOf(Triple(0, 22050, "Halo"), Triple(33075, 44100, "Apa kabar")), 22050)
    )
}
