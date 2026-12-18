package com.colornest.app.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.colornest.app.data.local.IllustrationEntity
import com.colornest.app.data.model.ColorPalette
import com.colornest.app.data.model.ColorSwatch
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

class GeminiPaletteService {
    private val TAG = "GeminiPaletteService"
    private val PRIMARY_TIMEOUT_MS = 25_000L
    private val FALLBACK_TIMEOUT_MS = 35_000L

    private val transientHttpRegex = Regex("\\b(?:429|503|504)\\b")
    private val nonTransientHttpRegex = Regex("\\b(?:400|401|403)\\b")
    private val transientPhrases = listOf(
        "unavailable",
        "overloaded",
        "high demand",
        "resource exhausted",
        "resource_exhausted",
        "quota",
        "rate limit",
        "too many requests",
        "deadline exceeded"
    )

    private val swatchSchema = Schema.obj(
        properties = mapOf(
            "name" to Schema.string(description = "Evocative color name (e.g., Sunlit Amber, Mossy Sage)"),
            "hex" to Schema.string(description = "Exact 6-digit uppercase hex color code starting with #, e.g. #D96B27"),
            "role" to Schema.string(description = "Specific guidance on which parts or subjects of this illustration to color with this shade")
        )
    )

    private val paletteSchema = Schema.obj(
        properties = mapOf(
            "paletteName" to Schema.string(description = "Creative, memorable name for this color palette"),
            "mood" to Schema.string(description = "2-4 word color mood summary (e.g., Warm Woodland Glow)"),
            "coloringTip" to Schema.string(description = "Practical 1-sentence blending or shading tip tailored to the illustration's complexity and subjects"),
            "swatches" to Schema.array(
                items = swatchSchema,
                description = "5 to 6 harmonious colors covering primary subjects, secondary details, highlights, shadows, and background"
            )
        )
    )

    private val systemPrompt by lazy {
        content {
            text(
                """
                You are an expert colorist and illustration art director creating custom color palettes for adult and teen coloring book pages.
                Design harmonious, cohesive 5-to-6 color palettes tailored to the illustration's tagged theme, category, subcategory, topic, subject, description, and line artwork.
                Rules:
                1. Every swatch MUST have a valid 6-digit hex code like #4A7C59.
                2. Ensure strong value contrast (lights, midtones, rich darks/accents) so colored regions read clearly.
                3. Each swatch's 'role' MUST reference concrete elements from the tagged subject/theme/illustration (e.g., petals, fur, sky wash, stone archway, shadows).
                4. Respect the requested palette style preference when provided.
                """.trimIndent()
            )
        }
    }

    private fun config(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = paletteSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = config(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = config(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || nonTransientHttpRegex.containsMatchIn(message)) {
                return false
            }
            return transientHttpRegex.containsMatchIn(message) ||
                transientPhrases.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun generateJsonWithFailover(
        promptText: String,
        bitmap: Bitmap?
    ): String {
        val prompt = content {
            text(promptText)
            if (bitmap != null) {
                image(bitmap)
            }
        }

        suspend fun streamFrom(model: GenerativeModel): String {
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            return buffer.toString()
        }

        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { streamFrom(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary palette model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary palette model hit transient error; falling back", e)
        }

        return withTimeout(FALLBACK_TIMEOUT_MS) { streamFrom(fallbackModel) }
    }

    suspend fun generatePalette(
        illustration: IllustrationEntity,
        stylePreference: String,
        bitmap: Bitmap? = null
    ): ColorPalette = withContext(Dispatchers.IO) {
        val scaledBitmap = bitmap?.let { src ->
            val maxDim = maxOf(src.width, src.height)
            if (maxDim > 768 && maxDim > 0) {
                val scale = 768f / maxDim.toFloat()
                Bitmap.createScaledBitmap(
                    src,
                    (src.width * scale).toInt().coerceAtLeast(1),
                    (src.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                src
            }
        }

        val categoryBreadcrumb = listOf(
            illustration.category,
            illustration.subcategory,
            illustration.topic
        ).filter { it.isNotBlank() }.joinToString(" > ")

        val promptText = buildString {
            appendLine("Create a custom 6-color palette for this coloring illustration.")
            appendLine("Title: ${illustration.title}")
            if (categoryBreadcrumb.isNotBlank()) {
                appendLine("Category Path: $categoryBreadcrumb")
            }
            appendLine("Tagged Subject: ${illustration.subject}")
            appendLine("Tagged Theme: ${illustration.theme}")
            appendLine("Line Complexity / Difficulty: ${illustration.difficulty}")
            appendLine("Description: ${illustration.description}")
            appendLine("Requested Palette Style: $stylePreference")
            if (stylePreference.equals("Auto Match", ignoreCase = true)) {
                appendLine("Choose the ideal palette direction that best fits the illustration's theme, subjects, and mood.")
            } else {
                appendLine("Tailor the saturation, temperature, and contrast to match the '$stylePreference' style while staying true to the illustration's subjects.")
            }
        }

        val jsonString = try {
            generateJsonWithFailover(promptText, scaledBitmap)
        } finally {
            if (scaledBitmap != null && scaledBitmap !== bitmap) {
                scaledBitmap.recycle()
            }
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Gemini AI returned an empty palette response. Please try again.")
        }

        parsePaletteResponse(jsonString, stylePreference)
    }

    private fun parsePaletteResponse(jsonString: String, stylePreference: String): ColorPalette {
        val obj = JSONObject(jsonString)
        val paletteName = obj.optString("paletteName", "").trim()
        val mood = obj.optString("mood", "").trim()
        val coloringTip = obj.optString("coloringTip", "").trim()
        val swatchesArray = obj.optJSONArray("swatches")
            ?: throw IllegalStateException("AI response did not include color swatches.")

        val swatches = mutableListOf<ColorSwatch>()
        val seenHexes = mutableSetOf<String>()
        for (i in 0 until swatchesArray.length()) {
            val item = swatchesArray.optJSONObject(i) ?: continue
            val hex = ColorPalette.normalizeHex(item.optString("hex", "")) ?: continue
            if (!seenHexes.add(hex)) continue
            val name = item.optString("name", "").trim().ifBlank { "Swatch ${swatches.size + 1}" }
            val role = item.optString("role", "").trim().ifBlank { "Accent & detail shading" }
            swatches.add(ColorSwatch(name = name, hex = hex, role = role))
        }

        if (swatches.size < 3) {
            throw IllegalStateException("AI response did not produce enough valid hex colors. Please retry.")
        }

        return ColorPalette(
            paletteName = paletteName.ifBlank { "Custom ${stylePreference} Palette" },
            mood = mood.ifBlank { stylePreference },
            style = stylePreference,
            coloringTip = coloringTip.ifBlank { "Start with lighter base washes before layering darker shadows." },
            swatches = swatches.take(6)
        )
    }

    companion object {
        val STYLE_PRESETS = listOf(
            "Auto Match",
            "Cozy Pastel",
            "Vibrant Pop",
            "Earthy Natural",
            "Moody Jewel",
            "Warm Sunset"
        )
    }
}
