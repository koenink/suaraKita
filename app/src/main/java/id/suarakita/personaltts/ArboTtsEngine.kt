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
        noiseW: Float = 0.8f
    ): File {
        val tokenIds = EspeakNgFrontend.textToPhonemeIds(context, persona, text)
        return ArboOnnxSynthesizer.synthesize(
            context = context,
            persona = persona,
            phonemeIds = tokenIds,
            destination = destination,
            noiseScale = noiseScale,
            lengthScale = lengthScale,
            noiseW = noiseW
        )
    }

    fun release() {
        ArboOnnxSynthesizer.release()
    }
}
