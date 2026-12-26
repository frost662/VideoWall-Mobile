package com.frost662.videowall

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.provider.OpenableColumns
import android.util.LruCache
import android.widget.ImageView
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors

/** Copies videos into app storage so the wallpaper keeps working if the original is deleted. */
object LibraryFiles {

    private val executor = Executors.newFixedThreadPool(2)

    fun background(task: () -> Unit) {
        executor.execute { task() }
    }

    private val memoryThumbs = LruCache<String, Bitmap>(60)

    /** Shows a video's preview in [view], loading it in the background if needed. */
    fun loadThumbInto(context: Context, item: VideoItem, view: ImageView, main: Handler) {
        view.tag = item.id
        val cached = memoryThumbs.get(item.id)
        if (cached != null) {
            view.setImageBitmap(cached)
            return
        }
        view.setImageBitmap(null)
        val app = context.applicationContext
        background {
            val bmp = thumbnail(app, item)
            main.post {
                if (bmp != null) memoryThumbs.put(item.id, bmp)
                if (bmp != null && view.tag == item.id) view.setImageBitmap(bmp)
            }
        }
    }

    fun videoDir(context: Context): File = File(context.filesDir, "videos").apply { mkdirs() }

    private fun thumbDir(context: Context): File = File(context.filesDir, "thumbs").apply { mkdirs() }

    /** Copies a picked video into app storage. Call from a background thread. */
    fun importUri(context: Context, uri: Uri): VideoItem? {
        val id = UUID.randomUUID().toString()
        val name = displayName(context, uri)
        val dest = File(videoDir(context), "$id.video")
        return try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("Cannot open $uri")
            input.use { src ->
                dest.outputStream().use { out -> src.copyTo(out) }
            }
            val item = VideoItem(id, name, dest.absolutePath, dest.length(), 0L)
            item.copy(durationMs = durationMs(context, item))
        } catch (e: Exception) {
            dest.delete()
            null
        }
    }

    fun durationMs(context: Context, item: VideoItem): Long =
        withRetriever(context, item) { r ->
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } ?: 0L

    /** Returns a small cached preview frame. Call from a background thread. */
    fun thumbnail(context: Context, item: VideoItem): Bitmap? {
        val file = File(thumbDir(context), "${item.id}.jpg")
        if (file.exists()) {
            val cached = BitmapFactory.decodeFile(file.absolutePath)
            if (cached != null) return cached
        }
        val frame: Bitmap = withRetriever(context, item) { r ->
            val at = if (item.durationMs > 2000L) 1_000_000L else 0L
            r.getFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } ?: return null
        val scaled = scaleDown(frame, 320)
        try {
            file.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        } catch (e: Exception) {
            // Preview is optional; it will be regenerated next time.
        }
        return scaled
    }

    fun delete(context: Context, item: VideoItem) {
        if (item.isCached) File(item.path).delete()
        File(thumbDir(context), "${item.id}.jpg").delete()
    }

    fun formatSize(bytes: Long): String = when {
        bytes >= 1_000_000_000L -> String.format("%.1f GB", bytes / 1e9)
        bytes >= 1_000_000L -> String.format("%.1f MB", bytes / 1e6)
        bytes >= 1_000L -> String.format("%.0f KB", bytes / 1e3)
        else -> "$bytes B"
    }

    fun formatDuration(ms: Long): String {
        val total = ms / 1000
        return String.format("%d:%02d", total / 60, total % 60)
    }

    private fun scaleDown(src: Bitmap, maxWidth: Int): Bitmap {
        if (src.width <= maxWidth) return src
        val height = (src.height * maxWidth.toFloat() / src.width).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, maxWidth, height, true)
    }

    private fun <T> withRetriever(context: Context, item: VideoItem, block: (MediaMetadataRetriever) -> T): T? {
        val retriever = MediaMetadataRetriever()
        return try {
            if (item.isCached) {
                retriever.setDataSource(item.path)
            } else {
                retriever.setDataSource(context, Uri.parse(item.path))
            }
            block(retriever)
        } catch (e: Exception) {
            null
        } finally {
            retriever.release()
        }
    }

    private fun displayName(context: Context, uri: Uri): String {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val name = cursor.getString(0)
                        if (!name.isNullOrBlank()) return name
                    }
                }
        } catch (e: Exception) {
            // Fall back to the URI below.
        }
        return uri.lastPathSegment ?: "Video"
    }
}
