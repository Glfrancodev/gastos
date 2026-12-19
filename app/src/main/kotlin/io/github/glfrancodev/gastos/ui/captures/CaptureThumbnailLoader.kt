package io.github.glfrancodev.gastos.ui.captures

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import io.github.glfrancodev.gastos.data.FileKind
import io.github.glfrancodev.gastos.data.FileStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Decodes downsampled thumbnails of saved capture screenshots off the main thread.
 */
interface CaptureThumbnailLoader {
    suspend fun loadThumbnail(fileName: String, maxWidthPx: Int, maxHeightPx: Int): Bitmap?
}

/**
 * Loads screenshot thumbnails from [FileStore] on [ioDispatcher] using two-pass `BitmapFactory`
 * decoding (`inJustDecodeBounds` + `inSampleSize`) so full screenshots are never loaded into RAM.
 */
class FileStoreThumbnailLoader(
    private val fileStore: FileStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    maxCachedEntries: Int = DEFAULT_CACHE_SIZE
) : CaptureThumbnailLoader {
    private val cache = LruCache<String, Bitmap>(maxCachedEntries)

    override suspend fun loadThumbnail(fileName: String, maxWidthPx: Int, maxHeightPx: Int): Bitmap? {
        if (maxWidthPx <= 0 || maxHeightPx <= 0) return null
        val cacheKey = "$fileName@${maxWidthPx}x$maxHeightPx"
        cache.get(cacheKey)?.let { return it }

        val decoded =
            withContext(ioDispatcher) {
                val file =
                    try {
                        fileStore.resolve(FileKind.SCREENSHOT, fileName)
                    } catch (_: IllegalArgumentException) {
                        return@withContext null
                    }
                if (!file.isFile) return@withContext null
                decodeSampledBitmap(file.absolutePath, maxWidthPx, maxHeightPx)
            }
        if (decoded != null) {
            cache.put(cacheKey, decoded)
        }
        return decoded
    }

    private fun decodeSampledBitmap(path: String, reqWidth: Int, reqHeight: Int): Bitmap? {
        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, boundsOptions)
        val rawWidth = boundsOptions.outWidth
        val rawHeight = boundsOptions.outHeight
        if (rawWidth <= 0 || rawHeight <= 0) return null

        val decodeOptions =
            BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(rawWidth, rawHeight, reqWidth, reqHeight)
            }
        return BitmapFactory.decodeFile(path, decodeOptions)
    }

    companion object {
        private const val DEFAULT_CACHE_SIZE = 24
    }
}

/**
 * Computes the largest power-of-two `inSampleSize` that keeps both decoded dimensions at or above
 * [reqWidth] and [reqHeight].
 */
internal fun calculateInSampleSize(rawWidth: Int, rawHeight: Int, reqWidth: Int, reqHeight: Int): Int {
    val validSource = rawWidth > 0 && rawHeight > 0
    val validTarget = reqWidth > 0 && reqHeight > 0
    if (!validSource || !validTarget) return 1
    var sampleSize = 1
    if (rawHeight > reqHeight || rawWidth > reqWidth) {
        val halfHeight = rawHeight / 2
        val halfWidth = rawWidth / 2
        while (halfHeight / sampleSize >= reqHeight && halfWidth / sampleSize >= reqWidth) {
            sampleSize *= 2
        }
    }
    return sampleSize
}
