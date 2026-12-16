package id.suarakita.personaltts

import org.junit.Assert.assertEquals
import org.junit.Test

/** Expected values come from the original Python implementation. */
class ParadeeFrontendTest {
    @Test fun matchesOriginalG2p() {
        assertEquals("kalaw membəli kelapa di pasar.", ParadeeFrontend.textToIpa("Kalau membeli kelapa di pasar."))
        assertEquals("pantadʒ itu indah, bukan?", ParadeeFrontend.textToIpa("Pantai itu indah, bukan?"))
        assertEquals("xusus ʃarat zaman sekaraŋ!", ParadeeFrontend.textToIpa("Khusus syarat zaman sekarang!"))
        assertEquals("baɡadʒmana dʒika suatu hari, məsin tidaʔ haɲa məndʒalankan perintah manusia.", ParadeeFrontend.textToIpa("Bagaimana jika suatu hari, mesin tidak hanya menjalankan perintah manusia."))
        assertEquals("kue dan tempe: ənaʔ səkali— bukan?", ParadeeFrontend.textToIpa("Kue dan tempe: enak sekali — bukan?"))
    }
}
