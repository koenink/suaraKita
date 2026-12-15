package id.suarakita.personaltts

/** A piece of text without punctuation, plus the punctuation mark that ended it. */
internal data class Clause(val text: String, val mark: String)

/**
 * eSpeak's text-to-phoneme call drops punctuation, but the Arbo voices were
 * trained with it (pauses and intonation). Split first, re-attach afterwards.
 * "3.5" or "10.000" are not split: a mark must be followed by space or the end.
 */
internal fun splitClauses(input: String): List<Clause> {
    val cleaned = input
        .replace("…", ".")
        .replace(Regex("[\"“”«»()\\[\\]{}]"), " ")
        .replace(Regex("(?<![\\p{L}])['‘’]|['‘’](?![\\p{L}])"), " ")
        .replace(Regex("\\s*[—–]\\s*|\\s+-\\s+"), ", ")
    val result = mutableListOf<Clause>()
    fun add(segment: String, mark: String) {
        val text = segment.trim()
        if (text.any { it.isLetterOrDigit() }) result.add(Clause(text, mark))
    }
    var start = 0
    for (match in Regex("([.,!?;:]+)(?=\\s|$)|\\n+").findAll(cleaned)) {
        add(cleaned.substring(start, match.range.first), trainedMark(match.groups[1]?.value))
        start = match.range.last + 1
    }
    add(cleaned.substring(start), "")
    return result
}

/**
 * The Omar/Nina training data almost never contains "!", ":" or ";", so those
 * sound unstable. Replace them with the closest well-trained mark.
 */
private fun trainedMark(marks: String?): String = when {
    marks == null -> "."
    '?' in marks -> "?"
    '.' in marks || '!' in marks -> "."
    else -> ","
}

/** The voices were trained on single sentences, so synthesize one at a time. */
internal fun splitSentences(input: String): List<String> =
    input.split(Regex("(?<=[.!?…])\\s+|\\n+"))
        .map { it.trim() }
        .filter { sentence -> sentence.any { it.isLetterOrDigit() } }

/** Removes eSpeak language-switch flags such as "(en)" and "(id)". */
internal fun stripLanguageFlags(ipa: String): String = ipa.replace(Regex("\\([a-z-]+\\)"), "")
