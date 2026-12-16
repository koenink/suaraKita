package id.suarakita.personaltts

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

internal enum class Effect { NONE, WHISPER, SHOUT }

/**
 * Omar/Nina have a single speaking style, so styles are approximated: model
 * settings (speed, variation) plus simple audio effects after synthesis.
 * Styles are defined in text (see DEFAULT_STYLES) so they can be edited in the app.
 */
internal class Style(
    val rate: Float = 1f,
    val volume: Float = 1f,
    val pitch: Float = 1f,
    val noise: Float? = null,
    val noiseW: Float? = null,
    val effect: Effect = Effect.NONE,
    val smooth: Int = 3,
    val drive: Float = 1.8f,
    val lowpass: Float = 0f,
    val presence: Float = 0f,
    val presenceGain: Float = 0.25f
)

internal const val DEFAULT_STYLES = """# Satu baris satu gaya. Tanda # = catatan.
# nama: rate=1 volume=1 pitch=1 semitone=0 noise=0.667 noiseW=0.8 effect=none|whisper|shout smooth=3 drive=1.8 lowpass=5500 presence=3500 presencegain=0.25
# alias: nama2 = nama
pelan: rate=0.8 volume=0.85
cepat: rate=1.25
lembut: rate=0.8 volume=0.5 noise=0.4 noiseW=0.5
seram: rate=0.85 volume=0.8 noise=0.4 effect=whisper smooth=3
berbisik: rate=0.85 volume=0.5 noise=0.4 effect=whisper smooth=8
teriak: rate=1.1 pitch=1.12 noise=0.5 effect=shout drive=1.8
# Karakter dari resep ArboTTS, dibuat untuk suara pria (mis. Omar):
bimo: semitone=-1.5 lowpass=5500
danu: semitone=-0.7 lowpass=6000
dimas: semitone=1.0
maya: semitone=-1.4 lowpass=5500
sita: semitone=1.2 presence=3500 presencegain=0.25
arba: semitone=-0.8 presence=3500 presencegain=0.25
asmr = lembut
bisik = berbisik
keras = teriak"""

private val TAG = Regex("\\[(/?)([A-Za-z][A-Za-z0-9_-]*)\\]")

/** Parses the editable style text. "normal" always exists. Values are clamped to safe ranges. */
internal fun parseStyles(text: String): Map<String, Style> {
    val styles = linkedMapOf("normal" to Style())
    val aliases = mutableMapOf<String, String>()
    for (raw in text.lines()) {
        val line = raw.substringBefore('#').trim()
        if (line.isEmpty()) continue
        if (':' in line) {
            val name = line.substringBefore(':').trim().lowercase()
            if (name.isEmpty() || name == "normal") continue
            val args = line.substringAfter(':').trim().split(Regex("\\s+")).filter { '=' in it }
                .associate { it.substringBefore('=').lowercase() to it.substringAfter('=') }
            fun number(key: String) = args[key]?.replace(',', '.')?.toFloatOrNull()
            styles[name] = Style(
                rate = (number("rate") ?: 1f).coerceIn(0.4f, 2.5f),
                volume = (number("volume") ?: 1f).coerceIn(0.05f, 1.5f),
                pitch = ((number("pitch") ?: 1f) * 2f.pow((number("semitone") ?: 0f) / 12f)).coerceIn(0.7f, 1.5f),
                noise = number("noise")?.coerceIn(0.05f, 1.2f),
                noiseW = number("noisew")?.coerceIn(0.05f, 1.2f),
                effect = when (args["effect"]?.lowercase()) { "whisper" -> Effect.WHISPER; "shout" -> Effect.SHOUT; else -> Effect.NONE },
                smooth = (number("smooth") ?: 3f).toInt().coerceIn(1, 20),
                drive = (number("drive") ?: 1.8f).coerceIn(0.5f, 6f),
                lowpass = (number("lowpass") ?: 0f).coerceIn(0f, 20000f),
                presence = (number("presence") ?: 0f).coerceIn(0f, 20000f),
                presenceGain = (number("presencegain") ?: 0.25f).coerceIn(0f, 2f)
            )
        } else if ('=' in line) {
            aliases[line.substringBefore('=').trim().lowercase()] = line.substringAfter('=').trim().lowercase()
        }
    }
    for ((alias, target) in aliases) styles[target]?.let { styles.putIfAbsent(alias, it) }
    return styles
}

/** Names of the styles that have their own definition line (no aliases), for the insert buttons. */
internal fun styleNames(text: String): List<String> = text.lines()
    .map { it.substringBefore('#') }
    .filter { ':' in it }
    .map { it.substringBefore(':').trim().lowercase() }
    .filter { it.isNotEmpty() }
    .distinct()

/** "[seram] halo [/seram] apa kabar" -> (seram, halo), (normal, apa kabar). Unknown tags stay as text. */
internal fun parseStyled(input: String, styles: Map<String, Style>): List<Pair<String, String>> {
    val result = mutableListOf<Pair<String, String>>()
    var style = "normal"
    var last = 0
    fun add(text: String) { if (text.any { it.isLetterOrDigit() }) result.add(style to text.trim()) }
    for (match in TAG.findAll(input)) {
        val name = match.groupValues[2].lowercase()
        if (name !in styles) continue
        add(input.substring(last, match.range.first))
        style = if (match.groupValues[1] == "/" || name == "normal") "normal" else name
        last = match.range.last + 1
    }
    add(input.substring(last))
    return result
}

/** For the Android system voice, which cannot do styles. */
internal fun stripStyleTags(input: String, styles: Map<String, Style>): String =
    TAG.replace(input) { if (it.groupValues[2].lowercase() in styles) " " else it.value }

private fun rms(x: FloatArray): Float = sqrt(x.fold(0.0) { acc, v -> acc + v * v } .toFloat() / max(1, x.size))

/** A base style (character) plus a tag style on top: speeds and pitches multiply, the tag's effect wins. */
internal fun combine(base: Style, tag: Style): Style {
    val effect = tag.effect != Effect.NONE
    return Style(
        rate = base.rate * tag.rate, volume = base.volume * tag.volume, pitch = base.pitch * tag.pitch,
        noise = tag.noise ?: base.noise, noiseW = tag.noiseW ?: base.noiseW,
        effect = if (effect) tag.effect else base.effect,
        smooth = if (effect) tag.smooth else base.smooth,
        drive = if (effect) tag.drive else base.drive,
        lowpass = if (tag.lowpass > 0f) tag.lowpass else base.lowpass,
        presence = if (tag.presence > 0f) tag.presence else base.presence,
        presenceGain = if (tag.presence > 0f) tag.presenceGain else base.presenceGain
    )
}

internal fun applyStyle(samples: FloatArray, style: Style, pitch: Float = style.pitch, sampleRate: Int = 22050): FloatArray {
    var x = if (pitch != 1f) resample(samples, pitch) else samples
    x = when (style.effect) {
        Effect.WHISPER -> whisper(x, style.smooth)
        Effect.SHOUT -> shout(x, style.drive)
        Effect.NONE -> x
    }
    if (style.lowpass > 0f) x = biquad(x, true, style.lowpass, sampleRate)
    if (style.presence > 0f) {
        val high = biquad(x, false, style.presence, sampleRate)
        x = FloatArray(x.size) { x[it] + high[it] * style.presenceGain }
    }
    for (i in x.indices) x[i] *= style.volume
    return x
}

/** Second-order Butterworth low-pass or high-pass. */
internal fun biquad(x: FloatArray, lowPass: Boolean, cutoff: Float, sampleRate: Int): FloatArray {
    if (cutoff <= 0f || cutoff >= sampleRate / 2f) return x
    val w0 = 2.0 * PI * cutoff / sampleRate
    val c = cos(w0)
    val alpha = sin(w0) / (2.0 * 0.70710678)
    val a0 = 1 + alpha
    val b0 = (if (lowPass) 1 - c else 1 + c) / 2 / a0
    val b1 = (if (lowPass) 1 - c else -(1 + c)) / a0
    val a1 = -2 * c / a0
    val a2 = (1 - alpha) / a0
    val y = FloatArray(x.size)
    var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
    for (i in x.indices) {
        val xi = x[i].toDouble()
        val yi = b0 * xi + b1 * x1 + b0 * x2 - a1 * y1 - a2 * y2
        x2 = x1; x1 = xi; y2 = y1; y1 = yi
        y[i] = yi.toFloat()
    }
    return y
}

/** Plays faster by [factor]: higher pitch, shorter. The engine compensates with lengthScale. */
internal fun resample(x: FloatArray, factor: Float): FloatArray {
    val out = FloatArray((x.size / factor).toInt())
    for (i in out.indices) {
        val pos = i * factor
        val index = pos.toInt()
        val frac = pos - index
        val next = if (index + 1 < x.size) x[index + 1] else x[index]
        out[i] = x[index] * (1 - frac) + next * frac
    }
    return out
}

/** Brighter, compressed and loud. */
internal fun shout(x: FloatArray, drive: Float = 1.8f): FloatArray {
    val y = FloatArray(x.size) { x[it] - 0.5f * (if (it > 0) x[it - 1] else 0f) }
    val peak = y.maxOfOrNull { abs(it) } ?: 0f
    if (peak == 0f) return y
    val norm = tanh(drive)
    for (i in y.indices) y[i] = tanh(drive * y[i] / peak) / norm * 0.95f
    return y
}

/**
 * Keeps the spectral envelope (the vowels and consonants) of each frame but replaces
 * the phase with random noise, so there is no pitch: a whisper.
 */
internal fun whisper(x: FloatArray, radius: Int = 3): FloatArray {
    if (x.isEmpty()) return x
    val n = 512
    val hop = 128
    val half = n / 2
    val window = FloatArray(n) { (0.5 - 0.5 * cos(2 * PI * it / n)).toFloat() }
    val out = FloatArray(x.size + n)
    val norm = FloatArray(x.size + n)
    val random = java.util.Random(1)
    val re = FloatArray(n)
    val im = FloatArray(n)
    val mag = FloatArray(half + 1)
    var start = 0
    while (start < x.size) {
        for (i in 0 until n) {
            re[i] = if (start + i < x.size) x[start + i] * window[i] else 0f
            im[i] = 0f
        }
        fft(re, im, false)
        for (k in 0..half) mag[k] = sqrt(re[k] * re[k] + im[k] * im[k])
        for (k in 0..half) {
            var sum = 0f
            val from = max(0, k - radius)
            val to = minOf(half, k + radius)
            for (j in from..to) sum += mag[j]
            val smooth = sum / (to - from + 1)
            val phase = if (k == 0 || k == half) 0.0 else random.nextDouble() * 2 * PI
            re[k] = (smooth * cos(phase)).toFloat()
            im[k] = (smooth * sin(phase)).toFloat()
        }
        for (k in 1 until half) { re[n - k] = re[k]; im[n - k] = -im[k] }
        fft(re, im, true)
        for (i in 0 until n) { out[start + i] += re[i] * window[i]; norm[start + i] += window[i] * window[i] }
        start += hop
    }
    val y = FloatArray(x.size) { out[it] / max(norm[it], 1e-3f) }
    val gain = rms(x) * 0.9f / max(rms(y), 1e-6f)
    var peak = 0f
    for (i in y.indices) { y[i] *= gain; peak = max(peak, abs(y[i])) }
    if (peak > 0.95f) for (i in y.indices) y[i] *= 0.95f / peak
    return y
}

internal fun fft(re: FloatArray, im: FloatArray, inverse: Boolean) {
    val n = re.size
    var j = 0
    for (i in 1 until n) {
        var bit = n shr 1
        while ((j and bit) != 0) { j = j xor bit; bit = bit shr 1 }
        j = j xor bit
        if (i < j) {
            val tr = re[i]; re[i] = re[j]; re[j] = tr
            val ti = im[i]; im[i] = im[j]; im[j] = ti
        }
    }
    var len = 2
    while (len <= n) {
        val angle = 2 * PI / len * (if (inverse) 1 else -1)
        val wr = cos(angle)
        val wi = sin(angle)
        for (i in 0 until n step len) {
            var cr = 1.0
            var ci = 0.0
            for (k in 0 until len / 2) {
                val a = i + k
                val b = a + len / 2
                val vr = (re[b] * cr - im[b] * ci).toFloat()
                val vi = (re[b] * ci + im[b] * cr).toFloat()
                re[b] = re[a] - vr; im[b] = im[a] - vi
                re[a] += vr; im[a] += vi
                val next = cr * wr - ci * wi
                ci = cr * wi + ci * wr
                cr = next
            }
        }
        len = len shl 1
    }
    if (inverse) for (i in 0 until n) { re[i] /= n; im[i] /= n }
}
