package me.meraz.pixiee.ui

import android.Manifest
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import me.meraz.pixiee.ui.screens.AlbumRequest
import me.meraz.pixiee.ui.screens.AlbumDialogs
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.meraz.pixiee.data.PhotoItem
import me.meraz.pixiee.ui.screens.VoidDialogs
import me.meraz.pixiee.ui.screens.VoidSpaceScreen
import me.meraz.pixiee.ui.components.FloatingBottomNavPill
import me.meraz.pixiee.ui.components.FloatingTopPillBar
import me.meraz.pixiee.ui.components.FloatingUndoPill
import me.meraz.pixiee.ui.components.PendingTrashSheet
import me.meraz.pixiee.ui.components.rememberTabPagerState
import me.meraz.pixiee.ui.screens.AlbumsScreen
import me.meraz.pixiee.ui.screens.GalleryHomeScreen
import me.meraz.pixiee.ui.screens.StealthExitHotspot
import me.meraz.pixiee.ui.screens.StealthStatusDot
import me.meraz.pixiee.ui.screens.TrashPreviewOverlay
import me.meraz.pixiee.ui.screens.TrashScreen
import me.meraz.pixiee.ui.screens.ViewerScreen
import me.meraz.pixiee.ui.theme.PixieeColors
import me.meraz.pixiee.ui.theme.PixieeTheme

class MainActivity : ComponentActivity() {

    private val viewModel: GalleryViewModel by viewModels()
    private var voidOpen by mutableStateOf(false)
    private var paused by mutableStateOf(false)

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                voidOpen = false
                viewModel.onScreenOff()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        ContextCompat.registerReceiver(
            this,
            screenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

        val initiallyGranted = ContextCompat.checkSelfPermission(this, permission) ==
                PackageManager.PERMISSION_GRANTED
        viewModel.setPermissionGranted(initiallyGranted)

        setContent {
            PixieeTheme {
                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    viewModel.setPermissionGranted(granted)
                }

                val intentSenderLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartIntentSenderForResult()
                ) {
                    viewModel.onMediaStoreRequestComplete()
                }

                val unlockLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    if (result.resultCode == RESULT_OK) {
                        viewModel.unlockCurrentSession()
                    }
                }

                val requestUnlock: () -> Unit = {
                    val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                    @Suppress("DEPRECATION")
                    val intent = if (km != null && km.isDeviceSecure) {
                        km.createConfirmDeviceCredentialIntent(
                            "Unlock Pixiee",
                            "Verify to exit locked view"
                        )
                    } else null
                    if (intent != null) {
                        unlockLauncher.launch(intent)
                    } else {
                        viewModel.unlockCurrentSession()
                    }
                }

                val session by viewModel.viewerSession.collectAsStateWithLifecycle()
                val resumeLocked by viewModel.lockedResumePending.collectAsStateWithLifecycle()
                val guest = session?.lock is ViewerLock.Locked || resumeLocked
                val isSecure = guest || voidOpen || paused
                LaunchedEffect(isSecure) {
                    if (isSecure) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }

                LaunchedEffect(Unit) {
                    if (!initiallyGranted) {
                        permissionLauncher.launch(permission)
                    }
                    viewModel.intentSenderEvents.collect { sender ->
                        intentSenderLauncher.launch(IntentSenderRequest.Builder(sender).build())
                    }
                }

                // Never persist authentication or fall back to opening an unsecured vault.
                var confirm by remember { mutableStateOf<List<PhotoItem>?>(null) }
                var pending by remember { mutableStateOf<List<PhotoItem>?>(null) }
                val authenticate = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    val targets = pending
                    pending = null
                    if (result.resultCode == RESULT_OK && targets != null && !guest) {
                        if (targets.isEmpty()) {
                            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                            voidOpen = true
                        } else viewModel.occlude(targets)
                    }
                }
                fun challenge(targets: List<PhotoItem>) {
                    if (guest || pending != null) return
                    val km = getSystemService(KeyguardManager::class.java)
                    @Suppress("DEPRECATION")
                    val intent = km?.takeIf { it.isDeviceSecure }?.createConfirmDeviceCredentialIntent(
                        "Void", if (targets.isEmpty()) "Unlock private photos" else "Confirm Occlude"
                    )
                    if (intent == null) {
                        Toast.makeText(this, "Set a secure device screen lock first.", Toast.LENGTH_LONG).show()
                    } else {
                        pending = targets
                        authenticate.launch(intent)
                    }
                }
                val originalsPermission = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { grants ->
                    val targets = confirm
                    confirm = null
                    if (targets != null && grants.isNotEmpty() && grants.values.all { it }) {
                        challenge(targets)
                    } else {
                        Toast.makeText(this, "Permission denied. No photos moved.", Toast.LENGTH_LONG).show()
                    }
                }
                if (voidOpen && !guest) {
                    VoidSpaceScreen(viewModel, onClose = { voidOpen = false })
                } else PixieeApp(
                    viewModel = viewModel,
                    onVoidSpace = { challenge(emptyList()) },
                    onOcclude = { if (!guest && it.isNotEmpty()) confirm = it },
                    onRequestUnlock = requestUnlock,
                    onRequestPermission = { permissionLauncher.launch(permission) },
                    onRequestAllFiles = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                Uri.parse("package:$packageName")
                            )
                            startActivity(intent)
                        }
                    }
                )
                if (!guest) VoidDialogs(
                    viewModel = viewModel,
                    count = confirm?.size ?: 0,
                    cancel = { confirm = null },
                    accept = {
                        val targets = confirm.orEmpty()
                        val permissions = buildList {
                            if (Build.VERSION.SDK_INT >= 29 && targets.any { it.uri.scheme == "content" }) {
                                add(Manifest.permission.ACCESS_MEDIA_LOCATION)
                            }
                            if (Build.VERSION.SDK_INT <= 29) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                        if (permissions.isEmpty()) {
                            confirm = null
                            challenge(targets)
                        } else originalsPermission.launch(permissions.toTypedArray())
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenOffReceiver) }
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        paused = false
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        val granted = ContextCompat.checkSelfPermission(this, permission) ==
                PackageManager.PERMISSION_GRANTED
        if (granted) viewModel.setPermissionGranted(true)
    }

    override fun onPause() {
        paused = true
        voidOpen = false
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            viewModel.flushPendingQueueToTrash()
        }
    }
}

@Composable
private fun PixieeApp(
    viewModel: GalleryViewModel,
    onVoidSpace: () -> Unit,
    onOcclude: (List<PhotoItem>) -> Unit,
    onRequestUnlock: () -> Unit,
    onRequestPermission: () -> Unit,
    onRequestAllFiles: () -> Unit
) {
    val hasPermission by viewModel.hasPermission.collectAsStateWithLifecycle()
    val hasAllFilesAccess by viewModel.hasAllFilesAccess.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val photos by viewModel.visiblePhotos.collectAsStateWithLifecycle()
    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val allAlbums by viewModel.allAlbums.collectAsStateWithLifecycle()
    val tempAlbums by viewModel.tempAlbums.collectAsStateWithLifecycle()
    val nowMs by viewModel.nowMs.collectAsStateWithLifecycle()
    val trashedItems by viewModel.trashedItems.collectAsStateWithLifecycle()
    val selectedAlbumId by viewModel.selectedAlbumId.collectAsStateWithLifecycle()
    val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val viewerSession by viewModel.viewerSession.collectAsStateWithLifecycle()
    val lockedResumePending by viewModel.lockedResumePending.collectAsStateWithLifecycle()
    val undoBanner by viewModel.undoBanner.collectAsStateWithLifecycle()
    val pendingQueue by viewModel.pendingQueue.collectAsStateWithLifecycle()
    val showPendingSheet by viewModel.showPendingSheet.collectAsStateWithLifecycle()
    val statusPill by viewModel.statusPill.collectAsStateWithLifecycle()
    val hasBackStack by viewModel.hasBackStack.collectAsStateWithLifecycle()
    val trashPreview by viewModel.trashPreview.collectAsStateWithLifecycle()
    val isTrashBusy by viewModel.isTrashBusy.collectAsStateWithLifecycle()
    val sortMode by viewModel.sortMode.collectAsStateWithLifecycle()
    val gridColumns by viewModel.gridColumns.collectAsStateWithLifecycle()
    val albumGridColumns by viewModel.albumGridColumns.collectAsStateWithLifecycle()
    var albumsModalOpen by remember { mutableStateOf(false) }
    var showingAllAlbums by rememberSaveable { mutableStateOf(false) }
    val allGrid = rememberLazyGridState()
    val essentialsGrid = rememberLazyGridState()
    var albumRequest by remember { mutableStateOf<AlbumRequest?>(null) }

    LaunchedEffect(activeTab, selectedAlbumId) {
        if (activeTab != PixieeTab.Albums) {
            albumsModalOpen = false
            if (selectedAlbumId == null) showingAllAlbums = false
        }
    }

    BackHandler(enabled = viewerSession == null && hasBackStack) {
        viewModel.handleSystemBack()
    }

    BackHandler(enabled = viewerSession == null && trashPreview != null) {
        viewModel.setTrashPreview(null)
    }

    if (!hasPermission || !hasAllFilesAccess) {
        PermissionScreen(
            hasPhotoPermission = hasPermission,
            hasAllFilesAccess = hasAllFilesAccess,
            onGrantPhoto = onRequestPermission,
            onGrantAllFiles = onRequestAllFiles
        )
        return
    }

    if (lockedResumePending && viewerSession == null) {
        // Neutral blank state after process restart — zero lock/unlock UI visible to guests.
        // Owner exits via triple-tap on the top edge or long-press anywhere.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(PixieeColors.Black)
                .pointerInput(Unit) {
                    detectTapGestures(onLongPress = { onRequestUnlock() })
                }
        ) {
            StealthExitHotspot(
                onUnlock = onRequestUnlock,
                modifier = Modifier.align(Alignment.TopCenter)
            )
            Text(
                text = "No photos",
                style = MaterialTheme.typography.bodyMedium,
                color = PixieeColors.Muted.copy(alpha = 0.7f),
                modifier = Modifier.align(Alignment.Center)
            )
            StealthStatusDot(modifier = Modifier.align(Alignment.TopEnd))
        }
        return
    }

    val isViewerLocked = viewerSession?.lock is ViewerLock.Locked
    if (!isViewerLocked) {
        AlbumDialogs(viewModel, albumRequest, allAlbums, onOcclude) { albumRequest = null }
    }

    val currentAlbumName = selectedAlbumId?.let { id ->
        allAlbums.firstOrNull { it.bucketId == id }?.name
    }

    // Swiping rests while photos are selected or something covers the tabs
    var selectionActive by remember { mutableStateOf(false) }
    val swipeEnabled = !selectionActive && !albumsModalOpen && viewerSession == null && trashPreview == null
    val pagerState = rememberTabPagerState(activeTab, selectedAlbumId, viewModel::selectTab)
    // Where the swipe is heading, so the title and tab bar respond before the page settles
    val shownTab = PixieeTab.entries[pagerState.targetPage]

    val topTitle = when (shownTab) {
        PixieeTab.Gallery -> currentAlbumName ?: "Pixiee"
        PixieeTab.Albums -> if (showingAllAlbums) "All albums" else "Albums"
        PixieeTab.Trash -> "Trash"
    }

    val topSubtitle = when (shownTab) {
        PixieeTab.Gallery -> "${photos.size}"
        PixieeTab.Albums -> if (showingAllAlbums) "${allAlbums.size}" else "${allAlbums.count { it.isEssential }}"
        PixieeTab.Trash -> if (trashedItems.isNotEmpty()) "${trashedItems.size}" else null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PixieeColors.Black)
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = swipeEnabled,
            key = { PixieeTab.entries[it].name },
            modifier = Modifier.fillMaxSize()
        ) { page ->
            when (PixieeTab.entries[page]) {
                PixieeTab.Gallery -> {
                    // A separate screen per album, so each one opens at its top
                    key(selectedAlbumId) {
                        GalleryHomeScreen(
                            photos = photos,
                            albums = albums,
                            showAlbumStrip = selectedAlbumId == null && searchQuery.isBlank(),
                            sortMode = sortMode,
                            onSortModeChange = viewModel::setSortMode,
                            columns = gridColumns,
                            onColumnsChange = viewModel::setGridColumns,
                            onTrashSelected = viewModel::trashItems,
                            onTransfer = { items, copy ->
                                albumRequest = AlbumRequest(if (copy) "Copy" else "Move", items)
                            },
                            onOcclude = onOcclude,
                            onLockSelected = viewModel::startScopedLock,
                            onCreateTempAlbum = { items, lifetime ->
                                viewModel.createTempViewAlbum(items, lifetime, openImmediately = true)
                            },
                            onOpenAlbum = viewModel::openAlbum,
                            onSelectionActiveChange = { selectionActive = it },
                            onPhotoClick = { idx ->
                                viewModel.openViewer(photos, idx, currentAlbumName ?: "Pixiee")
                            }
                        )
                    }
                }

                PixieeTab.Albums -> AlbumsScreen(
                    gridState = if (showingAllAlbums) allGrid else essentialsGrid,
                    active = activeTab == PixieeTab.Albums && viewerSession == null,
                    onCreateAlbum = { albumRequest = AlbumRequest("Create", emptyList()) },
                    onAlbumAction = { album, action ->
                        albumRequest = AlbumRequest(action, viewModel.photosForAlbum(album.bucketId), album)
                    },
                    albums = allAlbums,
                    tempAlbums = tempAlbums,
                    nowMs = nowMs,
                    searchQuery = searchQuery,
                    columns = albumGridColumns,
                    showingAll = showingAllAlbums,
                    onShowingAllChange = { showingAllAlbums = it },
                    onColumnsChange = viewModel::setAlbumGridColumns,
                    onReorder = viewModel::reorderAlbums,
                    onOpenAlbum = viewModel::openAlbum,
                    onOpenTempAlbum = viewModel::openTempViewAlbum,
                    onRemoveTempAlbum = viewModel::removeTempViewAlbum,
                    resolveTempCover = viewModel::resolveTempAlbumCover,
                    onSetAlbumCover = viewModel::setAlbumCover,
                    onResetAlbumCover = viewModel::resetAlbumCover,
                    onToggleAlbumHidden = viewModel::toggleAlbumHidden,
                    onToggleAlbumEssential = { id ->
                        val current = allAlbums.filter { it.isEssential }.map { it.bucketId }.toSet()
                        viewModel.toggleAlbumEssential(id, current)
                    },
                    onModalVisibleChange = { albumsModalOpen = it },
                    getAlbumPhotos = viewModel::photosForAlbum
                )

                PixieeTab.Trash -> TrashScreen(
                    items = trashedItems,
                    isBusy = isTrashBusy,
                    onPreview = viewModel::setTrashPreview,
                    onRestoreMany = viewModel::restoreItems,
                    onDeleteMany = viewModel::deleteItemsForever,
                    onEmptyTrash = viewModel::emptyTrash,
                    onSelectionActiveChange = { selectionActive = it }
                )
            }
        }

        if (!isViewerLocked) {
            FloatingTopPillBar(
                title = topTitle,
                subtitle = topSubtitle,
                isSearching = isSearching,
                searchQuery = searchQuery,
                showBack = (shownTab == PixieeTab.Gallery && selectedAlbumId != null) ||
                        (shownTab == PixieeTab.Albums && showingAllAlbums),
                onBack = {
                    if (shownTab == PixieeTab.Albums && showingAllAlbums) {
                        showingAllAlbums = false
                    } else {
                        viewModel.clearAlbumFilter()
                    }
                },
                onToggleSearch = { viewModel.setSearching(!isSearching) },
                onSearchChange = viewModel::updateSearchQuery,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }

        AnimatedVisibility(
            visible = !isViewerLocked && !(activeTab == PixieeTab.Albums && albumsModalOpen),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (viewerSession == null) {
                    FloatingUndoPill(
                        visible = undoBanner != null,
                        label = undoBanner?.let {
                            if (it.stackSize > 1) "${it.stackSize} queued for Trash" else "Moved to Trash"
                        } ?: "Moved to Trash",
                        onReview = viewModel::openPendingSheet,
                        onUndo = viewModel::undoLastTrash,
                        onMoveToTrash = viewModel::flushPendingQueueToTrash,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }
                FloatingBottomNavPill(
                    activeTab = shownTab,
                    trashCount = trashedItems.size,
                    onVoidSpace = onVoidSpace,
                    onSelectTab = viewModel::selectTab
                )
            }
        }

        AnimatedVisibility(
            visible = viewerSession != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            val session = viewerSession
            if (session != null) {
                val lockKey = session.lock is ViewerLock.Locked
                val lockPhotoKey = if (lockKey) session.items.firstOrNull()?.id else null
                key(lockKey, lockPhotoKey, session.sessionEnded) {
                    ViewerScreen(
                        session = session,
                        nowMs = nowMs,
                        undoBanner = undoBanner,
                        lastTrashedPhoto = pendingQueue.lastOrNull()?.takeIf {
                            selectedAlbumId == null || it.bucketId == selectedAlbumId
                        },
                        statusPill = statusPill,
                        onTrash = viewModel::trashPhotoFromViewer,
                        onOcclude = { onOcclude(listOf(it)) },
                        onSwipeDownRestore = viewModel::swipeDownRestore,
                        onReviewPending = viewModel::openPendingSheet,
                        onUndo = viewModel::undoLastTrash,
                        onMoveToTrash = viewModel::flushPendingQueueToTrash,
                        onLockCurrentPhoto = viewModel::lockCurrentViewerPhoto,
                        onRequestUnlock = onRequestUnlock,
                        onDismiss = viewModel::closeViewer
                    )
                }
            }
        }

        val previewItem = trashPreview
        if (viewerSession == null && previewItem != null) {
            TrashPreviewOverlay(
                item = previewItem,
                items = trashedItems,
                onRestore = {
                    viewModel.restoreItems(listOf(it))
                    viewModel.setTrashPreview(null)
                },
                onDeleteForever = {
                    viewModel.deleteForever(it)
                    viewModel.setTrashPreview(null)
                },
                onDismiss = { viewModel.setTrashPreview(null) }
            )
        }

        if (showPendingSheet && pendingQueue.isNotEmpty()) {
            PendingTrashSheet(
                items = pendingQueue,
                onRestoreSelected = viewModel::restorePendingItems,
                onTrashAllNow = viewModel::flushPendingQueueToTrash,
                onDismiss = viewModel::closePendingSheet
            )
        }
    }
}

@Composable
private fun PermissionScreen(
    hasPhotoPermission: Boolean,
    hasAllFilesAccess: Boolean,
    onGrantPhoto: () -> Unit,
    onGrantAllFiles: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PixieeColors.Black)
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "Pixiee",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = PixieeColors.PureWhite
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (!hasPhotoPermission) {
                    "Allow photo access to browse and organize locally."
                } else {
                    "Allow file management once so swiping to Trash works instantly without repeated prompts."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = PixieeColors.Muted,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(26.dp))
                    .background(PixieeColors.PureWhite)
                    .clickable(onClick = if (!hasPhotoPermission) onGrantPhoto else onGrantAllFiles)
                    .padding(horizontal = 28.dp, vertical = 14.dp)
            ) {
                Text(
                    text = if (!hasPhotoPermission) "Allow Photo Access" else "Enable Instant Trash",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = PixieeColors.Black
                )
            }
        }
    }
}
