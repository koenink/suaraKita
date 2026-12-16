package id.suarakita.personaltts

import android.content.Context
import java.io.File
import java.util.concurrent.CancellationException
import kotlin.math.pow

/** End-to-end offline text -> eSpeak IPA -> Arbo token IDs -> ONNX WAV facade. */
object ArboTtsEngine {
    /**
     * Run on a worker thread. Text may contain style tags such as [berbisik] or [teriak].
     * Returns mono PCM16 WAV at the sample rate declared by the persona config.
     */
    fun synthesize(
        context: Context,
        persona: ArboModelManager.Persona,
        text: String,
        destination: File,
        noiseScale: Float = 0.667f,
        lengthScale: Float = 1.0f,
        noiseW: Float = 0.8f,
        shouldCancel: () -> Boolean = { false },
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): File {
        val dictionary = parseDictionary(PronunciationStore.load(context))
        val styles = parseStyles(StyleStore.load(context))
        val baseName = appSettings(context).getString("baseStyle", "normal") ?: "normal"
        val base = if (baseName != "normal") styles[baseName] else null
        val plan = parseStyled(text, styles).flatMap { (styleName, segment) ->
            splitSentences(normalizeText(segment, dictionary))
                .flatMap { splitTextForSpeech(it, 220) }
                .map { styleName to it }
        }
        require(plan.isNotEmpty()) { "Naskah masih kosong." }
        val pauseSeconds = appSettings(context).getFloat("pause", 0.25f)
        val volume = appSettings(context).getFloat("volume", 1.0f)
        val userPitch = 2f.pow(appSettings(context).getFloat("pitchSemi", 0f) / 12f)
        var sampleRate = 0
        val parts = ArrayList<FloatArray>()
        val cues = mutableListOf<Triple<Int, Int, String>>()
        var cursor = 0
        plan.forEachIndexed { index, (styleName, chunk) ->
            if (shouldCancel()) throw CancellationException()
            onProgress(index + 1, plan.size)
            val tagStyle = styles.getValue(styleName)
            val style = if (base != null) combine(base, tagStyle) else tagStyle
            val pitch = style.pitch * userPitch
            // The pitch factor is compensated in length: resampling shortens by that factor.
            val effectiveLength = lengthScale / style.rate * pitch
            val audio = if (persona == ArboModelManager.Persona.PARADEE) {
                val tokens = ParadeeFrontend.tokenIds(context, chunk)
                require(tokens.isNotEmpty()) { "Teks tidak menghasilkan token yang dikenal Paradee." }
                ArboOnnxSynthesizer.generateParadee(context, tokens, 1f / effectiveLength)
            } else {
                val tokenIds = EspeakNgFrontend.textToPhonemeIds(context, persona, chunk)
                ArboOnnxSynthesizer.generate(context, persona, tokenIds, style.noise ?: noiseScale, effectiveLength, style.noiseW ?: noiseW)
            }
            sampleRate = audio.sampleRate
            if (parts.isNotEmpty()) {
                val pause = FloatArray((sampleRate * pauseSeconds).toInt())
                parts.add(pause)
                cursor += pause.size
            }
            val styled = applyStyle(audio.samples, style, pitch, audio.sampleRate)
            cues.add(Triple(cursor, cursor + styled.size, chunk))
            cursor += styled.size
            parts.add(styled)
        }
        val samples = FloatArray(parts.sumOf { it.size })
        var offset = 0
        for (part in parts) {
            part.copyInto(samples, offset)
            offset += part.size
        }
        if (shouldCancel()) throw CancellationException()
        for (i in samples.indices) samples[i] *= volume
        val peak = samples.maxOfOrNull { kotlin.math.abs(it) } ?: 0f
        if (peak > 0.95f) for (i in samples.indices) samples[i] *= 0.95f / peak
        ArboOnnxSynthesizer.writePcm16Wav(destination, samples, sampleRate)
        File(destination.parentFile, destination.nameWithoutExtension + ".srt").writeText(buildSrt(cues, sampleRate))
        return destination
    }

    fun release() {
        ArboOnnxSynthesizer.release()
    }
}
