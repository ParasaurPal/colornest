package com.colornest.app.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.colornest.app.data.model.CategoryTaxonomy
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

data class IllustrationTags(
    val title: String,
    val category: String,
    val subcategory: String,
    val topic: String,
    val subject: String,
    val difficulty: String,
    val theme: String,
    val description: String
)

class GeminiTaggingService(context: Context) {
    private val correctionStore = TagCorrectionStore(context.applicationContext)
    private val TAG = "GeminiTaggingService"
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

    private val taggingSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "A creative, concise title for this coloring illustration"),
            "category" to Schema.enumeration(
                values = CategoryTaxonomy.allCategoryNames(),
                description = "Exact top-level category name from the provided taxonomy"
            ),
            "subcategory" to Schema.string(description = "Exact subcategory name belonging to the chosen category"),
            "topic" to Schema.string(description = "Exact specific topic under the chosen subcategory, or empty string if the subcategory has no child topics"),
            "difficulty" to Schema.enumeration(
                values = listOf("Easy", "Medium", "Intricate"),
                description = "Coloring complexity based on line density and detail"
            ),
            "theme" to Schema.string(description = "Overall mood or aesthetic theme (e.g. Whimsical, Nature, Cozy, Adventure)"),
            "description" to Schema.string(description = "A short 1-sentence description of the illustration details")
        )
    )

    private val taxonomyInstruction by lazy {
        content {
            text(
                """
                You are an expert art archivist sorting coloring book illustrations into a strict category taxonomy.
                Always select the SINGLE best matching Category, Subcategory, and Topic from this exact hierarchy:

                ${CategoryTaxonomy.toPromptOutline()}

                Rules:
                1. 'category' MUST be one of the top-level category names verbatim.
                2. 'subcategory' MUST be a subcategory listed directly under that 'category'.
                3. 'topic' MUST be one of the comma-separated items listed under that 'subcategory' (or "" if that subcategory has no items).
                4. 'difficulty' MUST be Easy (large simple shapes), Medium (balanced detail), or Intricate (fine patterns/dense linework).
                """.trimIndent()
            )
        }
    }

    private fun config(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = taggingSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = config(ThinkingLevel.LOW),
            systemInstruction = taxonomyInstruction
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = config(ThinkingLevel.MINIMAL),
            systemInstruction = taxonomyInstruction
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

    private suspend fun generateJsonWithFailover(bitmap: Bitmap, correctionGuidance: String): String {
        val prompt = content {
            text("Analyze this coloring book page and classify it into the exact Category, Subcategory, Topic, Difficulty, Theme, Title, and Description.")
            if (correctionGuidance.isNotBlank()) text("Use these previous user corrections as preferences when relevant, but never force unrelated examples:\n$correctionGuidance")
            image(bitmap)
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
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }

        return withTimeout(FALLBACK_TIMEOUT_MS) { streamFrom(fallbackModel) }
    }

    suspend fun tagIllustration(bitmap: Bitmap): IllustrationTags = withContext(Dispatchers.IO) {
        val maxDim = maxOf(bitmap.width, bitmap.height)
        val aiBitmap = if (maxDim > 1024) {
            val scale = 1024f / maxDim.toFloat()
            val targetW = (bitmap.width * scale).toInt().coerceAtLeast(1)
            val targetH = (bitmap.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        } else {
            bitmap
        }

        val correctionGuidance = correctionStore.promptGuidance()
        val jsonString = try {
            generateJsonWithFailover(aiBitmap, correctionGuidance)
        } finally {
            if (aiBitmap !== bitmap) {
                aiBitmap.recycle()
            }
        }
        if (jsonString.isBlank()) {
            return@withContext defaultTags()
        }

        try {
            val json = JSONObject(jsonString)
            val normalized = CategoryTaxonomy.normalizeClassification(
                rawCategory = json.optString("category", ""),
                rawSubcategory = json.optString("subcategory", ""),
                rawTopic = json.optString("topic", "")
            )
            val difficultyRaw = json.optString("difficulty", "Medium")
            val difficulty = when {
                difficultyRaw.equals("Easy", ignoreCase = true) -> "Easy"
                difficultyRaw.equals("Intricate", ignoreCase = true) -> "Intricate"
                else -> "Medium"
            }

            IllustrationTags(
                title = json.optString("title", "Coloring Page").ifBlank { "Coloring Page" },
                category = normalized.category,
                subcategory = normalized.subcategory,
                topic = normalized.topic,
                subject = normalized.topic.ifBlank { normalized.subcategory },
                difficulty = difficulty,
                theme = json.optString("theme", "Creative").ifBlank { "Creative" },
                description = json.optString("description", "A coloring book illustration page.")
                    .ifBlank { "A coloring book illustration page." }
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse JSON response: $jsonString", e)
            defaultTags()
        }
    }

    fun rememberCorrection(before: com.colornest.app.data.local.IllustrationEntity, after: com.colornest.app.data.local.IllustrationEntity) {
        correctionStore.remember(before, after)
    }

    private fun defaultTags(): IllustrationTags {
        val fallback = CategoryTaxonomy.normalizeClassification(
            rawCategory = "Abstract, Artistic & Experimental",
            rawSubcategory = "Line Art",
            rawTopic = "Detailed Line Art"
        )
        return IllustrationTags(
            title = "Untitled Illustration",
            category = fallback.category,
            subcategory = fallback.subcategory,
            topic = fallback.topic,
            subject = fallback.topic.ifBlank { fallback.subcategory },
            difficulty = "Medium",
            theme = "Art",
            description = "A coloring page illustration."
        )
    }
}
