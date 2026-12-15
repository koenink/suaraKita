package id.suarakita.personaltts

import android.content.Context

internal object PronunciationStore {
    private fun prefs(context: Context) = context.getSharedPreferences("pronunciation", Context.MODE_PRIVATE)
    fun load(context: Context): String = prefs(context).getString("dictionary", null) ?: DEFAULT_DICTIONARY
    fun save(context: Context, text: String) = prefs(context).edit().putString("dictionary", text).apply()
}
