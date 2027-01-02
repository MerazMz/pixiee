package me.meraz.pixiee.ui

import android.app.Application
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import androidx.compose.ui.geometry.Rect
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.imageLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.meraz.pixiee.data.AlbumSummary
import me.meraz.pixiee.data.AlbumFolder
import me.meraz.pixiee.data.transferPhotos
import me.meraz.pixiee.data.validAlbumName
import me.meraz.pixiee.data.MediaRepository
import me.meraz.pixiee.data.PhotoItem
import me.meraz.pixiee.data.TrashedItem
import me.meraz.pixiee.data.VoidVault
import java.io.File

enum class PixieeTab { Gallery, Albums, Trash }

enum class SortMode(val label: String, val byTaken: Boolean, val newestFirst: Boolean) {
    DATE_TAKEN_DESC("Taken ↓", true, true),
    DATE_TAKEN_ASC("Taken ↑", true, false),
    DATE_ADDED_DESC("Added ↓", false, true),
    DATE_ADDED_ASC("Added ↑", false, false)
}

enum class TempLifetime(val label: String, val durationMs: Long?) {
    ONE_VIEW("One view", null),
    SCREEN_OFF("Screen off", null),
    MIN_5("5 min", 5 * 60_000L),
    MIN_15("15 min", 15 * 60_000L),
    MIN_30("30 min", 30 * 60_000L),
    MIN_60("60 min", 60 * 60_000L)
}

sealed interface ViewerLock {
    data object None : ViewerLock
    data class Locked(
        val singlePhoto: Boolean,
        val tempAlbumId: String? = null,
        val expiresAtMs: Long? = null,
        val oneView: Boolean = false,
        val endOnScreenOff: Boolean = false
    ) : ViewerLock
}

data class TempViewAlbum(
    val id: String,
    val name: String,
    val photoIds: List<Long>,
    val lifetime: TempLifetime,
    val createdAtMs: Long,
    val expiresAtMs: Long?
)

data class ViewerSession(
    val title: String,
    val initialIndex: Int,
    val items: List<PhotoItem>,
    val justRestoredId: Long? = null,
    val restoreNonce: Int = 0,
    val lock: ViewerLock = ViewerLock.None,
    val sessionEnded: Boolean = false,
    val originBounds: Rect? = null
)

data class UndoBannerState(
    val item: PhotoItem,
    val stackSize: Int
)

class GalleryViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("pixiee_prefs", Context.MODE_PRIVATE)
    private val repo = MediaRepository(app)
    val vault = VoidVault(app)
    private val _vaultProgress = MutableStateFlow<String?>(null)
    val vaultProgress = _vaultProgress.asStateFlow()
    private val _vaultResult = MutableStateFlow<String?>(null)
    val vaultResult = _vaultResult.asStateFlow()
    private val _vaultRevision = MutableStateFlow(0)
    val vaultRevision = _vaultRevision.asStateFlow()
    private var refreshJob: Job? = null

    fun clearVaultResult() { _vaultResult.value = null }

    fun occlude(targets: List<PhotoItem>) {
        if (targets.isEmpty() || _vaultProgress.value != null ||
            _viewerSession.value?.lock is ViewerLock.Locked || _lockedResumePending.value
        ) return
        viewModelScope.launch {
            val moved = mutableSetOf<Uri>()
            try {
                for ((index, photo) in targets.withIndex()) {
                    _vaultProgress.value = "Occluding ${index + 1} of ${targets.size}"
                    try {
                        vault.occlude(photo)
                        moved += photo.uri
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Stop on the first failure, including a full disk or denied deletion.
                        break
                    }
                }
                if (moved.isNotEmpty()) {
                    _viewerSession.value = null
                    _allPhotos.value = _allPhotos.value.filterNot { it.uri in moved }
                    getApplication<Application>().imageLoader.memoryCache?.clear()
                    _vaultRevision.value++
                }
                refreshMedia()
                _vaultResult.value = if (moved.size == targets.size) {
                    if (moved.size == 1) "Photo occluded." else "${moved.size} photos occluded."
                } else {
                    "Confirmed ${moved.size} of ${targets.size} moves. Other originals may still be public. " +
                        "Check storage, permissions and Void before retrying."
                }
            } finally {
                _vaultProgress.value = null
            }
        }
    }

    fun restoreFromVoid(file: File) {
        if (_vaultProgress.value != null) return
        viewModelScope.launch {
            _vaultProgress.value = "Restoring photo"
            try {
                vault.restore(file)
                _vaultRevision.value++
                refreshMedia()
                _vaultResult.value = "Photo restored to the public gallery."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _vaultResult.value = "Restore could not be confirmed. Check the gallery before retrying."
            } finally {
                _vaultProgress.value = null
            }
        }
    }

    private val _allPhotos = MutableStateFlow<List<PhotoItem>>(emptyList())
    private val _systemTrashed = MutableStateFlow<List<TrashedItem>>(emptyList())
    private val _pendingTrash = MutableStateFlow<Map<Long, PhotoItem>>(emptyMap())
    private val _pendingCommitIds = MutableStateFlow<Set<Long>>(emptySet())

    private val initialTab = runCatching {
        PixieeTab.valueOf(prefs.getString("active_tab", PixieeTab.Gallery.name) ?: PixieeTab.Gallery.name)
    }.getOrDefault(PixieeTab.Gallery)

    private val _activeTab = MutableStateFlow(initialTab)
    val activeTab: StateFlow<PixieeTab> = _activeTab.asStateFlow()

    private val _tabBackStack = MutableStateFlow<List<PixieeTab>>(emptyList())

    private val _selectedAlbumId = MutableStateFlow<Long?>(null)
    val selectedAlbumId: StateFlow<Long?> = _selectedAlbumId.asStateFlow()
    private var albumReturnTab: PixieeTab? = null

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val initialSortMode = runCatching {
        SortMode.valueOf(
            prefs.getString("sort_mode", SortMode.DATE_TAKEN_DESC.name) ?: SortMode.DATE_TAKEN_DESC.name
        )
    }.getOrDefault(SortMode.DATE_TAKEN_DESC)
    private val _sortMode = MutableStateFlow(initialSortMode)
    val sortMode: StateFlow<SortMode> = _sortMode.asStateFlow()

    fun setSortMode(mode: SortMode) {
        if (_sortMode.value == mode) return
        _sortMode.value = mode
        prefs.edit().putString("sort_mode", mode.name).apply()
    }

    private val initialGridColumns = prefs.getInt("grid_columns", 3).coerceIn(1, 7)
    private val _gridColumns = MutableStateFlow(initialGridColumns)
    val gridColumns: StateFlow<Int> = _gridColumns.asStateFlow()

    fun setGridColumns(count: Int) {
        val clamped = count.coerceIn(1, 7)
        if (_gridColumns.value == clamped) return
        _gridColumns.value = clamped
        prefs.edit().putInt("grid_columns", clamped).apply()
    }

    private val initialAlbumGridColumns = prefs.getInt("album_grid_columns", 3).coerceIn(1, 7)
    private val _albumGridColumns = MutableStateFlow(initialAlbumGridColumns)
    val albumGridColumns: StateFlow<Int> = _albumGridColumns.asStateFlow()

    fun setAlbumGridColumns(count: Int) {
        val clamped = count.coerceIn(1, 7)
        if (_albumGridColumns.value == clamped) return
        _albumGridColumns.value = clamped
        prefs.edit().putInt("album_grid_columns", clamped).apply()
    }

    private val _customAlbumCovers = MutableStateFlow(loadCustomCovers())
    private val _hiddenAlbumIds = MutableStateFlow(loadIdSet("album_hidden_ids"))
    private val _pinnedAlbumIds = MutableStateFlow(loadIdSet("album_pinned_ids"))
    private val _essentialAlbumIds = MutableStateFlow<Set<Long>?>(
        if (prefs.contains("album_essential_ids")) loadIdSet("album_essential_ids") else null
    )

    private fun loadIdSet(key: String): Set<Long> =
        prefs.getStringSet(key, emptySet())
            ?.mapNotNull { it.toLongOrNull() }
            ?.toSet()
            ?: emptySet()

    private fun saveIdSet(key: String, ids: Set<Long>) {
        prefs.edit().putStringSet(key, ids.mapTo(mutableSetOf()) { it.toString() }).apply()
    }

    private fun loadCustomCovers(): Map<Long, String> {
        val out = HashMap<Long, String>()
        prefs.getStringSet("album_custom_covers", emptySet())?.forEach { entry ->
            val sep = entry.indexOf('|')
            if (sep > 0 && sep < entry.lastIndex) {
                val id = entry.substring(0, sep).toLongOrNull()
                if (id != null) out[id] = entry.substring(sep + 1)
            }
        }
        return out
    }

    private fun saveCustomCovers(map: Map<Long, String>) {
        val encoded = map.entries.mapTo(mutableSetOf()) { (k, v) -> "$k|$v" }
        prefs.edit().putStringSet("album_custom_covers", encoded).apply()
    }

    fun setAlbumCover(bucketId: Long, coverUri: Uri) {
        val next = _customAlbumCovers.value.toMutableMap()
        next[bucketId] = coverUri.toString()
        _customAlbumCovers.value = next
        saveCustomCovers(next)
    }

    fun resetAlbumCover(bucketId: Long) {
        if (bucketId !in _customAlbumCovers.value) return
        val next = _customAlbumCovers.value.toMutableMap()
        next.remove(bucketId)
        _customAlbumCovers.value = next
        saveCustomCovers(next)
    }

    fun toggleAlbumHidden(bucketId: Long) {
        val current = _hiddenAlbumIds.value
        val next = if (bucketId in current) current - bucketId else current + bucketId
        _hiddenAlbumIds.value = next
        saveIdSet("album_hidden_ids", next)
    }

    fun toggleAlbumPinned(bucketId: Long) {
        val current = _pinnedAlbumIds.value
        val next = if (bucketId in current) current - bucketId else current + bucketId
        _pinnedAlbumIds.value = next
        saveIdSet("album_pinned_ids", next)
    }

    fun toggleAlbumEssential(bucketId: Long, currentEssentialIds: Set<Long>) {
        val base = _essentialAlbumIds.value ?: currentEssentialIds
        val next = if (bucketId in base) base - bucketId else base + bucketId
        _essentialAlbumIds.value = next
        saveIdSet("album_essential_ids", next)
    }

    fun photosForAlbum(bucketId: Long): List<PhotoItem> {
        val pending = _pendingTrash.value
        return _allPhotos.value.asSequence()
            .filter { it.id !in pending && it.bucketId == bucketId }
            .sortedByDescending { if (it.dateTakenMs > 0) it.dateTakenMs else it.dateAddedSec * 1000 }
            .toList()
    }

    private val _showPendingSheet = MutableStateFlow(false)
    val showPendingSheet: StateFlow<Boolean> = _showPendingSheet.asStateFlow()

    private val _statusPill = MutableStateFlow<String?>(null)
    val statusPill: StateFlow<String?> = _statusPill.asStateFlow()

    private var statusJob: Job? = null

    val hasBackStack: StateFlow<Boolean> = combine(
        _tabBackStack,
        _selectedAlbumId,
        _isSearching,
        _showPendingSheet
    ) { stack, albumId, searching, pendingSheet ->
        pendingSheet || searching || albumId != null || stack.isNotEmpty()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _viewerSession = MutableStateFlow<ViewerSession?>(null)
    val viewerSession: StateFlow<ViewerSession?> = _viewerSession.asStateFlow()

    private val _lockedResumePending = MutableStateFlow(prefs.getBoolean("locked_session_active", false))
    val lockedResumePending: StateFlow<Boolean> = _lockedResumePending.asStateFlow()

    private val _tempAlbums = MutableStateFlow(loadTempAlbums())
    val tempAlbums: StateFlow<List<TempViewAlbum>> = _tempAlbums.asStateFlow()

    private val _nowMs = MutableStateFlow(System.currentTimeMillis())
    val nowMs: StateFlow<Long> = _nowMs.asStateFlow()

    private var tempTickerJob: Job? = null

    init {
        ensureTempTicker()
    }

    private fun setLockedPersisted(active: Boolean) {
        prefs.edit().putBoolean("locked_session_active", active).apply()
    }

    private fun loadTempAlbums(): List<TempViewAlbum> {
        val now = System.currentTimeMillis()
        val raw = prefs.getStringSet("temp_view_albums", emptySet()).orEmpty()
        val out = ArrayList<TempViewAlbum>()
        for (entry in raw) {
            val parts = entry.split('\u001F')
            if (parts.size < 6) continue
            val id = parts[0]
            val name = parts[1]
            val life = runCatching { TempLifetime.valueOf(parts[2]) }.getOrNull() ?: continue
            val createdAt = parts[3].toLongOrNull() ?: continue
            val expiresAt = parts[4].toLongOrNull()
            val ids = parts[5].split(',').mapNotNull { it.toLongOrNull() }
            if (ids.isEmpty()) continue
            if (expiresAt != null && expiresAt <= now) continue
            // One-view & screen-off albums do not survive cold process restarts
            if (life == TempLifetime.ONE_VIEW || life == TempLifetime.SCREEN_OFF) continue
            out.add(TempViewAlbum(id, name, ids, life, createdAt, expiresAt))
        }
        return out.sortedByDescending { it.createdAtMs }
    }

    private fun saveTempAlbums(list: List<TempViewAlbum>) {
        val encoded = list.filter { it.lifetime.durationMs != null }.mapTo(mutableSetOf()) { a ->
            listOf(
                a.id,
                a.name.replace('\u001F', ' '),
                a.lifetime.name,
                a.createdAtMs.toString(),
                a.expiresAtMs?.toString().orEmpty(),
                a.photoIds.joinToString(",")
            ).joinToString("\u001F")
        }
        prefs.edit().putStringSet("temp_view_albums", encoded).apply()
    }

    private fun ensureTempTicker() {
        val hasTimed = _tempAlbums.value.any { it.expiresAtMs != null } ||
            ((_viewerSession.value?.lock as? ViewerLock.Locked)?.expiresAtMs != null)
        if (!hasTimed) {
            tempTickerJob?.cancel()
            tempTickerJob = null
            return
        }
        if (tempTickerJob?.isActive == true) return
        tempTickerJob = viewModelScope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                _nowMs.value = now
                val expiredIds = _tempAlbums.value
                    .filter { it.expiresAtMs != null && it.expiresAtMs <= now }
                    .map { it.id }
                    .toSet()
                if (expiredIds.isNotEmpty()) {
                    val remaining = _tempAlbums.value.filterNot { it.id in expiredIds }
                    _tempAlbums.value = remaining
                    saveTempAlbums(remaining)
                }
                val session = _viewerSession.value
                val lock = session?.lock as? ViewerLock.Locked
                if (session != null && lock != null && !session.sessionEnded) {
                    val expiredSession = (lock.expiresAtMs != null && lock.expiresAtMs <= now) ||
                        (lock.tempAlbumId != null && lock.tempAlbumId in expiredIds)
                    if (expiredSession) {
                        _viewerSession.value = session.copy(items = emptyList(), sessionEnded = true)
                    }
                }
                val stillTimed = _tempAlbums.value.any { it.expiresAtMs != null } ||
                    ((_viewerSession.value?.lock as? ViewerLock.Locked)?.expiresAtMs != null &&
                        _viewerSession.value?.sessionEnded == false)
                if (!stillTimed) {
                    tempTickerJob = null
                    break
                }
                delay(1000L)
            }
        }
    }

    fun startSingleLock(photo: PhotoItem) {
        setLockedPersisted(true)
        _viewerSession.value = ViewerSession(
            title = "",
            initialIndex = 0,
            items = listOf(photo),
            lock = ViewerLock.Locked(singlePhoto = true)
        )
    }

    fun lockCurrentViewerPhoto(photo: PhotoItem) {
        val current = _viewerSession.value ?: return
        if (current.lock != ViewerLock.None) return
        setLockedPersisted(true)
        _viewerSession.value = ViewerSession(
            title = "",
            initialIndex = 0,
            items = listOf(photo),
            lock = ViewerLock.Locked(singlePhoto = true)
        )
    }

    fun startScopedLock(items: List<PhotoItem>) {
        if (items.isEmpty()) return
        setLockedPersisted(true)
        _viewerSession.value = ViewerSession(
            title = "",
            initialIndex = 0,
            items = items,
            lock = ViewerLock.Locked(singlePhoto = items.size == 1)
        )
    }

    fun createTempViewAlbum(
        items: List<PhotoItem>,
        lifetime: TempLifetime,
        name: String? = null,
        openImmediately: Boolean = true
    ) {
        if (items.isEmpty()) return
        val now = System.currentTimeMillis()
        val id = "tmp_${now}"
        val cleanName = name?.trim()?.takeIf { it.isNotEmpty() } ?: "Shared view"
        val expiresAt = lifetime.durationMs?.let { now + it }
        val album = TempViewAlbum(
            id = id,
            name = cleanName,
            photoIds = items.map { it.id },
            lifetime = lifetime,
            createdAtMs = now,
            expiresAtMs = expiresAt
        )
        val next = listOf(album) + _tempAlbums.value
        _tempAlbums.value = next
        saveTempAlbums(next)
        _nowMs.value = now
        if (openImmediately) {
            setLockedPersisted(true)
            _viewerSession.value = ViewerSession(
                title = cleanName,
                initialIndex = 0,
                items = items,
                lock = ViewerLock.Locked(
                    singlePhoto = items.size == 1,
                    tempAlbumId = id,
                    expiresAtMs = expiresAt,
                    oneView = lifetime == TempLifetime.ONE_VIEW,
                    endOnScreenOff = lifetime == TempLifetime.SCREEN_OFF
                )
            )
        }
        ensureTempTicker()
    }

    fun openTempViewAlbum(albumId: String) {
        val album = _tempAlbums.value.firstOrNull { it.id == albumId } ?: return
        val now = System.currentTimeMillis()
        if (album.expiresAtMs != null && album.expiresAtMs <= now) {
            removeTempViewAlbum(albumId)
            return
        }
        val byId = _allPhotos.value.associateBy { it.id }
        val pending = _pendingTrash.value
        val items = album.photoIds.mapNotNull { pid ->
            if (pid in pending) null else byId[pid]
        }
        if (items.isEmpty()) {
            removeTempViewAlbum(albumId)
            return
        }
        setLockedPersisted(true)
        _viewerSession.value = ViewerSession(
            title = album.name,
            initialIndex = 0,
            items = items,
            lock = ViewerLock.Locked(
                singlePhoto = items.size == 1,
                tempAlbumId = album.id,
                expiresAtMs = album.expiresAtMs,
                oneView = album.lifetime == TempLifetime.ONE_VIEW,
                endOnScreenOff = album.lifetime == TempLifetime.SCREEN_OFF
            )
        )
        ensureTempTicker()
    }

    fun removeTempViewAlbum(albumId: String) {
        val next = _tempAlbums.value.filterNot { it.id == albumId }
        if (next.size != _tempAlbums.value.size) {
            _tempAlbums.value = next
            saveTempAlbums(next)
            ensureTempTicker()
        }
    }

    fun resolveTempAlbumCover(album: TempViewAlbum): Uri? {
        val pending = _pendingTrash.value
        val firstId = album.photoIds.firstOrNull { it !in pending } ?: return null
        return _allPhotos.value.firstOrNull { it.id == firstId }?.uri
    }

    fun onScreenOff() {
        val screenOffIds = _tempAlbums.value
            .filter { it.lifetime == TempLifetime.SCREEN_OFF }
            .map { it.id }
            .toSet()
        if (screenOffIds.isNotEmpty()) {
            val remaining = _tempAlbums.value.filterNot { it.id in screenOffIds }
            _tempAlbums.value = remaining
            saveTempAlbums(remaining)
        }
        val session = _viewerSession.value
        val lock = session?.lock as? ViewerLock.Locked
        if (session != null && lock != null && !session.sessionEnded &&
            (lock.endOnScreenOff || (lock.tempAlbumId != null && lock.tempAlbumId in screenOffIds))
        ) {
            _viewerSession.value = session.copy(items = emptyList(), sessionEnded = true)
        }
        ensureTempTicker()
    }

    fun unlockCurrentSession() {
        val session = _viewerSession.value
        val lock = session?.lock as? ViewerLock.Locked
        if (lock?.oneView == true && lock.tempAlbumId != null) {
            removeTempViewAlbum(lock.tempAlbumId)
        }
        setLockedPersisted(false)
        _lockedResumePending.value = false
        _viewerSession.value = null
        ensureTempTicker()
    }

    fun unlockResumePending() {
        setLockedPersisted(false)
        _lockedResumePending.value = false
    }

    private val _undoStack = MutableStateFlow<List<PhotoItem>>(emptyList())
    val pendingQueue: StateFlow<List<PhotoItem>> = _undoStack.asStateFlow()

    private val _undoBanner = MutableStateFlow<UndoBannerState?>(null)
    val undoBanner: StateFlow<UndoBannerState?> = _undoBanner.asStateFlow()

    private val _hasPermission = MutableStateFlow(false)
    val hasPermission: StateFlow<Boolean> = _hasPermission.asStateFlow()

    private val _hasAllFilesAccess = MutableStateFlow(repo.hasAllFilesAccess())
    val hasAllFilesAccess: StateFlow<Boolean> = _hasAllFilesAccess.asStateFlow()

    private val _intentSenderEvents = MutableSharedFlow<IntentSender>(extraBufferCapacity = 4)
    val intentSenderEvents = _intentSenderEvents.asSharedFlow()

    private val _isTrashBusy = MutableStateFlow(false)
    val isTrashBusy: StateFlow<Boolean> = _isTrashBusy.asStateFlow()

    private val _trashPreview = MutableStateFlow<TrashedItem?>(null)
    val trashPreview: StateFlow<TrashedItem?> = _trashPreview.asStateFlow()

    fun setTrashPreview(item: TrashedItem?) {
        _trashPreview.value = item
    }

    private fun sortPhotos(list: List<PhotoItem>, mode: SortMode): List<PhotoItem> {
        val effectiveDate: (PhotoItem) -> Long = {
            if (mode.byTaken && it.dateTakenMs > 0) it.dateTakenMs else it.dateAddedSec * 1000
        }
        return if (mode.newestFirst) list.sortedByDescending(effectiveDate) else list.sortedBy(effectiveDate)
    }

    private val activePhotos: StateFlow<Pair<List<PhotoItem>, Set<Long>>> = combine(
        _allPhotos,
        _pendingTrash,
        _hiddenAlbumIds
    ) { all, pending, hiddenIds ->
        all.filter { it.id !in pending } to hiddenIds
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList<PhotoItem>() to emptySet()
    )

    val visiblePhotos: StateFlow<List<PhotoItem>> = combine(
        activePhotos,
        _selectedAlbumId,
        _searchQuery,
        _sortMode
    ) { (available, hiddenIds), albumId, query, mode ->
        sortPhotos(
            available.asSequence()
                .filter { if (albumId == null) it.bucketId !in hiddenIds else it.bucketId == albumId }
                .filter {
                    query.isBlank() ||
                            it.displayName.contains(query, ignoreCase = true) ||
                            it.bucketName.contains(query, ignoreCase = true) ||
                            it.dateLabel.contains(query, ignoreCase = true)
                }
                .toList(),
            mode
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val albumMeta: StateFlow<Triple<Map<Long, String>, Set<Long>, Pair<Set<Long>, Set<Long>?>>> = combine(
        _customAlbumCovers,
        _hiddenAlbumIds,
        _pinnedAlbumIds,
        _essentialAlbumIds
    ) { covers, hidden, pinned, essential ->
        Triple(covers, hidden, pinned to essential)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        Triple(emptyMap(), emptySet(), emptySet<Long>() to null)
    )

    private val albumOrder = MutableStateFlow(
        prefs.getString("album_order", null).orEmpty().split(',').mapNotNull { it.toLongOrNull() }
    )

    fun reorderAlbums(ids: List<Long>) {
        // Only replace the slots shown by the current filter (e.g. Essentials).
        val moved = ids.toSet()
        val current = allAlbums.value.map { it.bucketId }
        if (moved.size != ids.size || !current.containsAll(moved)) return
        val replacements = ids.iterator()
        val order = current.map { if (it in moved) replacements.next() else it }
        albumOrder.value = order
        prefs.edit().putString("album_order", order.joinToString(",")).apply()
    }

    private val defaultAlbums = combine(
        _allPhotos,
        _pendingTrash,
        albumMeta
    ) { all, pending, (customCovers, hiddenIds, pinnedAndEssential) ->
        val (pinnedIds, explicitEssentialIds) = pinnedAndEssential
        val grouped = all.asSequence()
            .filter { it.id !in pending }
            .groupBy { it.bucketId }

        val effectiveEssentialIds = explicitEssentialIds ?: run {
            val preferredNames = setOf(
                "camera", "people", "people and family", "whatsapp images",
                "whatsapp", "download", "downloads", "screenshots", "quick share", "selfies"
            )
            val matched = grouped.entries
                .filter { (_, items) -> items.first().bucketName.lowercase() in preferredNames }
                .map { it.key }
                .toSet()
            if (matched.isNotEmpty()) matched
            else grouped.entries.sortedByDescending { it.value.size }.take(6).map { it.key }.toSet()
        }

        grouped.map { (bucketId, items) ->
            val customUriStr = customCovers[bucketId]
            val customMatch = if (customUriStr != null) {
                items.firstOrNull { it.uri.toString() == customUriStr }?.uri
            } else null
            AlbumSummary(
                bucketId = bucketId,
                name = items.first().bucketName,
                coverUri = customMatch ?: items.first().uri,
                count = items.size,
                hasInternal = items.any { !it.isSdCard },
                hasSdCard = items.any { it.isSdCard },
                hasCustomCover = customMatch != null,
                isPinned = bucketId in pinnedIds,
                isHidden = bucketId in hiddenIds,
                    isEssential = bucketId in effectiveEssentialIds,
                    folder = items.first().folder?.takeIf { folder -> items.all { it.folder == folder } }
            )
        }
            .sortedWith(
                compareByDescending<AlbumSummary> { it.isPinned }
                    .thenBy { it.bucketId == MediaRepository.OTHER_BUCKET_ID }
                    .thenByDescending { it.count }
            )
            .toList()
    }

    // MediaStore has no row for an empty folder. Keep a destination until its first import.
    private val emptyAlbums = MutableStateFlow(prefs.getStringSet("empty_albums", null).orEmpty())
    private val _albumProgress = MutableStateFlow<String?>(null)
    val albumProgress = _albumProgress.asStateFlow()
    private val _albumResult = MutableStateFlow<String?>(null)
    val albumResult = _albumResult.asStateFlow()
    fun clearAlbumResult() { _albumResult.value = null }

    fun editEmptyAlbum(old: String?, name: String?) {
        val remaining = old?.let { emptyAlbums.value - it } ?: emptyAlbums.value
        if (name != null && (!validAlbumName(name) || remaining.any { it.equals(name, true) })) return
        val updated = if (name == null) remaining else remaining + name
        prefs.edit().putStringSet("empty_albums", updated).apply()
        emptyAlbums.value = updated
    }

    fun transfer(items: List<PhotoItem>, destination: AlbumFolder, copy: Boolean, emptyName: String?) {
        if (Build.VERSION.SDK_INT < 29 || _albumProgress.value != null || items.isEmpty()) return
        if (items.any { it.id in _pendingTrash.value || it.folder == null ||
                (!copy && it.folder.volume != destination.volume) }) {
            _albumResult.value = "Selection changed or unavailable. Select the photos again."
            return
        }
        viewModelScope.launch {
            val verb = if (copy) "Copying" else "Moving"
            _albumProgress.value = "$verb 0 of ${items.size}"
            try {
                val count = getApplication<Application>().contentResolver.transferPhotos(items, destination, copy) {
                    _albumProgress.value = "$verb $it of ${items.size}"
                }
                if (count > 0 && emptyName != null) editEmptyAlbum(emptyName, null)
                val done = if (copy) "Copied" else "Moved"
                _albumResult.value = "$done $count of ${items.size} to ${destination.path}" +
                    if (count == items.size) "" else ". Stopped. Check storage space and folder permissions."
                refreshMedia()
            } finally {
                _albumProgress.value = null
            }
        }
    }

    val allAlbums: StateFlow<List<AlbumSummary>> = combine(defaultAlbums, albumOrder, emptyAlbums) { indexed, order, empty ->
        val albums = indexed + empty.filter { name -> indexed.none { it.name.equals(name, true) } }.map { name ->
            AlbumSummary(
                bucketId = java.util.UUID.nameUUIDFromBytes(name.toByteArray()).mostSignificantBits or Long.MIN_VALUE,
                name = name, coverUri = Uri.EMPTY, count = 0,
                folder = AlbumFolder("external_primary", "Pictures/$name/")
            )
        }
        if (order.isEmpty()) albums else {
            val ranks = order.withIndex().associate { it.value to it.index }
            albums.sortedBy { ranks[it.bucketId] ?: Int.MAX_VALUE }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val albums: StateFlow<List<AlbumSummary>> = combine(allAlbums, _hiddenAlbumIds) { list, hidden ->
        list.filter { it.bucketId !in hidden }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashedItems: StateFlow<List<TrashedItem>> = combine(_systemTrashed, _pendingTrash) { sys, pending ->
        // Most recently deleted item first (top of Trash)
        val pendingItems = pending.values.toList().asReversed().map {
            TrashedItem(
                id = it.id,
                uri = it.uri,
                displayName = it.displayName,
                daysRemaining = 30,
                isPendingLocal = true,
                bucketName = it.bucketName,
                dateTakenMs = if (it.dateTakenMs > 0) it.dateTakenMs else it.dateAddedSec * 1000,
                width = it.width,
                height = it.height,
                sizeBytes = it.sizeBytes,
                isVideo = it.isVideo
            )
        }
        val pendingIds = pending.keys
        pendingItems + sys.filter { it.id !in pendingIds }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setPermissionGranted(granted: Boolean) {
        _hasPermission.value = granted
        _hasAllFilesAccess.value = repo.hasAllFilesAccess()
        if (granted) refreshMedia()
    }

    fun refreshMedia() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            // Fast pass first: everything MediaStore indexes on internal + SD card
            val indexed = repo.loadPhotos()
            _allPhotos.value = indexed
            _systemTrashed.value = repo.loadSystemTrashedPhotos()
            val presentIds = indexed.asSequence().map { it.id }.toSet()
            _pendingTrash.value = _pendingTrash.value.filterKeys { it in presentIds }

            // Slow pass in the background: leftover images from hidden / .nomedia
            // folders, collected into the "Other" album — merged in when ready.
            val leftovers = repo.loadLeftoverPhotos()
            if (leftovers.isNotEmpty()) {
                val current = _allPhotos.value
                val existing = current.mapTo(mutableSetOf()) { it.id }
                val fresh = leftovers.filter { it.id !in existing }
                if (fresh.isNotEmpty()) {
                    _allPhotos.value = current + fresh
                }
            }
        }
    }

    fun selectTab(tab: PixieeTab) {
        if (tab == _activeTab.value && _selectedAlbumId.value == null) return
        if (tab != PixieeTab.Gallery) {
            if (_selectedAlbumId.value != null) {
                flushPendingQueueToTrash()
            }
            _selectedAlbumId.value = null
            albumReturnTab = null
        }
        val current = _activeTab.value
        if (current != tab) {
            _tabBackStack.value = (_tabBackStack.value.filterNot { it == tab } + current).takeLast(6)
        }
        _activeTab.value = tab
        prefs.edit().putString("active_tab", tab.name).apply()
    }

    fun openAlbum(albumId: Long) {
        albumReturnTab = _activeTab.value
        _selectedAlbumId.value = albumId
        _activeTab.value = PixieeTab.Gallery
    }

    fun clearAlbumFilter() {
        _selectedAlbumId.value = null
        flushPendingQueueToTrash()
        val returnTab = albumReturnTab
        albumReturnTab = null
        if (returnTab != null && returnTab != PixieeTab.Gallery) {
            _activeTab.value = returnTab
            prefs.edit().putString("active_tab", returnTab.name).apply()
        }
    }

    fun handleSystemBack(): Boolean {
        if (_showPendingSheet.value) {
            _showPendingSheet.value = false
            return true
        }
        if (_isSearching.value) {
            setSearching(false)
            return true
        }
        if (_selectedAlbumId.value != null) {
            clearAlbumFilter()
            return true
        }
        val stack = _tabBackStack.value
        if (stack.isNotEmpty()) {
            val prev = stack.last()
            _tabBackStack.value = stack.dropLast(1)
            _activeTab.value = prev
            prefs.edit().putString("active_tab", prev.name).apply()
            return true
        }
        return false
    }

    fun setSearching(active: Boolean) {
        _isSearching.value = active
        if (!active) _searchQuery.value = ""
    }

    fun updateSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun openViewer(items: List<PhotoItem>, index: Int, title: String, originBounds: Rect? = null) {
        if (items.isEmpty()) return
        val album = _selectedAlbumId.value
        if (album != null && items.any { it.bucketId != album }) return
        _viewerSession.value = ViewerSession(
            title = title,
            initialIndex = index.coerceIn(0, items.lastIndex),
            items = items,
            originBounds = originBounds
        )
    }

    fun closeViewer() {
        _viewerSession.value = null
        if (_selectedAlbumId.value == null) {
            flushPendingQueueToTrash()
        }
    }

    fun openPendingSheet() {
        if (_undoStack.value.isNotEmpty()) {
            _showPendingSheet.value = true
        }
    }

    fun closePendingSheet() {
        _showPendingSheet.value = false
    }

    fun trashPhotoFromViewer(item: PhotoItem) {
        val currentSession = _viewerSession.value
        if (currentSession != null) {
            val idx = currentSession.items.indexOfFirst { it.id == item.id }
            val updated = currentSession.items.filterNot { it.id == item.id }
            if (updated.isEmpty()) {
                _viewerSession.value = null
            } else {
                _viewerSession.value = currentSession.copy(
                    items = updated,
                    initialIndex = idx.coerceIn(0, updated.lastIndex)
                )
            }
        }

        _pendingTrash.value = _pendingTrash.value + (item.id to item)
        _pendingCommitIds.value = _pendingCommitIds.value + item.id
        val nextStack = _undoStack.value + item
        _undoStack.value = nextStack
        _undoBanner.value = UndoBannerState(item = item, stackSize = nextStack.size)
    }

    fun undoLastTrash() {
        val item = _undoStack.value.lastOrNull() ?: return
        restorePendingItems(setOf(item.id), animateEntrance = true)
    }

    /** Batch-trash selected photos straight into the undo queue. */
    fun trashItems(targets: List<PhotoItem>) {
        if (targets.isEmpty()) return
        _pendingTrash.value = _pendingTrash.value + targets.associate { it.id to it }
        _pendingCommitIds.value = _pendingCommitIds.value + targets.map { it.id }.toSet()
        val nextStack = _undoStack.value + targets
        _undoStack.value = nextStack
        _undoBanner.value = UndoBannerState(item = targets.last(), stackSize = nextStack.size)
    }

    fun swipeDownRestore() {
        val item = _undoStack.value.lastOrNull()
        if (item != null) {
            restorePendingItems(setOf(item.id), animateEntrance = false)
        } else {
            statusJob?.cancel()
            _statusPill.value = "Nothing to restore"
            statusJob = viewModelScope.launch {
                delay(1800L)
                _statusPill.value = null
            }
        }
    }

    fun restorePendingItems(ids: Set<Long>, animateEntrance: Boolean = true) {
        if (ids.isEmpty()) return
        val restoredItems = _undoStack.value.filter { it.id in ids }
        if (restoredItems.isEmpty()) {
            // Already flushed from the undo queue, e.g. when Android's trash prompt was declined.
            _pendingTrash.value = _pendingTrash.value - ids
            _pendingCommitIds.value = _pendingCommitIds.value - ids
            return
        }

        val remaining = _undoStack.value.filterNot { it.id in ids }
        _undoStack.value = remaining
        _pendingTrash.value = _pendingTrash.value - ids
        _pendingCommitIds.value = _pendingCommitIds.value - ids

        val session = _viewerSession.value
        if (session != null) {
            val existingIds = session.items.asSequence().map { it.id }.toSet()
            val album = _selectedAlbumId.value
            val toAdd = restoredItems.filter { it.id !in existingIds && (album == null || it.bucketId == album) }
            if (toAdd.isNotEmpty()) {
                val merged = sortPhotos(session.items + toAdd, _sortMode.value)
                val targetId = toAdd.last().id
                val newIndex = merged.indexOfFirst { it.id == targetId }.coerceAtLeast(0)
                _viewerSession.value = session.copy(
                    items = merged,
                    initialIndex = newIndex,
                    justRestoredId = if (animateEntrance) targetId else null,
                    restoreNonce = session.restoreNonce + 1
                )
            }
        }

        _undoBanner.value = if (remaining.isNotEmpty()) {
            UndoBannerState(item = remaining.last(), stackSize = remaining.size)
        } else {
            _showPendingSheet.value = false
            null
        }
    }

    /** Permanently delete everything currently queued for Trash — no trip through the trash. */
    fun deleteQueuedForever() {
        val items = _undoStack.value
        if (items.isEmpty()) return
        val uris = items.map { it.uri }
        val removedIds = items.map { it.id }.toSet()

        // Drop them from the queue and any open viewer session right away
        _undoStack.value = emptyList()
        _undoBanner.value = null
        _showPendingSheet.value = false
        _pendingTrash.value = _pendingTrash.value - removedIds
        _pendingCommitIds.value = _pendingCommitIds.value - removedIds
        val session = _viewerSession.value
        if (session != null) {
            val updated = session.items.filterNot { it.id in removedIds }
            _viewerSession.value = if (updated.isEmpty()) {
                null
            } else {
                session.copy(
                    items = updated,
                    initialIndex = session.initialIndex.coerceIn(0, updated.lastIndex)
                )
            }
        }

        viewModelScope.launch {
            _isTrashBusy.value = true
            try {
                withContext(Dispatchers.IO) {
                    // Delete straight out of the queue — no trash round-trip. Anything the
                    // direct delete can't handle (e.g. SD-card volumes) falls back to the
                    // system delete dialog, which handles every volume.
                    val failed = mutableListOf<Uri>()
                    uris.forEach { if (!repo.deleteDirectly(it)) failed.add(it) }
                    if (failed.isNotEmpty()) {
                        repo.buildDeleteIntentSender(failed)?.let { _intentSenderEvents.tryEmit(it) }
                    }
                }
                refreshMedia()
            } finally {
                _isTrashBusy.value = false
            }
        }
    }

    fun flushPendingQueueToTrash() {
        _undoStack.value = emptyList()
        _undoBanner.value = null
        _showPendingSheet.value = false
        commitPendingTrashIfNeeded()
    }

    fun commitPendingTrashIfNeeded() {
        val ids = _pendingCommitIds.value
        if (ids.isEmpty()) return
        val uris = ids.mapNotNull { _pendingTrash.value[it]?.uri }
        _pendingCommitIds.value = emptySet()
        if (uris.isEmpty()) return
        viewModelScope.launch {
            if (repo.trashDirectly(uris)) {
                refreshMedia()
            } else {
                repo.buildTrashIntentSender(uris)?.let { sender ->
                    _intentSenderEvents.tryEmit(sender)
                }
            }
        }
    }

    fun restoreTrashedItem(item: TrashedItem) {
        if (item.isPendingLocal) {
            _pendingTrash.value = _pendingTrash.value - item.id
            _pendingCommitIds.value = _pendingCommitIds.value - item.id
            return
        }
        viewModelScope.launch {
            if (repo.restoreDirectly(item.uri)) {
                refreshMedia()
            } else {
                repo.buildRestoreIntentSender(listOf(item.uri))?.let {
                    _intentSenderEvents.tryEmit(it)
                }
            }
        }
    }

    fun deleteForever(item: TrashedItem) {
        if (item.isPendingLocal) {
            dropPendingItems(setOf(item.id))
        }
        viewModelScope.launch {
            if (repo.deleteDirectly(item.uri)) {
                refreshMedia()
            } else {
                repo.buildDeleteIntentSender(listOf(item.uri))?.let {
                    _intentSenderEvents.tryEmit(it)
                }
            }
        }
    }

    fun onMediaStoreRequestComplete() {
        refreshMedia()
    }

    /** Batch restore. Queued items go straight back to the gallery; trashed ones via MediaStore. */
    fun restoreItems(targets: List<TrashedItem>) {
        if (targets.isEmpty()) return
        val pendingIds = targets.filter { it.isPendingLocal }.map { it.id }.toSet()
        if (pendingIds.isNotEmpty()) restorePendingItems(pendingIds)
        val system = targets.filterNot { it.isPendingLocal }
        if (system.isEmpty()) return
        viewModelScope.launch {
            _isTrashBusy.value = true
            try {
                val failed = mutableListOf<Uri>()
                withContext(Dispatchers.IO) {
                    system.forEach { if (!repo.restoreDirectly(it.uri)) failed.add(it.uri) }
                }
                if (failed.isNotEmpty()) {
                    repo.buildRestoreIntentSender(failed)?.let { _intentSenderEvents.tryEmit(it) }
                }
                refreshMedia()
            } finally {
                _isTrashBusy.value = false
            }
        }
    }

    /** Batch delete forever. Queued items are simply dropped from the queue. */
    fun deleteItemsForever(targets: List<TrashedItem>) {
        if (targets.isEmpty()) return
        val pendingIds = targets.filter { it.isPendingLocal }.map { it.id }.toSet()
        if (pendingIds.isNotEmpty()) dropPendingItems(pendingIds)
        val system = targets.filterNot { it.isPendingLocal }
        if (system.isEmpty()) return
        viewModelScope.launch {
            _isTrashBusy.value = true
            try {
                val failed = mutableListOf<Uri>()
                withContext(Dispatchers.IO) {
                    system.forEach { if (!repo.deleteDirectly(it.uri)) failed.add(it.uri) }
                }
                if (failed.isNotEmpty()) {
                    repo.buildDeleteIntentSender(failed)?.let { _intentSenderEvents.tryEmit(it) }
                }
                refreshMedia()
            } finally {
                _isTrashBusy.value = false
            }
        }
    }

    /** Commit anything still queued, then delete everything in the trash for good. */
    fun emptyTrash() {
        viewModelScope.launch {
            _isTrashBusy.value = true
            try {
                withContext(Dispatchers.IO) {
                    val pendingUris = _pendingCommitIds.value.mapNotNull { _pendingTrash.value[it]?.uri }
                    if (pendingUris.isNotEmpty()) repo.trashDirectly(pendingUris)
                    val uris = _systemTrashed.value.map { it.uri } + pendingUris
                    val failed = mutableListOf<Uri>()
                    uris.forEach { if (!repo.deleteDirectly(it)) failed.add(it) }
                    if (failed.isNotEmpty()) {
                        repo.buildDeleteIntentSender(failed)?.let { _intentSenderEvents.tryEmit(it) }
                    }
                }
                dropPendingItems(_pendingTrash.value.keys)
                refreshMedia()
            } finally {
                _isTrashBusy.value = false
            }
        }
    }

    /** Remove queued items from every pending list and refresh the undo banner. */
    private fun dropPendingItems(ids: Set<Long>) {
        if (ids.isEmpty()) return
        _undoStack.value = _undoStack.value.filterNot { it.id in ids }
        _pendingTrash.value = _pendingTrash.value - ids
        _pendingCommitIds.value = _pendingCommitIds.value - ids
        _undoBanner.value = if (_undoStack.value.isEmpty()) {
            _showPendingSheet.value = false
            null
        } else {
            UndoBannerState(item = _undoStack.value.last(), stackSize = _undoStack.value.size)
        }
    }
}
