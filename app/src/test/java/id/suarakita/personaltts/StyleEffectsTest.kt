package id.suarakita.personaltts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class StyleEffectsTest {
    private val styles = parseStyles(DEFAULT_STYLES)

    @Test fun parsesTags() = assertEquals(
        listOf("normal" to "Halo", "bisik" to "ini rahasia", "normal" to "Sudah"),
        parseStyled("Halo [bisik] ini rahasia [/berbisik] Sudah", styles)
    )

    @Test fun unknownTagStaysText() = assertEquals(listOf("normal" to "a [musik] b"), parseStyled("a [musik] b", styles))

    @Test fun stripsKnownTagsOnly() = assertEquals("a   b [musik]", stripStyleTags("a [teriak] b [musik]", styles).replace("  ", "  "))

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

    @Test fun parsesStyleText() {
        val parsed = parseStyles("# catatan\nseram: rate=0,9 effect=whisper smooth=99 volume=9\nhantu = seram")
        assertEquals(0.9f, parsed.getValue("seram").rate, 1e-6f)
        assertEquals(Effect.WHISPER, parsed.getValue("seram").effect)
        assertEquals(20, parsed.getValue("seram").smooth)
        assertEquals(1.5f, parsed.getValue("seram").volume, 1e-6f)
        assertTrue(parsed.getValue("hantu") === parsed.getValue("seram"))
    }

    @Test fun styleNamesSkipAliases() = assertEquals(
        listOf("pelan", "cepat", "lembut", "seram", "berbisik", "teriak", "bimo", "danu", "dimas", "maya", "sita", "arba"),
        styleNames(DEFAULT_STYLES)
    )

    @Test fun semitoneBecomesPitchFactor() =
        assertEquals(Math.pow(2.0, -1.5 / 12).toFloat(), parseStyles(DEFAULT_STYLES).getValue("bimo").pitch, 1e-4f)

    @Test fun lowpassAttenuatesHighFrequencies() {
        val rate = 22050
        val high = FloatArray(4000) { sin(2 * PI * 8000 * it / rate).toFloat() }
        val out = applyStyle(high, Style(lowpass = 3000f), 1f, rate)
        assertTrue(out.takeLast(1000).maxOf { abs(it) } < 0.3f)
    }

    @Test fun combineMultipliesAndKeepsEffect() {
        val merged = combine(Style(pitch = 0.9f, lowpass = 5500f), Style(rate = 0.8f, effect = Effect.WHISPER, smooth = 8))
        assertEquals(0.8f, merged.rate, 1e-6f)
        assertEquals(0.9f, merged.pitch, 1e-6f)
        assertEquals(Effect.WHISPER, merged.effect)
        assertEquals(5500f, merged.lowpass, 1e-6f)
    }

    @Test fun resampleShortens() = assertEquals(500, resample(FloatArray(1000), 2f).size)
}
