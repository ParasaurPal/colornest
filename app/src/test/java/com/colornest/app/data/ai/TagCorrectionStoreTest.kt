package com.colornest.app.data.ai

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.colornest.app.data.local.IllustrationEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TagCorrectionStoreTest {
    private lateinit var context: Context
    private lateinit var store: TagCorrectionStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("colornest_ai_learning", Context.MODE_PRIVATE)
            .edit().clear().commit()
        store = TagCorrectionStore(context)
    }

    @Test
    fun manualClassificationCorrectionsBecomePromptGuidance() {
        val before = illustration(category = "Animals", subcategory = "Woodland", topic = "Foxes")
        val after = before.copy(category = "Nature", subcategory = "Woodland", topic = "Foxes")

        store.remember(before, after)

        val guidance = store.promptGuidance()
        assertTrue(guidance.contains("Animals"))
        assertTrue(guidance.contains("Nature"))
        assertTrue(guidance.contains("Foxes"))
    }

    @Test
    fun unchangedClassificationDoesNotCreateLearningExample() {
        val item = illustration(category = "Animals", subcategory = "Woodland", topic = "Foxes")

        store.remember(item, item.copy())

        assertFalse(store.promptGuidance().isNotBlank())
    }

    private fun illustration(category: String, subcategory: String, topic: String) =
        IllustrationEntity(
            id = 1L,
            title = "Woodland Fox",
            subject = topic,
            difficulty = "Medium",
            theme = "Nature",
            description = "A fox in a woodland scene.",
            localImagePath = "",
            driveImageId = null,
            pdfName = "",
            category = category,
            subcategory = subcategory,
            topic = topic
        )
}
