package id.suarakita.personaltts

import android.content.Context

internal fun appSettings(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

internal class Preset(val label: String, val rate: Float, val pause: Float, val volume: Float, val noise: Float, val noiseW: Float)

internal val PRESETS = listOf(
    Preset("Narasi", 1.0f, 0.25f, 1.0f, 0.667f, 0.8f),
    Preset("Santai", 0.92f, 0.35f, 0.9f, 0.6f, 0.7f),
    Preset("ASMR lembut", 0.78f, 0.6f, 0.45f, 0.4f, 0.5f)
)
