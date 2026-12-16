package id.suarakita.personaltts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptTest {
    private val sample = "VO01 — Curious, mysterious\nBagaimana jika?\n\nVO02 — Thoughtful, intriguing\nTahun 1950.\nEnam tahun kemudian."

    @Test fun parsesBlocks() {
        val blocks = parseScript(sample)
        assertEquals(2, blocks.size)
        assertEquals("VO01", blocks[0].label)
        assertEquals("Curious, mysterious", blocks[0].emotion)
        assertEquals("Bagaimana jika?", blocks[0].text)
        assertEquals("Tahun 1950.\nEnam tahun kemudian.", blocks[1].text)
    }

    @Test fun plainTextIsNotAScript() = assertTrue(parseScript("Halo semuanya. Apa kabar?").isEmpty())

    @Test fun mapsEmotionWords() {
        val map = parseEmotionMap("mysterious=lembut\nserious=pelan")
        assertEquals("lembut", styleForEmotion("Curious, mysterious", map))
        assertNull(styleForEmotion("Energetic, amazed", map))
    }
}
