package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.Art
import com.example.data.ArtRepository
import com.example.data.ColorNestDatabase
import com.example.data.DuplicateGroup
import com.example.data.LibraryFilter
import com.example.data.PreferencesStore
import com.example.data.SortOption
import com.example.firebase.GeminiArtworkService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "ColorNestViewModel"

data class LibraryCounts(
    val all: Int = 0,
    val favorites: Int = 0,
    val copies: Int = 0,
    val inProgress: Int = 0,
    val completed: Int = 0
)

data class ConfirmDialogState(
    val message: String,
    val confirmLabel: String = "Delete",
    val onConfirm: () -> Unit
)

data class ColorNestUiState(
    val allArts: List<Art> = emptyList(),
    val visibleArts: List<Art> = emptyList(),
    val counts: LibraryCounts = LibraryCounts(),
    val isLoading: Boolean = true,
    val filter: LibraryFilter = LibraryFilter.ALL,
    val selectedCategory: String = "",
    val selectedSubcategory: String = "",
    val searchQuery: String = "",
    val sortOption: SortOption = SortOption.NEWEST,
    val bulkMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val selectedArt: Art? = null,
    val showSettings: Boolean = false,
    val busyMessage: String? = null,
    val noticeMessage: String? = null,
    val duplicateGroups: List<DuplicateGroup> = emptyList(),
    val confirmDialog: ConfirmDialogState? = null,
    val detailAiBusy: String? = null,
    val detailAiError: String? = null,
    val settingsAiError: String? = null,
    val paletteStyle: String = "Auto Match"
)

private data class FilterCriteria(
    val filter: LibraryFilter,
    val category: String,
    val subcategory: String,
    val query: String,
    val sort: SortOption
)

class ColorNestViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = PreferencesStore(application)
    private val db = ColorNestDatabase.getInstance(application)
    private val repository = ArtRepository(application, db.artDao(), prefs)
    private val gemini = GeminiArtworkService(prefs)

    private val _filter = MutableStateFlow(LibraryFilter.ALL)
    private val _category = MutableStateFlow("")
    private val _subcategory = MutableStateFlow("")
    private val _query = MutableStateFlow("")
    private val _sort = MutableStateFlow(SortOption.NEWEST)

    private val _bulkMode = MutableStateFlow(false)
    private val _selectedIds = MutableStateFlow<Set<String>>(emptySet())
    private val _selectedArt = MutableStateFlow<Art?>(null)
    private val _showSettings = MutableStateFlow(false)
    private val _busyMessage = MutableStateFlow<String?>(null)
    private val _noticeMessage = MutableStateFlow<String?>(null)
    private val _duplicateGroups = MutableStateFlow<List<DuplicateGroup>>(emptyList())
    private val _confirmDialog = MutableStateFlow<ConfirmDialogState?>(null)
    private val _detailAiBusy = MutableStateFlow<String?>(null)
    private val _detailAiError = MutableStateFlow<String?>(null)
    private val _settingsAiError = MutableStateFlow<String?>(null)
    private val _paletteStyle = MutableStateFlow("Auto Match")

    private val _allArts = MutableStateFlow<List<Art>>(emptyList())
    private val _isLoading = MutableStateFlow(true)

    private val _shareIntentEvents = MutableSharedFlow<Intent>(extraBufferCapacity = 4)
    val shareIntentEvents: SharedFlow<Intent> = _shareIntentEvents.asSharedFlow()

    private val filterCriteria = combine(
        _filter, _category, _subcategory, _query, _sort
    ) { filter, cat, sub, query, sort ->
        FilterCriteria(filter, cat, sub, query, sort)
    }

    val uiState: StateFlow<ColorNestUiState> = combine(
        _allArts,
        _isLoading,
        filterCriteria,
        combine(_bulkMode, _selectedIds, _selectedArt, _showSettings) { a, b, c, d ->
            listOf(a, b, c, d)
        },
        combine(_busyMessage, _noticeMessage, _duplicateGroups, _confirmDialog) { a, b, c, d ->
            listOf(a, b, c, d)
        },
        combine(_detailAiBusy, _detailAiError, _settingsAiError, _paletteStyle) { a, b, c, d ->
            listOf(a, b, c, d)
        }
    ) { args ->
        @Suppress("UNCHECKED_CAST")
        val arts = args[0] as List<Art>
        val loading = args[1] as Boolean
        val criteria = args[2] as FilterCriteria
        val nav = args[3] as List<Any?>
        val feedback = args[4] as List<Any?>
        val ai = args[5] as List<Any?>

        val bulkMode = nav[0] as Boolean
        @Suppress("UNCHECKED_CAST")
        val selectedIds = nav[1] as Set<String>
        val selectedArt = nav[2] as Art?
        val showSettings = nav[3] as Boolean

        val busyMessage = feedback[0] as String?
        val noticeMessage = feedback[1] as String?
        @Suppress("UNCHECKED_CAST")
        val dupes = feedback[2] as List<DuplicateGroup>
        val confirm = feedback[3] as ConfirmDialogState?

        val detailAiBusy = ai[0] as String?
        val detailAiError = ai[1] as String?
        val settingsAiError = ai[2] as String?
        val paletteStyle = ai[3] as String

        val visible = applyFilterAndSort(arts, criteria)
        val counts = LibraryCounts(
            all = arts.size,
            favorites = arts.count { it.favorite },
            copies = arts.count { it.copy },
            inProgress = arts.count { !it.isCompleted },
            completed = arts.count { it.isCompleted }
        )

        ColorNestUiState(
            allArts = arts,
            visibleArts = visible,
            counts = counts,
            isLoading = loading,
            filter = criteria.filter,
            selectedCategory = criteria.category,
            selectedSubcategory = criteria.subcategory,
            searchQuery = criteria.query,
            sortOption = criteria.sort,
            bulkMode = bulkMode,
            selectedIds = selectedIds,
            selectedArt = selectedArt,
            showSettings = showSettings,
            busyMessage = busyMessage,
            noticeMessage = noticeMessage,
            duplicateGroups = dupes,
            confirmDialog = confirm,
            detailAiBusy = detailAiBusy,
            detailAiError = detailAiError,
            settingsAiError = settingsAiError,
            paletteStyle = paletteStyle
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ColorNestUiState()
    )

    init {
        viewModelScope.launch {
            repository.allArts.collect { items ->
                _allArts.value = items
                _isLoading.value = false
                // Keep open detail refreshed only when deleted
                val current = _selectedArt.value
                if (current != null && items.none { it.id == current.id }) {
                    _selectedArt.value = null
                }
                scanDuplicatesAsync(items)
            }
        }
    }

    private var duplicateScanVersion = 0
    private fun scanDuplicatesAsync(items: List<Art>) {
        val version = ++duplicateScanVersion
        viewModelScope.launch {
            val groups = repository.scanDuplicates(items)
            if (version == duplicateScanVersion) {
                _duplicateGroups.value = groups
            }
        }
    }

    private fun applyFilterAndSort(arts: List<Art>, c: FilterCriteria): List<Art> {
        val q = c.query.trim().lowercase()
        val filtered = arts.filter { a ->
            val matchesFilter = when (c.filter) {
                LibraryFilter.ALL -> true
                LibraryFilter.USER_GALLERY -> a.copy || a.category == "User Gallery"
                LibraryFilter.ORIGINALS -> !a.copy
                LibraryFilter.FAVORITES -> a.favorite
                LibraryFilter.IN_PROGRESS -> !a.isCompleted
                LibraryFilter.COMPLETED -> a.isCompleted
                LibraryFilter.EASY -> a.difficulty == "Easy"
                LibraryFilter.MEDIUM -> a.difficulty == "Medium"
                LibraryFilter.INTRICATE -> a.difficulty == "Intricate"
            }
            val matchesCat = c.category.isEmpty() || a.category == c.category
            val matchesSub = c.subcategory.isEmpty() || a.subcategory == c.subcategory
            val matchesQuery = q.isEmpty() || listOf(
                a.title, a.category, a.subcategory, a.topic, a.sourceName
            ).joinToString(" ").lowercase().contains(q)
            matchesFilter && matchesCat && matchesSub && matchesQuery
        }

        return when (c.sort) {
            SortOption.NEWEST -> filtered.sortedByDescending { it.created }
            SortOption.OLDEST -> filtered.sortedBy { it.created }
            SortOption.A_TO_Z -> filtered.sortedBy { it.title.lowercase() }
            SortOption.Z_TO_A -> filtered.sortedByDescending { it.title.lowercase() }
        }
    }

    fun selectFilter(filter: LibraryFilter) {
        _filter.value = filter
        _category.value = ""
        _subcategory.value = ""
    }

    fun selectCategory(category: String) {
        val next = if (_category.value == category) "" else category
        _category.value = next
        _subcategory.value = ""
        _filter.value = LibraryFilter.ALL
    }

    fun selectSubcategory(subcategory: String) {
        _subcategory.value = if (_subcategory.value == subcategory) "" else subcategory
        _filter.value = LibraryFilter.ALL
    }

    fun clearCategory() {
        _category.value = ""
        _subcategory.value = ""
    }

    fun updateSearchQuery(query: String) {
        _query.value = query
    }

    fun updateSortOption(option: SortOption) {
        _sort.value = option
    }

    fun toggleBulkMode() {
        val next = !_bulkMode.value
        _bulkMode.value = next
        if (!next) _selectedIds.value = emptySet()
    }

    fun toggleSelectId(id: String) {
        _selectedIds.update { current ->
            if (id in current) current - id else current + id
        }
    }

    fun selectAllVisible() {
        _selectedIds.value = uiState.value.visibleArts.map { it.id }.toSet()
    }

    fun clearBulkSelection() {
        _selectedIds.value = emptySet()
        _bulkMode.value = false
    }

    fun openDetail(art: Art) {
        _detailAiError.value = null
        _detailAiBusy.value = null
        _selectedArt.value = art
    }

    fun closeDetail() {
        _selectedArt.value = null
        _detailAiError.value = null
        _detailAiBusy.value = null
    }

    fun openSettings() {
        _settingsAiError.value = null
        _showSettings.value = true
    }

    fun closeSettings() {
        _showSettings.value = false
        _settingsAiError.value = null
    }

    fun updatePaletteStyle(style: String) {
        _paletteStyle.value = style
    }

    fun dismissNotice() {
        _noticeMessage.value = null
    }

    fun showNotice(message: String) {
        _noticeMessage.value = message
    }

    fun dismissConfirmDialog() {
        _confirmDialog.value = null
    }

    fun importUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _busyMessage.value = "Importing pages…"
            try {
                val added = repository.importUris(uris) { progress ->
                    _busyMessage.value = progress
                }
                _noticeMessage.value = "Imported $added page${if (added == 1) "" else "s"} successfully."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Import failed", e)
                _noticeMessage.value = e.localizedMessage ?: "Import failed."
            } finally {
                _busyMessage.value = null
            }
        }
    }

    fun toggleFavorite(art: Art) {
        viewModelScope.launch {
            repository.saveArt(art.copy(favorite = !art.favorite))
        }
    }

    fun saveArtChanges(draft: Art) {
        viewModelScope.launch {
            val previous = _allArts.value.find { it.id == draft.id }
            repository.saveArt(draft, rememberCorrectionFrom = previous?.aiSuggestedTags)
            _selectedArt.value = null
            _noticeMessage.value = "Saved changes."
        }
    }

    fun addSelectedToFavorites() {
        val ids = _selectedIds.value
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val targets = _allArts.value.filter { it.id in ids }.map { it.copy(favorite = true) }
            repository.saveAll(targets)
            clearBulkSelection()
            _noticeMessage.value = "Added ${targets.size} page${if (targets.size == 1) "" else "s"} to Favorites."
        }
    }

    fun requestDeleteBulk() {
        val ids = _selectedIds.value
        if (ids.isEmpty()) return
        val targets = _allArts.value.filter { it.id in ids }
        _confirmDialog.value = ConfirmDialogState(
            message = "Delete ${targets.size} selected page${if (targets.size == 1) "" else "s"}?",
            onConfirm = {
                viewModelScope.launch {
                    repository.deleteArts(targets)
                    clearBulkSelection()
                    _noticeMessage.value = "Deleted ${targets.size} page${if (targets.size == 1) "" else "s"}."
                }
            }
        )
    }

    fun requestDeleteArt(art: Art) {
        _confirmDialog.value = ConfirmDialogState(
            message = "Delete \"${art.title}\" from your library?",
            onConfirm = {
                viewModelScope.launch {
                    repository.deleteArt(art)
                    _selectedArt.value = null
                    _noticeMessage.value = "Deleted \"${art.title}\"."
                }
            }
        )
    }

    fun createCopyForGallery(art: Art) {
        viewModelScope.launch {
            repository.createUserGalleryCopy(art, incrementShare = false)
            _noticeMessage.value = "Added a copy to User Gallery."
        }
    }

    fun updateCopyImage(art: Art, uri: Uri, onUpdated: (Art) -> Unit) {
        viewModelScope.launch {
            _busyMessage.value = "Updating copy image…"
            try {
                val updated = repository.updateCopyImageFromUri(art, uri)
                _selectedArt.value = updated
                onUpdated(updated)
                _noticeMessage.value = "Updated User Gallery copy image."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Copy image update failed", e)
                _noticeMessage.value = e.localizedMessage ?: "Could not update this copy."
            } finally {
                _busyMessage.value = null
            }
        }
    }

    fun processTransparentPng(targetIds: Set<String>? = null) {
        val targets = if (targetIds != null) {
            _allArts.value.filter { it.id in targetIds }
        } else _allArts.value
        if (targets.isEmpty()) return
        clearBulkSelection()

        viewModelScope.launch {
            _busyMessage.value = "Converting to transparent PNG…"
            try {
                val (converted, already, failed) = repository.processAsTransparentPng(targets) { msg ->
                    _busyMessage.value = msg
                }
                val parts = mutableListOf("$converted converted")
                if (already > 0) parts += "$already already transparent"
                if (failed > 0) parts += "$failed failed"
                _noticeMessage.value = "Transparent PNG processing finished: ${parts.joinToString(", ")}."
            } finally {
                _busyMessage.value = null
            }
        }
    }

    fun resolveDuplicateGroup(group: DuplicateGroup) {
        if (group.items.size <= 1) return
        viewModelScope.launch {
            val toRemove = group.items.drop(1)
            repository.deleteArts(toRemove)
            _noticeMessage.value = "Removed ${toRemove.size} duplicate page${if (toRemove.size == 1) "" else "s"}."
        }
    }

    private fun wrapChooser(intent: Intent, title: String): Intent {
        return Intent.createChooser(intent, title).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (intent.clipData != null) {
                clipData = intent.clipData
            }
        }
    }

    fun sharePng(art: Art) {
        viewModelScope.launch {
            _busyMessage.value = "Preparing PNG…"
            try {
                val intent = repository.createSharePngIntent(art)
                _shareIntentEvents.tryEmit(wrapChooser(intent, "Share PNG"))
                _noticeMessage.value = "Page ready to share."
            } catch (e: Exception) {
                _noticeMessage.value = e.localizedMessage ?: "Could not share this page."
            } finally {
                _busyMessage.value = null
            }
        }
    }

    fun sharePsd(art: Art) {
        viewModelScope.launch {
            _busyMessage.value = "Preparing layered PSD…"
            try {
                val intent = repository.createSharePsdIntent(art)
                _shareIntentEvents.tryEmit(wrapChooser(intent, "Share layered PSD"))
                _noticeMessage.value = "Layered PSD ready to share."
            } catch (e: Exception) {
                _noticeMessage.value = e.localizedMessage ?: "Could not create or share the PSD."
            } finally {
                _busyMessage.value = null
            }
        }
    }

    fun openPsd(art: Art) {
        viewModelScope.launch {
            _busyMessage.value = "Opening layered PSD…"
            try {
                val intent = repository.createOpenPsdIntent(art)
                _shareIntentEvents.tryEmit(wrapChooser(intent, "Open PSD in…"))
                _noticeMessage.value = "Choose an app to open this PSD."
            } catch (e: Exception) {
                _noticeMessage.value = e.localizedMessage ?: "Could not open the PSD."
            } finally {
                _busyMessage.value = null
            }
        }
    }

    fun shareCopyAsPsd(art: Art) {
        viewModelScope.launch {
            _busyMessage.value = "Creating User Gallery copy PSD…"
            try {
                val copy = repository.createUserGalleryCopy(art, incrementShare = true)
                val intent = repository.createSharePsdIntent(copy)
                _shareIntentEvents.tryEmit(wrapChooser(intent, "Share Copy PSD"))
                _noticeMessage.value = if (art.copy) {
                    "User Gallery copy shared."
                } else {
                    "Created a tracked User Gallery copy and opened sharing."
                }
            } catch (e: Exception) {
                _noticeMessage.value = e.localizedMessage ?: "The copy was saved, but sharing failed."
            } finally {
                _busyMessage.value = null
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    fun savePngToDownloads(art: Art) {
        viewModelScope.launch {
            _busyMessage.value = "Saving PNG to Downloads…"
            try {
                val savedName = repository.savePngToDownloads(art)
                _noticeMessage.value = "Saved $savedName to Downloads/ColorNest."
            } catch (e: Exception) {
                _noticeMessage.value = e.localizedMessage ?: "Could not save PNG."
            } finally {
                _busyMessage.value = null
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    fun savePsdToDownloads(art: Art) {
        viewModelScope.launch {
            _busyMessage.value = "Building layered PSD…"
            try {
                val savedName = repository.savePsdToDownloads(art)
                _noticeMessage.value = "Saved $savedName to Downloads/ColorNest."
            } catch (e: Exception) {
                _noticeMessage.value = e.localizedMessage ?: "Could not save PSD."
            } finally {
                _busyMessage.value = null
            }
        }
    }

    fun exportPngToUri(art: Art, uri: Uri) {
        viewModelScope.launch {
            _busyMessage.value = "Saving PNG…"
            try {
                repository.exportPngToUri(art, uri)
                _noticeMessage.value = "PNG saved successfully."
            } catch (e: Exception) {
                _noticeMessage.value = e.localizedMessage ?: "Could not save PNG."
            } finally {
                _busyMessage.value = null
            }
        }
    }

    fun exportPsdToUri(art: Art, uri: Uri) {
        viewModelScope.launch {
            _busyMessage.value = "Building layered PSD…"
            try {
                repository.exportPsdToUri(art, uri)
                _noticeMessage.value = "Layered PSD saved successfully."
            } catch (e: Exception) {
                _noticeMessage.value = e.localizedMessage ?: "Could not save PSD."
            } finally {
                _busyMessage.value = null
            }
        }
    }

    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch {
            _busyMessage.value = "Creating library backup…"
            try {
                val bytes = repository.buildBackupJson(_allArts.value)
                getApplication<Application>().contentResolver.openOutputStream(uri)?.use {
                    it.write(bytes)
                } ?: throw IllegalStateException("Could not write backup file.")
                _noticeMessage.value = "Backup exported (${_allArts.value.size} pages)."
            } catch (e: Exception) {
                _noticeMessage.value = e.localizedMessage ?: "Could not export backup."
            } finally {
                _busyMessage.value = null
            }
        }
    }

    fun shareBackup() {
        viewModelScope.launch {
            _busyMessage.value = "Preparing backup…"
            try {
                val intent = repository.createShareBackupIntent(_allArts.value)
                _shareIntentEvents.tryEmit(wrapChooser(intent, "Share ColorNest backup"))
                _noticeMessage.value = "Backup ready to share."
            } catch (e: Exception) {
                _noticeMessage.value = e.localizedMessage ?: "Could not share backup."
            } finally {
                _busyMessage.value = null
            }
        }
    }

    fun restoreBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            _busyMessage.value = "Restoring backup…"
            try {
                val count = repository.restoreBackupFromUri(uri)
                _noticeMessage.value = "Restored $count page${if (count == 1) "" else "s"} as transparent PNGs."
            } catch (e: Exception) {
                Log.e(TAG, "Backup restore failed", e)
                _noticeMessage.value = "That backup file could not be read."
            } finally {
                _busyMessage.value = null
            }
        }
    }

    fun autoTagDraft(draft: Art, onResult: (Art) -> Unit) {
        viewModelScope.launch {
            _detailAiBusy.value = "tag"
            _detailAiError.value = null
            try {
                val tags = gemini.tagArtwork(draft)
                val updated = draft.copy(
                    title = tags.title,
                    category = tags.category,
                    subcategory = tags.subcategory,
                    topic = tags.topic,
                    difficulty = tags.difficulty,
                    theme = tags.theme,
                    description = tags.description,
                    aiSuggestedTags = tags
                )
                onResult(updated)
                _noticeMessage.value = "Gemini suggested tags applied. Save changes to keep them."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Could not analyze artwork with Gemini."
                _detailAiError.value = msg
                _noticeMessage.value = msg
            } finally {
                _detailAiBusy.value = null
            }
        }
    }

    fun generatePaletteForDraft(draft: Art, style: String = _paletteStyle.value, onResult: (Art) -> Unit) {
        viewModelScope.launch {
            _detailAiBusy.value = "palette"
            _detailAiError.value = null
            try {
                val palette = gemini.generatePalette(draft, style)
                onResult(draft.copy(palette = palette))
                _noticeMessage.value = "Gemini color palette generated."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Could not generate palette with Gemini."
                _detailAiError.value = msg
                _noticeMessage.value = msg
            } finally {
                _detailAiBusy.value = null
            }
        }
    }

    fun runSingleSettingsAi(art: Art, isPalette: Boolean) {
        viewModelScope.launch {
            _busyMessage.value = if (isPalette) "Generating palette…" else "Analyzing artwork…"
            _settingsAiError.value = null
            try {
                if (isPalette) {
                    val palette = gemini.generatePalette(art, _paletteStyle.value)
                    repository.saveArt(art.copy(palette = palette))
                    _noticeMessage.value = "Gemini palette saved for \"${art.title}\"."
                } else {
                    val tags = gemini.tagArtwork(art)
                    repository.saveArt(
                        art.copy(
                            title = tags.title,
                            category = tags.category,
                            subcategory = tags.subcategory,
                            topic = tags.topic,
                            difficulty = tags.difficulty,
                            theme = tags.theme,
                            description = tags.description,
                            aiSuggestedTags = tags
                        )
                    )
                    _noticeMessage.value = "Gemini artwork tags saved for \"${art.title}\"."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Gemini request failed."
                _settingsAiError.value = msg
                _noticeMessage.value = msg
            } finally {
                _busyMessage.value = null
            }
        }
    }

    fun runBatchAiTag(ids: Set<String>, onComplete: () -> Unit) {
        val targets = _allArts.value.filter { it.id in ids }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            _settingsAiError.value = null
            val updated = mutableListOf<Art>()
            val failed = mutableListOf<String>()
            try {
                targets.forEachIndexed { index, art ->
                    _busyMessage.value = "Scanning ${index + 1} of ${targets.size}: ${art.title}"
                    try {
                        val tags = gemini.tagArtwork(art)
                        updated += art.copy(
                            title = tags.title,
                            category = tags.category,
                            subcategory = tags.subcategory,
                            topic = tags.topic,
                            difficulty = tags.difficulty,
                            theme = tags.theme,
                            description = tags.description,
                            aiSuggestedTags = tags
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failed += "${art.title}: ${e.localizedMessage ?: "AI scan failed"}"
                    }
                }
                if (updated.isNotEmpty()) {
                    _busyMessage.value = "Saving scanned artwork…"
                    repository.saveAll(updated)
                }
                onComplete()
                val failSummary = if (failed.isNotEmpty()) {
                    val snippet = failed.take(3).joinToString("; ")
                    " Failed: $snippet${if (failed.size > 3) " …" else ""}"
                } else ""
                if (failed.isNotEmpty()) {
                    _settingsAiError.value = "${failed.size} page(s) failed during batch scan.$failSummary"
                }
                _noticeMessage.value = "Batch scan finished: ${updated.size} tagged, ${failed.size} failed.$failSummary"
            } finally {
                _busyMessage.value = null
            }
        }
    }

    fun sanitizeFilename(title: String): String = repository.sanitizeFilename(title)
}
