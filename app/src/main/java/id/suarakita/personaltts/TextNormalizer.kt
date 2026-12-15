package id.suarakita.personaltts

/** "kata=ucapan" per line; editable in the app. */
internal const val DEFAULT_DICTIONARY = """yg=yang
dgn=dengan
tdk=tidak
online=onlain
offline=oflain
download=daunlod
upload=aplod
email=imel"""

internal fun parseDictionary(text: String): Map<String, String> = text.lines()
    .filter { '=' in it }
    .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
    .filter { (word, spoken) -> word.isNotEmpty() && spoken.isNotEmpty() }

private val DIGITS = listOf("nol", "satu", "dua", "tiga", "empat", "lima", "enam", "tujuh", "delapan", "sembilan", "sepuluh", "sebelas")

internal fun spellNumber(n: Long): String {
    fun join(head: String, rest: Long) = if (rest == 0L) head else "$head ${spellNumber(rest)}"
    return when {
        n < 12 -> DIGITS[n.toInt()]
        n < 20 -> "${spellNumber(n - 10)} belas"
        n < 100 -> join("${spellNumber(n / 10)} puluh", n % 10)
        n < 200 -> join("seratus", n - 100)
        n < 1_000 -> join("${spellNumber(n / 100)} ratus", n % 100)
        n < 2_000 -> join("seribu", n - 1_000)
        n < 1_000_000 -> join("${spellNumber(n / 1_000)} ribu", n % 1_000)
        n < 1_000_000_000 -> join("${spellNumber(n / 1_000_000)} juta", n % 1_000_000)
        n < 1_000_000_000_000 -> join("${spellNumber(n / 1_000_000_000)} miliar", n % 1_000_000_000)
        else -> join("${spellNumber(n / 1_000_000_000_000)} triliun", n % 1_000_000_000_000)
    }
}

private fun spellDigits(digits: String) = digits.map { DIGITS[it.digitToInt()] }.joinToString(" ")

/** Phone numbers, codes with a leading zero and very long numbers are read digit by digit. */
private fun spellToken(digits: String): String =
    if ((digits.length > 1 && digits.startsWith("0")) || digits.length > 15) spellDigits(digits)
    else spellNumber(digits.toLong())

/** Rewrites listed words, abbreviations and numbers into how they should be read. */
internal fun normalizeText(input: String, dictionary: Map<String, String>): String {
    var s = input
    for ((word, spoken) in dictionary) {
        val pattern = "(?<![\\p{L}\\p{N}])" + Regex.escape(word) + "(?![\\p{L}\\p{N}])"
        s = s.replace(Regex(pattern, RegexOption.IGNORE_CASE)) { spoken }
    }
    // These can end a sentence, so keep the period when a capital letter or nothing follows.
    for ((short, long) in listOf("dll" to "dan lain-lain", "dsb" to "dan sebagainya", "dst" to "dan seterusnya")) {
        val source = s
        s = Regex("(?<!\\p{L})$short(?!\\p{L})(\\.?)", RegexOption.IGNORE_CASE).replace(source) { match ->
            val rest = source.substring(match.range.last + 1)
            val next = rest.trimStart()
            val ends = match.groupValues[1] == "." &&
                (next.isEmpty() || (rest != next && next.first().isUpperCase()))
            if (ends) "$long." else long
        }
    }
    for ((short, long) in listOf("dr" to "dokter", "Dr" to "doktor", "Bpk" to "Bapak", "Jl" to "Jalan")) {
        s = s.replace(Regex("(?<!\\p{L})$short\\."), long)
    }
    s = s.replace(Regex("(?<!\\p{L})No\\.\\s?(?=\\d)"), "nomor ")
    s = s.replace(
        Regex("(?<!\\p{L})Rp\\.?\\s?(\\d+(?:\\.\\d{3})*(?:,\\d+)?)(?:,-)?(\\s(?:ribu|juta|miliar|triliun)(?!\\p{L}))?")
    ) { "${it.groupValues[1]}${it.groupValues[2]} rupiah" }
    s = s.replace(Regex("(\\d)\\s?%"), "$1 persen")
    val units = mapOf("kg" to "kilogram", "km" to "kilometer", "cm" to "sentimeter", "GB" to "gigabyte", "MB" to "megabyte")
    s = s.replace(Regex("(?<![\\p{L}\\d])(\\d+(?:[.,]\\d+)?)\\s?(kg|km|cm|GB|MB)(?![\\p{L}\\d])")) {
        "${it.groupValues[1]} ${units.getValue(it.groupValues[2])}"
    }
    s = s.replace(Regex("(?<!\\p{L})(pukul|jam)\\s(\\d{1,2})[.:](\\d{2})(?!\\d)", RegexOption.IGNORE_CASE)) {
        val (word, hour, minute) = it.destructured
        val minutes = if (minute == "00") "" else " " + if (minute.startsWith("0")) spellDigits(minute) else spellNumber(minute.toLong())
        "$word ${spellNumber(hour.toLong())}$minutes"
    }
    // Thousands separators: 10.000 -> 10000
    s = s.replace(Regex("(?<![\\d.])\\d{1,3}(?:\\.\\d{3})+(?!\\d|\\.\\d)")) { it.value.replace(".", "") }
    s = s.replace(Regex("(?<![\\d.,-])([1-9]\\d{0,3})\\s?[-–]\\s?(\\d{1,4})(?![\\d-])"), "$1 sampai $2")
    s = s.replace(Regex("(?<!\\p{L})ke-(\\d{1,4})(?!\\d)", RegexOption.IGNORE_CASE)) { "ke" + spellNumber(it.groupValues[1].toLong()) }
    s = s.replace(Regex("(?<![\\p{L}\\d])(\\d+)(?:,(\\d+))?(?![\\p{L}\\d])")) {
        val decimals = it.groupValues[2]
        spellToken(it.groupValues[1]) + if (decimals.isEmpty()) "" else " koma ${spellDigits(decimals)}"
    }
    return s
}
