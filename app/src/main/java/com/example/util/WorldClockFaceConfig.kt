package com.example.util

import android.content.Context
import org.json.JSONObject

enum class ClockDisplayMode(val id: String, val label: String) {
    ANALOG("ANALOG", "Analog"),
    DIGITAL("DIGITAL", "Digital"),
    HYBRID("HYBRID", "Hybrid");

    fun next(): ClockDisplayMode {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        fun fromId(raw: String?): ClockDisplayMode =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: HYBRID
    }
}

enum class AnalogClockFaceStyle(
    val id: String,
    val label: String,
    val subtitle: String
) {
    CLASSIC_MERIDIAN(
        id = "CLASSIC_MERIDIAN",
        label = "Classic Meridian",
        subtitle = "Gold-trimmed chapter ring with crisp numerals & sweep hand"
    ),
    SWISS_RAILWAY(
        id = "SWISS_RAILWAY",
        label = "Swiss Minimal",
        subtitle = "High-contrast architectural dial with signature red second hand"
    ),
    GMT_CHRONO(
        id = "GMT_CHRONO",
        label = "Aviation GMT",
        subtitle = "Dual-tone day/night bezel ring & luminous instrument hands"
    ),
    ORBITAL_NEON(
        id = "ORBITAL_NEON",
        label = "Orbital Neon",
        subtitle = "Minimalist glowing cyan dial ring & precision slim hands"
    );

    fun next(): AnalogClockFaceStyle {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        fun fromId(raw: String?): AnalogClockFaceStyle =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: CLASSIC_MERIDIAN
    }
}

enum class DigitalClockFaceStyle(
    val id: String,
    val label: String,
    val subtitle: String
) {
    TELEMETRY_HUD(
        id = "TELEMETRY_HUD",
        label = "Telemetry HUD",
        subtitle = "Tabular monospace cockpit readout with clean framing"
    ),
    SPLIT_FLAP(
        id = "SPLIT_FLAP",
        label = "Retro Flip",
        subtitle = "Hinged airport departure board tiles with crisp contrast"
    ),
    NEON_OBSIDIAN(
        id = "NEON_OBSIDIAN",
        label = "Neon Glass",
        subtitle = "Luminous border accent with high-contrast digital readout"
    ),
    EDITORIAL_MINIMAL(
        id = "EDITORIAL_MINIMAL",
        label = "Editorial",
        subtitle = "Light-weight architectural typography with hairline accent"
    );

    fun next(): DigitalClockFaceStyle {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        fun fromId(raw: String?): DigitalClockFaceStyle =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: TELEMETRY_HUD
    }
}

data class WorldClockWidgetConfig(
    val displayMode: ClockDisplayMode = ClockDisplayMode.HYBRID,
    val analogStyle: AnalogClockFaceStyle = AnalogClockFaceStyle.CLASSIC_MERIDIAN,
    val digitalStyle: DigitalClockFaceStyle = DigitalClockFaceStyle.TELEMETRY_HUD,
    val showSeconds: Boolean = true,
    val showDayNightTint: Boolean = true,
    val showNumerals: Boolean = true,
    val use12Hour: Boolean = false
) {
    fun toJson(): String = JSONObject().apply {
        put("displayMode", displayMode.id)
        put("analogStyle", analogStyle.id)
        put("digitalStyle", digitalStyle.id)
        put("showSeconds", showSeconds)
        put("showDayNightTint", showDayNightTint)
        put("showNumerals", showNumerals)
        put("use12Hour", use12Hour)
    }.toString()

    companion object {
        const val WIDGET_PREFS_NAME = "triglobe_widget_prefs"
        private const val KEY_USE_12H = "use_12h_format"
        private const val KEY_CLOCK_CONFIG_JSON = "world_clock_config_json"

        fun fromJson(raw: String?): WorldClockWidgetConfig {
            if (raw.isNullOrBlank()) return WorldClockWidgetConfig()
            return runCatching {
                val obj = JSONObject(raw)
                WorldClockWidgetConfig(
                    displayMode = ClockDisplayMode.fromId(obj.optString("displayMode")),
                    analogStyle = AnalogClockFaceStyle.fromId(obj.optString("analogStyle")),
                    digitalStyle = DigitalClockFaceStyle.fromId(obj.optString("digitalStyle")),
                    showSeconds = obj.optBoolean("showSeconds", true),
                    showDayNightTint = obj.optBoolean("showDayNightTint", true),
                    showNumerals = obj.optBoolean("showNumerals", true),
                    use12Hour = obj.optBoolean("use12Hour", false)
                )
            }.getOrDefault(WorldClockWidgetConfig())
        }

        fun saveToWidgetPrefs(context: Context, config: WorldClockWidgetConfig) {
            runCatching {
                context.applicationContext
                    .getSharedPreferences(WIDGET_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_CLOCK_CONFIG_JSON, config.toJson())
                    .putBoolean(KEY_USE_12H, config.use12Hour)
                    .apply()
            }
        }

        fun loadFromWidgetPrefs(context: Context): WorldClockWidgetConfig {
            return runCatching {
                val prefs = context.applicationContext
                    .getSharedPreferences(WIDGET_PREFS_NAME, Context.MODE_PRIVATE)
                val json = prefs.getString(KEY_CLOCK_CONFIG_JSON, null)
                val base = fromJson(json)
                if (prefs.contains(KEY_USE_12H)) {
                    base.copy(use12Hour = prefs.getBoolean(KEY_USE_12H, base.use12Hour))
                } else {
                    base
                }
            }.getOrDefault(WorldClockWidgetConfig())
        }
    }
}
