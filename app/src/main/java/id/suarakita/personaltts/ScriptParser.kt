package id.suarakita.personaltts

internal class ScriptBlock(val label: String, val emotion: String, val text: String)

private val HEADER = Regex("^\\s*([A-Za-z]{1,8}\\d{1,3})\\s*[—–-]+\\s*(.*?)\\s*$")

/** "VO01 — Curious, mysterious" starts a block. Empty result means the text is not a labeled script. */
internal fun parseScript(input: String): List<ScriptBlock> {
    val blocks = mutableListOf<ScriptBlock>()
    var label: String? = null
    var emotion = ""
    val body = StringBuilder()
    fun flush() {
        val current = label
        if (current != null && body.any { it.isLetterOrDigit() }) blocks.add(ScriptBlock(current, emotion, body.toString().trim()))
        body.clear()
    }
    for (line in input.lines()) {
        val match = HEADER.matchEntire(line)
        if (match != null) {
            flush()
            label = match.groupValues[1]
            emotion = match.groupValues[2]
        } else if (label != null) body.appendLine(line)
    }
    flush()
    return blocks
}

/** English direction words in the script -> a style name from the style list. Editable in the app. */
internal const val DEFAULT_EMOTIONS = """# kata arahan=nama gaya (gaya harus ada di daftar gaya)
mysterious=lembut
curious=lembut
thoughtful=pelan
intriguing=pelan
serious=pelan
reflective=pelan
deep=pelan
thought-provoking=pelan
excitement=cepat
energetic=cepat
amazed=cepat
epic=cepat"""

internal fun parseEmotionMap(text: String): Map<String, String> = text.lines()
    .map { it.substringBefore('#').trim() }
    .filter { '=' in it }
    .associate { it.substringBefore('=').trim().lowercase() to it.substringAfter('=').trim().lowercase() }

/** The first direction word in the label that has a mapping wins. */
internal fun styleForEmotion(emotion: String, map: Map<String, String>): String? =
    emotion.lowercase().split(Regex("[^a-z-]+")).firstNotNullOfOrNull { map[it] }
