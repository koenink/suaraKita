package id.suarakita.personaltts

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.text.Normalizer
import java.util.zip.ZipInputStream
import org.json.JSONObject

/**
 * Offline Indonesian eSpeak NG frontend for the ArboTTS v2 phoneme vocabulary.
 * eSpeak NG converts text to IPA; this class applies Arbo's Indonesian lexical
 * corrections and maps the exact NFD symbols through the selected ONNX config.
 */
object EspeakNgFrontend {
    private val native = EspeakNgNative()
    @Volatile private var initialized = false
    private val lock = Any()
    private var lexicon: Lexicon? = null

    private data class Lexicon(
        val openEExceptions: Set<String>,
        val englishSilentEWords: Set<String>,
        val pepetRoots: Set<String>,
        val pepetPrefixes: List<String>,
        val clitics: List<String>
    )

    /** Returns Arbo token IDs including BOS/PAD/EOS, ready for ONNX input. */
    fun textToPhonemeIds(
        context: Context,
        persona: ArboModelManager.Persona,
        text: String
    ): IntArray {
        val clean = text.trim()
        require(clean.isNotEmpty()) { "Naskah masih kosong." }
        ensureInitialized(context)

        val raw = native.nativeTextToPhonemes(clean)
        require(raw.isNotBlank()) { "eSpeak NG tidak menghasilkan fonem. Periksa teks dan data suara Indonesia." }
        val corrected = applyIndonesianLexicon(clean, raw, loadLexicon(context))
        // Arbo's Python frontend requests tie=false. Remove any tie joiners a
        // platform build may emit, and normalize clause/newline whitespace.
        val untied = corrected.replace("\u200D", "").replace("\u0361", "")
            .replace(Regex("\\s+"), " ")
        val nfd = Normalizer.normalize(untied, Normalizer.Form.NFD)

        val configFile = File(context.filesDir, "arbotts/${persona.key}/config.json")
        require(configFile.exists()) { "Konfigurasi model ${persona.displayName} belum tersedia. Pasang model ONNX terlebih dahulu." }
        val phonemeMap = JSONObject(configFile.readText(Charsets.UTF_8)).getJSONObject("phoneme_id_map")

        val ids = ArrayList<Int>(nfd.length * 2 + 2)
        ids += 1 // BOS
        ids += 0 // PAD
        for (symbol in nfd) {
            val key = symbol.toString()
            val values = phonemeMap.optJSONArray(key)
            val id = values?.optInt(0, -1) ?: -1
            require(id >= 0) {
                "Fonem '${key}' (U+${symbol.code.toString(16).uppercase()}) belum ada di peta ${persona.displayName}. Sintesis dihentikan agar pelafalan tidak diam-diam berubah."
            }
            ids += id
            ids += 0 // Arbo inserts PAD after every symbol.
        }
        ids += 2 // EOS
        return ids.toIntArray()
    }

    /** Exposes the raw IPA for diagnostics; this does not synthesize audio. */
    fun textToIpa(context: Context, text: String): String {
        require(text.isNotBlank()) { "Naskah masih kosong." }
        ensureInitialized(context)
        return native.nativeTextToPhonemes(text.trim())
    }

    private fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(lock) {
            if (initialized) return
            val dataDir = File(context.filesDir, "espeak-ng-data")
            val required = listOf("phondata", "phonindex", "phontab", "intonations", "id_dict")
            if (!required.all { File(dataDir, it).exists() }) {
                extractDataArchive(context, dataDir)
            }
            check(required.all { File(dataDir, it).exists() }) {
                "Data offline eSpeak NG tidak lengkap. Instal ulang aplikasi atau periksa paket data suara."
            }
            check(native.nativeInitialize(context.filesDir.absolutePath)) {
                "eSpeak NG gagal dimulai. Data bahasa Indonesia belum dapat dibaca."
            }
            initialized = true
        }
    }

    private fun extractDataArchive(context: Context, destination: File) {
        val temp = File(context.filesDir, "espeak-ng-data.part").apply { deleteRecursively(); mkdirs() }
        ZipInputStream(context.assets.open("espeak-ng-data.zip").buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val output = File(temp, entry.name).canonicalFile
                require(output.path.startsWith(temp.canonicalPath + File.separator) || output == temp.canonicalFile) {
                    "Arsip data eSpeak NG memiliki path yang tidak valid."
                }
                if (entry.isDirectory) output.mkdirs() else {
                    output.parentFile?.mkdirs()
                    FileOutputStream(output).use { zip.copyTo(it) }
                }
                zip.closeEntry()
            }
        }
        destination.deleteRecursively()
        require(temp.renameTo(destination)) { "Gagal memasang data eSpeak NG ke penyimpanan aplikasi." }
    }

    private fun loadLexicon(context: Context): Lexicon {
        lexicon?.let { return it }
        synchronized(lock) {
            lexicon?.let { return it }
            val json = context.assets.open("arbotts/indonesian_lexicon.json").bufferedReader().use { it.readText() }
            val root = JSONObject(json)
            fun strings(key: String): List<String> {
                val array = root.getJSONArray(key)
                return List(array.length()) { array.getString(it) }
            }
            return Lexicon(
                strings("open_e_exceptions").toSet(),
                strings("english_silent_e_words").toSet(),
                strings("pepet_roots").toSet(),
                strings("pepet_prefixes"),
                strings("clitics")
            ).also { lexicon = it }
        }
    }

    private fun applyIndonesianLexicon(text: String, raw: String, lexicon: Lexicon): String {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val phonemeWords = raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.toMutableList()
        // Match Arbo's Python frontend: only apply word-level rules when the
        // frontend and source text have an unambiguous one-to-one word count.
        if (words.size != phonemeWords.size) return raw
        for (index in words.indices) {
            val sourceWord = words[index]
            val leading = sourceWord.takeWhile { !it.isLetterOrDigit() && it != '_' }
            val trailing = sourceWord.takeLastWhile { !it.isLetterOrDigit() && it != '_' }
            val coreEnd = sourceWord.length - trailing.length
            val core = sourceWord.substring(leading.length.coerceAtMost(coreEnd), coreEnd.coerceAtLeast(leading.length))
            val correctedWord = resolveWord(core, phonemeWords[index], lexicon)
            phonemeWords[index] = leading + correctedWord + trailing
        }
        return phonemeWords.joinToString(" ")
    }

    private fun resolveWord(word: String, phoneme: String, lexicon: Lexicon): String {
        val clean = word.replace(Regex("^[^\\p{L}\\p{N}_]+|[^\\p{L}\\p{N}_]+$"), "").lowercase()
        var result = phoneme
        if (clean !in lexicon.englishSilentEWords &&
            ((clean != "ke" && clean.endsWith("e") && clean.length >= 3) || clean in lexicon.openEExceptions)
        ) {
            result = result.replace(Regex("ə([.,!?;:'\"\\)\\]]*)$")) { "e${it.groupValues[1]}" }
        }
        if (candidateWords(word, lexicon).any { it in lexicon.pepetRoots }) {
            result = result.replace("ɛ", "ə")
        }
        return result
    }

    private fun candidateWords(word: String, lexicon: Lexicon): List<String> {
        var current = word.lowercase().trim()
            .replace(Regex("^[^\\p{L}\\p{N}_]+|[^\\p{L}\\p{N}_]+$"), "")
        if (current.isEmpty()) return emptyList()
        val candidates = mutableListOf(current)
        for (clitic in lexicon.clitics) {
            if (current.endsWith(clitic)) {
                current = current.removeSuffix(clitic)
                candidates += current
                break
            }
        }
        if ('-' in current) {
            val parts = current.split('-')
            candidates += parts
            current = parts.first()
        }
        for (prefix in lexicon.pepetPrefixes) {
            if (current.startsWith(prefix) && current.length > prefix.length + 2) {
                val remainder = current.removePrefix(prefix)
                candidates += remainder
                when (prefix) {
                    "meng", "peng" -> candidates += "k$remainder"
                    "mem", "pem" -> candidates += "p$remainder"
                    "men", "pen" -> candidates += "t$remainder"
                    "meny", "peny" -> candidates += "s$remainder"
                    "ber" -> if (remainder.startsWith("e")) candidates += "r${remainder.drop(1)}"
                }
                break
            }
        }
        return candidates
    }
}

/** Small JNI adapter around the upstream eSpeak NG C API. */
internal class EspeakNgNative {
    external fun nativeInitialize(dataRoot: String): Boolean
    external fun nativeTextToPhonemes(text: String): String

    companion object {
        init { System.loadLibrary("suara_espeak") }
    }
}
