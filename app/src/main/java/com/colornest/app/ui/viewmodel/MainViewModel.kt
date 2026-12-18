package com.colornest.app.ui.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.colornest.app.data.ai.GeminiPaletteService
import com.colornest.app.data.ai.GeminiTaggingService
import com.colornest.app.data.drive.DriveFileItem
import com.colornest.app.data.drive.DriveUnauthorizedException
import com.colornest.app.data.drive.GoogleDriveService
import com.colornest.app.data.drive.DriveLibraryBackupService
import com.colornest.app.data.drive.DriveAccountStore
import com.colornest.app.data.drive.DriveAccountInfo
import com.colornest.app.data.local.AppDatabase
import com.colornest.app.data.local.IllustrationEntity
import com.colornest.app.data.model.CategoryTaxonomy
import com.colornest.app.data.model.ColorPalette
import com.colornest.app.data.model.DeleteCopiesUiState
import com.colornest.app.data.model.DeleteOriginalsUiState
import com.colornest.app.data.model.DuplicateScanUiState
import com.colornest.app.data.repository.ColorNestRepository
import com.colornest.app.data.worker.CopyDriveUploadWorker
import com.colornest.app.data.worker.PdfImportWorker
import com.colornest.app.data.worker.QueuedImportItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.UUID

sealed interface SelectedImportSource {
    val id: String
    val displayName: String
    val mimeType: String
    val sizeBytes: Long?

    val isPdf: Boolean
        get() = mimeType.equals("application/pdf", ignoreCase = true) ||
            displayName.endsWith(".pdf", ignoreCase = true)

    data class LocalUri(
        val uri: Uri,
        override val displayName: String,
        override val mimeType: String,
        override val sizeBytes: Long? = null
    ) : SelectedImportSource {
        override val id: String get() = "local:$uri"
    }

    data class DriveFile(
        val driveFileId: String,
        override val displayName: String,
        override val mimeType: String,
        override val sizeBytes: Long? = null
    ) : SelectedImportSource {
        override val id: String get() = "drive:$driveFileId"
    }
}

data class DriveFolderBreadcrumb(
    val id: String,
    val name: String
)

sealed interface DriveBrowserUiState {
    data object Idle : DriveBrowserUiState
    data object Loading : DriveBrowserUiState
    data class Loaded(val files: List<DriveFileItem>) : DriveBrowserUiState
    data class Error(val message: String, val needsReauth: Boolean = false) : DriveBrowserUiState
}

enum class ShareCopyMode {
    OPEN_IN_ART_APP,
    SHARE_SHEET
}

sealed interface ShareCopyEvent {
    data class LaunchArtApp(
        val uri: Uri,
        val title: String,
        val copyId: Long,
        val isNewCopy: Boolean
    ) : ShareCopyEvent

    data class LaunchShareSheet(
        val uri: Uri,
        val title: String,
        val copyId: Long,
        val isNewCopy: Boolean,
        val mimeType: String = "image/vnd.adobe.photoshop"
    ) : ShareCopyEvent

    data class Message(val text: String) : ShareCopyEvent
}

sealed interface ImportUiState {
    data object Idle : ImportUiState
    data class Queuing(val fileCount: Int) : ImportUiState
    data class Converting(
        val currentFileIndex: Int,
        val totalFiles: Int,
        val currentFileName: String,
        val currentPage: Int,
        val totalPages: Int,
        val processedPagesSoFar: Int
    ) : ImportUiState
    data class Success(
        val pageCount: Int,
        val fileCount: Int,
        val failedFiles: List<String> = emptyList(),
        val importedIllustrationIds: List<Long> = emptyList()
    ) : ImportUiState
    data class Error(val message: String) : ImportUiState
}

sealed interface PaletteGenerationUiState {
    data object Idle : PaletteGenerationUiState
    data class Loading(val illustrationId: Long, val style: String) : PaletteGenerationUiState
    data class Success(val illustrationId: Long, val palette: ColorPalette) : PaletteGenerationUiState
    data class Error(val illustrationId: Long, val message: String) : PaletteGenerationUiState
}

sealed interface BatchTagUiState {
    data object Idle : BatchTagUiState
    data class Running(val current: Int, val total: Int, val title: String) : BatchTagUiState
    data class Completed(val taggedCount: Int, val failedTitles: List<String>) : BatchTagUiState
}

sealed interface DriveBackupUiState {
    data object Idle : DriveBackupUiState
    data class Running(val message: String) : DriveBackupUiState
    data class Completed(val count: Int, val restored: Boolean, val transferred: Boolean = false) : DriveBackupUiState
    data class Error(val message: String) : DriveBackupUiState
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val TAG = "MainViewModel"
    private val database = AppDatabase.getDatabase(application)
    private val driveService = GoogleDriveService(application)
    private val taggingService = GeminiTaggingService(application)
    private val paletteService = GeminiPaletteService()
    private val repository = ColorNestRepository(
        context = application,
        dao = database.illustrationDao(),
        driveService = driveService,
        taggingService = taggingService,
        paletteService = paletteService
    )
    private val workManager = WorkManager.getInstance(application)
    private val driveBackupService = DriveLibraryBackupService(application, database.illustrationDao(), driveService)
    private val driveAccountStore = DriveAccountStore(application)
    private val _driveAccounts = MutableStateFlow(driveAccountStore.accounts())
    val driveAccounts: StateFlow<List<DriveAccountInfo>> = _driveAccounts.asStateFlow()
    private val _activeDriveAccount = MutableStateFlow<String?>(null)
    val activeDriveAccount: StateFlow<String?> = _activeDriveAccount.asStateFlow()
    private val _driveBackupState = MutableStateFlow<DriveBackupUiState>(DriveBackupUiState.Idle)
    val driveBackupState: StateFlow<DriveBackupUiState> = _driveBackupState.asStateFlow()
    fun backupDriveLibrary() {
        val token = _oauthToken.value
        if (token.isNullOrBlank()) {
            _driveBackupState.value = DriveBackupUiState.Error("Connect Google Drive before backing up.")
            return
        }
        viewModelScope.launch {
            _driveBackupState.value = DriveBackupUiState.Running("Preparing Google Drive backup…")
            try {
                val count = driveBackupService.backup(token) {
                    _driveBackupState.value = DriveBackupUiState.Running(it)
                }
                _driveBackupState.value = DriveBackupUiState.Completed(count, false)
            } catch (e: Exception) {
                _driveBackupState.value = DriveBackupUiState.Error(e.localizedMessage ?: "Google Drive backup failed.")
            }
        }
    }

    fun restoreDriveLibrary() {
        val token = _oauthToken.value
        if (token.isNullOrBlank()) {
            _driveBackupState.value = DriveBackupUiState.Error("Connect Google Drive before restoring.")
            return
        }
        viewModelScope.launch {
            _driveBackupState.value = DriveBackupUiState.Running("Preparing Google Drive restore…")
            try {
                val count = driveBackupService.restore(token) {
                    _driveBackupState.value = DriveBackupUiState.Running(it)
                }
                _driveBackupState.value = DriveBackupUiState.Completed(count, true)
            } catch (e: Exception) {
                _driveBackupState.value = DriveBackupUiState.Error(e.localizedMessage ?: "Google Drive restore failed.")
            }
        }
    }

    fun transferDriveLibrary(sourceEmail: String, targetEmail: String) {
        if (sourceEmail == targetEmail) {
            _driveBackupState.value = DriveBackupUiState.Error("Choose two different Google accounts.")
            return
        }
        viewModelScope.launch {
            _driveBackupState.value = DriveBackupUiState.Running("Preparing account transfer…")
            try {
                val sourceToken = driveAccountStore.accessToken(sourceEmail)
                val targetToken = driveAccountStore.accessToken(targetEmail)
                val count = driveBackupService.transfer(sourceToken, targetToken) {
                    _driveBackupState.value = DriveBackupUiState.Running(it)
                }
                _driveBackupState.value = DriveBackupUiState.Completed(count, false, true)
            } catch (e: Exception) {
                _driveBackupState.value = DriveBackupUiState.Error(
                    e.localizedMessage ?: "Google Drive account transfer failed."
                )
            }
        }
    }

    fun clearDriveBackupState() {
        if (_driveBackupState.value !is DriveBackupUiState.Running) {
            _driveBackupState.value = DriveBackupUiState.Idle
        }
    }

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFilter = MutableStateFlow("All")
    val selectedFilter: StateFlow<String> = _selectedFilter.asStateFlow()

    private val _selectedCategory = MutableStateFlow<String?>(null)
    val selectedCategory: StateFlow<String?> = _selectedCategory.asStateFlow()

    private val _selectedSubcategory = MutableStateFlow<String?>(null)
    val selectedSubcategory: StateFlow<String?> = _selectedSubcategory.asStateFlow()

    private val _selectedTopic = MutableStateFlow<String?>(null)
    val selectedTopic: StateFlow<String?> = _selectedTopic.asStateFlow()

    private val _alphabetical = MutableStateFlow(true)
    val alphabetical: StateFlow<Boolean> = _alphabetical.asStateFlow()

    fun toggleAlphabeticalSort() {
        _alphabetical.value = !_alphabetical.value
    }

    private val _retaggingIllustrationId = MutableStateFlow<Long?>(null)
    val retaggingIllustrationId: StateFlow<Long?> = _retaggingIllustrationId.asStateFlow()

    private val _paletteState = MutableStateFlow<PaletteGenerationUiState>(PaletteGenerationUiState.Idle)
    val paletteState: StateFlow<PaletteGenerationUiState> = _paletteState.asStateFlow()

    private val _batchTagState = MutableStateFlow<BatchTagUiState>(BatchTagUiState.Idle)
    val batchTagState: StateFlow<BatchTagUiState> = _batchTagState.asStateFlow()

    private val _oauthToken = MutableStateFlow<String?>(null)
    val oauthToken: StateFlow<String?> = _oauthToken.asStateFlow()

    init {
        // Restore the last connected Drive account after process/app recreation.
        // GoogleAuthUtil refreshes the short-lived access token without storing it.
        driveAccountStore.primaryEmail()?.let { savedEmail ->
            viewModelScope.launch {
                try {
                    val token = driveAccountStore.accessToken(savedEmail)
                    _activeDriveAccount.value = savedEmail
                    setOAuthToken(token)
                } catch (e: Exception) {
                    Log.w(TAG, "Could not silently restore Google Drive access for $savedEmail; reconnect is required.", e)
                    _activeDriveAccount.value = null
                    setOAuthToken(null)
                }
            }
        }
    }

    private val _driveBreadcrumbs = MutableStateFlow(listOf(DriveFolderBreadcrumb("root", "My Drive")))
    val driveBreadcrumbs: StateFlow<List<DriveFolderBreadcrumb>> = _driveBreadcrumbs.asStateFlow()

    private val _driveSearchQuery = MutableStateFlow("")
    val driveSearchQuery: StateFlow<String> = _driveSearchQuery.asStateFlow()

    private val _driveBrowserState = MutableStateFlow<DriveBrowserUiState>(DriveBrowserUiState.Idle)
    val driveBrowserState: StateFlow<DriveBrowserUiState> = _driveBrowserState.asStateFlow()

    private val _shareEvents = MutableSharedFlow<ShareCopyEvent>()
    val shareEvents: SharedFlow<ShareCopyEvent> = _shareEvents.asSharedFlow()

    private val _duplicateScanState = MutableStateFlow<DuplicateScanUiState>(DuplicateScanUiState.Idle)
    val duplicateScanState: StateFlow<DuplicateScanUiState> = _duplicateScanState.asStateFlow()
    private var duplicateScanJob: Job? = null

    private val _deleteCopiesState = MutableStateFlow<DeleteCopiesUiState>(DeleteCopiesUiState.Idle)
    val deleteCopiesState: StateFlow<DeleteCopiesUiState> = _deleteCopiesState.asStateFlow()

    private val appPrefs = application.getSharedPreferences("colornest_prefs", Context.MODE_PRIVATE)
    private val _deleteOriginalAfterUpload = MutableStateFlow(
        appPrefs.getBoolean("delete_original_after_upload", false)
    )
    val deleteOriginalAfterUpload: StateFlow<Boolean> = _deleteOriginalAfterUpload.asStateFlow()

    private val _deleteOriginalsState = MutableStateFlow<DeleteOriginalsUiState>(DeleteOriginalsUiState.Idle)
    val deleteOriginalsState: StateFlow<DeleteOriginalsUiState> = _deleteOriginalsState.asStateFlow()

    private val _clearLibraryDialogVisible = MutableStateFlow(false)
    val clearLibraryDialogVisible: StateFlow<Boolean> = _clearLibraryDialogVisible.asStateFlow()
    private val _isClearingLibrary = MutableStateFlow(false)
    val isClearingLibrary: StateFlow<Boolean> = _isClearingLibrary.asStateFlow()
    private val _clearLibraryError = MutableStateFlow<String?>(null)
    val clearLibraryError: StateFlow<String?> = _clearLibraryError.asStateFlow()

    private val _isOrganizingDrive = MutableStateFlow(false)
    val isOrganizingDrive: StateFlow<Boolean> = _isOrganizingDrive.asStateFlow()

    private val _driveSyncingIllustrationId = MutableStateFlow<Long?>(null)
    val driveSyncingIllustrationId: StateFlow<Long?> = _driveSyncingIllustrationId.asStateFlow()

    private val _isSelectionMode = MutableStateFlow(false)
    val isSelectionMode: StateFlow<Boolean> = _isSelectionMode.asStateFlow()

    private val _rawSelectedIllustrationIds = MutableStateFlow<Set<Long>>(emptySet())

    init {
        viewModelScope.launch {
            repository.migrateLegacyArtworkToPsd()
            repository.migrateExistingConvertedPdfsToDedicatedFolder()
            repository.migrateExistingImagesToTransparentBackground()
        }
    }

    private val _queuingFileCount = MutableStateFlow<Int?>(null)
    private val _queueError = MutableStateFlow<String?>(null)
    private val _dismissedWorkIds = MutableStateFlow<Set<UUID>>(emptySet())
    private var latestWorkInfos: List<WorkInfo> = emptyList()

    val allIllustrations: StateFlow<List<IllustrationEntity>> = repository.allIllustrations
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val selectedIllustrationIds: StateFlow<Set<Long>> = combine(
        _rawSelectedIllustrationIds,
        allIllustrations
    ) { selected, all ->
        if (selected.isEmpty() || all.isEmpty()) {
            selected
        } else {
            val validIds = all.mapTo(HashSet()) { it.id }
            selected.intersect(validIds)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptySet()
    )

    val importState: StateFlow<ImportUiState> = combine(
        workManager.getWorkInfosForUniqueWorkFlow(PdfImportWorker.UNIQUE_WORK_NAME),
        _queuingFileCount,
        _queueError,
        _dismissedWorkIds
    ) { workInfos, queuingCount, queueError, dismissedIds ->
        latestWorkInfos = workInfos

        if (queuingCount != null) {
            return@combine ImportUiState.Queuing(queuingCount)
        }
        if (queueError != null) {
            return@combine ImportUiState.Error(queueError)
        }

        val activeWork = workInfos.firstOrNull {
            it.state == WorkInfo.State.RUNNING ||
                it.state == WorkInfo.State.ENQUEUED ||
                it.state == WorkInfo.State.BLOCKED
        }

        if (activeWork != null) {
            if (activeWork.state == WorkInfo.State.RUNNING) {
                val progress = activeWork.progress
                val fileIndex = progress.getInt(PdfImportWorker.KEY_CURRENT_FILE_INDEX, 1)
                val totalFiles = progress.getInt(PdfImportWorker.KEY_TOTAL_FILES, 1)
                val fileName = progress.getString(PdfImportWorker.KEY_CURRENT_FILE_NAME) ?: "Importing file"
                val currentPage = progress.getInt(PdfImportWorker.KEY_CURRENT_PAGE, 0)
                val totalPages = progress.getInt(PdfImportWorker.KEY_TOTAL_PAGES, 0)
                val processedPages = progress.getInt(PdfImportWorker.KEY_PROCESSED_PAGES, 0)
                return@combine ImportUiState.Converting(
                    currentFileIndex = fileIndex,
                    totalFiles = totalFiles,
                    currentFileName = fileName,
                    currentPage = currentPage,
                    totalPages = totalPages,
                    processedPagesSoFar = processedPages
                )
            } else {
                return@combine ImportUiState.Queuing(
                    fileCount = activeWork.progress.getInt(PdfImportWorker.KEY_TOTAL_FILES, 1)
                )
            }
        }

        val latestFinished = workInfos.lastOrNull {
            it.state.isFinished && it.id !in dismissedIds
        }
        if (latestFinished != null) {
            return@combine when (latestFinished.state) {
                WorkInfo.State.SUCCEEDED -> {
                    val out = latestFinished.outputData
                    val pages = out.getInt(PdfImportWorker.KEY_PROCESSED_PAGES, 0)
                    val files = out.getInt(PdfImportWorker.KEY_SUCCEEDED_FILES, 0)
                    val failed = out.getStringArray(PdfImportWorker.KEY_FAILED_FILES)?.toList().orEmpty()
                    ImportUiState.Success(
                        pageCount = pages,
                        fileCount = files,
                        failedFiles = failed,
                        importedIllustrationIds = out.getStringArray(PdfImportWorker.KEY_IMPORTED_ILLUSTRATION_IDS)
                            ?.mapNotNull { it.toLongOrNull() }.orEmpty()
                    )
                }
                WorkInfo.State.FAILED -> {
                    val msg = latestFinished.outputData.getString(PdfImportWorker.KEY_ERROR_MESSAGE)
                        ?: "Background import failed."
                    ImportUiState.Error(msg)
                }
                WorkInfo.State.CANCELLED -> ImportUiState.Idle
                else -> ImportUiState.Idle
            }
        }

        ImportUiState.Idle
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ImportUiState.Idle
    )

    val illustrations: StateFlow<List<IllustrationEntity>> = combine(
        repository.allIllustrations,
        _searchQuery,
        _selectedFilter,
        _selectedCategory,
        _selectedSubcategory,
        _selectedTopic,
        _alphabetical
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val list = values[0] as List<IllustrationEntity>
        val query = values[1] as String
        val filter = values[2] as String
        val category = values[3] as String?
        val subcategory = values[4] as String?
        val topic = values[5] as String?
        val alphabetical = values[6] as Boolean

        var filtered = list
        if (query.isNotBlank()) {
            filtered = filtered.filter {
                it.title.contains(query, ignoreCase = true) ||
                it.category.contains(query, ignoreCase = true) ||
                it.subcategory.contains(query, ignoreCase = true) ||
                it.topic.contains(query, ignoreCase = true) ||
                it.subject.contains(query, ignoreCase = true) ||
                it.theme.contains(query, ignoreCase = true) ||
                it.description.contains(query, ignoreCase = true) ||
                it.pdfName.contains(query, ignoreCase = true)
            }
        }
        when (filter) {
            "All" -> Unit
            "User Gallery" -> filtered = filtered.filter {
                it.isCopy || it.category.equals(CategoryTaxonomy.USER_GALLERY_CATEGORY, ignoreCase = true)
            }
            "Originals" -> filtered = filtered.filter { !it.isCopy }
            "Favorites" -> filtered = filtered.filter { it.isFavorite }
            "Completed" -> filtered = filtered.filter { it.isCompleted }
            "In Progress" -> filtered = filtered.filter { !it.isCompleted }
            else -> filtered = filtered.filter {
                it.difficulty.equals(filter, ignoreCase = true) ||
                    it.subject.equals(filter, ignoreCase = true) ||
                    it.theme.equals(filter, ignoreCase = true)
            }
        }
        if (!category.isNullOrBlank()) {
            filtered = filtered.filter { it.category.equals(category, ignoreCase = true) }
        }
        if (!subcategory.isNullOrBlank()) {
            filtered = filtered.filter { it.subcategory.equals(subcategory, ignoreCase = true) }
        }
        if (!topic.isNullOrBlank()) {
            filtered = filtered.filter { it.topic.equals(topic, ignoreCase = true) }
        }
        if (alphabetical) filtered.sortedBy { it.title.lowercase() }
        else filtered.sortedByDescending { it.title.lowercase() }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    fun getCopiesForOriginal(originalId: Long): Flow<List<IllustrationEntity>> =
        repository.getCopiesForOriginal(originalId)

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSelectedFilter(filter: String) {
        _selectedFilter.value = filter
    }

    fun selectCategoryFilter(category: String?, subcategory: String? = null, topic: String? = null) {
        _selectedCategory.value = category
        _selectedSubcategory.value = subcategory
        _selectedTopic.value = topic
    }

    fun clearCategoryFilter() {
        _selectedCategory.value = null
        _selectedSubcategory.value = null
        _selectedTopic.value = null
    }

    fun connectDriveAccount(token: String) {
        // Make the just-authorized token available immediately to the action that
        // requested it; persist the account identity in the background.
        setOAuthToken(token)
        viewModelScope.launch {
            try {
                val email = driveService.getAccountEmail(token)
                driveAccountStore.add(email)
                driveAccountStore.setPrimary(email)
                _driveAccounts.value = driveAccountStore.accounts()
                _activeDriveAccount.value = email
            } catch (e: Exception) {
                Log.w(TAG, "Drive token is active, but the account could not be saved for automatic reconnect.", e)
                _driveBackupState.value = DriveBackupUiState.Error(
                    e.localizedMessage ?: "Could not save this Google Drive account."
                )
            }
        }
    }

    fun switchDriveAccount(email: String) {
        if (email == _activeDriveAccount.value) return
        viewModelScope.launch {
            _driveBackupState.value = DriveBackupUiState.Running("Switching to $email…")
            try {
                val token = driveAccountStore.accessToken(email)
                driveAccountStore.setPrimary(email)
                _activeDriveAccount.value = email
                setOAuthToken(token)
                _driveAccounts.value = driveAccountStore.accounts()
                _driveBackupState.value = DriveBackupUiState.Idle
            } catch (e: Exception) {
                _driveBackupState.value = DriveBackupUiState.Error(
                    "Could not switch to $email. Reconnect that account to renew its Drive permission. ${e.localizedMessage ?: ""}"
                )
            }
        }
    }

    fun disconnectDriveAccount(email: String) {
        val next = driveAccountStore.remove(email)
        _driveAccounts.value = driveAccountStore.accounts()
        if (_activeDriveAccount.value == email) {
            _activeDriveAccount.value = null
            setOAuthToken(null)
            if (next != null) switchDriveAccount(next)
        }
    }

    fun setOAuthToken(token: String?) {
        _oauthToken.value = token
        driveService.oauthToken = token
    }

    fun loadDriveFolder(
        folderId: String = _driveBreadcrumbs.value.last().id,
        query: String = _driveSearchQuery.value
    ) {
        val token = _oauthToken.value
        if (token.isNullOrBlank()) {
            _driveBrowserState.value = DriveBrowserUiState.Error(
                message = "Connect your Google Drive account to browse PDFs and images.",
                needsReauth = true
            )
            return
        }

        viewModelScope.launch {
            _driveBrowserState.value = DriveBrowserUiState.Loading
            try {
                val files = repository.listDriveFiles(token, folderId, query)
                _driveBrowserState.value = DriveBrowserUiState.Loaded(files)
            } catch (e: DriveUnauthorizedException) {
                setOAuthToken(null)
                _driveBrowserState.value = DriveBrowserUiState.Error(
                    message = e.message ?: "Google Drive session expired. Reconnect to continue.",
                    needsReauth = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed listing Google Drive files", e)
                _driveBrowserState.value = DriveBrowserUiState.Error(
                    message = e.localizedMessage ?: "Failed to load Google Drive files."
                )
            }
        }
    }

    fun setDriveSearchQuery(query: String) {
        _driveSearchQuery.value = query
        loadDriveFolder(query = query)
    }

    fun openDriveSubfolder(folder: DriveFileItem) {
        _driveSearchQuery.value = ""
        _driveBreadcrumbs.value = _driveBreadcrumbs.value + DriveFolderBreadcrumb(folder.id, folder.name)
        loadDriveFolder(folderId = folder.id, query = "")
    }

    fun navigateDriveBack(): Boolean {
        val current = _driveBreadcrumbs.value
        if (current.size <= 1) return false
        val updated = current.dropLast(1)
        _driveBreadcrumbs.value = updated
        _driveSearchQuery.value = ""
        loadDriveFolder(folderId = updated.last().id, query = "")
        return true
    }

    fun navigateDriveToBreadcrumb(index: Int) {
        val current = _driveBreadcrumbs.value
        if (index !in current.indices) return
        val updated = current.take(index + 1)
        _driveBreadcrumbs.value = updated
        _driveSearchQuery.value = ""
        loadDriveFolder(folderId = updated.last().id, query = "")
    }

    fun jumpToColorNestDriveFolder() {
        val token = _oauthToken.value ?: return
        viewModelScope.launch {
            _driveBrowserState.value = DriveBrowserUiState.Loading
            try {
                val folderId = repository.findColorNestDriveFolderId(token)
                if (folderId != null) {
                    _driveSearchQuery.value = ""
                    _driveBreadcrumbs.value = listOf(
                        DriveFolderBreadcrumb("root", "My Drive"),
                        DriveFolderBreadcrumb(folderId, "ColorNest")
                    )
                    loadDriveFolder(folderId = folderId, query = "")
                } else {
                    _driveBrowserState.value = DriveBrowserUiState.Error("Unable to open ColorNest folder on Google Drive.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _driveBrowserState.value = DriveBrowserUiState.Error(e.localizedMessage ?: "Failed opening ColorNest folder.")
            }
        }
    }

    fun toggleFavorite(illustration: IllustrationEntity) {
        viewModelScope.launch {
            repository.toggleFavorite(illustration)
        }
    }

    fun toggleCompleted(illustration: IllustrationEntity) {
        viewModelScope.launch {
            repository.toggleCompleted(illustration)
        }
    }

    fun renameIllustration(illustration: IllustrationEntity, newTitle: String) {
        viewModelScope.launch {
            runCatching { repository.renameIllustration(illustration, newTitle) }
        }
    }

    fun deleteIllustration(illustration: IllustrationEntity) {
        viewModelScope.launch {
            repository.deleteIllustration(illustration)
        }
    }

    fun retagIllustrationWithAi(illustration: IllustrationEntity) {
        viewModelScope.launch {
            _retaggingIllustrationId.value = illustration.id
            try {
                val updated = repository.retagIllustrationWithAi(illustration, _oauthToken.value)
                val breadcrumb = listOfNotNull(
                    updated.category.takeIf { it.isNotBlank() },
                    updated.subcategory.takeIf { it.isNotBlank() },
                    updated.topic.takeIf { it.isNotBlank() }
                ).joinToString(" › ")
                _shareEvents.emit(ShareCopyEvent.Message("Sorted into $breadcrumb"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to re-tag illustration with Gemini AI", e)
                val rawMsg = e.localizedMessage ?: "AI sorting failed. Please try again."
                val userMsg = if (rawMsg.contains("app check", ignoreCase = true) || rawMsg.contains("token is invalid", ignoreCase = true)) {
                    "App Check token invalid. Copy debug token from sidebar to Firebase Console, or set Firebase AI Logic to 'Unenforced'."
                } else {
                    rawMsg
                }
                _shareEvents.emit(ShareCopyEvent.Message(userMsg))
            } finally {
                _retaggingIllustrationId.value = null
            }
        }
    }

    fun retagVisibleWithAi(illustrations: List<IllustrationEntity>) {
        val queue = illustrations.distinctBy { it.id }
        if (queue.isEmpty() || _batchTagState.value is BatchTagUiState.Running) return
        viewModelScope.launch {
            var tagged = 0
            val failed = mutableListOf<String>()
            queue.forEachIndexed { index, illustration ->
                _batchTagState.value = BatchTagUiState.Running(index + 1, queue.size, illustration.title)
                try {
                    repository.retagIllustrationWithAi(illustration, _oauthToken.value)
                    tagged++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val rawMsg = e.localizedMessage ?: "AI sorting failed"
                    val msg = if (rawMsg.contains("app check", ignoreCase = true) || rawMsg.contains("token is invalid", ignoreCase = true)) {
                        "App Check token invalid (see sidebar for debug token)"
                    } else {
                        rawMsg
                    }
                    failed += "${illustration.title}: $msg"
                }
            }
            _batchTagState.value = BatchTagUiState.Completed(tagged, failed)
        }
    }

    fun clearBatchTagState() {
        if (_batchTagState.value !is BatchTagUiState.Running) {
            _batchTagState.value = BatchTagUiState.Idle
        }
    }

    fun generateColorPalette(
        illustration: IllustrationEntity,
        stylePreference: String = GeminiPaletteService.STYLE_PRESETS.first()
    ) {
        viewModelScope.launch {
            _paletteState.value = PaletteGenerationUiState.Loading(illustration.id, stylePreference)
            try {
                val palette = repository.generateColorPalette(illustration, stylePreference)
                _paletteState.value = PaletteGenerationUiState.Success(illustration.id, palette)
                _shareEvents.emit(
                    ShareCopyEvent.Message("Generated palette '${palette.paletteName}'")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to generate custom color palette", e)
                val msg = e.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "Gemini AI could not generate a palette right now. Please try again."
                _paletteState.value = PaletteGenerationUiState.Error(illustration.id, msg)
            }
        }
    }

    fun clearPaletteFeedback() {
        if (_paletteState.value !is PaletteGenerationUiState.Loading) {
            _paletteState.value = PaletteGenerationUiState.Idle
        }
    }

    fun updateManualClassification(
        illustration: IllustrationEntity,
        category: String,
        subcategory: String,
        topic: String
    ) {
        viewModelScope.launch {
            try {
                val updated = repository.updateManualClassification(
                    illustration = illustration,
                    category = category,
                    subcategory = subcategory,
                    topic = topic,
                    oauthToken = _oauthToken.value
                )
                val breadcrumb = listOfNotNull(
                    updated.category.takeIf { it.isNotBlank() },
                    updated.subcategory.takeIf { it.isNotBlank() },
                    updated.topic.takeIf { it.isNotBlank() }
                ).joinToString(" › ")
                _shareEvents.emit(ShareCopyEvent.Message("Updated category to $breadcrumb"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to update classification", e)
                _shareEvents.emit(ShareCopyEvent.Message("Could not update category."))
            }
        }
    }

    fun enterSelectionMode(initialId: Long? = null) {
        _isSelectionMode.value = true
        if (initialId != null) {
            _rawSelectedIllustrationIds.value = _rawSelectedIllustrationIds.value + initialId
        }
    }

    fun toggleIllustrationSelection(id: Long) {
        _isSelectionMode.value = true
        val current = _rawSelectedIllustrationIds.value
        _rawSelectedIllustrationIds.value = if (id in current) current - id else current + id
    }

    fun selectAllVisibleIllustrations(visible: List<IllustrationEntity>) {
        if (visible.isEmpty()) return
        _isSelectionMode.value = true
        _rawSelectedIllustrationIds.value = _rawSelectedIllustrationIds.value + visible.map { it.id }
    }

    fun clearIllustrationSelection() {
        _rawSelectedIllustrationIds.value = emptySet()
    }

    fun exitSelectionMode() {
        _rawSelectedIllustrationIds.value = emptySet()
        _isSelectionMode.value = false
    }

    fun applyBatchClassification(
        category: String,
        subcategory: String,
        topic: String
    ) {
        val ids = selectedIllustrationIds.value.toList().ifEmpty {
            _rawSelectedIllustrationIds.value.toList()
        }
        if (ids.isEmpty()) return
        viewModelScope.launch {
            try {
                val (updatedCount, normalized) = repository.batchUpdateClassification(
                    illustrationIds = ids,
                    category = category,
                    subcategory = subcategory,
                    topic = topic,
                    oauthToken = _oauthToken.value
                )
                exitSelectionMode()
                val breadcrumb = listOfNotNull(
                    normalized.category.takeIf { it.isNotBlank() },
                    normalized.subcategory.takeIf { it.isNotBlank() },
                    normalized.topic.takeIf { it.isNotBlank() }
                ).joinToString(" › ")
                val count = if (updatedCount > 0) updatedCount else ids.size
                _shareEvents.emit(
                    ShareCopyEvent.Message("Tagged $count ${if (count == 1) "artwork" else "artworks"} as $breadcrumb")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to batch update classification", e)
                _shareEvents.emit(ShareCopyEvent.Message("Could not apply tags to selected artwork."))
            }
        }
    }

    fun retagSelectedWithAi() {
        val ids = selectedIllustrationIds.value.ifEmpty { _rawSelectedIllustrationIds.value }
        if (ids.isEmpty()) return
        val targets = allIllustrations.value.filter { it.id in ids }
        if (targets.isEmpty()) return
        exitSelectionMode()
        retagVisibleWithAi(targets)
    }

    fun getShareableUri(illustration: IllustrationEntity): Uri =
        repository.getShareableUri(illustration)

    fun shareCopyToOtherApps(illustration: IllustrationEntity) {
        viewModelScope.launch {
            try {
                val (trackedCopy, isNewCopy) = repository.prepareCopyForSharing(illustration)
                if (isNewCopy || trackedCopy.driveImageId.isNullOrBlank()) {
                    enqueueCopyDriveUpload(trackedCopy.id)
                }
                val uri = repository.getShareableUriForCopy(trackedCopy)
                _shareEvents.emit(
                    ShareCopyEvent.LaunchShareSheet(
                        uri = uri,
                        title = trackedCopy.title,
                        copyId = trackedCopy.id,
                        isNewCopy = isNewCopy
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to share copy", e)
                _shareEvents.emit(ShareCopyEvent.Message(e.localizedMessage ?: "Failed to share image copy."))
            }
        }
    }

    fun shareImage(illustration: IllustrationEntity) = shareCopyToOtherApps(illustration)

    fun createNewCopyAndLaunch(source: IllustrationEntity, mode: ShareCopyMode) {
        viewModelScope.launch {
            try {
                val copy = repository.createColoringCopy(
                    source = source,
                    initialShareCount = 1,
                    initialSharedAt = System.currentTimeMillis()
                )
                enqueueCopyDriveUpload(copy.id)
                val uri = repository.getShareableUriForCopy(copy)
                emitLaunchEvent(uri, copy.title, copy.id, isNewCopy = true, mode = mode)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to create coloring copy", e)
                _shareEvents.emit(ShareCopyEvent.Message(e.localizedMessage ?: "Failed to create coloring copy."))
            }
        }
    }

    fun launchExistingCopy(copy: IllustrationEntity, mode: ShareCopyMode) {
        viewModelScope.launch {
            try {
                val (trackedCopy, isNewCopy) = repository.prepareCopyForSharing(copy)
                if (isNewCopy || trackedCopy.driveImageId.isNullOrBlank()) {
                    enqueueCopyDriveUpload(trackedCopy.id)
                }
                val uri = repository.getShareableUriForCopy(trackedCopy)
                emitLaunchEvent(uri, trackedCopy.title, trackedCopy.id, isNewCopy = isNewCopy, mode = mode)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to launch existing copy", e)
                _shareEvents.emit(ShareCopyEvent.Message(e.localizedMessage ?: "Failed to open copy."))
            }
        }
    }

    fun replaceCopyArtwork(copy: IllustrationEntity, pickedImageUri: Uri) {
        viewModelScope.launch {
            try {
                val updated = repository.replaceCopyImageFromUri(copy, pickedImageUri)
                enqueueCopyDriveUpload(updated.id)
                _shareEvents.emit(
                    ShareCopyEvent.Message("Updated '${updated.title}' and queued sync to ColorNest/Colored Copies.")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to update copy artwork", e)
                _shareEvents.emit(ShareCopyEvent.Message(e.localizedMessage ?: "Failed to import colored artwork."))
            }
        }
    }

    private suspend fun emitLaunchEvent(
        uri: Uri,
        title: String,
        copyId: Long,
        isNewCopy: Boolean,
        mode: ShareCopyMode
    ) {
        when (mode) {
            ShareCopyMode.OPEN_IN_ART_APP -> _shareEvents.emit(
                ShareCopyEvent.LaunchArtApp(uri, title, copyId, isNewCopy)
            )
            ShareCopyMode.SHARE_SHEET -> _shareEvents.emit(
                ShareCopyEvent.LaunchShareSheet(uri, title, copyId, isNewCopy)
            )
        }
    }

    private fun enqueueCopyDriveUpload(copyId: Long) {
        val inputData = workDataOf(
            CopyDriveUploadWorker.KEY_COPY_ID to copyId,
            CopyDriveUploadWorker.KEY_OAUTH_TOKEN to _oauthToken.value
        )
        val request = OneTimeWorkRequestBuilder<CopyDriveUploadWorker>()
            .setInputData(inputData)
            .addTag(CopyDriveUploadWorker.WORK_TAG)
            .build()
        workManager.enqueue(request)
    }

    fun handleIncomingUris(uris: List<Uri>, onQueued: (() -> Unit)? = null) {
        if (uris.isEmpty()) return
        val application = getApplication<Application>()
        val selectedSources = uris.mapIndexed { index, uri ->
            var displayName: String? = null
            var sizeBytes: Long? = null
            try {
                application.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            } catch (_: Exception) {}

            val detectedMime = application.contentResolver.getType(uri).orEmpty()
            val extension = displayName?.substringAfterLast('.', "")?.lowercase().orEmpty()
            val isPdf = detectedMime.equals("application/pdf", ignoreCase = true) ||
                extension == "pdf"
            val isKnownImage = detectedMime.startsWith("image/", ignoreCase = true) ||
                extension in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "tif", "tiff", "avif", "heic", "psd")
            if (!isPdf && !isKnownImage) {
                Log.w(TAG, "Ignoring unsupported shared file: ${displayName ?: uri}")
                null
            } else {
                val finalName = displayName?.takeIf { it.isNotBlank() }
                    ?: if (isPdf) {
                        "Incoming_ColoringBook_${index + 1}_${System.currentTimeMillis()}.pdf"
                    } else {
                        "Incoming_Artwork_${index + 1}_${System.currentTimeMillis()}.${extension.ifBlank { "png" }}"
                    }

                SelectedImportSource.LocalUri(
                    uri = uri,
                    displayName = finalName,
                    mimeType = if (isPdf) "application/pdf" else detectedMime.ifBlank { "image/*" },
                    sizeBytes = sizeBytes
                )
            }
        }.filterNotNull()
        importFiles(
            files = selectedSources,
            onQueued = onQueued,
            categoryOverride = CategoryTaxonomy.UNCATEGORIZED_CATEGORY
        )
    }

    fun importFiles(
        files: List<SelectedImportSource>,
        onQueued: (() -> Unit)? = null,
        categoryOverride: String? = null
    ) {
        if (files.isEmpty()) return
        viewModelScope.launch {
            _queueError.value = null
            _queuingFileCount.value = files.size
            try {
                // Every share becomes its own durable WorkManager request. APPEND_OR_REPLACE
                // below preserves the existing chain and adds this share behind earlier ones.
                // Copying the content URI is the only foreground work: many share providers
                // grant temporary access that disappears when the receiving Activity closes.
                val stagingSemaphore = Semaphore(3)
                val queuedItems = coroutineScope {
                    files.map { item ->
                        async(Dispatchers.IO) {
                            stagingSemaphore.withPermit {
                                try {
                                    when (item) {
                                        is SelectedImportSource.LocalUri -> {
                                            runCatching {
                                                getApplication<Application>().contentResolver.takePersistableUriPermission(
                                                    item.uri,
                                                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                                        android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                                )
                                            }
                                            val stagedFile = repository.stageUriToLocalFile(
                                                item.uri,
                                                item.displayName
                                            )
                                            stagedFile?.let {
                                                QueuedImportItem(
                                                    sourceType = PdfImportWorker.SOURCE_LOCAL,
                                                    filePath = it.absolutePath,
                                                    driveFileId = null,
                                                    sourceUri = item.uri.toString(),
                                                    displayName = item.displayName,
                                                    mimeType = item.mimeType,
                                                    categoryOverride = categoryOverride
                                                )
                                            }
                                        }
                                        is SelectedImportSource.DriveFile -> {
                                            QueuedImportItem(
                                                sourceType = PdfImportWorker.SOURCE_DRIVE,
                                                filePath = "",
                                                driveFileId = item.driveFileId,
                                                displayName = item.displayName,
                                                mimeType = item.mimeType,
                                                categoryOverride = categoryOverride
                                            )
                                        }
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    Log.e(TAG, "Could not stage shared file: ${item.displayName}", e)
                                    null
                                }
                            }
                        }
                    }.awaitAll().filterNotNull()
                }

                if (queuedItems.isEmpty()) {
                    _queueError.value = "Unable to read the selected file(s)."
                    return@launch
                }

                val manifestFile = PdfImportWorker.writeManifest(getApplication(), queuedItems)
                val inputData = workDataOf(
                    PdfImportWorker.KEY_MANIFEST_PATH to manifestFile.absolutePath,
                    PdfImportWorker.KEY_OAUTH_TOKEN to _oauthToken.value,
                    PdfImportWorker.KEY_DELETE_ORIGINAL_AFTER_UPLOAD to _deleteOriginalAfterUpload.value
                )

                val workRequest = OneTimeWorkRequestBuilder<PdfImportWorker>()
                    .setInputData(inputData)
                    .addTag(PdfImportWorker.WORK_TAG)
                    .build()

                // APPEND_OR_REPLACE is intentional: a new share must never replace,
                // cancel, or restart files already accepted into the import queue.
                workManager.enqueueUniqueWork(
                    PdfImportWorker.UNIQUE_WORK_NAME,
                    ExistingWorkPolicy.APPEND_OR_REPLACE,
                    workRequest
                )
                onQueued?.invoke()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to enqueue background import", e)
                _queueError.value = e.localizedMessage ?: "Failed to queue background task."
            } finally {
                _queuingFileCount.value = null
            }
        }
    }

    fun cancelBackgroundImport() {
        workManager.cancelUniqueWork(PdfImportWorker.UNIQUE_WORK_NAME)
        _queuingFileCount.value = null
    }

    fun resetImportState() {
        _queueError.value = null
        _queuingFileCount.value = null
        val finishedIds = latestWorkInfos.filter { it.state.isFinished }.map { it.id }.toSet()
        if (finishedIds.isNotEmpty()) {
            _dismissedWorkIds.value = _dismissedWorkIds.value + finishedIds
        }
        workManager.pruneWork()
    }

    fun startDuplicateScan() {
        duplicateScanJob?.cancel()
        duplicateScanJob = viewModelScope.launch {
            _duplicateScanState.value = DuplicateScanUiState.Scanning(scannedCount = 0, totalCount = 0)
            try {
                val (totalScanned, groups) = repository.scanForDuplicates { scanned, total ->
                    _duplicateScanState.value = DuplicateScanUiState.Scanning(
                        scannedCount = scanned,
                        totalCount = total
                    )
                }
                val defaultSelected = groups
                    .flatMap { group -> group.entries }
                    .filter { !it.isRecommendedKeep }
                    .map { it.illustration.id }
                    .toSet()
                _duplicateScanState.value = DuplicateScanUiState.Results(
                    totalScanned = totalScanned,
                    groups = groups,
                    selectedDeleteIds = defaultSelected
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed scanning for duplicates", e)
                _duplicateScanState.value = DuplicateScanUiState.Error(
                    e.localizedMessage ?: "Could not scan collection for duplicates."
                )
            }
        }
    }

    fun toggleDuplicateSelection(id: Long) {
        val current = _duplicateScanState.value as? DuplicateScanUiState.Results ?: return
        if (current.isDeleting) return
        val updated = if (id in current.selectedDeleteIds) {
            current.selectedDeleteIds - id
        } else {
            current.selectedDeleteIds + id
        }
        _duplicateScanState.value = current.copy(selectedDeleteIds = updated)
    }

    fun selectAllRedundantDuplicates() {
        val current = _duplicateScanState.value as? DuplicateScanUiState.Results ?: return
        if (current.isDeleting) return
        val redundant = current.groups
            .flatMap { it.entries }
            .filter { !it.isRecommendedKeep }
            .map { it.illustration.id }
            .toSet()
        _duplicateScanState.value = current.copy(selectedDeleteIds = redundant)
    }

    fun clearDuplicateSelection() {
        val current = _duplicateScanState.value as? DuplicateScanUiState.Results ?: return
        if (current.isDeleting) return
        _duplicateScanState.value = current.copy(selectedDeleteIds = emptySet())
    }

    fun deleteSelectedDuplicates() {
        val current = _duplicateScanState.value as? DuplicateScanUiState.Results ?: return
        if (current.selectedDeleteIds.isEmpty() || current.isDeleting) return
        viewModelScope.launch {
            _duplicateScanState.value = current.copy(isDeleting = true)
            try {
                val (deletedCount, freedBytes) = repository.deleteDuplicateIllustrations(
                    deleteIds = current.selectedDeleteIds,
                    groups = current.groups
                )
                _duplicateScanState.value = DuplicateScanUiState.Completed(
                    deletedCount = deletedCount,
                    freedBytes = freedBytes
                )
                _shareEvents.emit(
                    ShareCopyEvent.Message("Removed $deletedCount duplicate illustration(s).")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed deleting duplicate illustrations", e)
                _duplicateScanState.value = DuplicateScanUiState.Error(
                    e.localizedMessage ?: "Failed to delete selected duplicates."
                )
            }
        }
    }

    fun dismissDuplicateScanner() {
        duplicateScanJob?.cancel()
        duplicateScanJob = null
        _duplicateScanState.value = DuplicateScanUiState.Idle
    }

    fun openDeleteCopiesDialog() {
        viewModelScope.launch {
            try {
                val summary = repository.getPhoneCopiesSummary()
                _deleteCopiesState.value = DeleteCopiesUiState.Confirming(
                    summary = summary,
                    onlySyncedToDrive = false
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed preparing phone copies summary", e)
                _deleteCopiesState.value = DeleteCopiesUiState.Error(
                    e.localizedMessage ?: "Unable to check local copies on phone."
                )
            }
        }
    }

    fun setDeleteOnlySyncedCopies(onlySynced: Boolean) {
        val current = _deleteCopiesState.value as? DeleteCopiesUiState.Confirming ?: return
        if (current.isDeleting) return
        _deleteCopiesState.value = current.copy(onlySyncedToDrive = onlySynced)
    }

    fun confirmDeleteCopiesFromPhone() {
        val current = _deleteCopiesState.value as? DeleteCopiesUiState.Confirming ?: return
        if (current.isDeleting) return
        viewModelScope.launch {
            _deleteCopiesState.value = current.copy(isDeleting = true)
            try {
                val result = repository.deleteCopiesFromPhone(onlySyncedToDrive = current.onlySyncedToDrive)
                _deleteCopiesState.value = DeleteCopiesUiState.Completed(
                    deletedCount = result.deletedCount,
                    freedBytes = result.freedBytes
                )
                _shareEvents.emit(
                    ShareCopyEvent.Message("Deleted ${result.deletedCount} copy/copies from phone.")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed deleting copies from phone", e)
                _deleteCopiesState.value = DeleteCopiesUiState.Error(
                    e.localizedMessage ?: "Failed to delete copies from phone."
                )
            }
        }
    }

    fun dismissDeleteCopiesDialog() {
        val current = _deleteCopiesState.value
        if (current is DeleteCopiesUiState.Confirming && current.isDeleting) return
        _deleteCopiesState.value = DeleteCopiesUiState.Idle
    }

    fun setDeleteOriginalAfterUpload(enabled: Boolean) {
        _deleteOriginalAfterUpload.value = enabled
        appPrefs.edit().putBoolean("delete_original_after_upload", enabled).apply()
    }

    fun openDeleteOriginalsDialog() {
        viewModelScope.launch {
            try {
                val summary = repository.getPhoneOriginalsSummary()
                val hasToken = !_oauthToken.value.isNullOrBlank()
                _deleteOriginalsState.value = DeleteOriginalsUiState.Confirming(
                    summary = summary,
                    uploadUnsyncedFirst = hasToken && summary.uploadedLocalOriginals == 0 && summary.unsyncedLocalOriginals > 0,
                    isDriveConnected = hasToken
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed preparing phone originals summary", e)
                _deleteOriginalsState.value = DeleteOriginalsUiState.Error(
                    e.localizedMessage ?: "Unable to check local originals on phone."
                )
            }
        }
    }

    fun setUploadUnsyncedBeforeDeleteOriginals(uploadUnsynced: Boolean) {
        val current = _deleteOriginalsState.value as? DeleteOriginalsUiState.Confirming ?: return
        if (current.isProcessing) return
        _deleteOriginalsState.value = current.copy(uploadUnsyncedFirst = uploadUnsynced)
    }

    fun confirmDeleteOriginalsFromPhone() {
        val current = _deleteOriginalsState.value as? DeleteOriginalsUiState.Confirming ?: return
        if (current.isProcessing) return
        viewModelScope.launch {
            _deleteOriginalsState.value = current.copy(
                isProcessing = true,
                progressMessage = if (current.uploadUnsyncedFirst) {
                    "Uploading originals to Google Drive..."
                } else {
                    "Removing uploaded originals from phone..."
                }
            )
            try {
                val result = repository.deleteUploadedOriginalsFromPhone(
                    oauthToken = _oauthToken.value,
                    uploadUnsyncedFirst = current.uploadUnsyncedFirst
                ) { progress ->
                    val latest = _deleteOriginalsState.value
                    if (latest is DeleteOriginalsUiState.Confirming && latest.isProcessing) {
                        _deleteOriginalsState.value = latest.copy(progressMessage = progress)
                    }
                }
                _deleteOriginalsState.value = DeleteOriginalsUiState.Completed(
                    deletedCount = result.deletedCount,
                    uploadedBeforeDeleteCount = result.uploadedBeforeDeleteCount,
                    freedBytes = result.freedBytes
                )
                _shareEvents.emit(
                    ShareCopyEvent.Message(
                        "Removed ${result.deletedCount} uploaded original(s) from phone."
                    )
                )
            } catch (e: DriveUnauthorizedException) {
                setOAuthToken(null)
                _deleteOriginalsState.value = DeleteOriginalsUiState.Error(
                    e.message ?: "Google Drive session expired. Reconnect Drive and try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed deleting uploaded originals from phone", e)
                _deleteOriginalsState.value = DeleteOriginalsUiState.Error(
                    e.localizedMessage ?: "Failed to remove originals from phone."
                )
            }
        }
    }

    fun dismissDeleteOriginalsDialog() {
        val current = _deleteOriginalsState.value
        if (current is DeleteOriginalsUiState.Confirming && current.isProcessing) return
        _deleteOriginalsState.value = DeleteOriginalsUiState.Idle
    }

    fun openClearLibraryDialog() {
        _clearLibraryError.value = null
        _clearLibraryDialogVisible.value = true
    }

    fun dismissClearLibraryDialog() {
        if (_isClearingLibrary.value) return
        _clearLibraryDialogVisible.value = false
        _clearLibraryError.value = null
    }

    fun confirmClearLibrary() {
        if (_isClearingLibrary.value) return
        val token = _oauthToken.value
        if (token.isNullOrBlank()) {
            _clearLibraryError.value = "Connect Google Drive before clearing both libraries."
            return
        }
        viewModelScope.launch {
            _isClearingLibrary.value = true
            _clearLibraryError.value = null
            try {
                val (localCount, driveCount) = repository.clearLibraryPreservingOriginalPdfs(token)
                _clearLibraryDialogVisible.value = false
                _shareEvents.emit(
                    ShareCopyEvent.Message(
                        "Cleared $localCount library item(s) on this device and removed $driveCount Drive item(s). Original PDFs were preserved."
                    )
                )
            } catch (e: DriveUnauthorizedException) {
                setOAuthToken(null)
                _clearLibraryError.value = e.message
                    ?: "Google Drive authorization expired. Reconnect Drive and try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed clearing ColorNest library", e)
                _clearLibraryError.value = e.localizedMessage ?: "Could not clear the ColorNest library."
            } finally {
                _isClearingLibrary.value = false
            }
        }
    }

    fun organizeDriveOriginalsAndShortcuts() {
        val token = _oauthToken.value
        if (token.isNullOrBlank()) {
            viewModelScope.launch {
                _shareEvents.emit(ShareCopyEvent.Message("Connect Google Drive first to organize Originals & tag shortcuts."))
            }
            return
        }
        if (_isOrganizingDrive.value) return
        viewModelScope.launch {
            _isOrganizingDrive.value = true
            try {
                val result = repository.syncAndOrganizeOriginalsWithDrive(token)
                _shareEvents.emit(
                    ShareCopyEvent.Message(
                        "Drive synced: ${result.movedCount} moved, ${result.uploadedCount} uploaded to Originals, ${result.shortcutsSyncedCount} tag shortcut(s) updated."
                    )
                )
            } catch (e: DriveUnauthorizedException) {
                setOAuthToken(null)
                _shareEvents.emit(ShareCopyEvent.Message("Google Drive session expired. Reconnect Drive to sync."))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed organizing Drive Originals & shortcuts", e)
                _shareEvents.emit(
                    ShareCopyEvent.Message(e.localizedMessage ?: "Failed syncing Originals & shortcuts to Drive.")
                )
            } finally {
                _isOrganizingDrive.value = false
            }
        }
    }

    fun uploadSingleOriginalToDrive(illustration: IllustrationEntity) {
        val token = _oauthToken.value
        if (token.isNullOrBlank()) {
            viewModelScope.launch {
                _shareEvents.emit(ShareCopyEvent.Message("Connect Google Drive first."))
            }
            return
        }
        viewModelScope.launch {
            _driveSyncingIllustrationId.value = illustration.id
            try {
                repository.uploadSingleOriginalToDrive(illustration, token)
                _shareEvents.emit(
                    ShareCopyEvent.Message("Uploaded '${illustration.title}' to ColorNest/Originals & created tag shortcut.")
                )
            } catch (e: DriveUnauthorizedException) {
                setOAuthToken(null)
                _shareEvents.emit(ShareCopyEvent.Message("Google Drive session expired. Reconnect Drive."))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed uploading original to Drive", e)
                _shareEvents.emit(
                    ShareCopyEvent.Message(e.localizedMessage ?: "Failed uploading original to Google Drive.")
                )
            } finally {
                _driveSyncingIllustrationId.value = null
            }
        }
    }

    fun deleteSingleOriginalFromPhone(illustration: IllustrationEntity) {
        viewModelScope.launch {
            _driveSyncingIllustrationId.value = illustration.id
            try {
                repository.deleteSingleOriginalFromPhone(illustration)
                _shareEvents.emit(
                    ShareCopyEvent.Message("Removed local file for '${illustration.title}'. Original stays in Drive/Originals.")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed deleting single original from phone", e)
                _shareEvents.emit(
                    ShareCopyEvent.Message(e.localizedMessage ?: "Could not remove original from phone.")
                )
            } finally {
                _driveSyncingIllustrationId.value = null
            }
        }
    }

    fun restoreOriginalFromDriveToPhone(illustration: IllustrationEntity) {
        val token = _oauthToken.value
        if (token.isNullOrBlank()) {
            viewModelScope.launch {
                _shareEvents.emit(ShareCopyEvent.Message("Connect Google Drive to download this original."))
            }
            return
        }
        viewModelScope.launch {
            _driveSyncingIllustrationId.value = illustration.id
            try {
                repository.restoreOriginalFromDriveToPhone(illustration, token)
                _shareEvents.emit(
                    ShareCopyEvent.Message("Downloaded '${illustration.title}' back to your phone.")
                )
            } catch (e: DriveUnauthorizedException) {
                setOAuthToken(null)
                _shareEvents.emit(ShareCopyEvent.Message("Google Drive session expired. Reconnect Drive."))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed restoring original from Drive", e)
                _shareEvents.emit(
                    ShareCopyEvent.Message(e.localizedMessage ?: "Could not download original from Drive.")
                )
            } finally {
                _driveSyncingIllustrationId.value = null
            }
        }
    }

    fun exportIllustrationPsd(illustration: IllustrationEntity) {
        viewModelScope.launch {
            try {
                val safeTitle = illustration.title.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val psdFile = File(getApplication<android.app.Application>().cacheDir, "exports/${safeTitle}_multilayer.psd")
                val success = repository.exportIllustrationAsPsd(illustration, psdFile)
                if (success && psdFile.exists()) {
                    val uri = androidx.core.content.FileProvider.getUriForFile(
                        getApplication(),
                        "${getApplication<android.app.Application>().packageName}.fileprovider",
                        psdFile
                    )
                    _shareEvents.emit(
                        ShareCopyEvent.LaunchShareSheet(
                            uri = uri,
                            title = "${illustration.title} (Multi-Layer PSD)",
                            copyId = illustration.id,
                            isNewCopy = false,
                            mimeType = "image/vnd.adobe.photoshop"
                        )
                    )
                } else {
                    _shareEvents.emit(ShareCopyEvent.Message("Failed to generate multi-layer PSD."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed exporting multi-layer PSD", e)
                _shareEvents.emit(ShareCopyEvent.Message(e.localizedMessage ?: "Failed to export multi-layer PSD."))
            }
        }
    }
}
