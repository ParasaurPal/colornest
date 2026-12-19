package com.example.ui

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.data.Art
import com.example.data.LibraryFilter
import com.example.ui.components.ArtworkCard
import com.example.ui.components.BulkActionBar
import com.example.ui.components.DetailModal
import com.example.ui.components.EmptyLibraryView
import com.example.ui.components.LibraryToolbar
import com.example.ui.components.SettingsModal
import com.example.ui.components.SidebarContent
import com.example.ui.components.StatsRow
import com.example.ui.components.WelcomeHeroCard
import com.example.ui.theme.BorderLight
import com.example.ui.theme.BorderWarm
import com.example.ui.theme.CardWhite
import com.example.ui.theme.HeadingInk
import com.example.ui.theme.ParchmentBg
import com.example.ui.theme.SubtleInk
import com.example.ui.theme.Terracotta
import com.example.ui.theme.ToastBg
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ColorNestApp(
    viewModel: ColorNestViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    // Share intent events via FileProvider
    LaunchedEffect(Unit) {
        viewModel.shareIntentEvents.collect { intent ->
            runCatching { context.startActivity(intent) }
                .onFailure { viewModel.showNotice("No app available to share this file.") }
        }
    }

    // Auto-dismiss transient notice toast after 5 seconds
    LaunchedEffect(state.noticeMessage) {
        if (state.noticeMessage != null) {
            delay(5000)
            viewModel.dismissNotice()
        }
    }

    // Zero-permission SAF launchers
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importUris(uris)
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.restoreBackupFromUri(uri)
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.exportBackupToUri(uri)
    }

    var pendingPngArt by remember { mutableStateOf<Art?>(null) }
    val savePngLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        val target = pendingPngArt
        pendingPngArt = null
        if (uri != null && target != null) {
            viewModel.exportPngToUri(target, uri)
        }
    }

    var pendingPsdArt by remember { mutableStateOf<Art?>(null) }
    val savePsdLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val target = pendingPsdArt
        pendingPsdArt = null
        if (uri != null && target != null) {
            viewModel.exportPsdToUri(target, uri)
        }
    }

    var pendingCopyUpdateTarget by remember { mutableStateOf<Pair<Art, (Art) -> Unit>?>(null) }
    val pickCopyImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        val target = pendingCopyUpdateTarget
        pendingCopyUpdateTarget = null
        if (uri != null && target != null) {
            viewModel.updateCopyImage(target.first, uri, target.second)
        }
    }

    val launchImport = {
        importLauncher.launch(arrayOf("application/pdf", "image/*"))
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(ParchmentBg)) {
        val isExpanded = maxWidth >= 840.dp
        val columns = when {
            maxWidth >= 1100.dp -> 4
            maxWidth >= 700.dp -> 3
            else -> 2
        }

        val sidebar: @Composable () -> Unit = {
            SidebarContent(
                activeFilter = state.filter,
                selectedCategory = state.selectedCategory,
                selectedSubcategory = state.selectedSubcategory,
                counts = state.counts,
                showCloseButton = !isExpanded,
                onClose = { scope.launch { drawerState.close() } },
                onSelectFilter = {
                    viewModel.selectFilter(it)
                    if (!isExpanded) scope.launch { drawerState.close() }
                },
                onSelectCategory = {
                    viewModel.selectCategory(it)
                    if (!isExpanded) scope.launch { drawerState.close() }
                },
                onSelectSubcategory = {
                    viewModel.selectSubcategory(it)
                    if (!isExpanded) scope.launch { drawerState.close() }
                },
                onClearCategory = viewModel::clearCategory,
                onOpenSettings = {
                    if (!isExpanded) scope.launch { drawerState.close() }
                    viewModel.openSettings()
                }
            )
        }

        val mainContent: @Composable () -> Unit = {
            MainLibraryScaffold(
                state = state,
                columns = columns,
                showMenuButton = !isExpanded,
                onOpenMenu = { scope.launch { drawerState.open() } },
                onOpenSettings = viewModel::openSettings,
                onImportClick = launchImport,
                onQueryChange = viewModel::updateSearchQuery,
                onSortChange = viewModel::updateSortOption,
                onToggleBulk = viewModel::toggleBulkMode,
                onSelectVisible = viewModel::selectAllVisible,
                onBulkFavorite = viewModel::addSelectedToFavorites,
                onBulkTransparent = { viewModel.processTransparentPng(state.selectedIds) },
                onBulkDelete = viewModel::requestDeleteBulk,
                onArtClick = { art ->
                    if (state.bulkMode) viewModel.toggleSelectId(art.id)
                    else viewModel.openDetail(art)
                },
                onToggleFavorite = viewModel::toggleFavorite,
                onDismissNotice = viewModel::dismissNotice
            )
        }

        if (isExpanded) {
            PermanentNavigationDrawer(drawerContent = sidebar) {
                mainContent()
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = sidebar
            ) {
                mainContent()
            }
        }

        // Detail modal
        val selectedArt = state.selectedArt
        if (selectedArt != null) {
            DetailModal(
                art = selectedArt,
                aiBusy = state.detailAiBusy,
                aiError = state.detailAiError,
                onClose = viewModel::closeDetail,
                onSave = viewModel::saveArtChanges,
                onDelete = { viewModel.requestDeleteArt(selectedArt) },
                onCopyToGallery = { viewModel.createCopyForGallery(selectedArt) },
                onSharePng = { viewModel.sharePng(selectedArt) },
                onSharePsd = { viewModel.sharePsd(selectedArt) },
                onOpenPsd = { viewModel.openPsd(selectedArt) },
                onShareCopyPsd = { viewModel.shareCopyAsPsd(selectedArt) },
                onDownloadPng = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        viewModel.savePngToDownloads(selectedArt)
                    } else {
                        pendingPngArt = selectedArt
                        savePngLauncher.launch("${viewModel.sanitizeFilename(selectedArt.title)}.png")
                    }
                },
                onDownloadPsd = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        viewModel.savePsdToDownloads(selectedArt)
                    } else {
                        pendingPsdArt = selectedArt
                        savePsdLauncher.launch("${viewModel.sanitizeFilename(selectedArt.title)}.psd")
                    }
                },
                onPickUpdatedCopyImage = { onUpdated ->
                    pendingCopyUpdateTarget = selectedArt to onUpdated
                    pickCopyImageLauncher.launch("image/*")
                },
                onAiTag = { draft, onUpdated -> viewModel.autoTagDraft(draft, onUpdated) },
                onAiPalette = { draft, onUpdated -> viewModel.generatePaletteForDraft(draft, onResult = onUpdated) }
            )
        }

        // Settings modal
        if (state.showSettings) {
            SettingsModal(
                arts = state.allArts,
                duplicateGroups = state.duplicateGroups,
                paletteStyle = state.paletteStyle,
                aiError = state.settingsAiError,
                isBusy = state.busyMessage != null,
                onClose = viewModel::closeSettings,
                onImportFromFiles = launchImport,
                onProcessAllTransparent = { viewModel.processTransparentPng(null) },
                onExportBackup = { exportBackupLauncher.launch("colornest-backup.json") },
                onShareBackup = viewModel::shareBackup,
                onRestoreBackup = {
                    restoreBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                },
                onResolveDuplicate = viewModel::resolveDuplicateGroup,
                onPaletteStyleChange = viewModel::updatePaletteStyle,
                onSingleAiAction = viewModel::runSingleSettingsAi,
                onBatchAiTag = viewModel::runBatchAiTag
            )
        }

        // Confirm delete dialog
        val confirm = state.confirmDialog
        if (confirm != null) {
            AlertDialog(
                onDismissRequest = viewModel::dismissConfirmDialog,
                containerColor = ParchmentBg,
                title = {
                    Text(
                        text = "Are you sure?",
                        style = MaterialTheme.typography.headlineSmall,
                        color = HeadingInk
                    )
                },
                text = {
                    Text(
                        text = confirm.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                dismissButton = {
                    TextButton(onClick = viewModel::dismissConfirmDialog) {
                        Text(stringResource(R.string.action_cancel), color = HeadingInk)
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val action = confirm.onConfirm
                            viewModel.dismissConfirmDialog()
                            action()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Terracotta),
                        modifier = Modifier.testTag("confirm_dialog_button")
                    ) {
                        Text(confirm.confirmLabel)
                    }
                }
            )
        }
    }
}

@Composable
private fun MainLibraryScaffold(
    state: ColorNestUiState,
    columns: Int,
    showMenuButton: Boolean,
    onOpenMenu: () -> Unit,
    onOpenSettings: () -> Unit,
    onImportClick: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSortChange: (com.example.data.SortOption) -> Unit,
    onToggleBulk: () -> Unit,
    onSelectVisible: () -> Unit,
    onBulkFavorite: () -> Unit,
    onBulkTransparent: () -> Unit,
    onBulkDelete: () -> Unit,
    onArtClick: (Art) -> Unit,
    onToggleFavorite: (Art) -> Unit,
    onDismissNotice: () -> Unit
) {
    val pageTitle = when {
        state.selectedCategory.isNotEmpty() -> state.selectedCategory
        state.filter == LibraryFilter.ALL -> "Your collection"
        else -> state.filter.label
    }

    Box(modifier = Modifier.fillMaxSize().background(ParchmentBg)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Sticky top bar
            Surface(
                color = ParchmentBg.copy(alpha = 0.96f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showMenuButton) {
                            IconButton(
                                onClick = onOpenMenu,
                                modifier = Modifier.testTag("open_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Menu,
                                    contentDescription = stringResource(R.string.cd_open_menu),
                                    tint = HeadingInk
                                )
                            }
                        } else {
                            Spacer(Modifier.width(8.dp))
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "ColorNest",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                                color = SubtleInk
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                contentDescription = null,
                                tint = SubtleInk,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = pageTitle,
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                                color = HeadingInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (!showMenuButton) {
                            OutlinedButton(
                                onClick = onOpenSettings,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, BorderWarm),
                                colors = ButtonDefaults.outlinedButtonColors(containerColor = CardWhite),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .padding(end = 8.dp)
                                    .testTag("topbar_backup_button")
                            ) {
                                Icon(Icons.Default.Cloud, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.action_backup), fontSize = 12.sp)
                            }
                        } else {
                            IconButton(
                                onClick = onOpenSettings,
                                modifier = Modifier.testTag("topbar_backup_icon_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Cloud,
                                    contentDescription = stringResource(R.string.settings_title),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Button(
                            onClick = onImportClick,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Terracotta),
                            contentPadding = PaddingValues(horizontal = 13.dp, vertical = 10.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("topbar_import_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = stringResource(R.string.action_import_pages),
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }
                    }
                    HorizontalDivider(color = BorderWarm)
                }
            }

            // Main scrollable grid content
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 18.dp,
                    bottom = 96.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 1280.dp)
                    .align(Alignment.CenterHorizontally)
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    WelcomeHeroCard(title = pageTitle)
                }

                item(span = { GridItemSpan(maxLineSpan) }) {
                    StatsRow(counts = state.counts, modifier = Modifier.padding(vertical = 4.dp))
                }

                item(span = { GridItemSpan(maxLineSpan) }) {
                    LibraryToolbar(
                        query = state.searchQuery,
                        sortOption = state.sortOption,
                        bulkMode = state.bulkMode,
                        onQueryChange = onQueryChange,
                        onSortChange = onSortChange,
                        onToggleBulk = onToggleBulk
                    )
                }

                if (state.bulkMode) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        BulkActionBar(
                            selectedCount = state.selectedIds.size,
                            onSelectVisible = onSelectVisible,
                            onAddFavorites = onBulkFavorite,
                            onMakeTransparent = onBulkTransparent,
                            onDelete = onBulkDelete
                        )
                    }
                }

                when {
                    state.isLoading -> {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 56.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CircularProgressIndicator(color = Terracotta)
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = "Opening your library…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SubtleInk
                                )
                            }
                        }
                    }

                    state.visibleArts.isEmpty() -> {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            EmptyLibraryView(
                                hasAnyArtwork = state.allArts.isNotEmpty(),
                                onImportClick = onImportClick
                            )
                        }
                    }

                    else -> {
                        items(state.visibleArts, key = { it.id }) { art ->
                            ArtworkCard(
                                art = art,
                                bulkMode = state.bulkMode,
                                isSelected = art.id in state.selectedIds,
                                onCardClick = { onArtClick(art) },
                                onToggleFavorite = { onToggleFavorite(art) }
                            )
                        }
                    }
                }

                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp)
                            .windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        HorizontalDivider(color = BorderLight)
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.footer_label),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                color = SubtleInk
                            )
                            Text(
                                text = "${state.visibleArts.size} of ${state.allArts.size} pages",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                                color = SubtleInk
                            )
                        }
                    }
                }
            }
        }

        // Progress toast overlay
        AnimatedVisibility(
            visible = state.busyMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ToastBg,
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        color = Color.White,
                        trackColor = Color(0xFF71685F),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = state.busyMessage.orEmpty(),
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Dismissible notice toast
        AnimatedVisibility(
            visible = state.noticeMessage != null && state.busyMessage == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ToastBg,
                shadowElevation = 6.dp,
                modifier = Modifier.clickable(onClick = onDismissNotice)
            ) {
                Row(
                    modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.noticeMessage.orEmpty(),
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(6.dp))
                    IconButton(onClick = onDismissNotice) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}
