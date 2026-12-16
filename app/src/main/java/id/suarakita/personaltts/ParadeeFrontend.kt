package id.suarakita.personaltts

import android.content.Context
import org.json.JSONObject

/**
 * Port of the Indonesian rule-based G2P of ArboTTS Paradee (MIT, ARBO-TEAM): spelling -> IPA symbols
 * that exist in the model vocabulary. Numbers must already be spelled out (see normalizeText).
 */
internal object ParadeeFrontend {
    private val KNOWN_TALING = setOf(
            "bebek", "belok", "bemo", "capek", "daerah", "desa", "elemen", "hotel",
            "ide", "kafe", "kakek", "kode", "kolega", "konser", "kue", "lele",
            "level", "lewat", "meja", "merah", "mode", "model", "modern", "nenek",
            "onde", "paket", "pena", "periode", "pesta", "presiden", "sate", "sore",
            "tante", "tape", "teks", "tema", "tempe", "tenda", "tiket", "toge"
        )

    private val PEPET_ROOTS = setOf(
            "beli", "belum", "belut", "benar", "benci", "benda", "bengkok", "bentak",
            "bentang", "bentuk", "berani", "berapa", "beras", "berat", "berenang", "beri",
            "berkas", "berkat", "bersih", "bertemu", "besar", "betul", "cegah", "cekik",
            "celaka", "celana", "cemas", "cemburu", "cengkeram", "cepat", "cerah", "cerita",
            "cermat", "cermin", "dekat", "dengan", "derajat", "deras", "derita", "dermaga",
            "dibeli", "diberi", "dikenal", "dipegang", "ditekan", "gedung", "gelap", "geli",
            "gemetar", "gempa", "gerak", "geram", "gerbang", "gereja", "gertak", "hela",
            "hembus", "hening", "hentak", "henti", "jelajah", "jelas", "jelita", "jemput",
            "jemur", "jendela", "jenderal", "jengkal", "jengkel", "jerapah", "jerat", "jerit",
            "jeruk", "kelabu", "kelapa", "kelasi", "keledai", "kelelawar", "kelinci", "kelompok",
            "keluar", "keluarga", "keluh", "kemarau", "kemari", "kemarin", "kemas", "kembali",
            "kembang", "kembar", "kempa", "kempis", "kemudi", "kenal", "kendali", "kendaraan",
            "kendur", "kental", "kentang", "kentut", "kenyal", "kenyang", "kepada", "kepal",
            "kepala", "keping", "kepiting", "kepul", "kera", "kerak", "keramas", "keranjang",
            "kerbau", "kerikil", "kering", "keringat", "keripik", "keris", "keriting", "kertas",
            "kerudung", "kerumun", "kesal", "kesan", "kesatria", "ketam", "ketat", "ketemu",
            "ketik", "ketika", "ketua", "ketuk", "ketupat", "lebah", "lebam", "lebar",
            "lebat", "lebih", "lecut", "ledak", "lega", "legam", "leher", "lekat",
            "lekuk", "lelah", "lelaki", "leluasa", "lemah", "lemak", "lemari", "lembab",
            "lembar", "lembut", "lempeng", "lencana", "lengah", "lengan", "lengkap", "lengkung",
            "lenyap", "lepas", "lereng", "lesu", "letak", "letup", "letus", "lezat",
            "medan", "megah", "melarat", "melati", "membeli", "memberi", "memegang", "menara",
            "mendarat", "menekan", "menemui", "mengenal", "menit", "mentah", "menteri", "merak",
            "merang", "merpati", "mesin", "meski", "mesra", "mewah", "negeri", "neraka",
            "pedang", "pedas", "pedati", "peduli", "pegang", "pegawai", "pekan", "pelan",
            "pelangi", "pelat", "pelatuk", "pelopor", "peluit", "peluk", "peluru", "pematang",
            "pembeli", "pembelian", "pemberian", "pemeo", "pemerintah", "penat", "pendek", "pendekar",
            "pendeta", "pengantin", "penjara", "penuh", "perahu", "perak", "perang", "perangkap",
            "perban", "perca", "percaya", "percik", "perdana", "perempuan", "perenang", "pergi",
            "perih", "periksa", "perintah", "peristiwa", "perkara", "perkasa", "perlahan", "perlu",
            "permaisuri", "pernah", "perosot", "persen", "persis", "pertama", "pertiwi", "perut",
            "pesan", "pesantren", "pesat", "pesona", "petak", "petang", "petani", "peti",
            "petik", "petir", "petualang", "petunjuk", "rebah", "rebung", "rebus", "reda",
            "redam", "redup", "regan", "regang", "regu", "rehat", "rejam", "rekat",
            "rela", "relung", "remang", "remas", "remeh", "rempah", "remuk", "renang",
            "rencana", "sebelas", "sebentar", "sedang", "sedikit", "sekarang", "selalu", "selamat",
            "selasa", "selat", "sembilan", "semoga", "semua", "semut", "senang", "sendiri",
            "senin", "seperti", "sepuluh", "seratus", "seribu", "tebal", "tekan", "tekanan",
            "teman", "temu", "tenang", "tepat", "tepi", "tepuk", "terang", "terkenal",
            "tersebut"
        )

    private val PEPET_PREFIXES = listOf("ber", "bel", "be", "men", "mem", "meng", "me", "per", "pel", "pe", "ter", "te", "se", "ke")
    private val TOKEN = Regex("[\\p{L}\\p{N}_']+|[.,!?;:\\-—–]")
    private val PUNCTUATION = Regex("^[.,!?;:\\-—–]")
    private var vocab: Map<Int, Int>? = null

    private fun markPenultimateE(word: String): String {
        val chars = word.toCharArray()
        val vowels = chars.indices.filter { chars[it] in "aeiou" }
        if (vowels.size >= 2) {
            if (chars[vowels[vowels.size - 2]] == 'e') chars[vowels[vowels.size - 2]] = 'ə'
        }
        return String(chars)
    }

    /** Pepet /ə/ versus taling /e/. */
    fun resolvePepet(word: String): String {
        val w = word.lowercase()
        if (w in KNOWN_TALING) return w
        if (w in PEPET_ROOTS) {
            val chars = w.toCharArray()
            val vowels = chars.indices.filter { chars[it] in "aeiou" }
            if (vowels.size >= 2) {
                if (chars[vowels[vowels.size - 2]] == 'e') chars[vowels[vowels.size - 2]] = 'ə'
            } else if (vowels.size == 1 && chars[vowels[0]] == 'e') chars[vowels[0]] = 'ə'
            return String(chars)
        }
        for (prefix in PEPET_PREFIXES) {
            if (w.startsWith(prefix) && w.length > prefix.length + 2) {
                return prefix.replace('e', 'ə') + resolvePepet(w.substring(prefix.length))
            }
        }
        return markPenultimateE(w)
    }

    fun wordToIpa(word: String): String {
        var w = resolvePepet(word)
        if (w.endsWith("k") && w.length > 2) w = w.dropLast(1) + "ʔ"
        w = w.replace("ng", "ŋ").replace("ny", "ɲ").replace("sy", "ʃ").replace("kh", "x")
        w = w.replace("ai", "aj").replace("au", "aw").replace("oi", "oj")
        val out = StringBuilder()
        for (ch in w) {
            when (ch) {
                'c' -> out.append("tʃ")
                'j' -> out.append("dʒ")
                'y' -> out.append("j")
                'g' -> out.append("ɡ")
                else -> out.append(ch)
            }
        }
        return out.toString()
    }

    fun textToIpa(input: String): String {
        val text = input.replace(Regex("[\\r\\n\\t]+"), " ").replace(Regex("\\s+"), " ").trim()
        val parts = TOKEN.findAll(text).map { if (PUNCTUATION.containsMatchIn(it.value)) it.value else wordToIpa(it.value) }
        return parts.joinToString(" ").replace(Regex("\\s+([.,!?;:\\-—–])"), "$1")
    }

    private fun loadVocab(context: Context): Map<Int, Int> = vocab ?: run {
        val json = JSONObject(context.assets.open("arbotts/paradee_vocab.json").bufferedReader(Charsets.UTF_8).use { it.readText() })
        val map = HashMap<Int, Int>()
        for (key in json.keys()) if (key.codePointCount(0, key.length) == 1) map[key.codePointAt(0)] = json.getInt(key)
        map
    }.also { vocab = it }

    /** Symbols that are not in the vocabulary are dropped, as in the original engine. */
    fun tokenIds(context: Context, text: String): IntArray {
        val table = loadVocab(context)
        val ids = ArrayList<Int>()
        textToIpa(text).codePoints().forEach { cp -> table[cp]?.let { ids.add(it) } }
        return ids.toIntArray()
    }
}
