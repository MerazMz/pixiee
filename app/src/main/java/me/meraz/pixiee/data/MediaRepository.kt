package me.meraz.pixiee.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class PhotoItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val dateAddedSec: Long,
    val dateTakenMs: Long,
    val bucketId: Long,
    val bucketName: String,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val localDate: LocalDate,
    val addedDate: LocalDate,
    val dateLabel: String,
    val isSdCard: Boolean = false,
    val isVideo: Boolean = false,
    val durationMs: Long = 0L,
    val folder: AlbumFolder? = null
)

data class AlbumSummary(
    val bucketId: Long,
    val name: String,
    val coverUri: Uri,
    val count: Int,
    val hasInternal: Boolean = true,
    val hasSdCard: Boolean = false,
    val hasCustomCover: Boolean = false,
    val isPinned: Boolean = false,
    val isHidden: Boolean = false,
    val isEssential: Boolean = false,
    val folder: AlbumFolder? = null
)

data class TrashedItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val daysRemaining: Int,
    val isPendingLocal: Boolean = false,
    val bucketName: String? = null,
    val dateTakenMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val sizeBytes: Long = 0L,
    val isVideo: Boolean = false
)

class MediaRepository(context: Context) {

    private val appContext = context.applicationContext
    private val resolver: ContentResolver = appContext.contentResolver

    // Scan context kept between loadPhotos() and loadLeftoverPhotos()
    private class ScanContext(
        val roots: List<Pair<File, Boolean>>,
        val indexedPaths: Set<String>,
        val usedIds: MutableSet<Long>
    )

    @Volatile
    private var lastScanContext: ScanContext? = null

    /** Fast pass: every image MediaStore has indexed, across all storage volumes. */
    suspend fun loadPhotos(): List<PhotoItem> = withContext(Dispatchers.IO) {
        val result = ArrayList<PhotoItem>(2048)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val yesterday = today.minusDays(1)
        val formatter = DateTimeFormatter.ofPattern("MMM d, yyyy")

        val usedIds = HashSet<Long>(4096)
        val indexedPaths = HashSet<String>(4096)
        val scanRoots = ArrayList<Pair<File, Boolean>>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Every mounted external volume: internal primary + SD card / USB, queried in parallel
            val volumes = runCatching { MediaStore.getExternalVolumeNames(appContext) }
                .getOrDefault(setOf(MediaStore.VOLUME_EXTERNAL_PRIMARY))
            val volumeResults = coroutineScope {
                volumes.flatMap { volume ->
                    val isSdCard = volume != MediaStore.VOLUME_EXTERNAL_PRIMARY
                    val volumeRoot = resolveVolumeRoot(volume, isSdCard)
                    if (volumeRoot.exists()) scanRoots.add(volumeRoot to isSdCard)
                    listOf(false, true).map { isVideo ->
                        async(Dispatchers.IO) {
                            val items = ArrayList<PhotoItem>(1024)
                            val paths = HashSet<String>(1024)
                            val ids = HashSet<Long>(1024)
                            val volumeBase = if (isVideo) {
                                MediaStore.Video.Media.getContentUri(volume)
                            } else {
                                MediaStore.Images.Media.getContentUri(volume)
                            }
                            queryVolume(
                                volumeBase = volumeBase,
                                isVideo = isVideo,
                                isSdCard = isSdCard,
                                volumeRoot = volumeRoot,
                                zone = zone, today = today, yesterday = yesterday, formatter = formatter,
                                out = items, indexedPaths = paths, usedIds = ids
                            )
                            Triple(items, paths, ids)
                        }
                    }
                }.awaitAll()
            }
            for ((items, paths, ids) in volumeResults) {
                result.addAll(items)
                indexedPaths.addAll(paths)
                usedIds.addAll(ids)
            }
        } else {
            val primaryRoot = Environment.getExternalStorageDirectory()
            scanRoots.add(primaryRoot to false)
            queryLegacy(
                volumeBase = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                isVideo = false,
                primaryRoot = primaryRoot,
                zone = zone, today = today, yesterday = yesterday, formatter = formatter,
                out = result, indexedPaths = indexedPaths, usedIds = usedIds
            )
            queryLegacy(
                volumeBase = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                isVideo = true,
                primaryRoot = primaryRoot,
                zone = zone, today = today, yesterday = yesterday, formatter = formatter,
                out = result, indexedPaths = indexedPaths, usedIds = usedIds
            )
        }
        lastScanContext = ScanContext(scanRoots, indexedPaths, usedIds)
        result
    }

    /**
     * Slow pass, run in the background: walks every folder on each storage root for
     * images MediaStore did not index (hidden / .nomedia folders, root-level files,
     * freshly copied files). Everything found lands in the single "Other" album.
     */
    suspend fun loadLeftoverPhotos(): List<PhotoItem> = withContext(Dispatchers.IO) {
        if (!canSweepFilesystem()) return@withContext emptyList()
        val ctx = lastScanContext ?: return@withContext emptyList()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val yesterday = today.minusDays(1)
        val formatter = DateTimeFormatter.ofPattern("MMM d, yyyy")
        runCatching {
            sweepLeftovers(ctx.roots, ctx.indexedPaths, ctx.usedIds, zone, today, yesterday, formatter)
        }.getOrDefault(emptyList())
    }

    /**
     * MediaStore reports volume names in lowercase (e.g. "0295-11f5") while the
     * filesystem mounts them uppercase (/storage/0295-11F5), so match ignoring case.
     */
    private fun resolveVolumeRoot(volume: String, isSdCard: Boolean): File {
        if (!isSdCard) return Environment.getExternalStorageDirectory()
        val direct = File("/storage/$volume")
        if (direct.exists()) return direct
        return File("/storage").listFiles()
            ?.firstOrNull { it.isDirectory && it.name.equals(volume, ignoreCase = true) }
            ?: direct
    }

    private fun canSweepFilesystem(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()

    /** API 29+: one query per storage volume, so internal + SD card are both covered. */
    private fun queryVolume(
        volumeBase: Uri,
        isVideo: Boolean,
        isSdCard: Boolean,
        volumeRoot: File,
        zone: ZoneId,
        today: LocalDate,
        yesterday: LocalDate,
        formatter: DateTimeFormatter,
        out: MutableList<PhotoItem>,
        indexedPaths: MutableSet<String>,
        usedIds: MutableSet<Long>
    ) {
        val baseCols = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.BUCKET_ID,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.RELATIVE_PATH
        )
        val projection = if (isVideo) baseCols + MediaStore.Video.Media.DURATION else baseCols
        val cursor = runCatching {
            resolver.query(
                volumeBase,
                projection,
                "${MediaStore.MediaColumns.SIZE} > 0",
                null,
                "${MediaStore.MediaColumns.DATE_ADDED} DESC"
            )
        }.getOrNull() ?: return
        cursor.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val takenCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val bucketIdCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
            val bucketNameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val wCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
            val hCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
            val sizeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val relCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
            val durCol = if (isVideo) c.getColumnIndex(MediaStore.Video.Media.DURATION) else -1
            val rootPath = volumeRoot.absolutePath.trimEnd('/')
            val dateLabelCache = HashMap<LocalDate, String>(128)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val name = c.getString(nameCol) ?: if (isVideo) "Video" else "Image"
                val addedSec = c.getLong(addedCol)
                val takenMs = c.getLong(takenCol)
                val epochMs = if (takenMs > 0L) takenMs else addedSec * 1000L
                val localDate = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
                val addedDate = Instant.ofEpochMilli(addedSec * 1000L).atZone(zone).toLocalDate()
                val rel = c.getString(relCol) ?: ""
                val bucketName = c.getString(bucketNameCol)?.takeIf { it.isNotBlank() } ?: "Other"
                val sizeBytes = c.getLong(sizeCol)
                val w = c.getInt(wCol)
                val h = c.getInt(hCol)
                if (sizeBytes <= 0L || (!isVideo && w <= 0 && h <= 0) || isExcludedMedia(rel, bucketName)) continue
                indexedPaths.add("$rootPath/$rel$name")
                usedIds.add(id)
                val uri = ContentUris.withAppendedId(volumeBase, id)
                val durationMs = if (durCol >= 0) c.getLong(durCol).coerceAtLeast(0L) else 0L
                val dateLabel = dateLabelCache.getOrPut(localDate) {
                    when (localDate) {
                        today -> "Today"
                        yesterday -> "Yesterday"
                        else -> localDate.format(formatter)
                    }
                }
                out.add(
                    PhotoItem(
                        id = id,
                        uri = uri,
                        displayName = name,
                        dateAddedSec = addedSec,
                        dateTakenMs = takenMs,
                        bucketId = c.getLong(bucketIdCol),
                        bucketName = bucketName,
                        width = w,
                        height = h,
                        sizeBytes = sizeBytes,
                        localDate = localDate,
                        addedDate = addedDate,
                        dateLabel = dateLabel,
                        isSdCard = isSdCard,
                        isVideo = isVideo,
                        durationMs = durationMs,
                        folder = rel.takeIf { it.isNotBlank() }?.let {
                            AlbumFolder(MediaStore.getVolumeName(volumeBase), it)
                        }
                    )
                )
            }
        }
    }

    /** API 26-28: single external collection, SD card detected from the file path. */
    private fun queryLegacy(
        volumeBase: Uri,
        isVideo: Boolean,
        primaryRoot: File,
        zone: ZoneId,
        today: LocalDate,
        yesterday: LocalDate,
        formatter: DateTimeFormatter,
        out: MutableList<PhotoItem>,
        indexedPaths: MutableSet<String>,
        usedIds: MutableSet<Long>
    ) {
        val baseCols = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.BUCKET_ID,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATA
        )
        val projection = if (isVideo) baseCols + MediaStore.Video.Media.DURATION else baseCols
        val primaryPath = primaryRoot.absolutePath
        val cursor = runCatching {
            resolver.query(
                volumeBase,
                projection,
                "${MediaStore.MediaColumns.SIZE} > 0",
                null,
                "${MediaStore.MediaColumns.DATE_ADDED} DESC"
            )
        }.getOrNull() ?: return
        cursor.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val takenCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val bucketIdCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
            val bucketNameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val wCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
            val hCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
            val sizeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val dataCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA)
            val durCol = if (isVideo) c.getColumnIndex(MediaStore.Video.Media.DURATION) else -1
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val name = c.getString(nameCol) ?: if (isVideo) "Video" else "Image"
                val addedSec = c.getLong(addedCol)
                val takenMs = c.getLong(takenCol)
                val epochMs = if (takenMs > 0L) takenMs else addedSec * 1000L
                val localDate = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
                val addedDate = Instant.ofEpochMilli(addedSec * 1000L).atZone(zone).toLocalDate()
                val dataPath = c.getString(dataCol)
                val bucketName = c.getString(bucketNameCol)?.takeIf { it.isNotBlank() } ?: "Other"
                val sizeBytes = c.getLong(sizeCol)
                val w = c.getInt(wCol)
                val h = c.getInt(hCol)
                if (sizeBytes <= 0L || (!isVideo && w <= 0 && h <= 0) || isExcludedMedia(dataPath, bucketName)) continue
                if (dataPath != null) indexedPaths.add(dataPath)
                usedIds.add(id)
                val uri = ContentUris.withAppendedId(volumeBase, id)
                val durationMs = if (durCol >= 0) c.getLong(durCol).coerceAtLeast(0L) else 0L
                out.add(
                    PhotoItem(
                        id = id,
                        uri = uri,
                        displayName = name,
                        dateAddedSec = addedSec,
                        dateTakenMs = takenMs,
                        bucketId = c.getLong(bucketIdCol),
                        bucketName = bucketName,
                        width = w,
                        height = h,
                        sizeBytes = sizeBytes,
                        localDate = localDate,
                        addedDate = addedDate,
                        dateLabel = when (localDate) {
                            today -> "Today"
                            yesterday -> "Yesterday"
                            else -> localDate.format(formatter)
                        },
                        isSdCard = dataPath != null && !dataPath.startsWith(primaryPath),
                        isVideo = isVideo,
                        durationMs = durationMs
                    )
                )
            }
        }
    }

    /**
     * Walks every folder on each storage root looking for image files that MediaStore
     * did not index. Everything found is collected into the single "Other" album.
     */
    private fun sweepLeftovers(
        roots: List<Pair<File, Boolean>>,
        indexedPaths: Set<String>,
        usedIds: MutableSet<Long>,
        zone: ZoneId,
        today: LocalDate,
        yesterday: LocalDate,
        formatter: DateTimeFormatter
    ): List<PhotoItem> {
        val leftovers = ArrayList<PhotoItem>()
        val stack = ArrayDeque<Pair<File, Boolean>>()
        for ((root, _) in roots) {
            if (root.isDirectory && root.canRead()) stack.addLast(root to false)
        }
        while (stack.isNotEmpty()) {
            val (dir, inHiddenDir) = stack.removeLast()
            val children = try { dir.listFiles() } catch (_: Exception) { null } ?: continue
            for (child in children) {
                val name = child.name
                if (child.isDirectory) {
                    val childHidden = inHiddenDir || name.startsWith(".")
                    when {
                        // App-private media (e.g. Telegram's Telegram Images/Video) lives
                        // under Android/data and Android/media — real media, so look inside.
                        name == "Android" -> {
                            for (sub in listOf("data", "media")) {
                                val subDir = File(child, sub)
                                if (subDir.isDirectory) stack.addLast(subDir to childHidden)
                            }
                        }
                        name in SKIP_DIRS || isExcludedFolderName(name) -> Unit
                        else -> {
                            val isSymlink = runCatching { Files.isSymbolicLink(child.toPath()) }.getOrDefault(false)
                            if (!isSymlink) stack.addLast(child to childHidden)
                        }
                    }
                } else {
                    if (name.startsWith(".trashed-") || name.startsWith(".pending-")) continue
                    val ext = name.substringAfterLast('.', "").lowercase()
                    val isVideo = ext in VIDEO_EXTENSIONS
                    if (!isVideo && ext !in IMAGE_EXTENSIONS) continue
                    // Skip un-downloaded/ephemeral media in hidden dot-folders (e.g. WhatsApp .Statuses) or zero-byte files.
                    if (inHiddenDir || name.startsWith(".") || child.length() <= 0L) continue
                    val path = child.absolutePath
                    if (path in indexedPaths) continue
                    val isSdCard = roots.any { (root, sd) ->
                        sd && path.startsWith(root.absolutePath.trimEnd('/') + "/")
                    }
                    val modifiedMs = child.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
                    val modifiedSec = modifiedMs / 1000L
                    val localDate = Instant.ofEpochMilli(modifiedMs).atZone(zone).toLocalDate()
                    // A readable, non-hidden folder keeps its own album name
                    // (e.g. "Telegram Images"); hidden leftovers (dot folders like
                    // .status, .Statuses, .seprivate) land in "Other" collectively.
                    val folderName = child.parentFile?.name ?: "Other"
                    val albumName = if (folderName.isNotBlank() && !folderName.startsWith(".")) {
                        folderName
                    } else {
                        "Other"
                    }
                    val albumId = if (albumName == "Other") {
                        OTHER_BUCKET_ID
                    } else {
                        SYNTH_BUCKET_BASE + (albumName.hashCode().toLong() and 0x7fffffffL)
                    }
                    var id = -(abs(path.hashCode().toLong()) + 1L)
                    while (id in usedIds) id -= 1L
                    usedIds.add(id)
                    leftovers.add(
                        PhotoItem(
                            id = id,
                            uri = Uri.fromFile(child),
                            displayName = name,
                            dateAddedSec = modifiedSec,
                            dateTakenMs = 0L,
                            bucketId = albumId,
                            bucketName = albumName,
                            width = 0,
                            height = 0,
                            sizeBytes = child.length(),
                            localDate = localDate,
                            addedDate = localDate,
                            dateLabel = when (localDate) {
                                today -> "Today"
                                yesterday -> "Yesterday"
                                else -> localDate.format(formatter)
                            },
                            isSdCard = isSdCard,
                            isVideo = isVideo
                        )
                    )
                }
            }
        }
        runCatching {
            leftovers.groupBy { it.bucketName }.forEach { (n, l) ->
            }
        }
        return leftovers
    }

    private fun primaryRootPath(): String = Environment.getExternalStorageDirectory().absolutePath

    suspend fun loadSystemTrashedPhotos(): List<TrashedItem> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@withContext emptyList()
        val result = ArrayList<Pair<Long, TrashedItem>>()
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_EXPIRES,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.VOLUME_NAME
        )
        val args = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
            putStringArray(
                ContentResolver.QUERY_ARG_SORT_COLUMNS,
                arrayOf(MediaStore.MediaColumns.DATE_EXPIRES, MediaStore.MediaColumns.DATE_MODIFIED)
            )
            putInt(
                ContentResolver.QUERY_ARG_SORT_DIRECTION,
                ContentResolver.QUERY_SORT_DIRECTION_DESCENDING
            )
        }
        val nowSec = TimeUnit.MILLISECONDS.toSeconds(System.currentTimeMillis())
        val collections = listOf(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI to true,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI to false
        )
        for ((collectionUri, isVideo) in collections) {
            val cursor = runCatching {
                resolver.query(collectionUri, projection, args, null)
            }.getOrNull() ?: continue
            cursor.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val expCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_EXPIRES)
                val modCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                val takenCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
                val bucketCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                val wCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
                val hCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val volumeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.VOLUME_NAME)
                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    val name = c.getString(nameCol) ?: if (isVideo) "Video" else "Photo"
                    val expSec = c.getLong(expCol)
                    val modSec = c.getLong(modCol)
                    val days = if (expSec > nowSec) {
                        TimeUnit.SECONDS.toDays(expSec - nowSec).toInt().coerceIn(1, 30)
                    } else 30
                    val takenMs = c.getLong(takenCol)
                    // The generic "external" URI resolves to internal storage on update, so restoring
                    // an SD card item through it fails as a move between volumes.
                    val volume = c.getString(volumeCol) ?: MediaStore.VOLUME_EXTERNAL_PRIMARY
                    val uri = ContentUris.withAppendedId(
                        if (isVideo) MediaStore.Video.Media.getContentUri(volume)
                        else MediaStore.Images.Media.getContentUri(volume),
                        id
                    )
                    val sortKey = if (expSec > 0L) expSec else modSec
                    result.add(
                        sortKey to TrashedItem(
                            id = id,
                            uri = uri,
                            displayName = name,
                            daysRemaining = days,
                            bucketName = c.getString(bucketCol),
                            dateTakenMs = takenMs,
                            width = c.getInt(wCol),
                            height = c.getInt(hCol),
                            sizeBytes = c.getLong(sizeCol),
                            isVideo = isVideo
                        )
                    )
                }
            }
        }
        result.sortedByDescending { it.first }.map { it.second }
    }

    fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

    suspend fun trashDirectly(uris: List<Uri>): Boolean = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !Environment.isExternalStorageManager()) {
            return@withContext false
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.IS_TRASHED, 1)
        }
        try {
            uris.forEach { uri ->
                if (uri.scheme == "file") {
                    // Not indexed by MediaStore (leftover in a hidden folder): remove directly
                    val ok = uri.path?.let { File(it).delete() } ?: false
                    if (!ok) return@withContext false
                } else {
                    resolver.update(uri, values, null, null)
                }
            }
            true
        } catch (_: Exception) {
            // Includes volume-change errors for items on SD cards — falls back to the system dialog
            false
        }
    }

    suspend fun restoreDirectly(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        if (uri.scheme == "file") return@withContext false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !Environment.isExternalStorageManager()) {
            return@withContext false
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.IS_TRASHED, 0)
        }
        try {
            resolver.update(uri, values, null, null) > 0
        } catch (_: Exception) {
            false
        }
    }

    suspend fun deleteDirectly(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            return@withContext false
        }
        try {
            if (uri.scheme == "file") {
                uri.path?.let { File(it).delete() } ?: false
            } else {
                resolver.delete(uri, null, null) > 0
            }
        } catch (_: Exception) {
            false
        }
    }

    fun buildTrashIntentSender(uris: List<Uri>): IntentSender? {
        val contentUris = uris.filter { it.scheme == "content" }
        if (contentUris.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return MediaStore.createTrashRequest(resolver, contentUris, true).intentSender
    }

    fun buildRestoreIntentSender(uris: List<Uri>): IntentSender? {
        val contentUris = uris.filter { it.scheme == "content" }
        if (contentUris.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return MediaStore.createTrashRequest(resolver, contentUris, false).intentSender
    }

    fun buildDeleteIntentSender(uris: List<Uri>): IntentSender? {
        val contentUris = uris.filter { it.scheme == "content" }
        if (contentUris.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return MediaStore.createDeleteRequest(resolver, contentUris).intentSender
    }

    companion object {
        /** Synthetic bucket that collects every image MediaStore did not index. */
        val OTHER_BUCKET_ID: Long = Long.MIN_VALUE
        private val IMAGE_EXTENSIONS = setOf(
            "jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp", "avif"
        )
        private val VIDEO_EXTENSIONS = setOf(
            "mp4", "mkv", "webm", "3gp", "mov", "avi", "m4v"
        )
        private val SKIP_DIRS = setOf(
            "lost+found", "LOST.DIR", "System Volume Information", "obb",
            "\$RECYCLE.BIN", ".thumbnails", ".Trash", ".Trash-1000",
            // app junk inside Android/data & Android/media
            "cache", "code_cache", "no_backup", "shared_prefs", "databases", "lib"
        )
        private const val SYNTH_BUCKET_BASE = Long.MIN_VALUE + 1L

        private fun isExcludedFolderName(name: String): Boolean =
            name.equals("WhatsApp Stickers", ignoreCase = true) ||
                name.equals("Telegram Stickers", ignoreCase = true)

        private fun isExcludedMedia(pathOrRel: String?, bucketName: String): Boolean {
            if (isExcludedFolderName(bucketName)) return true
            if (pathOrRel.isNullOrEmpty()) return false
            return pathOrRel.startsWith(".") ||
                pathOrRel.contains("/.") ||
                pathOrRel.contains("WhatsApp Stickers", ignoreCase = true) ||
                pathOrRel.contains("Telegram Stickers", ignoreCase = true)
        }
    }
}
