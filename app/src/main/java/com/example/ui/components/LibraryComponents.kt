package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.Art
import com.example.data.SortOption
import com.example.ui.LibraryCounts
import com.example.ui.theme.BorderLight
import com.example.ui.theme.BorderWarm
import com.example.ui.theme.BulkBarBg
import com.example.ui.theme.CardCaptionDark
import com.example.ui.theme.CardWhite
import com.example.ui.theme.DangerRed
import com.example.ui.theme.HeadingInk
import com.example.ui.theme.HeroBeige
import com.example.ui.theme.ImageWellBg
import com.example.ui.theme.MutedInk
import com.example.ui.theme.SageBorder
import com.example.ui.theme.SageDark
import com.example.ui.theme.SageTint
import com.example.ui.theme.SubtleInk
import com.example.ui.theme.Terracotta
import com.example.ui.theme.TerracottaOnSoft
import com.example.ui.theme.TerracottaSoftBg
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
fun WelcomeHeroCard(
    title: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = HeroBeige,
        modifier = modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_welcome_botanical_1797701645678),
                contentDescription = stringResource(R.string.cd_welcome_art),
                contentScale = ContentScale.Crop,
                alignment = Alignment.CenterEnd,
                modifier = Modifier.matchParentSize()
            )
            // Soft left-side warm scrim so text remains crisp on narrow screens
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to HeroBeige.copy(alpha = 0.94f),
                            0.55f to HeroBeige.copy(alpha = 0.78f),
                            1f to Color.Transparent
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .padding(horizontal = 22.dp, vertical = 22.dp)
            ) {
                Text(
                    text = stringResource(R.string.hero_eyebrow),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFA36A55)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (title == "Your collection") {
                        stringResource(R.string.hero_title_default)
                    } else title,
                    style = MaterialTheme.typography.displaySmall.copy(fontSize = 26.sp, lineHeight = 31.sp),
                    color = HeadingInk
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.hero_description),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp),
                    color = MutedInk
                )
            }
        }
    }
}

@Composable
fun StatsRow(
    counts: LibraryCounts,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StatCard(
            label = "COLLECTION",
            value = counts.all.toString(),
            subtitle = "pages saved",
            modifier = Modifier.weight(1f)
        )
        StatCard(
            label = "FAVORITES",
            value = counts.favorites.toString(),
            subtitle = "loved pages",
            modifier = Modifier.weight(1f)
        )
        StatCard(
            label = "USER GALLERY",
            value = counts.copies.toString(),
            subtitle = "colored copies",
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(13.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, BorderLight),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 1.sp),
                color = SubtleInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp),
                color = Color(0xFF51483F)
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                color = SubtleInk,
                maxLines = 1
            )
        }
    }
}

@Composable
fun LibraryToolbar(
    query: String,
    sortOption: SortOption,
    bulkMode: Boolean,
    onQueryChange: (String) -> Unit,
    onSortChange: (SortOption) -> Unit,
    onToggleBulk: () -> Unit,
    modifier: Modifier = Modifier
) {
    var sortExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Search box
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, BorderWarm),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = SubtleInk,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = stringResource(R.string.search_placeholder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SubtleInk
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = HeadingInk),
                        cursorBrush = SolidColor(Terracotta),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("search_input")
                    )
                }
                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = { onQueryChange("") },
                        modifier = Modifier.testTag("clear_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.cd_clear_search),
                            tint = SubtleInk,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Sort + Select row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                OutlinedButton(
                    onClick = { sortExpanded = true },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderWarm),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CardWhite,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("sort_dropdown_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.FilterList,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(sortOption.label, style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
                DropdownMenu(
                    expanded = sortExpanded,
                    onDismissRequest = { sortExpanded = false }
                ) {
                    SortOption.entries.forEach { opt ->
                        DropdownMenuItem(
                            text = { Text(opt.label) },
                            onClick = {
                                onSortChange(opt)
                                sortExpanded = false
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            OutlinedButton(
                onClick = onToggleBulk,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, if (bulkMode) BulkBarBg else BorderWarm),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = if (bulkMode) BulkBarBg else CardWhite,
                    contentColor = if (bulkMode) HeadingInk else MaterialTheme.colorScheme.onSurfaceVariant
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("bulk_select_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_select), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun BulkActionBar(
    selectedCount: Int,
    onSelectVisible: () -> Unit,
    onAddFavorites: () -> Unit,
    onMakeTransparent: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = BulkBarBg,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "$selectedCount selected",
                    style = MaterialTheme.typography.labelLarge,
                    color = HeadingInk
                )
                TextButton(
                    onClick = onSelectVisible,
                    modifier = Modifier.testTag("bulk_select_visible_button")
                ) {
                    Text("Select visible", color = TerracottaOnSoft, style = MaterialTheme.typography.labelMedium)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TextButton(
                    onClick = onAddFavorites,
                    enabled = selectedCount > 0,
                    modifier = Modifier.testTag("bulk_favorite_button")
                ) {
                    Text("Favorite", color = if (selectedCount > 0) TerracottaOnSoft else SubtleInk, fontSize = 11.5.sp)
                }
                TextButton(
                    onClick = onMakeTransparent,
                    enabled = selectedCount > 0,
                    modifier = Modifier.testTag("bulk_transparent_button")
                ) {
                    Text("Transparent PNG", color = if (selectedCount > 0) TerracottaOnSoft else SubtleInk, fontSize = 11.5.sp)
                }
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = onDelete,
                    enabled = selectedCount > 0,
                    modifier = Modifier.testTag("bulk_delete_button")
                ) {
                    Text("Delete", color = if (selectedCount > 0) DangerRed else SubtleInk, fontSize = 11.5.sp)
                }
            }
        }
    }
}

@Composable
fun ArtworkCard(
    art: Art,
    bulkMode: Boolean,
    isSelected: Boolean,
    onCardClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dateText = remember(art.created) {
        DateFormat.getDateInstance(DateFormat.SHORT).format(Date(art.created))
    }

    Surface(
        shape = RoundedCornerShape(13.dp),
        color = CardWhite,
        border = if (isSelected) BorderStroke(2.dp, Terracotta) else BorderStroke(1.dp, BorderLight),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .clickable(onClick = onCardClick)
            .testTag("art_card_${art.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Clean artwork preview well
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .background(ImageWellBg)
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = File(art.imagePath),
                    contentDescription = art.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                if (bulkMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) Terracotta else CardWhite)
                            .border(
                                width = 1.5.dp,
                                color = if (isSelected) Terracotta else Color(0xFFBDB3A7),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Selected",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }

            // Soft dark info panel below thumbnail matching original ColorNest card style
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardCaptionDark)
                    .padding(start = 11.dp, end = 4.dp, top = 8.dp, bottom = 9.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (art.copy) {
                        Surface(
                            color = SageTint,
                            border = BorderStroke(1.dp, SageBorder),
                            shape = RoundedCornerShape(5.dp)
                        ) {
                            Text(
                                text = "USER GALLERY",
                                color = SageDark,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.4.sp,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Details",
                            color = Color(0xFFF0D7CE),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = null,
                            tint = Color(0xFFF0D7CE),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = art.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.5.sp),
                        color = Color(0xFFFFF8EF),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.testTag("favorite_btn_${art.id}")
                    ) {
                        Icon(
                            imageVector = if (art.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = stringResource(R.string.cd_favorite),
                            tint = if (art.favorite) Terracotta else Color(0xFFD5C8BA),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Text(
                    text = art.topic.ifBlank { art.subcategory.ifBlank { art.category } },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                    color = Color(0xFFD8CCC0),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 8.dp)
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "${art.difficulty} · $dateText${if (art.isCompleted) " · Done" else ""}",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.5.sp),
                    color = Color(0xFFB5A89B),
                    maxLines = 1,
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
        }
    }
}

@Composable
fun EmptyLibraryView(
    hasAnyArtwork: Boolean,
    onImportClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 42.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFFF1E8DD)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Image,
                contentDescription = stringResource(R.string.cd_empty_icon),
                tint = Color(0xFFB47760),
                modifier = Modifier.size(30.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(
                if (hasAnyArtwork) R.string.empty_filtered_title else R.string.empty_library_title
            ),
            style = MaterialTheme.typography.headlineSmall,
            color = HeadingInk,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(
                if (hasAnyArtwork) R.string.empty_filtered_subtitle else R.string.empty_library_subtitle
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MutedInk,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = onImportClick,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Terracotta),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("empty_import_button")
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.action_import_first))
        }
    }
}
