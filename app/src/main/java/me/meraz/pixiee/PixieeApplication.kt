package me.meraz.pixiee

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.util.Size
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.DataSource
import coil.decode.ExifOrientationPolicy
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.memory.MemoryCache
import coil.request.Options
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.suspendCancellableCoroutine
import me.meraz.pixiee.data.PhotoRotations
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * App-wide Coil image pipeline.
 *
 * Grid thumbnails use Android's MediaStore thumbnail cache (`loadThumbnail`)
 * with zero extra bitmap copying and bounded parallelism so fast scrolling
 * never starves the UI thread or triggers NativeAlloc GC storms.
 */
class PixieeApplication : Application(), ImageLoaderFactory {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            // Coil otherwise ignores PNG orientation on a fresh decode.
            .bitmapFactoryExifOrientationPolicy(ExifOrientationPolicy.RESPECT_ALL)
            .components {
                add(MediaThumbnailFetcher.Factory(this@PixieeApplication))
                add(VideoFrameDecoder.Factory())
            }
            // Prevent dozens of simultaneous Binder IPC thumbnail loads from choking
            // the CPU and MediaProvider during fast flings.
            .fetcherDispatcher(Dispatchers.IO.limitedParallelism(6))
            .decoderDispatcher(Dispatchers.Default.limitedParallelism(4))
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.22)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "image_cache"))
                    .maxSizeBytes(128L * 1024 * 1024)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(false)
            .build()
    }
}

private class MediaThumbnailFetcher(
    private val context: Context,
    private val uri: Uri,
    private val options: Options
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val signal = CancellationSignal()
        val raw = try {
            suspendCancellableCoroutine<Bitmap> { cont ->
                cont.invokeOnCancellation { signal.cancel() }
                try {
                    cont.resume(context.contentResolver.loadThumbnail(uri, Size(256, 256), signal))
                } catch (t: Throwable) {
                    cont.resumeWithException(t)
                }
            }
        } catch (_: Throwable) {
            // Fall back to Coil's standard ContentUriFetcher if loadThumbnail fails for this URI
            return null
        }

        // Return the thumbnail directly when it is already small enough — avoiding
        // a per-thumbnail pixel copy that doubled native heap churn and GC pauses.
        val bmp = if (
            raw.config != Bitmap.Config.HARDWARE &&
            (raw.width > 384 || raw.height > 384)
        ) {
            val scale = 256f / maxOf(raw.width, raw.height).toFloat()
            val targetW = (raw.width * scale).toInt().coerceAtLeast(1)
            val targetH = (raw.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(raw, targetW, targetH, true).also {
                if (it !== raw) raw.recycle()
            }
        } else {
            raw
        }

        return DrawableResult(
            drawable = BitmapDrawable(options.context.resources, bmp),
            // Not "sampled": Coil refuses to reuse a sampled image that is even slightly smaller than
            // requested, and Android's thumbnails usually are, so every tile reloaded on each pass.
            isSampled = false,
            dataSource = DataSource.DISK
        )
    }

    class Factory(private val context: Context) : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
            if (data.scheme != "content") return null
            if (options.parameters.value<Boolean>("pixiee_thumb") != true) return null
            if (PhotoRotations.version(data) != 0) return null
            return MediaThumbnailFetcher(context, data, options)
        }
    }
}
