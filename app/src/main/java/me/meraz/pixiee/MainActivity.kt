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
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInSine
import androidx.compose.animation.core.EaseOutSine
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import me.meraz.pixiee.ui.screens.AlbumRequest
import me.meraz.pixiee.ui.screens.AlbumDialogs
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.util.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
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
    private var trashUnlocked by mutableStateOf(false)
    private var paused by mutableStateOf(false)

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                voidOpen = false
                trashUnlocked = false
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

        val permissions = requiredMediaPermissions()

        val initiallyGranted = permissions.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
        viewModel.setPermissionGranted(initiallyGranted)

        setContent {
            PixieeTheme {
                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { grants ->
                    viewModel.setPermissionGranted(grants.values.any { it })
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

                var trashPromptPending by remember { mutableStateOf(false) }
                val trashUnlockLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    trashPromptPending = false
                    if (result.resultCode == RESULT_OK) {
                        trashUnlocked = true
                    }
                }

                val requestTrashUnlock: () -> Unit = {
                    if (!trashUnlocked && !trashPromptPending) {
                        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                        @Suppress("DEPRECATION")
                        val intent = if (km != null && km.isDeviceSecure) {
                            km.createConfirmDeviceCredentialIntent(
                                "Trash",
                                "Verify to open Trash"
                            )
                        } else null
                        if (intent != null) {
                            trashPromptPending = true
                            trashUnlockLauncher.launch(intent)
                        } else {
                            trashUnlocked = true
                        }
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
                        permissionLauncher.launch(permissions)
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
                    trashUnlocked = trashUnlocked,
                    onRequestTrashUnlock = requestTrashUnlock,
                    onLockTrash = { trashUnlocked = false },
                    onVoidSpace = { challenge(emptyList()) },
                    onOcclude = { if (!guest && it.isNotEmpty()) confirm = it },
                    onRequestUnlock = requestUnlock,
                    onRequestPermission = { permissionLauncher.launch(permissions) },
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
        val granted = requiredMediaPermissions().all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
        if (granted) viewModel.setPermissionGranted(true)
    }

    private fun requiredMediaPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    override fun onPause() {
        paused = true
        voidOpen = false
        trashUnlocked = false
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
    trashUnlocked: Boolean,
    onRequestTrashUnlock: () -> Unit,
    onLockTrash: () -> Unit,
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
    var trashTargetCenter by remember { mutableStateOf<Offset?>(null) }
    var flyingTrash by remember { mutableStateOf<List<Pair<PhotoItem, Rect>>>(emptyList()) }
    var resolveTileBounds by remember { mutableStateOf<(Long) -> Rect?>({ null }) }
    var currentViewerItemId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(activeTab, selectedAlbumId) {
        if (activeTab != PixieeTab.Albums) {
            albumsModalOpen = false
        }
        if (activeTab == PixieeTab.Trash) {
            if (!trashUnlocked) onRequestTrashUnlock()
        } else {
            onLockTrash()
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
            beyondViewportPageCount = 2,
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
                            showAlbumStrip = false,
                            sortMode = sortMode,
                            onSortModeChange = viewModel::setSortMode,
                            columns = gridColumns,
                            onColumnsChange = viewModel::setGridColumns,
                            onTrashSelected = { targetsWithBounds ->
                                viewModel.trashItems(targetsWithBounds.map { it.first })
                                flyingTrash = targetsWithBounds
                                    .mapNotNull { (item, rect) -> rect?.let { item to it } }
                                    .take(12)
                            },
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
                            onPhotoClick = { idx, bounds ->
                                viewModel.openViewer(photos, idx, currentAlbumName ?: "Pixiee", bounds)
                            },
                            onRegisterBoundsResolver = { resolver ->
                                resolveTileBounds = resolver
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

                PixieeTab.Trash -> if (trashUnlocked) {
                    TrashScreen(
                        items = trashedItems,
                        isBusy = isTrashBusy,
                        onPreview = viewModel::setTrashPreview,
                        onRestoreMany = viewModel::restoreItems,
                        onDeleteMany = viewModel::deleteItemsForever,
                        onEmptyTrash = viewModel::emptyTrash,
                        onSelectionActiveChange = { selectionActive = it }
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(PixieeColors.Black)
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Trash is locked",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = PixieeColors.PureWhite
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Verify your screen lock to view deleted items.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = PixieeColors.Muted,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(20.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(26.dp))
                                    .background(PixieeColors.PureWhite)
                                    .clickable(onClick = onRequestTrashUnlock)
                                    .padding(horizontal = 24.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = "Unlock Trash",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = PixieeColors.Black
                                )
                            }
                        }
                    }
                }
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
                    onSelectTab = viewModel::selectTab,
                    onTrashTargetPositioned = { trashTargetCenter = it }
                )
            }
        }

        AnimatedVisibility(
            visible = viewerSession != null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(170))
        ) {
            val session = viewerSession
            if (session != null) {
                val origin = session.originBounds
                val scope = rememberCoroutineScope()
                val openProgress = remember(origin) {
                    Animatable(if (origin != null) 0f else 1f)
                }
                var isClosing by remember(session) { mutableStateOf(false) }
                var closeBounds by remember(session) { mutableStateOf<Rect?>(null) }
                val activeBounds = if (isClosing) closeBounds else origin

                LaunchedEffect(origin) {
                    if (origin != null && openProgress.value < 1f) {
                        openProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                                visibilityThreshold = 0.0005f
                            )
                        )
                    }
                }
                val handleDismiss: () -> Unit = {
                    val resolvedTarget = currentViewerItemId?.let { resolveTileBounds(it) } ?: origin
                    if (resolvedTarget != null && !isClosing) {
                        closeBounds = resolvedTarget
                        isClosing = true
                        scope.launch {
                            openProgress.animateTo(
                                targetValue = 0f,
                                animationSpec = tween(
                                    durationMillis = 260,
                                    easing = FastOutSlowInEasing
                                )
                            )
                            viewModel.closeViewer()
                        }
                    } else if (!isClosing) {
                        viewModel.closeViewer()
                    }
                }
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                    val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                    val p = openProgress.value.coerceIn(0f, 1f)
                    val startScale = if (activeBounds != null) {
                        (activeBounds.width / containerW).coerceIn(0.12f, 1f)
                    } else 1f
                    val startTx = if (activeBounds != null) activeBounds.center.x - containerW / 2f else 0f
                    val startTy = if (activeBounds != null) activeBounds.center.y - containerH / 2f else 0f
                    val cornerDp = lerp(22f, 0f, p).coerceAtLeast(0f).dp

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val s = lerp(startScale, 1f, p)
                                scaleX = s
                                scaleY = s
                                translationX = lerp(startTx, 0f, p)
                                translationY = lerp(startTy, 0f, p)
                            }
                            .clip(RoundedCornerShape(cornerDp))
                    ) {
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
                                onCurrentItemChanged = { currentViewerItemId = it },
                                onDismiss = handleDismiss
                            )
                        }
                    }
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

        val targetCenter = trashTargetCenter
        if (flyingTrash.isNotEmpty() && targetCenter != null) {
            FlyingTrashOverlay(
                items = flyingTrash,
                targetCenter = targetCenter,
                onFinished = { flyingTrash = emptyList() }
            )
        }
    }
}

@Composable
private fun FlyingTrashOverlay(
    items: List<Pair<PhotoItem, Rect>>,
    targetCenter: Offset,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val jumpHeightPx = with(density) { 58.dp.toPx() }
    val progress = remember(items) { Animatable(0f) }

    LaunchedEffect(items) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 640, easing = FastOutSlowInEasing)
        )
        onFinished()
    }

    // Two-phase physical toss:
    // 0.0..0.36: smooth jump upward off the grid (EaseOutSine)
    // 0.36..1.0: smooth gravity-accelerated fall right into the Trash pill (EaseInSine)
    val p = progress.value.coerceIn(0f, 1f)
    val jumpSplit = 0.36f
    Box(modifier = Modifier.fillMaxSize()) {
        items.forEachIndexed { index, (item, startRect) ->
            val sizePx = startRect.width.coerceAtLeast(1f)
            val sizeDp = with(density) { sizePx.toDp() }
            val apexX = lerp(startRect.center.x, targetCenter.x, 0.22f)
            val apexY = startRect.center.y - jumpHeightPx

            val cx: Float
            val cy: Float
            val scale: Float
            val rot: Float
            if (p <= jumpSplit) {
                val t = EaseOutSine.transform(p / jumpSplit)
                cx = lerp(startRect.center.x, apexX, t)
                cy = lerp(startRect.center.y, apexY, t)
                scale = lerp(1f, 1.08f, t)
                rot = lerp(0f, if (index % 2 == 0) -6f else 6f, t)
            } else {
                val fallT = (p - jumpSplit) / (1f - jumpSplit)
                val easedFallX = FastOutSlowInEasing.transform(fallT)
                val easedFallY = EaseInSine.transform(fallT)
                cx = lerp(apexX, targetCenter.x, easedFallX)
                cy = lerp(apexY, targetCenter.y, easedFallY)
                scale = lerp(1.08f, 0.16f, easedFallX)
                rot = lerp(if (index % 2 == 0) -6f else 6f, 0f, easedFallX)
            }
            val alpha = if (p < 0.92f) 1f else lerp(1f, 0f, (p - 0.92f) / 0.08f)

            val request = remember(item.id) {
                ImageRequest.Builder(context)
                    .data(item.uri)
                    .memoryCacheKey("thumb_${item.id}")
                    .setParameter("pixiee_thumb", true)
                    .size(256)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (cx - sizePx / 2f).roundToInt(),
                            (cy - sizePx / 2f).roundToInt()
                        )
                    }
                    .size(sizeDp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        rotationZ = rot
                        this.alpha = alpha
                    }
                    .clip(RoundedCornerShape(16.dp))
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
