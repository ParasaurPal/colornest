package com.colornest.app.ui.screens

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.colornest.app.data.drive.DriveAuthHelper
import com.colornest.app.data.drive.DriveFileItem
import com.colornest.app.data.local.IllustrationEntity
import com.colornest.app.ui.components.ArtworkPreviewImage
import com.colornest.app.ui.components.CategoryBrowserSheet
import com.colornest.app.ui.components.ColorPaletteSection
import com.colornest.app.ui.components.SketchbookDivider
import com.colornest.app.ui.components.TransparencyCheckerboardBackground
import com.colornest.app.ui.theme.PreviewDarkBackground
import com.colornest.app.ui.theme.PreviewLightBackground
import com.colornest.app.ui.viewmodel.MainViewModel
import com.colornest.app.ui.viewmodel.ShareCopyEvent
import com.colornest.app.ui.viewmodel.ShareCopyMode
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    illustrationId: Long,
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToIllustration: (Long) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val allIllustrations by viewModel.allIllustrations.collectAsStateWithLifecycle()
    val retaggingId by viewModel.retaggingIllustrationId.collectAsStateWithLifecycle()
    val paletteState by viewModel.paletteState.collectAsStateWithLifecycle()
    val oauthToken by viewModel.oauthToken.collectAsStateWithLifecycle()
    val driveSyncingId by viewModel.driveSyncingIllustrationId.collectAsStateWithLifecycle()
    val illustration = allIllustrations.find { it.id == illustrationId }

    var showCategoryPicker by remember { mutableStateOf(false) }
    var showEditTitleDialog by remember { mutableStateOf(false) }
    var editedTitle by remember(illustration?.id) { mutableStateOf(illustration?.title.orEmpty()) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showRemoveLocalOriginalConfirm by remember { mutableStateOf(false) }
    var showTransparencyGrid by remember { mutableStateOf(false) }
    var pendingDriveAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val linkedCopies by remember(illustrationId, illustration?.isCopy) {
        if (illustration != null && !illustration.isCopy) {
            viewModel.getCopiesForOriginal(illustration.id)
        } else {
            kotlinx.coroutines.flow.flowOf(emptyList())
        }
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val snackbarHostState = remember { SnackbarHostState() }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { pickedUri: Uri? ->
        if (pickedUri != null && illustration != null && illustration.isCopy) {
            viewModel.replaceCopyArtwork(illustration, pickedUri)
        }
    }

    val driveAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        DriveAuthHelper.handleAuthorizationResult(
            context = context,
            result = result,
            onTokenReady = { token ->
                viewModel.setOAuthToken(token)
                pendingDriveAction?.invoke()
                pendingDriveAction = null
            },
            onError = { msg ->
                pendingDriveAction = null
                scope.launch { snackbarHostState.showSnackbar(msg) }
            }
        )
    }

    fun runWithDriveAuth(action: () -> Unit) {
        if (!oauthToken.isNullOrBlank()) {
            action()
        } else {
            pendingDriveAction = action
            DriveAuthHelper.authorizeDriveAccess(
                context = context,
                launcher = driveAuthLauncher,
                onTokenReady = { token ->
                    viewModel.setOAuthToken(token)
                    pendingDriveAction?.invoke()
                    pendingDriveAction = null
                },
                onError = { msg ->
                    pendingDriveAction = null
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                }
            )
        }
    }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.shareEvents.collect { event ->
                when (event) {
                    is ShareCopyEvent.LaunchArtApp -> {
                        val launchedInEditor = launchOpenInArtApp(context, event.uri, event.title)
                        if (!launchedInEditor) {
                            launchShareSheet(context, event.uri, event.title)
                            snackbarHostState.showSnackbar("No dedicated art editor found; saved '${event.title}' to User Gallery & opened Share sheet.")
                        } else if (event.isNewCopy) {
                            snackbarHostState.showSnackbar("Created '${event.title}' in User Gallery & queued Drive sync.")
                        }
                    }
                    is ShareCopyEvent.LaunchShareSheet -> {
                        launchShareSheet(context, event.uri, event.title, event.mimeType)
                        if (event.isNewCopy) {
                            snackbarHostState.showSnackbar("Saved '${event.title}' to User Gallery & opened Share sheet.")
                        }
                    }
                    is ShareCopyEvent.Message -> {
                        snackbarHostState.showSnackbar(event.text)
                    }
                }
            }
        }
    }

    if (showEditTitleDialog && illustration != null) {
        AlertDialog(
            onDismissRequest = { showEditTitleDialog = false },
            title = { Text("Edit artwork title") },
            text = {
                OutlinedTextField(
                    value = editedTitle,
                    onValueChange = { editedTitle = it },
                    singleLine = true,
                    label = { Text("Title") }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.renameIllustration(illustration, editedTitle)
                        showEditTitleDialog = false
                    },
                    enabled = editedTitle.isNotBlank()
                ) { Text("SAVE") }
            },
            dismissButton = {
                TextButton(onClick = { showEditTitleDialog = false }) { Text("CANCEL") }
            }
        )
    }

    if (showCategoryPicker && illustration != null) {
        CategoryBrowserSheet(
            allIllustrations = allIllustrations,
            initialCategory = illustration.category.takeIf { it.isNotBlank() },
            initialSubcategory = illustration.subcategory.takeIf { it.isNotBlank() },
            initialTopic = illustration.topic.takeIf { it.isNotBlank() },
            isPickerMode = true,
            onSelect = { cat, sub, topic ->
                if (!cat.isNullOrBlank()) {
                    viewModel.updateManualClassification(illustration, cat, sub.orEmpty(), topic.orEmpty())
                }
            },
            onDismiss = { showCategoryPicker = false }
        )
    }

    if (showDeleteConfirm && illustration != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = if (illustration.isCopy) "Delete Copy from Phone?" else "Delete Image?",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (illustration.isCopy) "Removes '${illustration.title}' from your phone storage. Your blank original stays safe, and any synced Google Drive copy remains in Drive." else "Permanently removes '${illustration.title}' from your ColorNest library and this device. Any copy already synced to Google Drive is not deleted.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.deleteIllustration(illustration)
                        onNavigateBack()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("confirm_delete_image_button")
                ) {
                    Text(if (illustration.isCopy) "Delete from Phone" else "Delete Image")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteConfirm = false },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showRemoveLocalOriginalConfirm && illustration != null) {
        AlertDialog(
            onDismissRequest = { showRemoveLocalOriginalConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "Remove Original from Phone?",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Removes the local PSD file for '${illustration.title}' to free phone space. Your full original stays in Google Drive / ColorNest / Originals and its gallery preview remains visible offline.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRemoveLocalOriginalConfirm = false
                        viewModel.deleteSingleOriginalFromPhone(illustration)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("confirm_remove_local_original_button")
                ) {
                    Text("Remove from Phone")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showRemoveLocalOriginalConfirm = false },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    title = {
                        Text(
                            text = illustration?.title ?: "Illustration Details",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testTag("detail_back_button")
                        ) {
                            Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        if (illustration != null) {
                            IconButton(
                                onClick = { viewModel.shareCopyToOtherApps(illustration) },
                                modifier = Modifier.testTag("detail_share_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = "Share copy to other apps"
                                )
                            }
                            IconButton(
                                onClick = { viewModel.toggleFavorite(illustration) },
                                modifier = Modifier.testTag("detail_favorite_button")
                            ) {
                                Icon(
                                    imageVector = if (illustration.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = "Favorite",
                                    tint = if (illustration.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(
                                onClick = {
                                    editedTitle = illustration.title
                                    showEditTitleDialog = true
                                },
                                modifier = Modifier.testTag("detail_edit_title_button")
                            ) {
                                Icon(imageVector = Icons.Default.Edit, contentDescription = "Edit title")
                            }
                            IconButton(
                                onClick = { showDeleteConfirm = true },
                                modifier = Modifier.testTag("detail_delete_button")
                            ) {
                                Icon(imageVector = Icons.Default.Delete, contentDescription = "Delete")
                            }
                        }
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)
            }
        }
    ) { innerPadding ->
        if (illustration == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text("Illustration not found.")
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                // Illustration Preview Card (Matte Print Framing with Transparent BG Checkerboard)
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(modifier = Modifier.padding(10.dp)) {
                        val isDark = isSystemInDarkTheme()
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                        ) {
                            if (showTransparencyGrid) {
                                TransparencyCheckerboardBackground(
                                    modifier = Modifier.matchParentSize(),
                                    squareSize = 12.dp
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .background(if (isDark) PreviewDarkBackground else PreviewLightBackground)
                                )
                            }
                            ArtworkPreviewImage(
                                localImagePath = illustration.localImagePath,
                                driveImageId = illustration.driveImageId,
                                contentDescription = illustration.title,
                                contentScale = ContentScale.FillWidth,
                                maxDimensionPx = 2048,
                                fileVersion = illustration.timestamp,
                                showBackground = false,
                                matchParentContainer = false,
                                isDark = isDark,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Surface(
                            color = if (illustration.isCopy) {
                                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.94f)
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.94f)
                            },
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                        ) {
                            Text(
                                text = if (illustration.isCopy) "User Gallery Copy" else "Blank Original",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        Surface(
                            onClick = { showTransparencyGrid = !showTransparencyGrid },
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("toggle_transparency_preview_button")
                        ) {
                            Text(
                                text = if (showTransparencyGrid) "Transparent Grid" else "Paper Preview",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = illustration.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                TextButton(
                    onClick = { viewModel.toggleCompleted(illustration) },
                    modifier = Modifier.testTag("detail_completion_button")
                ) {
                    Text(if (illustration.isCompleted) "MARK IN PROGRESS" else "MARK COMPLETED")
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Category Hierarchy Card
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Category,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Category & Sorting",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { showCategoryPicker = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("edit_category_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Edit category",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        val breadcrumb = listOfNotNull(
                            illustration.category.takeIf { it.isNotBlank() },
                            illustration.subcategory.takeIf { it.isNotBlank() },
                            illustration.topic.takeIf { it.isNotBlank() }
                        ).joinToString(" › ")

                        Text(
                            text = breadcrumb.ifBlank { "Uncategorized (${illustration.subject})" },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            AssistChip(
                                onClick = {},
                                label = { Text("Difficulty: ${illustration.difficulty}") }
                            )
                            AssistChip(
                                onClick = {},
                                label = { Text("Theme: ${illustration.theme}") }
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        val isRetagging = retaggingId == illustration.id
                        OutlinedButton(
                            onClick = { viewModel.retagIllustrationWithAi(illustration) },
                            enabled = !isRetagging,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("sort_with_ai_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (isRetagging) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Sorting with Gemini AI...")
                            } else {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Sort with Gemini AI")
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Color & Share Studio Card
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = if (illustration.isCopy) "Share & Continue in User Gallery" else "Share Copy & Move to User Gallery",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val copyTrackingNote = if (illustration.isCopy) {
                            val lastSharedText = illustration.lastSharedAt?.let { ts ->
                                " • Last shared ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ts))}"
                            }.orEmpty()
                            "Tracked in User Gallery • Shared ${illustration.shareCount} ${if (illustration.shareCount == 1) "time" else "times"}$lastSharedText. Your blank original stays untouched."
                        } else {
                            "Creates a fresh PNG copy, moves it into User Gallery, syncs to Drive, and opens any app on your phone."
                        }
                        Text(
                            text = copyTrackingNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = {
                                    if (illustration.isCopy) {
                                        viewModel.launchExistingCopy(illustration, ShareCopyMode.OPEN_IN_ART_APP)
                                    } else {
                                        viewModel.createNewCopyAndLaunch(illustration, ShareCopyMode.OPEN_IN_ART_APP)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag(if (illustration.isCopy) "reopen_in_art_app_button" else "open_in_art_app_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Brush,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open in Art App", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }

                            OutlinedButton(
                                onClick = {
                                    if (illustration.isCopy) {
                                        viewModel.launchExistingCopy(illustration, ShareCopyMode.SHARE_SHEET)
                                    } else {
                                        viewModel.createNewCopyAndLaunch(illustration, ShareCopyMode.SHARE_SHEET)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag(if (illustration.isCopy) "reshare_copy_button" else "share_copy_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share Copy", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { viewModel.exportIllustrationPsd(illustration) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("export_multilayer_psd_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Layers,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Export Multi-Layer PSD (Lines, Color, BG)")
                        }

                        if (illustration.isCopy) {
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("import_finished_copy_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Image,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Update Copy from Exported Image")
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                TextButton(
                                    onClick = {
                                        viewModel.createNewCopyAndLaunch(illustration, ShareCopyMode.OPEN_IN_ART_APP)
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("branch_new_copy_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("New Copy", maxLines = 1)
                                }

                                if (illustration.originalId != null) {
                                    TextButton(
                                        onClick = { onNavigateToIllustration(illustration.originalId) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("view_original_button")
                                    ) {
                                        Text("View Blank Original", maxLines = 1)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            OutlinedButton(
                                onClick = { showDeleteConfirm = true },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("delete_copy_from_phone_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Delete Copy from Phone")
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                ColorPaletteSection(
                    illustration = illustration,
                    paletteState = paletteState,
                    onGeneratePalette = { style ->
                        viewModel.generateColorPalette(illustration, style)
                    },
                    onDismissError = { viewModel.clearPaletteFeedback() },
                    onShowMessage = { msg ->
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )

                SketchbookDivider(modifier = Modifier.padding(vertical = 18.dp))

                Text(
                    text = "Illustration Notes",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = illustration.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f)
                )

                // Linked Coloring Copies for Original pages
                if (!illustration.isCopy && linkedCopies.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(22.dp))
                    Text(
                        text = "User Gallery Copies (${linkedCopies.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        linkedCopies.forEach { copy ->
                            LinkedCopyCard(
                                copy = copy,
                                onClick = { onNavigateToIllustration(copy.id) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                val hasLocalFile = remember(illustration.localImagePath) {
                    illustration.localImagePath.isNotBlank() && java.io.File(illustration.localImagePath).isFile
                }
                val isDriveBusy = driveSyncingId == illustration.id
                val shortcutSegments = remember(illustration.category, illustration.subcategory, illustration.topic) {
                    DriveFileItem.buildTagFolderSegments(
                        illustration.category,
                        illustration.subcategory,
                        illustration.topic
                    )
                }

                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.CloudDone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Google Drive Sync",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                val syncText = when {
                                    illustration.isCopy && illustration.driveImageId != null ->
                                        "Stored in Google Drive / ColorNest / Colored Copies"
                                    illustration.isCopy ->
                                        "Copy saved locally (Colored Copies Drive sync pending)"
                                    !illustration.isCopy && illustration.driveImageId != null ->
                                        "Stored in Google Drive / ColorNest / Originals"
                                    else ->
                                        "Local original on phone (Not yet uploaded to Drive / Originals)"
                                }
                                Text(
                                    text = syncText,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                if (!illustration.isCopy && illustration.driveImageId != null) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Shortcut: ColorNest / ${shortcutSegments.joinToString(" / ")}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!illustration.isCopy && !hasLocalFile && illustration.driveImageId != null) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Local phone PSD removed • Preview & Drive backup preserved",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                        }

                        if (!illustration.isCopy) {
                            if (hasLocalFile && illustration.driveImageId == null) {
                                Spacer(modifier = Modifier.height(12.dp))
                                OutlinedButton(
                                    onClick = {
                                        runWithDriveAuth {
                                            viewModel.uploadSingleOriginalToDrive(illustration)
                                        }
                                    },
                                    enabled = !isDriveBusy,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("upload_original_to_drive_button")
                                ) {
                                    if (isDriveBusy) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Uploading to Originals...")
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.CloudUpload,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Upload to Drive / Originals")
                                    }
                                }
                            } else if (hasLocalFile && illustration.driveImageId != null) {
                                Spacer(modifier = Modifier.height(12.dp))
                                OutlinedButton(
                                    onClick = { showRemoveLocalOriginalConfirm = true },
                                    enabled = !isDriveBusy,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("remove_original_from_phone_button")
                                ) {
                                    if (isDriveBusy) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Removing from Phone...")
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Remove Original from Phone")
                                    }
                                }
                            } else if (!hasLocalFile && illustration.driveImageId != null) {
                                Spacer(modifier = Modifier.height(12.dp))
                                FilledTonalButton(
                                    onClick = {
                                        runWithDriveAuth {
                                            viewModel.restoreOriginalFromDriveToPhone(illustration)
                                        }
                                    },
                                    enabled = !isDriveBusy,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("download_original_from_drive_button")
                                ) {
                                    if (isDriveBusy) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Downloading Original...")
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.CloudDownload,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Download Original to Phone")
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

@Composable
private fun LinkedCopyCard(
    copy: IllustrationEntity,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("linked_copy_card_${copy.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ArtworkPreviewImage(
                localImagePath = copy.localImagePath,
                driveImageId = copy.driveImageId,
                contentDescription = copy.title,
                contentScale = ContentScale.Crop,
                maxDimensionPx = 256,
                fileVersion = copy.timestamp,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = copy.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val shareStats = if (copy.shareCount > 0) {
                    "Shared ${copy.shareCount}×"
                } else {
                    "In User Gallery"
                }
                val syncStatus = if (copy.driveImageId != null) {
                    "Synced to Drive"
                } else {
                    "Saved locally"
                }
                Text(
                    text = "$shareStats • $syncStatus",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
            }
            Icon(
                imageVector = Icons.Default.Brush,
                contentDescription = "Open copy",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

private fun launchOpenInArtApp(context: Context, uri: Uri, title: String): Boolean {
    // Krita for Android accepts shared artwork through ACTION_SEND. Target it
    // explicitly first so the PSD opens in Krita instead of relying on the
    // generic ACTION_EDIT handler (which Krita may not advertise).
    val kritaIntent = Intent(Intent.ACTION_SEND).apply {
        type = "image/vnd.adobe.photoshop"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, title)
        clipData = ClipData.newRawUri(title, uri)
        setPackage("org.krita")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return try {
        val kritaHandlers = context.packageManager.queryIntentActivities(kritaIntent, 0)
        if (kritaHandlers.isNotEmpty()) {
            context.startActivity(kritaIntent)
            true
        } else {
            launchGenericArtEditor(context, uri, title)
        }
    } catch (_: ActivityNotFoundException) {
        launchGenericArtEditor(context, uri, title)
    }
}

private fun launchGenericArtEditor(context: Context, uri: Uri, title: String): Boolean {
    val editIntent = Intent(Intent.ACTION_EDIT).apply {
        setDataAndType(uri, "image/vnd.adobe.photoshop")
        clipData = ClipData.newRawUri(title, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }
    return try {
        val resolved = context.packageManager.queryIntentActivities(editIntent, 0)
        if (resolved.isEmpty()) {
            false
        } else {
            val chooser = Intent.createChooser(editIntent, "Open '$title' in Art App").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
            true
        }
    } catch (_: ActivityNotFoundException) {
        false
    }
}

private fun launchShareSheet(
    context: Context,
    uri: Uri,
    title: String,
    mimeType: String = "image/vnd.adobe.photoshop"
): Boolean {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TITLE, title)
        clipData = ClipData.newRawUri(title, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return try {
        val chooserLabel = if (mimeType == "image/vnd.adobe.photoshop") "Share Layered PSD" else "Share File"
        val chooser = Intent.createChooser(sendIntent, chooserLabel).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
