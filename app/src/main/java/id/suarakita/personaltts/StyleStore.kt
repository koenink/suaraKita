package id.suarakita.personaltts

import android.content.Context

internal object StyleStore {
    fun load(context: Context): String = appSettings(context).getString("styles", null) ?: DEFAULT_STYLES
    fun save(context: Context, text: String) = appSettings(context).edit().putString("styles", text).apply()
    fun loadEmotions(context: Context): String = appSettings(context).getString("emotions", null) ?: DEFAULT_EMOTIONS
    fun saveEmotions(context: Context, text: String) = appSettings(context).edit().putString("emotions", text).apply()
}
