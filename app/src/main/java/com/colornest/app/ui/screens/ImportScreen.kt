package com.colornest.app.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.colornest.app.R
import com.colornest.app.data.drive.DriveAuthHelper
import com.colornest.app.ui.components.BotanicalLineFlourish
import com.colornest.app.ui.components.CategoryBrowserSheet
import com.colornest.app.ui.components.GoogleDriveBrowserSheet
import com.colornest.app.data.local.IllustrationEntity
import com.colornest.app.ui.viewmodel.ImportUiState
import com.colornest.app.ui.viewmodel.MainViewModel
import com.colornest.app.ui.viewmodel.SelectedImportSource
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val allIllustrations by viewModel.allIllustrations.collectAsStateWithLifecycle()
    var editingImportedIllustration by remember { mutableStateOf<IllustrationEntity?>(null) }
    val oauthToken by viewModel.oauthToken.collectAsStateWithLifecycle()
    val driveBreadcrumbs by viewModel.driveBreadcrumbs.collectAsStateWithLifecycle()
    val driveSearchQuery by viewModel.driveSearchQuery.collectAsStateWithLifecycle()
    val driveBrowserState by viewModel.driveBrowserState.collectAsStateWithLifecycle()
    val deleteOriginalAfterUpload by viewModel.deleteOriginalAfterUpload.collectAsStateWithLifecycle()

    var selectedFiles by remember { mutableStateOf<List<SelectedImportSource>>(emptyList()) }
    var showDriveBrowser by remember { mutableStateOf(false) }

    fun addUniqueSelectedFiles(newlyPicked: List<SelectedImportSource>) {
        val existingIds = selectedFiles.map { it.id }.toSet()
        val uniqueNew = newlyPicked.filter { it.id !in existingIds }
        if (uniqueNew.isNotEmpty()) {
            selectedFiles = selectedFiles + uniqueNew
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val newlyPicked = uris.mapIndexed { index, uri ->
                resolveLocalFileMetadata(context, uri, index, isImageDefault = false)
            }
            addUniqueSelectedFiles(newlyPicked)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(50)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val newlyPicked = uris.mapIndexed { index, uri ->
                resolveLocalFileMetadata(context, uri, index, isImageDefault = true)
            }
            addUniqueSelectedFiles(newlyPicked)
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
                showDriveBrowser = true
                viewModel.loadDriveFolder()
            },
            onError = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            }
        )
    }

    fun openGoogleDrive() {
        val currentToken = oauthToken
        if (!currentToken.isNullOrBlank()) {
            showDriveBrowser = true
            viewModel.loadDriveFolder()
        } else {
            DriveAuthHelper.authorizeDriveAccess(
                context = context,
                launcher = driveAuthLauncher,
                onTokenReady = { token ->
                    viewModel.connectDriveAccount(token)
                    showDriveBrowser = true
                    viewModel.loadDriveFolder()
                },
                onError = { msg ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                }
            )
        }
    }

    if (editingImportedIllustration != null) {
        val edited = editingImportedIllustration!!
        CategoryBrowserSheet(
            allIllustrations = allIllustrations,
            initialCategory = edited.category.takeIf { it.isNotBlank() },
            initialSubcategory = edited.subcategory.takeIf { it.isNotBlank() },
            initialTopic = edited.topic.takeIf { it.isNotBlank() },
            isPickerMode = true,
            pickerTitle = "Tag ${edited.title}",
            onSelect = { category, subcategory, topic ->
                if (!category.isNullOrBlank()) {
                    viewModel.updateManualClassification(edited, category, subcategory.orEmpty(), topic.orEmpty())
                }
                editingImportedIllustration = null
            },
            onDismiss = { editingImportedIllustration = null }
        )
    }

    if (showDriveBrowser) {
        GoogleDriveBrowserSheet(
            breadcrumbs = driveBreadcrumbs,
            searchQuery = driveSearchQuery,
            browserState = driveBrowserState,
            oauthToken = oauthToken,
            onSearchQueryChange = { viewModel.setDriveSearchQuery(it) },
            onOpenFolder = { folder -> viewModel.openDriveSubfolder(folder) },
            onNavigateBack = { viewModel.navigateDriveBack() },
            onSelectBreadcrumb = { idx -> viewModel.navigateDriveToBreadcrumb(idx) },
            onJumpToColorNest = { viewModel.jumpToColorNestDriveFolder() },
            onRefresh = { viewModel.loadDriveFolder() },
            onReconnect = {
                DriveAuthHelper.authorizeDriveAccess(
                    context = context,
                    launcher = driveAuthLauncher,
                    onTokenReady = { token ->
                        viewModel.connectDriveAccount(token)
                        viewModel.loadDriveFolder()
                    },
                    onError = { msg ->
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            },
            onConfirmSelection = { driveFiles ->
                addUniqueSelectedFiles(driveFiles)
            },
            onDismiss = { showDriveBrowser = false }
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
                            text = "Import Studio",
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testTag("import_back_button")
                        ) {
                            Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (importState !is ImportUiState.Idle) Arrangement.Center else Arrangement.Top
        ) {
            when (val state = importState) {
                is ImportUiState.Idle -> {
                    if (selectedFiles.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_import_atelier_1796756127010),
                                    contentDescription = "Minimalistic mandala coloring sheet and pastel pencils",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            BotanicalLineFlourish()
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Import PDFs & Image Files",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Multi-select coloring books or PNG/JPG artwork from your device or Google Drive. Pages convert and auto-sort in the background.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )

                            Spacer(modifier = Modifier.height(20.dp))

                            ImportSourceOptionCard(
                                icon = Icons.Default.FolderOpen,
                                title = "Browse PDFs & Files",
                                subtitle = "Pick multi-page PDF books or image files from device storage",
                                testTag = "select_pdf_button",
                                onClick = {
                                    documentPickerLauncher.launch(arrayOf("application/pdf", "image/*"))
                                }
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            ImportSourceOptionCard(
                                icon = Icons.Default.PhotoLibrary,
                                title = "Import Photos & Images",
                                subtitle = "Select one or many images from your gallery to tag & sort",
                                testTag = "select_images_button",
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            ImportSourceOptionCard(
                                icon = if (oauthToken.isNullOrBlank()) Icons.Default.Cloud else Icons.Default.CloudDone,
                                title = "Import from Google Drive",
                                subtitle = if (oauthToken.isNullOrBlank()) {
                                    "Connect Google Drive to browse and import PDFs or images"
                                } else {
                                    "Connected • Browse Drive folders & ColorNest"
                                },
                                highlight = !oauthToken.isNullOrBlank(),
                                testTag = "import_from_drive_button",
                                onClick = { openGoogleDrive() }
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            DeleteOriginalAfterUploadCard(
                                enabled = deleteOriginalAfterUpload,
                                isDriveConnected = !oauthToken.isNullOrBlank(),
                                onToggle = { viewModel.setDeleteOriginalAfterUpload(it) },
                                onConnectDrive = {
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
                                }
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${selectedFiles.size} ${if (selectedFiles.size == 1) "file" else "files"} queued",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            TextButton(
                                onClick = { selectedFiles = emptyList() },
                                modifier = Modifier.testTag("clear_pdfs_button")
                            ) {
                                Text("Clear All")
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(selectedFiles, key = { it.id }) { item ->
                                SelectedImportFileCard(
                                    file = item,
                                    onRemove = {
                                        selectedFiles = selectedFiles.filterNot { it.id == item.id }
                                    }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = {
                                    documentPickerLauncher.launch(arrayOf("application/pdf", "image/*"))
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("add_more_pdfs_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("+ Files", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("add_more_images_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("+ Images", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { openGoogleDrive() },
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("add_more_drive_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("+ Drive", maxLines = 1)
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        DeleteOriginalAfterUploadCard(
                            enabled = deleteOriginalAfterUpload,
                            isDriveConnected = !oauthToken.isNullOrBlank(),
                            onToggle = { viewModel.setDeleteOriginalAfterUpload(it) },
                            onConnectDrive = {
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
                            }
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Button(
                            onClick = {
                                val filesToQueue = selectedFiles
                                selectedFiles = emptyList()
                                viewModel.importFiles(filesToQueue)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("start_conversion_button"),
                            shape = RoundedCornerShape(26.dp)
                        ) {
                            Icon(imageVector = Icons.Default.CloudUpload, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Import in Background (${selectedFiles.size})")
                        }
                    }
                }
                is ImportUiState.Queuing -> {
                    CircularProgressIndicator(modifier = Modifier.size(64.dp))
                    Spacer(modifier = Modifier.height(24.dp))
                    Text(
                        text = "Queuing Background Task...",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Preparing ${state.fileCount} ${if (state.fileCount == 1) "file" else "files"} for background import.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    OutlinedButton(
                        onClick = onNavigateBack,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("run_in_background_button"),
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Text("Run in Background & View Gallery")
                    }
                }
                is ImportUiState.Converting -> {
                    CircularProgressIndicator(modifier = Modifier.size(64.dp))
                    Spacer(modifier = Modifier.height(24.dp))
                    AssistChip(
                        onClick = {},
                        label = { Text("Running in Background") }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Importing artwork...",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "File ${state.currentFileIndex} of ${state.totalFiles}: ${state.currentFileName}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (state.totalFiles > 1 || state.totalPages > 0) {
                        val fileFraction = if (state.totalPages > 0) {
                            ((state.currentFileIndex - 1) + (state.currentPage.toFloat() / state.totalPages)) / state.totalFiles.coerceAtLeast(1)
                        } else {
                            (state.currentFileIndex - 1).toFloat() / state.totalFiles.coerceAtLeast(1)
                        }
                        LinearProgressIndicator(
                            progress = { fileFraction.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    Text(
                        text = if (state.totalPages > 0) {
                            "Item ${state.currentPage} of ${state.totalPages} (${state.processedPagesSoFar} saved)"
                        } else {
                            "Preparing file..."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Button(
                        onClick = onNavigateBack,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("run_in_background_button"),
                        shape = RoundedCornerShape(25.dp)
                    ) {
                        Text("Continue in Background")
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(
                        onClick = { viewModel.cancelBackgroundImport() },
                        modifier = Modifier.testTag("cancel_background_task_button")
                    ) {
                        Text("Cancel Background Task", color = MaterialTheme.colorScheme.error)
                    }
                }
                is ImportUiState.Success -> {
                    Text(
                        text = "Success!",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Imported ${state.pageCount} illustration${if (state.pageCount == 1) "" else "s"} from ${state.fileCount} ${if (state.fileCount == 1) "file" else "files"}. They are ready for manual tagging.",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                    val importedItems = remember(state.importedIllustrationIds, allIllustrations) {
                        state.importedIllustrationIds.mapNotNull { id -> allIllustrations.firstOrNull { it.id == id } }
                    }
                    if (importedItems.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Manually tag the images from this import", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("Only images imported in this batch are shown here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(importedItems, key = { it.id }) { imported ->
                                OutlinedButton(onClick = { editingImportedIllustration = imported }, modifier = Modifier.fillMaxWidth().testTag("tag_imported_${imported.id}")) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Text(imported.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(listOf(imported.category, imported.subcategory, imported.topic).filter { it.isNotBlank() }.joinToString(" › ").ifBlank { "Not tagged" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                    if (state.failedFiles.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Import notes: ${state.failedFiles.joinToString(", ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                    Button(
                        onClick = {
                            viewModel.resetImportState()
                            onNavigateBack()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("back_to_gallery_button"),
                        shape = RoundedCornerShape(25.dp)
                    ) {
                        Text("Back to Gallery")
                    }
                }
                is ImportUiState.Error -> {
                    Text(
                        text = "Import Failed",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Button(
                        onClick = { viewModel.resetImportState() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("try_again_button"),
                        shape = RoundedCornerShape(25.dp)
                    ) {
                        Text("Try Again")
                    }
                }
            }
        }
    }
}

@Composable
private fun DeleteOriginalAfterUploadCard(
    enabled: Boolean,
    isDriveConnected: Boolean,
    onToggle: (Boolean) -> Unit,
    onConnectDrive: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("delete_original_after_upload_card")
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = null,
                    tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Delete original from phone after upload",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (isDriveConnected) {
                            "Uploads to ColorNest/Originals with tag shortcuts & keeps gallery previews"
                        } else {
                            "Connect Google Drive so originals are backed up before local removal"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = enabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier.testTag("delete_original_after_upload_switch")
                )
            }
            if (enabled && !isDriveConnected) {
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(
                    onClick = onConnectDrive,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("delete_original_connect_drive_button")
                ) {
                    Text("Connect Google Drive to enable auto-upload & cleanup")
                }
            }
        }
    }
}

@Composable
private fun ImportSourceOptionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    highlight: Boolean = false,
    testTag: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (highlight) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
            }
        }
    }
}

@Composable
private fun SelectedImportFileCard(
    file: SelectedImportSource,
    onRemove: () -> Unit
) {
    val isDrive = file is SelectedImportSource.DriveFile
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (file.isPdf) Icons.Default.PictureAsPdf else Icons.Default.Image,
                contentDescription = null,
                tint = if (file.isPdf) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val typeTag = if (file.isPdf) "PDF" else "Image"
                val sourceTag = if (isDrive) "Google Drive" else "Device"
                val sizePart = file.sizeBytes?.let { " • ${formatFileSize(it)}" } ?: ""
                Text(
                    text = "$sourceTag • $typeTag$sizePart",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Remove ${file.displayName}"
                )
            }
        }
    }
}

private fun resolveLocalFileMetadata(
    context: Context,
    uri: Uri,
    index: Int,
    isImageDefault: Boolean
): SelectedImportSource.LocalUri {
    var displayName: String? = null
    var sizeBytes: Long? = null
    try {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex >= 0) {
                    displayName = cursor.getString(nameIndex)
                }
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    sizeBytes = cursor.getLong(sizeIndex)
                }
            }
        }
    } catch (_: Exception) {
        // Fallback to generated name below
    }

    val detectedMime = context.contentResolver.getType(uri)
        ?: if (isImageDefault || displayName?.endsWith(".pdf", ignoreCase = true) == false) {
            "image/*"
        } else {
            "application/pdf"
        }

    val isPdf = detectedMime.equals("application/pdf", ignoreCase = true) ||
        displayName?.endsWith(".pdf", ignoreCase = true) == true

    val finalName = displayName?.takeIf { it.isNotBlank() }
        ?: if (isPdf) {
            "ColoringBook_${index + 1}_${System.currentTimeMillis()}.pdf"
        } else {
            "Artwork_${index + 1}_${System.currentTimeMillis()}.png"
        }

    return SelectedImportSource.LocalUri(
        uri = uri,
        displayName = finalName,
        mimeType = if (isPdf) "application/pdf" else detectedMime,
        sizeBytes = sizeBytes
    )
}

private fun formatFileSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}
