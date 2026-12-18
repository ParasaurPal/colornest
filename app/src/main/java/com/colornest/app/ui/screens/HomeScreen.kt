package com.colornest.app.ui.screens

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FilterNone
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.colornest.app.R
import com.colornest.app.data.update.ColorNestUpdater
import com.colornest.app.data.drive.DriveAuthHelper
import com.colornest.app.data.local.IllustrationEntity
import com.colornest.app.data.model.CategoryTaxonomy
import com.colornest.app.data.model.ColorPalette
import com.colornest.app.data.model.DeleteCopiesUiState
import com.colornest.app.data.model.DeleteOriginalsUiState
import com.colornest.app.data.model.DuplicateScanUiState
import com.colornest.app.ui.components.ArtworkPreviewImage
import com.colornest.app.ui.components.BotanicalLineFlourish
import com.colornest.app.ui.components.CategoryBrowserSheet
import com.colornest.app.ui.components.CategorySidebar
import com.colornest.app.ui.components.DeleteCopiesDialog
import com.colornest.app.ui.components.DeleteOriginalsDialog
import com.colornest.app.ui.components.DuplicateScannerSheet
import com.colornest.app.ui.components.MinimalSwatchDots
import com.colornest.app.ui.viewmodel.BatchTagUiState
import com.colornest.app.ui.viewmodel.ImportUiState
import com.colornest.app.ui.viewmodel.MainViewModel
import com.colornest.app.ui.viewmodel.ShareCopyEvent
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    darkTheme: Boolean,
    onDarkThemeChange: (Boolean) -> Unit,
    onNavigateToImport: () -> Unit,
    onNavigateToDetail: (Long) -> Unit
) {
    val allIllustrations by viewModel.allIllustrations.collectAsStateWithLifecycle()
    val illustrations by viewModel.illustrations.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val alphabetical by viewModel.alphabetical.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val selectedSubcategory by viewModel.selectedSubcategory.collectAsStateWithLifecycle()
    val selectedTopic by viewModel.selectedTopic.collectAsStateWithLifecycle()
    val oauthToken by viewModel.oauthToken.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val duplicateScanState by viewModel.duplicateScanState.collectAsStateWithLifecycle()
    val deleteCopiesState by viewModel.deleteCopiesState.collectAsStateWithLifecycle()
    val deleteOriginalsState by viewModel.deleteOriginalsState.collectAsStateWithLifecycle()
    val clearLibraryDialogVisible by viewModel.clearLibraryDialogVisible.collectAsStateWithLifecycle()
    val isClearingLibrary by viewModel.isClearingLibrary.collectAsStateWithLifecycle()
    val clearLibraryError by viewModel.clearLibraryError.collectAsStateWithLifecycle()
    val isOrganizingDrive by viewModel.isOrganizingDrive.collectAsStateWithLifecycle()
    val isSelectionMode by viewModel.isSelectionMode.collectAsStateWithLifecycle()
    val selectedIllustrationIds by viewModel.selectedIllustrationIds.collectAsStateWithLifecycle()
    val batchTagState by viewModel.batchTagState.collectAsStateWithLifecycle()
    val phoneCopyCount = remember(allIllustrations) { allIllustrations.count { it.isCopy } }

    var showBatchTagPicker by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }
    BackHandler(enabled = isSelectionMode && !drawerState.isOpen) {
        viewModel.exitSelectionMode()
    }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.shareEvents.collect { event ->
                when (event) {
                    is ShareCopyEvent.LaunchShareSheet -> {
                        shareIllustrationToAnyApp(context, event.uri, event.title, event.mimeType)
                        val msg = if (event.isNewCopy) {
                            "Saved '${event.title}' to User Gallery & opened Share sheet."
                        } else {
                            "Shared '${event.title}'."
                        }
                        snackbarHostState.showSnackbar(msg)
                    }
                    is ShareCopyEvent.LaunchArtApp -> {
                        shareIllustrationToAnyApp(context, event.uri, event.title)
                    }
                    is ShareCopyEvent.Message -> {
                        snackbarHostState.showSnackbar(event.text)
                    }
                }
            }
        }
    }

    val driveAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        DriveAuthHelper.handleAuthorizationResult(
            context = context,
            result = result,
            onTokenReady = { token ->
                viewModel.connectDriveAccount(token)
                scope.launch { snackbarHostState.showSnackbar("Google Drive connected!") }
            },
            onError = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            }
        )
    }

    val filters = listOf("All", "User Gallery", "Originals", "Favorites", "In Progress", "Completed", "Easy", "Medium", "Intricate")

    val nonEmptyCategories = remember(allIllustrations) {
        val userGalleryCount = allIllustrations.count {
            it.isCopy || it.category.equals(CategoryTaxonomy.USER_GALLERY_CATEGORY, ignoreCase = true)
        }
        val taxonomyEntries = CategoryTaxonomy.categories.mapNotNull { categoryNode ->
            val count = allIllustrations.count { it.category.equals(categoryNode.name, ignoreCase = true) }
            if (count > 0) categoryNode.name to count else null
        }
        if (userGalleryCount > 0) {
            listOf(CategoryTaxonomy.USER_GALLERY_CATEGORY to userGalleryCount) + taxonomyEntries
        } else {
            taxonomyEntries
        }
    }

    val activeCategoryTitle = remember(selectedCategory, selectedSubcategory, selectedTopic, selectedFilter) {
        when {
            !selectedTopic.isNullOrBlank() -> "$selectedCategory › $selectedSubcategory › $selectedTopic"
            !selectedSubcategory.isNullOrBlank() -> "$selectedCategory › $selectedSubcategory"
            !selectedCategory.isNullOrBlank() -> selectedCategory!!
            selectedFilter != "All" -> selectedFilter
            else -> "All Categories"
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            CategorySidebar(
                allIllustrations = allIllustrations,
                darkTheme = darkTheme,
                onDarkThemeChange = onDarkThemeChange,
                selectedCategory = selectedCategory,
                selectedSubcategory = selectedSubcategory,
                selectedTopic = selectedTopic,
                onSelectCategory = { cat, sub, topic ->
                    viewModel.selectCategoryFilter(cat, sub, topic)
                    scope.launch { drawerState.close() }
                },
                onScanDuplicates = {
                    scope.launch { drawerState.close() }
                    viewModel.startDuplicateScan()
                },
                onDeleteCopiesFromPhone = {
                    scope.launch { drawerState.close() }
                    viewModel.openDeleteCopiesDialog()
                },
                isDriveConnected = !oauthToken.isNullOrBlank(),
                isOrganizingDrive = isOrganizingDrive,
                onSyncDriveOriginals = {
                    scope.launch { drawerState.close() }
                    if (!oauthToken.isNullOrBlank()) {
                        viewModel.organizeDriveOriginalsAndShortcuts()
                    } else {
                        DriveAuthHelper.authorizeDriveAccess(
                            context = context,
                            launcher = driveAuthLauncher,
                            onTokenReady = { token ->
                                viewModel.connectDriveAccount(token)
                                viewModel.organizeDriveOriginalsAndShortcuts()
                            },
                            onError = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            }
                        )
                    }
                },
                onDeleteOriginalsFromPhone = {
                    scope.launch { drawerState.close() }
                    viewModel.openDeleteOriginalsDialog()
                },
                onCheckForUpdates = {
                    scope.launch {
                        val message = runCatching { ColorNestUpdater.checkAndInstall(context) }
                            .getOrElse { "Update check failed: ${it.message ?: "Unknown error"}" }
                        snackbarHostState.showSnackbar(message)
                    }
                },
                onClearLibrary = {
                    scope.launch { drawerState.close() }
                    if (!oauthToken.isNullOrBlank()) {
                        viewModel.openClearLibraryDialog()
                    } else {
                        DriveAuthHelper.authorizeDriveAccess(
                            context = context,
                            launcher = driveAuthLauncher,
                            onTokenReady = { token ->
                                viewModel.connectDriveAccount(token)
                                viewModel.openClearLibraryDialog()
                            },
                            onError = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                        )
                    }
                }
            )
        }
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                Surface(
                    color = if (isSelectionMode) {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.96f)
                    } else {
                        MaterialTheme.colorScheme.background.copy(alpha = 0.96f)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (isSelectionMode) {
                            val selectedCount = selectedIllustrationIds.size
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .statusBarsPadding()
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("selection_top_bar")
                            ) {
                                IconButton(
                                    onClick = { viewModel.exitSelectionMode() },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("exit_selection_mode_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Exit multi-select"
                                    )
                                }
                                Text(
                                    text = "$selectedCount selected",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("selection_count_title")
                                )
                                val allVisibleSelected = illustrations.isNotEmpty() &&
                                    illustrations.all { it.id in selectedIllustrationIds }
                                TextButton(
                                    onClick = {
                                        if (allVisibleSelected) {
                                            viewModel.clearIllustrationSelection()
                                        } else {
                                            viewModel.selectAllVisibleIllustrations(illustrations)
                                        }
                                    },
                                    enabled = illustrations.isNotEmpty(),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("select_all_visible_button")
                                ) {
                                    Text(if (allVisibleSelected) "Clear" else "Select All")
                                }
                            }
                        } else {
                            // Sticky header leaves ONLY the currently sorted category title at the top
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .statusBarsPadding()
                                    .clickable { scope.launch { drawerState.open() } }
                                    .padding(horizontal = 20.dp, vertical = 14.dp)
                                    .testTag("sorted_category_title")
                            ) {
                                Text(
                                    text = activeCategoryTitle,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                MinimalSwatchDots(dotSize = 7.dp)
                            }
                        }
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            thickness = 1.dp
                        )
                    }
                }
            },
            bottomBar = {
                AnimatedVisibility(
                    visible = isSelectionMode,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut()
                ) {
                    BatchTaggingBottomBar(
                        selectedCount = selectedIllustrationIds.size,
                        isAiRunning = batchTagState is BatchTagUiState.Running,
                        onAssignTags = { showBatchTagPicker = true },
                        onAiTagSelected = { viewModel.retagSelectedWithAi() }
                    )
                }
            },
            floatingActionButton = {
                if (!isSelectionMode) {
                    FloatingActionButton(
                        onClick = onNavigateToImport,
                        shape = RoundedCornerShape(18.dp),
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("import_pdf_fab")
                    ) {
                        Icon(imageVector = Icons.Default.Add, contentDescription = "Import PDF or Images")
                    }
                }
            }
        ) { innerPadding ->
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalItemSpacing = 12.dp
            ) {
                // Scrollable Top Buttons Row (moves out of view with scroll)
                item(key = "top_buttons_row", span = StaggeredGridItemSpan.FullLine) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            FilledTonalButton(
                                onClick = { scope.launch { drawerState.open() } },
                                shape = RoundedCornerShape(18.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("browse_categories_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Menu,
                                    contentDescription = "Open categories sidebar",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Categories", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }

                            OutlinedButton(
                                onClick = {
                                    if (oauthToken.isNullOrEmpty()) {
                                        DriveAuthHelper.authorizeDriveAccess(
                                            context = context,
                                            launcher = driveAuthLauncher,
                                            onTokenReady = { token ->
                                                viewModel.connectDriveAccount(token)
                                                scope.launch { snackbarHostState.showSnackbar("Google Drive connected!") }
                                            },
                                            onError = { msg ->
                                                scope.launch { snackbarHostState.showSnackbar(msg) }
                                            }
                                        )
                                    } else {
                                        onNavigateToImport()
                                    }
                                },
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surface
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("drive_status_button")
                            ) {
                                Icon(
                                    imageVector = if (!oauthToken.isNullOrEmpty()) {
                                        Icons.Default.CloudDone
                                    } else {
                                        Icons.Default.CloudQueue
                                    },
                                    contentDescription = if (!oauthToken.isNullOrEmpty()) "Drive Connected" else "Connect Google Drive",
                                    tint = if (!oauthToken.isNullOrEmpty()) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (!oauthToken.isNullOrEmpty()) "Drive Ready" else "Connect Drive",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (allIllustrations.isNotEmpty() && !isSelectionMode) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = { viewModel.enterSelectionMode() },
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surface
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("enter_selection_mode_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Checklist,
                                        contentDescription = "Select multiple artworks",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Select",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (allIllustrations.size >= 2) {
                                    OutlinedButton(
                                        onClick = { viewModel.startDuplicateScan() },
                                        shape = RoundedCornerShape(16.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surface
                                        ),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .testTag("find_duplicates_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.FilterNone,
                                            contentDescription = "Scan for duplicate illustrations",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Duplicates",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                if (phoneCopyCount > 0) {
                                    OutlinedButton(
                                        onClick = { viewModel.openDeleteCopiesDialog() },
                                        shape = RoundedCornerShape(16.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surface,
                                            contentColor = MaterialTheme.colorScheme.error
                                        ),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .testTag("delete_copies_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteSweep,
                                            contentDescription = "Delete copies from phone",
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Copies ($phoneCopyCount)",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Background Processing Banner
                if (importState is ImportUiState.Queuing || importState is ImportUiState.Converting) {
                    item(key = "background_banner", span = StaggeredGridItemSpan.FullLine) {
                        BackgroundTaskBanner(
                            state = importState,
                            onClick = onNavigateToImport,
                            onCancel = { viewModel.cancelBackgroundImport() }
                        )
                    }
                }

                if (batchTagState !is BatchTagUiState.Idle) {
                    item(key = "batch_ai_tag_banner", span = StaggeredGridItemSpan.FullLine) {
                        BatchTagBanner(
                            state = batchTagState,
                            onDismiss = { viewModel.clearBatchTagState() }
                        )
                    }
                }

                // Search Bar (scrolls with content)
                item(key = "search_bar", span = StaggeredGridItemSpan.FullLine) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { viewModel.setSearchQuery(it) },
                        placeholder = { Text("Search artwork, themes, or topics...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            focusedBorderColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("search_input"),
                        singleLine = true
                    )
                }

                // Quick Filter Chips (scrolls with content)
                item(key = "quick_filters", span = StaggeredGridItemSpan.FullLine) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(filters) { filter ->
                            FilterChip(
                                selected = selectedFilter == filter,
                                onClick = { viewModel.setSelectedFilter(filter) },
                                label = { Text(filter) }
                            )
                        }
                        item(key = "alphabetical_sort") {
                            FilterChip(
                                selected = alphabetical,
                                onClick = { viewModel.toggleAlphabeticalSort() },
                                label = { Text(if (alphabetical) "A–Z" else "Z–A") }
                            )
                        }
                    }
                }

                // Non-empty Category Chips with counts (scrolls with content)
                if (selectedCategory != null) {
                    item(key = "active_category_controls", span = StaggeredGridItemSpan.FullLine) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val activePath = listOfNotNull(selectedCategory, selectedSubcategory, selectedTopic)
                                .filter { it.isNotBlank() }
                                .joinToString(" › ")

                            InputChip(
                                selected = true,
                                onClick = { scope.launch { drawerState.open() } },
                                label = {
                                    Text(
                                        text = "$activePath (${illustrations.size})",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Clear category filter",
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clickable { viewModel.clearCategoryFilter() }
                                    )
                                },
                                modifier = Modifier.testTag("active_category_chip")
                            )

                            val nonEmptySubcategories = if (selectedCategory.equals(CategoryTaxonomy.USER_GALLERY_CATEGORY, ignoreCase = true)) {
                                allIllustrations
                                    .filter { it.category.equals(selectedCategory, ignoreCase = true) && it.subcategory.isNotBlank() }
                                    .groupBy { it.subcategory }
                                    .map { (subName, items) -> subName to items.size }
                            } else {
                                CategoryTaxonomy.subcategoriesFor(selectedCategory!!).mapNotNull { sub ->
                                    val count = allIllustrations.count {
                                        it.category.equals(selectedCategory, ignoreCase = true) &&
                                            it.subcategory.equals(sub.name, ignoreCase = true)
                                    }
                                    if (count > 0) sub.name to count else null
                                }
                            }
                            if (nonEmptySubcategories.isNotEmpty() && selectedSubcategory == null) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(nonEmptySubcategories, key = { it.first }) { (subName, count) ->
                                        AssistChip(
                                            onClick = { viewModel.selectCategoryFilter(selectedCategory, subName, null) },
                                            label = { Text("$subName ($count)", style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }
                            } else if (selectedSubcategory != null) {
                                val nonEmptyTopics = if (selectedCategory.equals(CategoryTaxonomy.USER_GALLERY_CATEGORY, ignoreCase = true)) {
                                    allIllustrations
                                        .filter {
                                            it.category.equals(selectedCategory, ignoreCase = true) &&
                                                it.subcategory.equals(selectedSubcategory, ignoreCase = true) &&
                                                it.topic.isNotBlank()
                                        }
                                        .groupBy { it.topic }
                                        .map { (topicName, items) -> topicName to items.size }
                                } else {
                                    CategoryTaxonomy.topicsFor(selectedCategory!!, selectedSubcategory!!).mapNotNull { topic ->
                                        val count = allIllustrations.count {
                                            it.category.equals(selectedCategory, ignoreCase = true) &&
                                                it.subcategory.equals(selectedSubcategory, ignoreCase = true) &&
                                                it.topic.equals(topic, ignoreCase = true)
                                        }
                                        if (count > 0) topic to count else null
                                    }
                                }
                                if (nonEmptyTopics.isNotEmpty() && selectedTopic.isNullOrBlank()) {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(nonEmptyTopics, key = { it.first }) { (topicName, count) ->
                                            AssistChip(
                                                onClick = {
                                                    viewModel.selectCategoryFilter(selectedCategory, selectedSubcategory, topicName)
                                                },
                                                label = { Text("$topicName ($count)", style = MaterialTheme.typography.labelSmall) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (nonEmptyCategories.isNotEmpty()) {
                    item(key = "non_empty_category_chips", span = StaggeredGridItemSpan.FullLine) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(nonEmptyCategories, key = { it.first }) { (categoryName, count) ->
                                AssistChip(
                                    onClick = { viewModel.selectCategoryFilter(categoryName) },
                                    label = {
                                        Text(
                                            text = "$categoryName ($count)",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                if (illustrations.isEmpty()) {
                    item(key = "empty_state", span = StaggeredGridItemSpan.FullLine) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp, horizontal = 12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(4f / 3f)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_empty_gallery_1796756126489),
                                    contentDescription = "Minimalistic sketchbook and colored pencils illustration",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            BotanicalLineFlourish()
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (selectedCategory != null || searchQuery.isNotBlank() || selectedFilter != "All") {
                                    "No matching pages here"
                                } else {
                                    "Your Sketchbook Awaits"
                                },
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (selectedCategory != null || searchQuery.isNotBlank() || selectedFilter != "All") {
                                    "Try clearing your active filters or importing new PDF books and images."
                                } else {
                                    "Tap + to import PDFs or artwork from your phone or Google Drive—Gemini AI sorts each page and creates custom palettes."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    items(illustrations, key = { it.id }) { item ->
                        val selected = item.id in selectedIllustrationIds
                        IllustrationCard(
                            item = item,
                            isSelectionMode = isSelectionMode,
                            isSelected = selected,
                            onClick = {
                                if (isSelectionMode) {
                                    viewModel.toggleIllustrationSelection(item.id)
                                } else {
                                    onNavigateToDetail(item.id)
                                }
                            },
                            onLongClick = {
                                if (!isSelectionMode) {
                                    viewModel.enterSelectionMode(item.id)
                                } else {
                                    viewModel.toggleIllustrationSelection(item.id)
                                }
                            },
                            onFavoriteClick = { viewModel.toggleFavorite(item) },
                            onShareClick = { viewModel.shareCopyToOtherApps(item) }
                        )
                    }
                }
            }
        }
    }

    if (showBatchTagPicker && selectedIllustrationIds.isNotEmpty()) {
        val selectedItems = remember(allIllustrations, selectedIllustrationIds) {
            allIllustrations.filter { it.id in selectedIllustrationIds }
        }
        val commonCategory = remember(selectedItems) {
            selectedItems.map { it.category }.distinct().singleOrNull()
                ?.takeIf { it.isNotBlank() && !it.equals(CategoryTaxonomy.USER_GALLERY_CATEGORY, ignoreCase = true) }
        }
        val commonSubcategory = remember(selectedItems, commonCategory) {
            if (commonCategory != null) {
                selectedItems.map { it.subcategory }.distinct().singleOrNull()?.takeIf { it.isNotBlank() }
            } else null
        }
        val commonTopic = remember(selectedItems, commonSubcategory) {
            if (commonSubcategory != null) {
                selectedItems.map { it.topic }.distinct().singleOrNull()?.takeIf { it.isNotBlank() }
            } else null
        }

        CategoryBrowserSheet(
            allIllustrations = allIllustrations,
            initialCategory = commonCategory,
            initialSubcategory = commonSubcategory,
            initialTopic = commonTopic,
            isPickerMode = true,
            pickerTitle = "Tag ${selectedIllustrationIds.size} ${if (selectedIllustrationIds.size == 1) "Artwork" else "Artworks"}",
            onSelect = { cat, sub, topic ->
                if (!cat.isNullOrBlank()) {
                    viewModel.applyBatchClassification(
                        category = cat,
                        subcategory = sub.orEmpty(),
                        topic = topic.orEmpty()
                    )
                }
            },
            onDismiss = { showBatchTagPicker = false }
        )
    }

    if (duplicateScanState !is DuplicateScanUiState.Idle) {
        DuplicateScannerSheet(
            state = duplicateScanState,
            onDismiss = { viewModel.dismissDuplicateScanner() },
            onRescan = { viewModel.startDuplicateScan() },
            onToggleSelection = { id -> viewModel.toggleDuplicateSelection(id) },
            onSelectRedundant = { viewModel.selectAllRedundantDuplicates() },
            onClearSelection = { viewModel.clearDuplicateSelection() },
            onDeleteSelected = { viewModel.deleteSelectedDuplicates() }
        )
    }

    if (deleteCopiesState !is DeleteCopiesUiState.Idle) {
        DeleteCopiesDialog(
            state = deleteCopiesState,
            onToggleOnlySynced = { onlySynced -> viewModel.setDeleteOnlySyncedCopies(onlySynced) },
            onConfirmDelete = { viewModel.confirmDeleteCopiesFromPhone() },
            onDismiss = { viewModel.dismissDeleteCopiesDialog() }
        )
    }

    if (deleteOriginalsState !is DeleteOriginalsUiState.Idle) {
        DeleteOriginalsDialog(
            state = deleteOriginalsState,
            onToggleUploadUnsyncedFirst = { uploadFirst ->
                viewModel.setUploadUnsyncedBeforeDeleteOriginals(uploadFirst)
            },
            onConfirmDelete = { viewModel.confirmDeleteOriginalsFromPhone() },
            onDismiss = { viewModel.dismissDeleteOriginalsDialog() }
        )
    }

    if (clearLibraryDialogVisible) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissClearLibraryDialog() },
            title = { Text("Clear ColorNest Library?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This permanently removes imported artwork, categories, tags, and colored copies from this device and the Google Drive ColorNest folder.")
                    Text(
                        "Original PDF files are protected and will not be deleted from the device or Google Drive.",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (isClearingLibrary) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Clearing both libraries...")
                        }
                    }
                    if (!clearLibraryError.isNullOrBlank()) {
                        Text(clearLibraryError.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmClearLibrary() }, enabled = !isClearingLibrary) {
                    Text("Delete Library", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissClearLibraryDialog() }, enabled = !isClearingLibrary) {
                    Text("Cancel")
                }
            }
        )
    }

}

@Composable
private fun BackgroundTaskBanner(
    state: ImportUiState,
    onClick: () -> Unit,
    onCancel: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("background_task_banner")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.5.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    when (state) {
                        is ImportUiState.Queuing -> {
                            Text(
                                text = "Background import queued",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Waiting to process ${state.fileCount} file(s)...",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        is ImportUiState.Converting -> {
                            Text(
                                text = "Processing in background (${state.currentFileIndex}/${state.totalFiles})",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (state.totalPages > 0) {
                                    "${state.currentFileName} • Item ${state.currentPage}/${state.totalPages}"
                                } else {
                                    state.currentFileName
                                },
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        else -> Unit
                    }
                }
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("banner_cancel_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Cancel background processing"
                    )
                }
            }
            if (state is ImportUiState.Converting && state.totalPages > 0) {
                Spacer(modifier = Modifier.height(8.dp))
                val fraction = ((state.currentFileIndex - 1) + (state.currentPage.toFloat() / state.totalPages)) /
                    state.totalFiles.coerceAtLeast(1)
                LinearProgressIndicator(
                    progress = { fraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IllustrationCard(
    item: IllustrationEntity,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onFavoriteClick: () -> Unit,
    onShareClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                }
            )
            .testTag("illustration_card_${item.id}")
    ) {
        Column {
            Box(modifier = Modifier.padding(6.dp)) {
                ArtworkPreviewImage(
                    localImagePath = item.localImagePath,
                    driveImageId = item.driveImageId,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    maxDimensionPx = 720,
                    fileVersion = item.timestamp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(196.dp)
                        .clip(RoundedCornerShape(13.dp))
                )
                if (item.isCopy) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                    ) {
                        val badgeLabel = if (item.shareCount > 0) {
                            "User Gallery • ${item.shareCount}×"
                        } else {
                            "User Gallery"
                        }
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                if (isSelectionMode) {
                    Surface(
                        shape = CircleShape,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                        },
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline
                            }
                        ),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(28.dp)
                            .testTag("card_selection_badge_${item.id}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isSelected) {
                                    Icons.Default.CheckCircle
                                } else {
                                    Icons.Default.RadioButtonUnchecked
                                },
                                contentDescription = if (isSelected) "Selected" else "Not selected",
                                tint = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                } else {
                    IconButton(
                        onClick = onFavoriteClick,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .minimumInteractiveComponentSize()
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.size(32.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (item.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = "Favorite",
                                    tint = if (item.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = onShareClick,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .minimumInteractiveComponentSize()
                            .testTag("card_share_button_${item.id}")
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.size(32.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = "Share ${item.title}",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
            Column(
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.category.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = item.category,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                val primaryBadge = item.topic.ifBlank { item.subcategory }.ifBlank { item.subject }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        Text(
                            text = primaryBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = item.difficulty,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                val savedPalette = remember(item.colorPaletteJson) {
                    ColorPalette.fromJson(item.colorPaletteJson)
                }
                if (savedPalette != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        savedPalette.swatches.take(6).forEach { swatch ->
                            val dotColor = ColorPalette.parseHexColorInt(swatch.hex)?.let { Color(it) }
                            if (dotColor != null) {
                                Box(
                                    modifier = Modifier
                                        .size(11.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                        .border(
                                            0.5.dp,
                                            MaterialTheme.colorScheme.outlineVariant,
                                            CircleShape
                                        )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BatchTaggingBottomBar(
    selectedCount: Int,
    isAiRunning: Boolean,
    onAssignTags: () -> Unit,
    onAiTagSelected: () -> Unit
) {
    Surface(
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("batch_tag_bottom_bar")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Button(
                onClick = onAssignTags,
                enabled = selectedCount > 0,
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("batch_assign_tags_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Label,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (selectedCount > 0) "Assign Tags ($selectedCount)" else "Select Artwork",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FilledTonalButton(
                onClick = onAiTagSelected,
                enabled = selectedCount > 0 && !isAiRunning,
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("batch_ai_tag_button")
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = "Auto-tag selected artwork with AI",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "AI Tag",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun BatchTagBanner(
    state: BatchTagUiState,
    onDismiss: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("batch_ai_tag_banner")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            when (state) {
                is BatchTagUiState.Running -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.5.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AI tagging ${state.current} of ${state.total}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = state.title,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                is BatchTagUiState.Completed -> {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AI tagged ${state.taggedCount} artwork(s)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        if (state.failedTitles.isNotEmpty()) {
                            Text(
                                text = "${state.failedTitles.size} could not be tagged",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("dismiss_batch_ai_tag_banner")
                    ) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Dismiss AI batch tag summary")
                    }
                }
                BatchTagUiState.Idle -> Unit
            }
        }
    }
}

private fun shareIllustrationToAnyApp(
    context: Context,
    uri: Uri,
    title: String,
    mimeType: String = "image/*"
) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TITLE, title)
        clipData = ClipData.newRawUri(title, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        val chooserLabel = if (mimeType == "image/*") "Share Image" else "Share File"
        val chooser = Intent.createChooser(sendIntent, chooserLabel).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    } catch (_: ActivityNotFoundException) {
        // Handled cleanly if no sharing target is installed
    }
}
