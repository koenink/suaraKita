package id.suarakita.personaltts

import android.content.Context
import java.io.File

/** End-to-end offline text -> eSpeak IPA -> Arbo token IDs -> ONNX WAV facade. */
object ArboTtsEngine {
    /**
     * Run this method on Dispatchers.IO or another worker thread. The returned
     * file is mono PCM16 WAV at the sample rate declared by the persona config.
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
        // Short chunks keep each ONNX run, and its memory use, small.
        val dictionary = parseDictionary(PronunciationStore.load(context))
        val chunks = splitSentences(normalizeText(text, dictionary))
            .flatMap { splitTextForSpeech(it, 220) }
        require(chunks.isNotEmpty()) { "Naskah masih kosong." }
        val pauseSeconds = appSettings(context).getFloat("pause", 0.25f)
        val volume = appSettings(context).getFloat("volume", 1.0f)
        var sampleRate = 0
        val parts = ArrayList<FloatArray>()
        chunks.forEachIndexed { index, chunk ->
            if (shouldCancel()) throw java.util.concurrent.CancellationException()
            onProgress(index + 1, chunks.size)
            val tokenIds = EspeakNgFrontend.textToPhonemeIds(context, persona, chunk)
            val audio = ArboOnnxSynthesizer.generate(context, persona, tokenIds, noiseScale, lengthScale, noiseW)
            sampleRate = audio.sampleRate
            if (parts.isNotEmpty()) parts.add(FloatArray((sampleRate * pauseSeconds).toInt()))
            parts.add(audio.samples)
        }
        val samples = FloatArray(parts.sumOf { it.size })
        var offset = 0
        for (part in parts) {
            part.copyInto(samples, offset)
            offset += part.size
        }
        if (shouldCancel()) throw java.util.concurrent.CancellationException()
        for (i in samples.indices) samples[i] *= volume
        ArboOnnxSynthesizer.writePcm16Wav(destination, samples, sampleRate)
        return destination
    }

    fun release() {
        ArboOnnxSynthesizer.release()
    }
}
