package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.CategoryTaxonomy
import com.example.data.LibraryFilter
import com.example.ui.LibraryCounts
import com.example.ui.theme.SageGreen
import com.example.ui.theme.SidebarSurface
import com.example.ui.theme.StorageNoteBg
import com.example.ui.theme.SubtleInk
import com.example.ui.theme.Terracotta
import com.example.ui.theme.TerracottaOnSoft
import com.example.ui.theme.TerracottaSoftBg

@Composable
fun SidebarContent(
    activeFilter: LibraryFilter,
    selectedCategory: String,
    selectedSubcategory: String,
    counts: LibraryCounts,
    showCloseButton: Boolean,
    onClose: () -> Unit,
    onSelectFilter: (LibraryFilter) -> Unit,
    onSelectCategory: (String) -> Unit,
    onSelectSubcategory: (String) -> Unit,
    onClearCategory: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(284.dp)
            .fillMaxHeight()
            .background(SidebarSurface)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        // Brand header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 2.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Terracotta),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_colornest_logo_1797701646011),
                    contentDescription = "ColorNest emblem",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(40.dp)
                )
            }
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(R.string.app_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.sp
                )
            }
            if (showCloseButton) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("sidebar_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.cd_close),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Scrollable nav + taxonomy
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            item {
                Text(
                    text = "LIBRARY",
                    style = MaterialTheme.typography.labelSmall,
                    color = SubtleInk,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            items(LibraryFilter.entries) { filter ->
                val count = when (filter) {
                    LibraryFilter.ALL -> counts.all.toString()
                    LibraryFilter.FAVORITES -> counts.favorites.toString()
                    LibraryFilter.USER_GALLERY -> counts.copies.toString()
                    LibraryFilter.IN_PROGRESS -> counts.inProgress.toString()
                    LibraryFilter.COMPLETED -> counts.completed.toString()
                    else -> ""
                }
                SidebarNavItem(
                    label = filter.label,
                    icon = filterIcon(filter),
                    badge = count,
                    selected = activeFilter == filter && selectedCategory.isEmpty(),
                    onClick = { onSelectFilter(filter) },
                    modifier = Modifier.testTag("filter_${filter.name.lowercase()}")
                )
            }

            item {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "CATEGORIES",
                        style = MaterialTheme.typography.labelSmall,
                        color = SubtleInk
                    )
                    if (selectedCategory.isNotEmpty()) {
                        TextButton(
                            onClick = onClearCategory,
                            modifier = Modifier.testTag("clear_category_button")
                        ) {
                            Text(
                                text = stringResource(R.string.action_clear),
                                style = MaterialTheme.typography.labelMedium,
                                color = TerracottaOnSoft
                            )
                        }
                    }
                }
            }

            items(CategoryTaxonomy.all, key = { it.name }) { category ->
                val isChosen = selectedCategory == category.name
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectCategory(category.name) }
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = category.name,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isChosen) TerracottaOnSoft else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = null,
                            tint = if (isChosen) TerracottaOnSoft else SubtleInk,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    AnimatedVisibility(visible = isChosen) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, bottom = 4.dp)
                        ) {
                            category.subcategories.forEach { sub ->
                                val subChosen = selectedSubcategory == sub.name
                                Text(
                                    text = sub.name,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = if (subChosen) FontWeight.Bold else FontWeight.Normal,
                                        fontSize = 11.5.sp
                                    ),
                                    color = if (subChosen) TerracottaOnSoft else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onSelectSubcategory(sub.name) }
                                        .padding(horizontal = 10.dp, vertical = 11.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom storage note & settings button
        Spacer(Modifier.height(10.dp))
        Surface(
            color = StorageNoteBg,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Cloud,
                    contentDescription = null,
                    tint = SageGreen,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = stringResource(R.string.storage_note_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF4C5E50)
                    )
                    Text(
                        text = stringResource(R.string.storage_note_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF776F64),
                        fontSize = 10.sp
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        SidebarNavItem(
            label = stringResource(R.string.settings_title),
            icon = Icons.Outlined.Settings,
            badge = "",
            selected = false,
            onClick = onOpenSettings,
            modifier = Modifier.testTag("sidebar_settings_button")
        )
    }
}

@Composable
private fun SidebarNavItem(
    label: String,
    icon: ImageVector,
    badge: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) TerracottaSoftBg else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) TerracottaOnSoft else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(11.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
            ),
            color = if (selected) TerracottaOnSoft else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (badge.isNotEmpty()) {
            Text(
                text = badge,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) TerracottaOnSoft else SubtleInk
            )
        }
    }
}

private fun filterIcon(filter: LibraryFilter): ImageVector = when (filter) {
    LibraryFilter.ALL -> Icons.Outlined.Layers
    LibraryFilter.USER_GALLERY -> Icons.Outlined.Collections
    LibraryFilter.ORIGINALS -> Icons.Outlined.Image
    LibraryFilter.FAVORITES -> Icons.Outlined.FavoriteBorder
    LibraryFilter.IN_PROGRESS -> Icons.Outlined.Schedule
    LibraryFilter.COMPLETED -> Icons.Outlined.CheckCircle
    LibraryFilter.EASY, LibraryFilter.MEDIUM, LibraryFilter.INTRICATE -> Icons.Outlined.StarOutline
}
