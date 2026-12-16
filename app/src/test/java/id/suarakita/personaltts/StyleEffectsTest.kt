package id.suarakita.personaltts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class StyleEffectsTest {
    @Test fun parsesTags() = assertEquals(
        listOf("normal" to "Halo", "berbisik" to "ini rahasia", "normal" to "Sudah"),
        parseStyled("Halo [bisik] ini rahasia [/berbisik] Sudah")
    )

    @Test fun unknownTagStaysText() = assertEquals(listOf("normal" to "a [musik] b"), parseStyled("a [musik] b"))

    @Test fun stripsKnownTagsOnly() = assertEquals("a   b [musik]", stripStyleTags("a [teriak] b [musik]").replace("  ", "  "))

    @Test fun fftRoundTrip() {
        val re = FloatArray(64) { sin(2 * PI * 3 * it / 64).toFloat() }
        val im = FloatArray(64)
        val original = re.copyOf()
        fft(re, im, false)
        fft(re, im, true)
        for (i in re.indices) assertTrue(abs(re[i] - original[i]) < 1e-4f)
    }

    @Test fun whisperKeepsLengthAndStaysFinite() {
        val x = FloatArray(8000) { (0.5 * sin(2 * PI * 120 * it / 22050)).toFloat() }
        val y = whisper(x)
        assertEquals(x.size, y.size)
        assertTrue(y.all { it.isFinite() && abs(it) <= 0.96f })
        assertTrue(y.any { abs(it) > 0.01f })
    }

    @Test fun resampleShortens() = assertEquals(500, resample(FloatArray(1000), 2f).size)
}
