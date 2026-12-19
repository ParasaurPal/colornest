package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.colorNestDataStore: DataStore<Preferences> by preferencesDataStore(name = "colornest_prefs")

class PreferencesStore(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val correctionsKey = stringPreferencesKey("ai_tag_corrections_v1")

    suspend fun getCorrections(): List<TagCorrection> {
        val raw = context.colorNestDataStore.data.map { it[correctionsKey] }.first() ?: return emptyList()
        return runCatching { json.decodeFromString<List<TagCorrection>>(raw) }.getOrDefault(emptyList())
    }

    suspend fun rememberTagCorrection(before: AiTags, after: Art) {
        val changed = before.category != after.category ||
            before.subcategory != after.subcategory ||
            before.topic != after.topic ||
            before.difficulty != after.difficulty
        if (!changed) return

        val example = TagCorrection(
            beforeCategory = before.category,
            beforeSubcategory = before.subcategory,
            beforeTopic = before.topic,
            beforeDifficulty = before.difficulty,
            afterCategory = after.category,
            afterSubcategory = after.subcategory,
            afterTopic = after.topic,
            afterDifficulty = after.difficulty
        )
        context.colorNestDataStore.edit { prefs ->
            val current = prefs[correctionsKey]?.let {
                runCatching { json.decodeFromString<List<TagCorrection>>(it) }.getOrDefault(emptyList())
            }.orEmpty()
            val updated = (current + example).takeLast(60)
            prefs[correctionsKey] = json.encodeToString(updated)
        }
    }

    suspend fun buildCorrectionGuidance(): String {
        return getCorrections()
            .takeLast(15)
            .mapIndexed { i, e ->
                "${i + 1}. AI suggested ${e.beforeCategory} / ${e.beforeSubcategory} / ${e.beforeTopic} / ${e.beforeDifficulty}; " +
                    "user corrected it to ${e.afterCategory} / ${e.afterSubcategory} / ${e.afterTopic} / ${e.afterDifficulty}."
            }
            .joinToString("\n")
    }
}
