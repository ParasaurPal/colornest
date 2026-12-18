package com.colornest.app.data.model

import org.json.JSONArray
import org.json.JSONObject

data class ColorSwatch(
    val name: String,
    val hex: String,
    val role: String
)

data class ColorPalette(
    val paletteName: String,
    val mood: String,
    val style: String,
    val coloringTip: String,
    val swatches: List<ColorSwatch>
) {
    fun toJson(): String {
        val swatchArray = JSONArray().apply {
            swatches.forEach { swatch ->
                put(
                    JSONObject().apply {
                        put("name", swatch.name)
                        put("hex", swatch.hex)
                        put("role", swatch.role)
                    }
                )
            }
        }
        return JSONObject().apply {
            put("paletteName", paletteName)
            put("mood", mood)
            put("style", style)
            put("coloringTip", coloringTip)
            put("swatches", swatchArray)
        }.toString()
    }

    companion object {
        private val HEX_6_REGEX = Regex("^#?[0-9a-fA-F]{6}$")
        private val HEX_3_REGEX = Regex("^#?[0-9a-fA-F]{3}$")

        fun normalizeHex(raw: String): String? {
            val trimmed = raw.trim()
            if (HEX_6_REGEX.matches(trimmed)) {
                val clean = trimmed.removePrefix("#").uppercase()
                return "#$clean"
            }
            if (HEX_3_REGEX.matches(trimmed)) {
                val clean = trimmed.removePrefix("#").uppercase()
                val expanded = "${clean[0]}${clean[0]}${clean[1]}${clean[1]}${clean[2]}${clean[2]}"
                return "#$expanded"
            }
            return null
        }

        fun parseHexColorInt(hex: String): Int? {
            val normalized = normalizeHex(hex) ?: return null
            return try {
                android.graphics.Color.parseColor(normalized)
            } catch (_: Exception) {
                null
            }
        }

        fun fromJson(jsonString: String): ColorPalette? {
            if (jsonString.isBlank()) return null
            return try {
                val obj = JSONObject(jsonString)
                val paletteName = obj.optString("paletteName", "").trim()
                val mood = obj.optString("mood", "").trim()
                val style = obj.optString("style", "Auto Match").trim().ifBlank { "Auto Match" }
                val coloringTip = obj.optString("coloringTip", "").trim()
                val swatchesJson = obj.optJSONArray("swatches") ?: return null

                val swatches = mutableListOf<ColorSwatch>()
                for (i in 0 until swatchesJson.length()) {
                    val item = swatchesJson.optJSONObject(i) ?: continue
                    val normalizedHex = normalizeHex(item.optString("hex", "")) ?: continue
                    val name = item.optString("name", "").trim().ifBlank { "Color ${i + 1}" }
                    val role = item.optString("role", "").trim().ifBlank { "Accent & shading" }
                    swatches.add(ColorSwatch(name = name, hex = normalizedHex, role = role))
                }
                if (swatches.isEmpty() || paletteName.isBlank()) {
                    null
                } else {
                    ColorPalette(
                        paletteName = paletteName,
                        mood = mood.ifBlank { "Balanced" },
                        style = style,
                        coloringTip = coloringTip.ifBlank { "Layer lighter tones first, then deepen shadows." },
                        swatches = swatches
                    )
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}
