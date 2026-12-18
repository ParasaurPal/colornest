package com.colornest.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FilterNone
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import com.colornest.app.AppCheckHelper
import com.colornest.app.BuildConfig
import com.colornest.app.R
import com.colornest.app.data.local.IllustrationEntity
import com.colornest.app.data.model.CategoryTaxonomy

@Composable
fun CategorySidebar(
    allIllustrations: List<IllustrationEntity>,
    darkTheme: Boolean,
    onDarkThemeChange: (Boolean) -> Unit,
    selectedCategory: String?,
    selectedSubcategory: String?,
    selectedTopic: String?,
    onSelectCategory: (category: String?, subcategory: String?, topic: String?) -> Unit,
    onScanDuplicates: () -> Unit = {},
    onDeleteCopiesFromPhone: () -> Unit = {},
    isDriveConnected: Boolean = false,
    isOrganizingDrive: Boolean = false,
    onSyncDriveOriginals: () -> Unit = {},
    onDeleteOriginalsFromPhone: () -> Unit = {},
    onClearLibrary: () -> Unit = {},
    onCheckForUpdates: () -> Unit = {}
) {
    val phoneCopyCount = remember(allIllustrations) { allIllustrations.count { it.isCopy } }
    val phoneOriginalsCount = remember(allIllustrations) {
        allIllustrations.count { !it.isCopy && it.localImagePath.isNotBlank() }
    }
    val nonEmptyCategories = remember(allIllustrations) {
        CategoryTaxonomy.categories.mapNotNull { categoryNode ->
            val catCount = allIllustrations.count {
                it.category.equals(categoryNode.name, ignoreCase = true)
            }
            if (catCount == 0) {
                null
            } else {
                val nonEmptySubs = categoryNode.subcategories.mapNotNull { subNode ->
                    val subCount = allIllustrations.count {
                        it.category.equals(categoryNode.name, ignoreCase = true) &&
                            it.subcategory.equals(subNode.name, ignoreCase = true)
                    }
                    if (subCount == 0) {
                        null
                    } else {
                        val nonEmptyTopics = subNode.topics.mapNotNull { topicName ->
                            val topicCount = allIllustrations.count {
                                it.category.equals(categoryNode.name, ignoreCase = true) &&
                                    it.subcategory.equals(subNode.name, ignoreCase = true) &&
                                    it.topic.equals(topicName, ignoreCase = true)
                            }
                            if (topicCount > 0) topicName to topicCount else null
                        }
                        SidebarSubcategoryEntry(subNode.name, subCount, nonEmptyTopics)
                    }
                }
                SidebarCategoryEntry(categoryNode.name, catCount, nonEmptySubs)
            }
        }
    }

    val userGalleryEntry = remember(allIllustrations) {
        val items = allIllustrations.filter {
            it.isCopy || it.category.equals(CategoryTaxonomy.USER_GALLERY_CATEGORY, ignoreCase = true)
        }
        if (items.isEmpty()) {
            null
        } else {
            val subGroups = items
                .mapNotNull { it.subcategory.takeIf { sub -> sub.isNotBlank() } }
                .distinct()
                .map { subName ->
                    val subItems = items.filter { it.subcategory.equals(subName, ignoreCase = true) }
                    val topics = subItems
                        .mapNotNull { it.topic.takeIf { t -> t.isNotBlank() } }
                        .distinct()
                        .map { topicName ->
                            topicName to subItems.count { it.topic.equals(topicName, ignoreCase = true) }
                        }
                    SidebarSubcategoryEntry(subName, subItems.size, topics)
                }
            SidebarCategoryEntry(CategoryTaxonomy.USER_GALLERY_CATEGORY, items.size, subGroups)
        }
    }

    val displayedEntries = remember(userGalleryEntry, nonEmptyCategories) {
        if (userGalleryEntry != null) {
            listOf(userGalleryEntry) + nonEmptyCategories
        } else {
            nonEmptyCategories
        }
    }

    var expandedCategory by remember(selectedCategory) { mutableStateOf(selectedCategory) }
    var expandedSubcategory by remember(selectedSubcategory) { mutableStateOf(selectedSubcategory) }

    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .widthIn(min = 280.dp, max = 330.dp)
            .testTag("category_sidebar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .height(116.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        painter = painterResource(id = R.drawable.img_sidebar_header_1796756127078),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                                    )
                                )
                            )
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ColorNest Studio",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${allIllustrations.size} ${if (allIllustrations.size == 1) "page" else "pages"} in collection",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        MinimalSwatchDots(dotSize = 7.dp)
                    }
                }
            }

            SketchbookDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                item(key = "all_categories") {
                    NavigationDrawerItem(
                        icon = {
                            Icon(
                                imageVector = Icons.Default.PhotoLibrary,
                                contentDescription = null
                            )
                        },
                        label = {
                            Text(
                                text = "All Categories",
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        badge = {
                            CountPill(count = allIllustrations.size, isSelected = selectedCategory == null)
                        },
                        selected = selectedCategory == null,
                        onClick = { onSelectCategory(null, null, null) },
                        modifier = Modifier.testTag("sidebar_all_categories")
                    )
                }

                if (displayedEntries.isEmpty()) {
                    item(key = "empty_categories_hint") {
                        Text(
                            text = "Only categories with images appear here. Import PDFs or images to sort them automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)
                        )
                    }
                } else {
                    items(displayedEntries, key = { it.name }) { catEntry ->
                        val isCatSelected = selectedCategory.equals(catEntry.name, ignoreCase = true) &&
                            selectedSubcategory == null
                        val isExpanded = expandedCategory.equals(catEntry.name, ignoreCase = true)

                        Column(modifier = Modifier.fillMaxWidth()) {
                            SidebarRow(
                                title = catEntry.name,
                                count = catEntry.count,
                                isSelected = isCatSelected,
                                hasChildren = catEntry.subcategories.isNotEmpty(),
                                isExpanded = isExpanded,
                                indentDp = 0,
                                onSelect = {
                                    onSelectCategory(catEntry.name, null, null)
                                },
                                onToggleExpand = {
                                    expandedCategory = if (isExpanded) null else catEntry.name
                                    expandedSubcategory = null
                                }
                            )

                            AnimatedVisibility(visible = isExpanded && catEntry.subcategories.isNotEmpty()) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
                                ) {
                                    catEntry.subcategories.forEach { subEntry ->
                                        val isSubSelected = selectedCategory.equals(catEntry.name, ignoreCase = true) &&
                                            selectedSubcategory.equals(subEntry.name, ignoreCase = true) &&
                                            selectedTopic.isNullOrBlank()
                                        val isSubExpanded = expandedSubcategory.equals(subEntry.name, ignoreCase = true)

                                        SidebarRow(
                                            title = subEntry.name,
                                            count = subEntry.count,
                                            isSelected = isSubSelected,
                                            hasChildren = subEntry.topics.isNotEmpty(),
                                            isExpanded = isSubExpanded,
                                            indentDp = 16,
                                            onSelect = {
                                                onSelectCategory(catEntry.name, subEntry.name, null)
                                            },
                                            onToggleExpand = {
                                                expandedSubcategory = if (isSubExpanded) null else subEntry.name
                                            }
                                        )

                                        AnimatedVisibility(visible = isSubExpanded && subEntry.topics.isNotEmpty()) {
                                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                subEntry.topics.forEach { (topicName, topicCount) ->
                                                    val isTopicSelected = selectedCategory.equals(catEntry.name, ignoreCase = true) &&
                                                        selectedSubcategory.equals(subEntry.name, ignoreCase = true) &&
                                                        selectedTopic.equals(topicName, ignoreCase = true)

                                                    SidebarRow(
                                                        title = topicName,
                                                        count = topicCount,
                                                        isSelected = isTopicSelected,
                                                        hasChildren = false,
                                                        isExpanded = false,
                                                        indentDp = 32,
                                                        onSelect = {
                                                            onSelectCategory(catEntry.name, subEntry.name, topicName)
                                                        },
                                                        onToggleExpand = {}
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            SketchbookDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 8.dp)
                    .testTag("sidebar_theme_toggle"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (darkTheme) Icons.Default.DarkMode else Icons.Default.LightMode,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (darkTheme) "Dark mode" else "Light mode",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Choose the app appearance",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = darkTheme,
                    onCheckedChange = onDarkThemeChange,
                    modifier = Modifier.testTag("dark_light_mode_switch")
                )
            }

            AppCheckDebugTokenCard()

            OutlinedButton(
                onClick = onCheckForUpdates,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).testTag("sidebar_check_updates")
            ) {
                Text("Check for Updates")
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onScanDuplicates,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("sidebar_scan_duplicates")
            ) {
                Icon(
                    imageVector = Icons.Default.FilterNone,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Scan for Duplicates",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onSyncDriveOriginals,
                enabled = !isOrganizingDrive,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("sidebar_sync_drive_originals")
            ) {
                if (isOrganizingDrive) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.CloudSync,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        isOrganizingDrive -> "Syncing Drive Originals..."
                        isDriveConnected -> "Sync Drive Originals & Shortcuts"
                        else -> "Connect Drive for Originals"
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (phoneOriginalsCount > 0) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onDeleteOriginalsFromPhone,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("sidebar_delete_originals")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Delete Originals from Phone ($phoneOriginalsCount)",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (phoneCopyCount > 0) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onDeleteCopiesFromPhone,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("sidebar_delete_copies")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Delete Copies from Phone ($phoneCopyCount)",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = onClearLibrary,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                    contentColor = MaterialTheme.colorScheme.error
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("sidebar_clear_library")
            ) {
                Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Clear ColorNest Library", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SidebarRow(
    title: String,
    count: Int,
    isSelected: Boolean,
    hasChildren: Boolean,
    isExpanded: Boolean,
    indentDp: Int,
    onSelect: () -> Unit,
    onToggleExpand: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0f)
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = indentDp.dp)
            .clickable(onClick = onSelect)
            .testTag("sidebar_category_$title")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(start = 14.dp, end = if (hasChildren) 4.dp else 14.dp, top = 4.dp, bottom = 4.dp)
        ) {
            Text(
                text = title,
                style = if (indentDp == 0) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                fontWeight = if (isSelected || indentDp == 0) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(6.dp))
            CountPill(count = count, isSelected = isSelected)
            if (hasChildren) {
                IconButton(
                    onClick = onToggleExpand,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (isExpanded) "Collapse $title" else "Expand $title",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CountPill(count: Int, isSelected: Boolean) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        }
    ) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (isSelected) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

private data class SidebarCategoryEntry(
    val name: String,
    val count: Int,
    val subcategories: List<SidebarSubcategoryEntry>
)

private data class SidebarSubcategoryEntry(
    val name: String,
    val count: Int,
    val topics: List<Pair<String, Int>>
)

@Composable
private fun AppCheckDebugTokenCard() {
    if (!BuildConfig.DEBUG) return
    val context = LocalContext.current
    val debugToken = remember { AppCheckHelper.getDebugToken(context) }
    if (debugToken.isNullOrBlank()) return
    val clipboardManager = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .testTag("app_check_debug_token_card")
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Firebase App Check debug token",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(debugToken))
                        copied = true
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.height(28.dp)
                ) {
                    Text(if (copied) "Copied!" else "Copy", style = MaterialTheme.typography.labelSmall)
                }
            }
            Text(
                text = debugToken,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
