package com.colornest.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.colornest.app.data.local.IllustrationEntity
import com.colornest.app.data.model.CategoryTaxonomy

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryBrowserSheet(
    allIllustrations: List<IllustrationEntity>,
    initialCategory: String?,
    initialSubcategory: String?,
    initialTopic: String?,
    isPickerMode: Boolean = false,
    pickerTitle: String? = null,
    onSelect: (category: String?, subcategory: String?, topic: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var browsingCategory by remember(initialCategory) { mutableStateOf(initialCategory) }
    var browsingSubcategory by remember(initialSubcategory) { mutableStateOf(initialSubcategory) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (browsingCategory != null) {
                    IconButton(
                        onClick = {
                            if (browsingSubcategory != null) {
                                browsingSubcategory = null
                            } else {
                                browsingCategory = null
                            }
                        },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            browsingSubcategory != null -> browsingSubcategory!!
                            browsingCategory != null -> browsingCategory!!
                            isPickerMode -> pickerTitle ?: "Choose Category"
                            else -> "Browse Categories"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (browsingCategory != null) {
                        Text(
                            text = if (browsingSubcategory != null) {
                                "$browsingCategory › Select Topic"
                            } else {
                                "Select Subcategory"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                        )
                    }
                }
                if (!isPickerMode && browsingCategory != null) {
                    TextButton(
                        onClick = {
                            onSelect(browsingCategory, browsingSubcategory, null)
                            onDismiss()
                        }
                    ) {
                        Text("Show All")
                    }
                } else if (!isPickerMode && initialCategory != null) {
                    TextButton(
                        onClick = {
                            onSelect(null, null, null)
                            onDismiss()
                        }
                    ) {
                        Text("Reset")
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when {
                    browsingCategory == null -> {
                        if (!isPickerMode) {
                            item {
                                TaxonomyRowItem(
                                    title = "All Categories",
                                    count = allIllustrations.size,
                                    isSelected = initialCategory == null,
                                    showChevron = false,
                                    onClick = {
                                        onSelect(null, null, null)
                                        onDismiss()
                                    }
                                )
                            }
                        }
                        val displayedCategories = if (isPickerMode) {
                            CategoryTaxonomy.categories.filterNot {
                                it.name.equals(CategoryTaxonomy.UNCATEGORIZED_CATEGORY, ignoreCase = true)
                            }
                        } else {
                            CategoryTaxonomy.categories.filter { categoryNode ->
                                allIllustrations.any { it.category.equals(categoryNode.name, ignoreCase = true) }
                            }
                        }
                        items(displayedCategories, key = { it.name }) { categoryNode ->
                            val count = allIllustrations.count {
                                it.category.equals(categoryNode.name, ignoreCase = true)
                            }
                            TaxonomyRowItem(
                                title = categoryNode.name,
                                count = if (isPickerMode) null else count,
                                isSelected = initialCategory.equals(categoryNode.name, ignoreCase = true),
                                showChevron = true,
                                onClick = { browsingCategory = categoryNode.name }
                            )
                        }
                    }
                    browsingSubcategory == null -> {
                        if (isPickerMode) {
                            item(key = "apply_category_only") {
                                TaxonomyRowItem(
                                    title = "Apply \"$browsingCategory\" (General)",
                                    count = null,
                                    isSelected = initialCategory.equals(browsingCategory, ignoreCase = true) &&
                                        initialSubcategory.isNullOrBlank(),
                                    showChevron = false,
                                    onClick = {
                                        onSelect(browsingCategory, "", "")
                                        onDismiss()
                                    },
                                    tag = "picker_apply_category_only"
                                )
                            }
                        }
                        val allSubcategories = CategoryTaxonomy.subcategoriesFor(browsingCategory!!)
                        val subcategories = if (isPickerMode) {
                            allSubcategories
                        } else {
                            allSubcategories.filter { subNode ->
                                allIllustrations.any {
                                    it.category.equals(browsingCategory, ignoreCase = true) &&
                                        it.subcategory.equals(subNode.name, ignoreCase = true)
                                }
                            }
                        }
                        items(subcategories, key = { it.name }) { subNode ->
                            val count = allIllustrations.count {
                                it.category.equals(browsingCategory, ignoreCase = true) &&
                                    it.subcategory.equals(subNode.name, ignoreCase = true)
                            }
                            val hasTopics = if (isPickerMode) {
                                subNode.topics.isNotEmpty()
                            } else {
                                subNode.topics.any { topicName ->
                                    allIllustrations.any {
                                        it.category.equals(browsingCategory, ignoreCase = true) &&
                                            it.subcategory.equals(subNode.name, ignoreCase = true) &&
                                            it.topic.equals(topicName, ignoreCase = true)
                                    }
                                }
                            }
                            TaxonomyRowItem(
                                title = subNode.name,
                                count = if (isPickerMode) null else count,
                                isSelected = initialSubcategory.equals(subNode.name, ignoreCase = true),
                                showChevron = hasTopics,
                                onClick = {
                                    if (hasTopics) {
                                        browsingSubcategory = subNode.name
                                    } else {
                                        onSelect(browsingCategory, subNode.name, "")
                                        onDismiss()
                                    }
                                }
                            )
                        }
                    }
                    else -> {
                        val allTopics = CategoryTaxonomy.topicsFor(browsingCategory!!, browsingSubcategory!!)
                        val topics = if (isPickerMode) {
                            allTopics
                        } else {
                            allTopics.filter { topic ->
                                allIllustrations.any {
                                    it.category.equals(browsingCategory, ignoreCase = true) &&
                                        it.subcategory.equals(browsingSubcategory, ignoreCase = true) &&
                                        it.topic.equals(topic, ignoreCase = true)
                                }
                            }
                        }
                        if (isPickerMode) {
                            item(key = "apply_subcategory_only") {
                                TaxonomyRowItem(
                                    title = "Apply \"$browsingSubcategory\" (No specific topic)",
                                    count = null,
                                    isSelected = initialCategory.equals(browsingCategory, ignoreCase = true) &&
                                        initialSubcategory.equals(browsingSubcategory, ignoreCase = true) &&
                                        initialTopic.isNullOrBlank(),
                                    showChevron = false,
                                    onClick = {
                                        onSelect(browsingCategory, browsingSubcategory, "")
                                        onDismiss()
                                    },
                                    tag = "picker_apply_subcategory_only"
                                )
                            }
                        } else {
                            item {
                                val count = allIllustrations.count {
                                    it.category.equals(browsingCategory, ignoreCase = true) &&
                                        it.subcategory.equals(browsingSubcategory, ignoreCase = true)
                                }
                                TaxonomyRowItem(
                                    title = "All $browsingSubcategory",
                                    count = count,
                                    isSelected = initialSubcategory.equals(browsingSubcategory, ignoreCase = true) &&
                                        initialTopic.isNullOrBlank(),
                                    showChevron = false,
                                    onClick = {
                                        onSelect(browsingCategory, browsingSubcategory, null)
                                        onDismiss()
                                    }
                                )
                            }
                        }
                        items(topics, key = { it }) { topic ->
                            val count = allIllustrations.count {
                                it.category.equals(browsingCategory, ignoreCase = true) &&
                                    it.subcategory.equals(browsingSubcategory, ignoreCase = true) &&
                                    it.topic.equals(topic, ignoreCase = true)
                            }
                            TaxonomyRowItem(
                                title = topic,
                                count = if (isPickerMode) null else count,
                                isSelected = initialTopic.equals(topic, ignoreCase = true),
                                showChevron = false,
                                onClick = {
                                    onSelect(browsingCategory, browsingSubcategory, topic)
                                    onDismiss()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TaxonomyRowItem(
    title: String,
    count: Int?,
    isSelected: Boolean,
    showChevron: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tag: String = "taxonomy_item_$title"
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (count != null && count > 0) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.padding(end = 8.dp)
                ) {
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            if (showChevron) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            } else if (isSelected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
