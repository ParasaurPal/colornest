package com.colornest.app.data.ai

import android.content.Context
import com.colornest.app.data.local.IllustrationEntity
import org.json.JSONArray
import org.json.JSONObject

/** Stores a small, device-local set of user tag corrections for future Gemini prompts. */
class TagCorrectionStore(context: Context) {
    private val preferences = context.getSharedPreferences("colornest_ai_learning", Context.MODE_PRIVATE)

    fun remember(before: IllustrationEntity, after: IllustrationEntity) {
        val changed = before.category != after.category ||
            before.subcategory != after.subcategory ||
            before.topic != after.topic ||
            before.difficulty != after.difficulty
        if (!changed) return

        val examples = runCatching {
            JSONArray(preferences.getString(KEY_EXAMPLES, "[]"))
        }.getOrDefault(JSONArray())
        val example = JSONObject()
            .put("before", JSONObject()
                .put("category", before.category)
                .put("subcategory", before.subcategory)
                .put("topic", before.topic)
                .put("difficulty", before.difficulty))
            .put("after", JSONObject()
                .put("category", after.category)
                .put("subcategory", after.subcategory)
                .put("topic", after.topic)
                .put("difficulty", after.difficulty))
        examples.put(example)
        while (examples.length() > MAX_EXAMPLES) examples.remove(0)
        preferences.edit().putString(KEY_EXAMPLES, examples.toString()).apply()
    }

    fun promptGuidance(): String {
        val examples = runCatching {
            JSONArray(preferences.getString(KEY_EXAMPLES, "[]"))
        }.getOrDefault(JSONArray())
        val start = (examples.length() - PROMPT_EXAMPLES).coerceAtLeast(0)
        return buildString {
            for (index in start until examples.length()) {
                val item = examples.optJSONObject(index) ?: continue
                val before = item.optJSONObject("before") ?: continue
                val after = item.optJSONObject("after") ?: continue
                append("${index - start + 1}. AI/library tags were ")
                append(listOf("category", "subcategory", "topic", "difficulty").joinToString(" / ") {
                    before.optString(it)
                })
                append("; the user corrected them to ")
                append(listOf("category", "subcategory", "topic", "difficulty").joinToString(" / ") {
                    after.optString(it)
                })
                append(".\n")
            }
        }.trim()
    }

    private companion object {
        const val KEY_EXAMPLES = "tag_corrections"
        const val MAX_EXAMPLES = 60
        const val PROMPT_EXAMPLES = 15
    }
}
