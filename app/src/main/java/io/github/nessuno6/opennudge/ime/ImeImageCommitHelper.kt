package io.github.nessuno6.opennudge.ime

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale

/**
 * Resolves, materializes, and MIME-negotiates images into OpenNudge's own [FileProvider]
 * (`${packageName}.fileprovider`) so `InputConnectionCompat.commitContent()` and fallback
 * clipboard paste work reliably across all apps without passing raw third-party/MediaStore URIs.
 */
object ImeImageCommitHelper {

    const val CLIP_IMAGES_DIR = "clip_images"
    const val SHARED_PHOTOS_DIR = "shared_photos"
    const val MAX_IMAGE_BYTES = 20L * 1024L * 1024L
    private const val MAX_SHARED_PHOTO_CACHE_FILES = 12
    private const val MAX_TRANSCODE_DIMENSION_PX = 2048

    sealed class MimeDecision {
        /** Source MIME is directly accepted by the target editor (exact match or wildcard). */
        data class KeepOriginal(val mimeType: String) : MimeDecision()

        /** Target editor only accepts specific image subtypes; transcode to [targetMime]. */
        data class Transcode(val targetMime: String) : MimeDecision()

        /** Target editor did not advertise any accepted image MIME types (fallback paste path). */
        data class FallbackOnly(val mimeType: String) : MimeDecision()
    }

    data class PreparedImage(
        val file: File,
        val shareUri: Uri,
        val mimeType: String,
        val displayName: String,
        val useCommitContent: Boolean,
    )

    fun fileProviderAuthority(packageName: String): String = "$packageName.fileprovider"

    fun normalizeImageMime(rawMime: String?): String {
        val clean = rawMime?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when {
            clean == "image/jpg" -> "image/jpeg"
            clean.startsWith("image/") && clean != "image/*" -> clean
            else -> "image/png"
        }
    }

    fun extensionForMime(mimeType: String): String = when (normalizeImageMime(mimeType)) {
        "image/jpeg" -> "jpg"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        else -> "png"
    }

    /**
     * Negotiates the best image MIME type against `EditorInfoCompat.getContentMimeTypes(editorInfo)`.
     */
    fun negotiateTargetMime(
        sourceMime: String?,
        acceptedMimeTypes: List<String>,
    ): MimeDecision {
        val normalizedSource = normalizeImageMime(sourceMime)
        val cleaned = acceptedMimeTypes
            .map { it.substringBefore(';').trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }

        if (cleaned.isEmpty()) {
            return MimeDecision.FallbackOnly(normalizedSource)
        }

        val normalizedAccepted = cleaned.map { if (it == "image/jpg") "image/jpeg" else it }

        val acceptsWildcard = normalizedAccepted.any { it == "*/*" || it == "image/*" }
        if (acceptsWildcard || normalizedSource in normalizedAccepted) {
            return MimeDecision.KeepOriginal(normalizedSource)
        }

        // Editor advertises specific image subtypes only — pick best transcode target
        val preferredOrder = listOf("image/png", "image/jpeg", "image/webp")
        val target = preferredOrder.firstOrNull { it in normalizedAccepted }
        if (target != null) {
            return MimeDecision.Transcode(target)
        }

        // Editor only accepts non-image MIME types (e.g. text/plain) -> fallback paste path
        return MimeDecision.FallbackOnly(normalizedSource)
    }

    /**
     * Materializes an image (either already owned in `filesDir/clip_images/` or an external
     * MediaStore/content URI) into OpenNudge's own [FileProvider] storage off the main thread.
     */
    suspend fun materializeForCommit(
        context: Context,
        sourceUri: Uri?,
        sourceMime: String?,
        displayName: String,
        ownedLocalFile: File?,
        acceptedMimeTypes: List<String>,
    ): PreparedImage? = withContext(Dispatchers.IO) {
        val decision = negotiateTargetMime(sourceMime, acceptedMimeTypes)
        val authority = fileProviderAuthority(context.packageName)

        when (decision) {
            is MimeDecision.KeepOriginal -> {
                val targetFile = if (ownedLocalFile != null && ownedLocalFile.isFile && ownedLocalFile.length() > 0L) {
                    ownedLocalFile
                } else {
                    copyUriToSharedCache(context, sourceUri, decision.mimeType) ?: return@withContext null
                }
                val shareUri = runCatching { FileProvider.getUriForFile(context, authority, targetFile) }.getOrNull()
                    ?: return@withContext null
                PreparedImage(
                    file = targetFile,
                    shareUri = shareUri,
                    mimeType = decision.mimeType,
                    displayName = displayName.ifBlank { targetFile.name },
                    useCommitContent = true,
                )
            }

            is MimeDecision.Transcode -> {
                val transcoded = transcodeToSharedCache(
                    context = context,
                    ownedLocalFile = ownedLocalFile,
                    sourceUri = sourceUri,
                    targetMime = decision.targetMime,
                ) ?: return@withContext null
                val shareUri = runCatching { FileProvider.getUriForFile(context, authority, transcoded) }.getOrNull()
                    ?: return@withContext null
                PreparedImage(
                    file = transcoded,
                    shareUri = shareUri,
                    mimeType = decision.targetMime,
                    displayName = replaceExtension(displayName.ifBlank { "image" }, extensionForMime(decision.targetMime)),
                    useCommitContent = true,
                )
            }

            is MimeDecision.FallbackOnly -> {
                val targetFile = if (ownedLocalFile != null && ownedLocalFile.isFile && ownedLocalFile.length() > 0L) {
                    ownedLocalFile
                } else {
                    copyUriToSharedCache(context, sourceUri, decision.mimeType) ?: return@withContext null
                }
                val shareUri = runCatching { FileProvider.getUriForFile(context, authority, targetFile) }.getOrNull()
                    ?: return@withContext null
                PreparedImage(
                    file = targetFile,
                    shareUri = shareUri,
                    mimeType = decision.mimeType,
                    displayName = displayName.ifBlank { targetFile.name },
                    useCommitContent = false,
                )
            }
        }
    }

    /** Copies an open [InputStream] to [destFile] with a strict [maxBytes] cap. Deletes partial files on failure. */
    fun copyStreamBounded(input: InputStream, destFile: File, maxBytes: Long = MAX_IMAGE_BYTES): Boolean {
        val tmp = File(destFile.parentFile, "${destFile.name}.tmp")
        return runCatching {
            destFile.parentFile?.mkdirs()
            var total = 0L
            FileOutputStream(tmp).use { out ->
                val buf = ByteArray(16 * 1024)
                var read: Int
                while (input.read(buf).also { read = it } != -1) {
                    total += read
                    if (total > maxBytes) {
                        tmp.delete()
                        return@runCatching false
                    }
                    out.write(buf, 0, read)
                }
                out.flush()
            }
            if (total <= 0L) {
                tmp.delete()
                return@runCatching false
            }
            if (destFile.exists()) destFile.delete()
            if (!tmp.renameTo(destFile)) {
                tmp.copyTo(destFile, overwrite = true)
                tmp.delete()
            }
            true
        }.getOrElse {
            tmp.delete()
            false
        }
    }

    private fun copyUriToSharedCache(context: Context, uri: Uri?, mimeType: String): File? {
        if (uri == null) return null
        val dir = File(context.cacheDir, SHARED_PHOTOS_DIR).apply { mkdirs() }
        pruneSharedPhotoCache(dir)
        val ext = extensionForMime(mimeType)
        val dest = File(dir, "photo_${System.currentTimeMillis()}_${(uri.toString().hashCode() and 0xFFFF)}.$ext")
        val ok = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                copyStreamBounded(stream, dest)
            } ?: false
        }.getOrDefault(false)
        return if (ok && dest.isFile && dest.length() > 0L) dest else {
            dest.delete()
            null
        }
    }

    private fun transcodeToSharedCache(
        context: Context,
        ownedLocalFile: File?,
        sourceUri: Uri?,
        targetMime: String,
    ): File? {
        val bitmap = decodeScaledBitmap(context, ownedLocalFile, sourceUri) ?: return null
        val dir = File(context.cacheDir, SHARED_PHOTOS_DIR).apply { mkdirs() }
        pruneSharedPhotoCache(dir)
        val ext = extensionForMime(targetMime)
        val dest = File(dir, "transcoded_${System.currentTimeMillis()}.$ext")
        val format = when (normalizeImageMime(targetMime)) {
            "image/jpeg" -> Bitmap.CompressFormat.JPEG
            "image/webp" -> if (Build.VERSION.SDK_INT >= 30) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            else -> Bitmap.CompressFormat.PNG
        }
        val quality = if (format == Bitmap.CompressFormat.PNG) 100 else 92
        val ok = runCatching {
            FileOutputStream(dest).use { out ->
                bitmap.compress(format, quality, out)
            }
        }.getOrDefault(false)
        bitmap.recycle()
        return if (ok && dest.isFile && dest.length() > 0L) dest else {
            dest.delete()
            null
        }
    }

    private fun decodeScaledBitmap(context: Context, ownedLocalFile: File?, sourceUri: Uri?): Bitmap? {
        fun openStream(): InputStream? {
            if (ownedLocalFile != null && ownedLocalFile.isFile) {
                return runCatching { ownedLocalFile.inputStream() }.getOrNull()
            }
            if (sourceUri != null) {
                return runCatching { context.contentResolver.openInputStream(sourceUri) }.getOrNull()
            }
            return null
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openStream()?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        if (maxDim > MAX_TRANSCODE_DIMENSION_PX) {
            while (maxDim / (sample * 2) >= MAX_TRANSCODE_DIMENSION_PX) sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return openStream()?.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    private fun pruneSharedPhotoCache(dir: File) {
        val files = dir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() } ?: return
        if (files.size >= MAX_SHARED_PHOTO_CACHE_FILES) {
            files.drop(MAX_SHARED_PHOTO_CACHE_FILES - 1).forEach { runCatching { it.delete() } }
        }
    }

    private fun replaceExtension(name: String, ext: String): String {
        val base = name.substringBeforeLast('.', name).ifBlank { "image" }
        return "$base.$ext"
    }
}
