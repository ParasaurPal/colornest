package com.example.firebase

import android.graphics.Bitmap
import android.util.Log
import com.example.data.AiTags
import com.example.data.Art
import com.example.data.CategoryTaxonomy
import com.example.data.DifficultyOptions
import com.example.data.ImageProcessor
import com.example.data.PaletteColor
import com.example.data.PaletteData
import com.example.data.PreferencesStore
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

private const val TAG = "GeminiArtworkService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val HEX_COLOR_REGEX = Regex("^#[0-9a-fA-F]{6}$")
private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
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

class GeminiArtworkService(
    private val preferencesStore: PreferencesStore
) {
    private val tagSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Concise, descriptive title for this coloring page."),
            "category" to Schema.string(description = "Exact top-level category name from the taxonomy."),
            "subcategory" to Schema.string(description = "Exact subcategory name under the chosen category."),
            "topic" to Schema.string(description = "Exact topic under the chosen subcategory, or empty string."),
            "difficulty" to Schema.enumeration(
                values = DifficultyOptions.options,
                description = "Complexity level of the line art."
            ),
            "theme" to Schema.string(description = "Overall mood or aesthetic theme."),
            "description" to Schema.string(description = "Short 1-sentence description of the illustration.")
        )
    )

    private val paletteSchema = Schema.obj(
        properties = mapOf(
            "name" to Schema.string(description = "Creative name for this five-color palette."),
            "mood" to Schema.string(description = "Short 2-4 word mood summary."),
            "tip" to Schema.string(description = "Practical 1-sentence blending or shading tip."),
            "colors" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(description = "Evocative color name."),
                        "hex" to Schema.string(description = "6-digit hex color code (#RRGGBB)."),
                        "role" to Schema.string(description = "Where to apply this color on the illustration.")
                    )
                ),
                description = "Exactly five harmonious colors."
            )
        )
    )

    private fun buildTagModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = content {
                text("You are a precise coloring-page archivist. Classify line-art illustrations strictly using the provided taxonomy hierarchy.")
            },
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = tagSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private fun buildPaletteModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = content {
                text("You are an expert colorist designing harmonious five-color palettes for coloring book pages with balanced lights, midtones, and rich accents.")
            },
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = paletteSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryTagModel by lazy { buildTagModel(PRIMARY_MODEL, ThinkingLevel.LOW) }
    private val fallbackTagModel by lazy { buildTagModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }
    private val primaryPaletteModel by lazy { buildPaletteModel(PRIMARY_MODEL, ThinkingLevel.LOW) }
    private val fallbackPaletteModel by lazy { buildPaletteModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_REGEX.containsMatchIn(message) ||
                TRANSIENT_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private suspend fun streamJsonResponse(
        model: GenerativeModel,
        bitmap: Bitmap,
        promptText: String
    ): String {
        val inputContent = content {
            image(bitmap)
            text(promptText)
        }
        val buffer = StringBuilder()
        model.generateContentStream(inputContent).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
            }
        }
        return buffer.toString().trim()
    }

    suspend fun tagArtwork(art: Art): AiTags = withContext(Dispatchers.IO) {
        val bitmap = ImageProcessor.compositeOnWhiteForAi(art.imagePath, maxDim = 1024)
            ?: throw IllegalStateException("Could not load artwork image for Gemini analysis.")
        try {
            val validCategories = CategoryTaxonomy.aiTaggableCategories.map { it.name }
            val hierarchy = CategoryTaxonomy.buildPromptHierarchy()
            val learned = preferencesStore.buildCorrectionGuidance()

            val prompt = buildString {
                appendLine("Analyze this coloring-page line-art image and return JSON with title, category, subcategory, topic, difficulty, theme, and description.")
                appendLine("Category must be exactly one of: ${validCategories.joinToString("; ")}.")
                appendLine("Use only the exact subcategory and topic hierarchy below; topic must be an exact listed topic or an empty string when none applies.")
                appendLine(hierarchy)
                appendLine("Difficulty must be Easy, Medium, or Intricate.")
                appendLine("Existing title: ${art.title.take(200)}.")
                if (learned.isNotBlank()) {
                    appendLine("User correction examples (learn these preferences; apply only when relevant):")
                    appendLine(learned)
                    appendLine("Use correction examples as guidance only when relevant; never force an unrelated correction.")
                }
            }

            val rawJson = runWithFallback(primaryTagModel, fallbackTagModel) { model ->
                streamJsonResponse(model, bitmap, prompt)
            }
            if (rawJson.isBlank()) {
                throw IllegalStateException("Gemini returned an empty response. Try again.")
            }

            val obj = JSONObject(rawJson)
            val rawCategory = obj.optString("category")
            val rawSubcategory = obj.optString("subcategory")
            val rawTopic = obj.optString("topic")
            val rawDifficulty = obj.optString("difficulty")

            val matchedCat = CategoryTaxonomy.aiTaggableCategories.find { it.name == rawCategory }
                ?: throw IllegalStateException("Gemini returned a category outside the ColorNest taxonomy. Try again.")
            val matchedSub = matchedCat.subcategories.find { it.name == rawSubcategory }
                ?: throw IllegalStateException("Gemini returned a subcategory outside the ColorNest taxonomy. Try again.")
            if (rawDifficulty !in DifficultyOptions.options) {
                throw IllegalStateException("Gemini returned an invalid difficulty level. Try again.")
            }

            AiTags(
                title = obj.optString("title").trim().ifEmpty { art.title.ifEmpty { "Untitled Page" } },
                category = matchedCat.name,
                subcategory = matchedSub.name,
                topic = if (rawTopic in matchedSub.topics) rawTopic else "",
                difficulty = rawDifficulty,
                theme = obj.optString("theme").trim().ifEmpty { "Creative" },
                description = obj.optString("description").trim().ifEmpty { "A coloring book illustration page." }
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Tagging timed out after fallback attempt", e)
            throw IllegalStateException("Auto-tagging timed out. Please try again.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini artwork tagging failed", e)
            throw e
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun generatePalette(art: Art, style: String = "Auto Match"): PaletteData =
        withContext(Dispatchers.IO) {
            val bitmap = ImageProcessor.compositeOnWhiteForAi(art.imagePath, maxDim = 1024)
                ?: throw IllegalStateException("Could not load artwork image for palette generation.")
            try {
                val safeStyle = style.trim().ifEmpty { "Auto Match" }.take(80)
                val prompt = "Create a practical five-color coloring palette inspired by this page. " +
                    "Palette style preference: $safeStyle. Respect this style while keeping the colors usable for the actual subjects. " +
                    "Return JSON with name, mood, tip, and exactly five colors. Each color must have name, hex (#RRGGBB), and role. " +
                    "Context category: ${art.category.take(120)}; theme: ${art.theme.take(120)}."

                val rawJson = runWithFallback(primaryPaletteModel, fallbackPaletteModel) { model ->
                    streamJsonResponse(model, bitmap, prompt)
                }
                if (rawJson.isBlank()) {
                    throw IllegalStateException("Gemini returned an empty palette response. Try again.")
                }

                val obj = JSONObject(rawJson)
                val colorsArr = obj.optJSONArray("colors")
                    ?: throw IllegalStateException("Gemini returned an invalid five-color palette. Try again.")

                val colors = mutableListOf<PaletteColor>()
                for (i in 0 until colorsArr.length()) {
                    val entry = colorsArr.optJSONObject(i) ?: continue
                    val hex = entry.optString("hex").trim().uppercase()
                    if (HEX_COLOR_REGEX.matches(hex)) {
                        colors += PaletteColor(
                            name = entry.optString("name").trim().ifEmpty { "Color" },
                            hex = hex,
                            role = entry.optString("role").trim().ifEmpty { "Accent" }
                        )
                    }
                }
                if (colors.size != 5) {
                    throw IllegalStateException("Gemini returned an invalid five-color palette. Try again.")
                }

                PaletteData(
                    name = obj.optString("name").trim().ifEmpty { "$safeStyle Palette" },
                    mood = obj.optString("mood").trim().ifEmpty { safeStyle },
                    tip = obj.optString("tip").trim().ifEmpty {
                        "Lay down the lightest tones first, then build depth with midtones and finish with accents."
                    },
                    style = safeStyle,
                    colors = colors
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Palette generation timed out after fallback attempt", e)
                throw IllegalStateException("Palette generation timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini palette generation failed", e)
                throw e
            } finally {
                bitmap.recycle()
            }
        }
}
