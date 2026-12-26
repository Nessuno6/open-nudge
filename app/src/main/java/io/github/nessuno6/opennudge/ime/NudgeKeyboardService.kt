package io.github.nessuno6.opennudge.ime

import android.content.ClipDescription
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.content.ContextCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.nessuno6.opennudge.core.NudgeActionExecutor
import io.github.nessuno6.opennudge.core.NudgeItem
import io.github.nessuno6.opennudge.core.NudgeKind
import io.github.nessuno6.opennudge.core.NudgeRepository
import io.github.nessuno6.opennudge.core.NudgeSource
import io.github.nessuno6.opennudge.ui.oneui.OneUiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rkr.simplekeyboard.inputmethod.latin.LatinIME
import rkr.simplekeyboard.inputmethod.latin.common.Constants

data class KeyboardPhoto(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val thumbnail: Bitmap?,
)

/**
 * OpenNudge Keyboard built directly on top of Simple Keyboard (Apache-2.0 AOSP LatinIME).
 *
 * - Typing engine, 40+ language layouts (QWERTY/QWERTZ/AZERTY/Dvorak/Colemak), key popups,
 *   long-press accents, spacebar cursor trackpad, backspace swipe-delete, themes & haptics
 *   come directly from `rkr.simplekeyboard.inputmethod.latin.LatinIME`.
 * - OpenNudge mounts a privacy-first One UI 9 Now Nudge suggestion strip + inline photo picker
 *   (backed by System Intelligence semantic search + MediaStore `commitContent`) + Ask Jarvis
 *   shortcut directly above the native keyboard view.
 */
class NudgeKeyboardService : LatinIME(), LifecycleOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    private var currentEditorInfo: EditorInfo? = null
    private var nudgeHeaderView: ComposeView? = null

    override fun onCreate() {
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        NudgeRepository.init(this)
        super.onCreate()
    }

    override fun getNudgeHeaderHeight(): Int {
        return nudgeHeaderView?.height ?: 0
    }

    override fun onCreateInputView(): View {
        window?.window?.decorView?.let { decor ->
            decor.setViewTreeLifecycleOwner(this)
            decor.setViewTreeSavedStateRegistryOwner(this)
        }

        val simpleKeyboardInputView = super.onCreateInputView()
        (simpleKeyboardInputView.parent as? ViewGroup)?.removeView(simpleKeyboardInputView)

        val header = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@NudgeKeyboardService)
            setViewTreeSavedStateRegistryOwner(this@NudgeKeyboardService)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                OneUiTheme {
                    NudgeStripOverlay(
                        hasJarvisInstalled = isPackageInstalled(JARVIS_PACKAGE),
                        onCommitText = { text -> currentInputConnection?.commitText(text, 1) },
                        onExecuteNudge = { nudge -> executeNudge(nudge) },
                        onLoadPhotos = { query -> loadPhotosWithSiFallback(query) },
                        onAttachPhoto = { photo -> commitPhoto(photo) },
                        onAskJarvis = { askJarvisWithCurrentDraft() },
                        onOpenKeyboardSettings = { launchSettings() },
                    )
                }
            }
        }
        nudgeHeaderView = header

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            addView(
                header,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
            addView(
                simpleKeyboardInputView,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
    }

    override fun onStartInputView(editorInfo: EditorInfo?, restarting: Boolean) {
        currentEditorInfo = editorInfo
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        super.onStartInputView(editorInfo, restarting)

        val before = currentInputConnection?.getTextBeforeCursor(200, 0)?.toString().orEmpty()
        if (before.length >= 6) {
            NudgeRepository.ingestContext(
                text = before,
                source = NudgeSource.DRAFT,
                sourcePackage = editorInfo?.packageName ?: "unknown",
            )
        }
    }

    override fun onCodeInput(primaryCode: Int, x: Int, y: Int, isKeyRepeat: Boolean) {
        super.onCodeInput(primaryCode, x, y, isKeyRepeat)
        if (primaryCode == Constants.CODE_SPACE || primaryCode == Constants.CODE_ENTER) {
            val before = currentInputConnection?.getTextBeforeCursor(160, 0)?.toString().orEmpty()
            if (before.length >= 8) {
                NudgeRepository.ingestContext(
                    text = before,
                    source = NudgeSource.DRAFT,
                    sourcePackage = currentEditorInfo?.packageName ?: "unknown",
                )
            }
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
    }

    private fun executeNudge(nudge: NudgeItem) {
        when (nudge.kind) {
            NudgeKind.CALENDAR_EVENT -> NudgeActionExecutor.openCalendar(this, nudge)
            NudgeKind.OPEN_MAPS -> NudgeActionExecutor.openMaps(this, nudge)
            NudgeKind.AUTOFILL_SNIPPET, NudgeKind.QUICK_REPLY -> {
                nudge.insertText?.let { currentInputConnection?.commitText(it, 1) }
            }
            NudgeKind.PICK_PHOTOS -> Unit
        }
    }

    private fun askJarvisWithCurrentDraft() {
        val draft = currentInputConnection?.getTextBeforeCursor(300, 0)?.toString().orEmpty().trim()
        val intent = if (draft.isNotBlank()) {
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                setPackage(JARVIS_PACKAGE)
                putExtra(Intent.EXTRA_TEXT, draft)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            packageManager.getLaunchIntentForPackage(JARVIS_PACKAGE)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        if (intent != null) {
            requestHideSelf(0)
            runCatching { startActivity(intent) }
        }
    }

    private fun commitPhoto(photo: KeyboardPhoto): Boolean {
        val ic = currentInputConnection ?: return false
        val ei = currentEditorInfo ?: return false
        val info = InputContentInfoCompat(
            photo.uri,
            ClipDescription(photo.displayName, arrayOf(photo.mimeType)),
            null,
        )
        return runCatching {
            InputConnectionCompat.commitContent(
                ic,
                ei,
                info,
                InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION,
                null,
            )
        }.getOrDefault(false)
    }

    /**
     * Searches System Intelligence's on-device NPU semantic photo index first when connected,
     * and merges / falls back seamlessly to local Android MediaStore photos.
     */
    private suspend fun loadPhotosWithSiFallback(query: String?): List<KeyboardPhoto> = withContext(Dispatchers.IO) {
        val results = mutableListOf<KeyboardPhoto>()
        val seenUris = mutableSetOf<String>()
        val cleanQuery = query?.trim().orEmpty()

        // 1. Optional System Intelligence semantic NPU photo search (Zero-Trust permission gated)
        if (cleanQuery.length >= 2 &&
            isPackageInstalled(SI_PACKAGE) &&
            ContextCompat.checkSelfPermission(this@NudgeKeyboardService, SI_PERMISSION) == PackageManager.PERMISSION_GRANTED
        ) {
            runCatching {
                val uri = Uri.parse("content://$SI_AUTHORITY/search").buildUpon()
                    .appendQueryParameter("q", cleanQuery)
                    .appendQueryParameter("type", "PHOTO")
                    .appendQueryParameter("semantic", "true")
                    .appendQueryParameter("limit", "10")
                    .build()
                contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val uriIdx = c.getColumnIndex("uri")
                    val titleIdx = c.getColumnIndex("title")
                    val mimeIdx = c.getColumnIndex("mime_type")
                    while (c.moveToNext() && results.size < 10) {
                        val rawUri = if (uriIdx >= 0) c.getString(uriIdx).orEmpty() else ""
                        if (rawUri.isBlank() || !seenUris.add(rawUri)) continue
                        val parsedUri = Uri.parse(rawUri)
                        val title = if (titleIdx >= 0) c.getString(titleIdx).orEmpty().ifBlank { "photo.jpg" } else "photo.jpg"
                        val mime = if (mimeIdx >= 0) c.getString(mimeIdx).orEmpty().ifBlank { "image/jpeg" } else "image/jpeg"
                        val thumb = runCatching { contentResolver.loadThumbnail(parsedUri, Size(180, 180), null) }.getOrNull()
                        results += KeyboardPhoto(parsedUri, title, mime, thumb)
                    }
                }
            }
        }

        // 2. Local MediaStore fallback / supplement
        if (results.size < 10) {
            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.MIME_TYPE,
                MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            )
            val sortOrder = "${MediaStore.Images.Media.DATE_MODIFIED} DESC"
            runCatching {
                contentResolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    null,
                    null,
                    sortOrder,
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
                    val bucketCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                    val qLower = cleanQuery.lowercase()
                    val fallback = mutableListOf<KeyboardPhoto>()

                    while (cursor.moveToNext() && results.size < 12) {
                        val id = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol) ?: "photo.jpg"
                        val mime = cursor.getString(mimeCol) ?: "image/jpeg"
                        val bucket = cursor.getString(bucketCol) ?: ""
                        val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                        if (uri.toString() in seenUris) continue

                        val matches = qLower.isBlank() ||
                            name.lowercase().contains(qLower) ||
                            bucket.lowercase().contains(qLower)
                        if (matches) {
                            seenUris.add(uri.toString())
                            val thumb = runCatching { contentResolver.loadThumbnail(uri, Size(180, 180), null) }.getOrNull()
                            results += KeyboardPhoto(uri, name, mime, thumb)
                        } else if (fallback.size < 8) {
                            val thumb = runCatching { contentResolver.loadThumbnail(uri, Size(180, 180), null) }.getOrNull()
                            fallback += KeyboardPhoto(uri, name, mime, thumb)
                        }
                    }
                    if (results.isEmpty()) results.addAll(fallback)
                }
            }
        }
        results
    }

    private fun isPackageInstalled(pkg: String): Boolean = runCatching {
        packageManager.getPackageInfo(pkg, 0)
        true
    }.getOrDefault(false)

    companion object {
        const val SI_PACKAGE = "com.nessuno6.systemintelligence"
        const val SI_AUTHORITY = "com.nessuno6.systemintelligence.provider"
        const val SI_PERMISSION = "com.nessuno6.systemintelligence.permission.ACCESS_INDEXED_FILES"
        const val JARVIS_PACKAGE = "com.nessuno6.jarvis"
    }
}
