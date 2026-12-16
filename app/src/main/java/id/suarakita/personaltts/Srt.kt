package id.suarakita.personaltts

import java.util.Locale

internal fun srtTime(seconds: Double): String {
    val ms = Math.round(seconds * 1000)
    return String.format(Locale.US, "%02d:%02d:%02d,%03d", ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)
}

/** Cues are (startSample, endSample, text). */
internal fun buildSrt(cues: List<Triple<Int, Int, String>>, sampleRate: Int): String =
    cues.mapIndexed { index, (start, end, text) ->
        "${index + 1}\n${srtTime(start.toDouble() / sampleRate)} --> ${srtTime(end.toDouble() / sampleRate)}\n$text\n"
    }.joinToString("\n")
