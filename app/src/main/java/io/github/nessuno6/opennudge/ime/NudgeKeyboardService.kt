package io.github.nessuno6.opennudge.ime

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.text.InputType
import android.util.Size
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.Toast
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.inputmethod.EditorInfoCompat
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
import helium314.keyboard.event.Event
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.settings.Settings as HeliSettings
import helium314.keyboard.latin.utils.prefs as heliPrefs
import io.github.nessuno6.opennudge.MainActivity
import io.github.nessuno6.opennudge.core.ClipboardEntry
import io.github.nessuno6.opennudge.core.NudgeActionExecutor
import io.github.nessuno6.opennudge.core.NudgeItem
import io.github.nessuno6.opennudge.core.NudgeKind
import io.github.nessuno6.opennudge.core.NudgeRepository
import io.github.nessuno6.opennudge.core.NudgeSettings
import io.github.nessuno6.opennudge.core.NudgeSource
import io.github.nessuno6.opennudge.core.SharedClipboardManager
import io.github.nessuno6.opennudge.core.WritingAssistClient
import io.github.nessuno6.opennudge.ui.oneui.OneUiTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class KeyboardPhoto(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val thumbnail: Bitmap?,
)

/**
 * OpenNudge Keyboard built on **HeliBoard v4.2** with Samsung Keyboard One UI 9 styling,
 * Galaxy AI bluish-gradient Writing Assist (AICore via System Intelligence),
 * shared cross-device Clipboard History + instant Paste pill, and local-first Magic Cue.
 */
class NudgeKeyboardService : LatinIME(), LifecycleOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    private var currentEditorInfo: EditorInfo? = null
    private var nudgeHeaderView: ComposeView? = null
    private var keyboardWrapperView: View? = null
    private var wrapperLayoutListener: View.OnLayoutChangeListener? = null
    private var isDrawerExpanded: Boolean = false
    private var cachedKeyboardHeightPx: Int = 0
    private var cachedCollapsedHeaderPx: Int = 0
    private val drawerBodyHeightDp = mutableStateOf(310.dp)
    private val navBarHeightDp = mutableStateOf(48.dp)
    private val currentKeyboardMode = mutableStateOf("standard")
    private val suggestedWordsState = mutableStateOf<List<SuggestedWordInfo>>(emptyList())
    private val activeEditorPackage = mutableStateOf("")
    private val nudgesAllowedForField = mutableStateOf(false)
    private val clipTextAllowedForField = mutableStateOf(true)
    private val clipImageMimeTypesForField = mutableStateOf<List<String>>(emptyList())
    private val isFieldEmptyForClip = mutableStateOf(true)
    private val drawerResetTick = mutableIntStateOf(0)
    private val isKeyboardDark = mutableStateOf(false)

    private fun safeLifecycleEvent(event: Lifecycle.Event) {
        if (lifecycleRegistry.currentState == Lifecycle.State.DESTROYED) return
        runCatching { lifecycleRegistry.handleLifecycleEvent(event) }
    }

    override fun onCreate() {
        savedStateRegistryController.performRestore(null)
        safeLifecycleEvent(Lifecycle.Event.ON_CREATE)
        NudgeRepository.init(this)
        SharedClipboardManager.init(this)
        refreshKeyboardDarkState()
        super.onCreate()
    }

    override fun onConfigurationChanged(conf: Configuration) {
        super.onConfigurationChanged(conf)
        refreshKeyboardDarkState()
    }

    private fun refreshKeyboardDarkState() {
        val systemNight = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val p = runCatching { heliPrefs() }.getOrNull()
        val followDayNight = p?.getBoolean(HeliSettings.PREF_THEME_DAY_NIGHT, true) ?: true
        val activeTheme = if (followDayNight) {
            if (systemNight) {
                p?.getString(HeliSettings.PREF_THEME_COLORS_NIGHT, KeyboardTheme.THEME_ONEUI_DARK)
                    ?: KeyboardTheme.THEME_ONEUI_DARK
            } else {
                p?.getString(HeliSettings.PREF_THEME_COLORS, KeyboardTheme.THEME_ONEUI_LIGHT)
                    ?: KeyboardTheme.THEME_ONEUI_LIGHT
            }
        } else {
            p.getString(HeliSettings.PREF_THEME_COLORS, KeyboardTheme.THEME_ONEUI_LIGHT)
                ?: KeyboardTheme.THEME_ONEUI_LIGHT
        }
        isKeyboardDark.value = when (activeTheme) {
            KeyboardTheme.THEME_ONEUI_DARK,
            KeyboardTheme.THEME_DARK,
            KeyboardTheme.THEME_DARKER,
            KeyboardTheme.THEME_BLACK,
            KeyboardTheme.THEME_CHOCOLATE,
            KeyboardTheme.THEME_CLOUDY,
            KeyboardTheme.THEME_FOREST,
            -> true
            KeyboardTheme.THEME_ONEUI_LIGHT,
            KeyboardTheme.THEME_LIGHT,
            KeyboardTheme.THEME_HOLO_WHITE,
            -> false
            else -> systemNight
        }
    }

    override fun onNudgeSuggestedWordsUpdated(suggestedWords: SuggestedWords) {
        if (suggestedWords.isEmpty || suggestedWords.isPunctuationSuggestions) {
            if (suggestedWordsState.value.isNotEmpty()) {
                suggestedWordsState.value = emptyList()
            }
            return
        }
        val items = ArrayList<SuggestedWordInfo>(3)
        val total = suggestedWords.size()
        for (i in 0 until total) {
            val info = suggestedWords.getInfo(i) ?: continue
            val word = info.mWord?.trim().orEmpty()
            if (word.isEmpty()) continue
            if (items.any { it.mWord.equals(word, ignoreCase = false) }) continue
            items.add(info)
            if (items.size >= 3) break
        }
        suggestedWordsState.value = items
    }

    override fun pickSuggestionManually(suggestionInfo: SuggestedWordInfo?) {
        SharedClipboardManager.dismissSuggestion()
        NudgeRepository.dismissSuggestedReplies()
        isFieldEmptyForClip.value = false
        super.pickSuggestionManually(suggestionInfo)
    }

    /**
     * Now Nudge stays completely silent in URL bars, search bars, browsers, password fields,
     * login/email/number fields, and launchers — only surfacing inside real messaging/compose fields
     * or OpenNudge's own Playground.
     */
    private fun isNudgeEligibleField(editorInfo: EditorInfo?): Boolean {
        if (editorInfo == null) return false
        val pkg = editorInfo.packageName.orEmpty()
        if (pkg.isBlank()) return false
        if (pkg in NudgeSettings.HARD_BLOCKED_PACKAGES) return false
        if (pkg in QUIET_NON_CHAT_PACKAGES) return false

        val inputType = editorInfo.inputType
        val cls = inputType and InputType.TYPE_MASK_CLASS
        if (cls != InputType.TYPE_CLASS_TEXT) return false
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        if (variation == InputType.TYPE_TEXT_VARIATION_URI ||
            variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_FILTER
        ) {
            return false
        }
        val imeAction = editorInfo.imeOptions and EditorInfo.IME_MASK_ACTION
        if (imeAction == EditorInfo.IME_ACTION_GO || imeAction == EditorInfo.IME_ACTION_SEARCH) {
            return false
        }
        val settings = NudgeRepository.settings.value
        return pkg == packageName || pkg in settings.allowlistedPackages
    }

    /**
     * Exact Samsung Honeyboard `smartCandidateVisibilityPolicy`:
     * - Blocks clipboard suggestions in password fields or when `privateImeOptions` contains `disableSmartCandidate`.
     * - Captures `EditorInfoCompat.getContentMimeTypes(editorInfo)` so image/screenshot Paste pills NEVER
     *   appear in text-only search boxes or URL bars that don't accept image MIME types.
     */
    private fun updateClipboardFieldPolicy(editorInfo: EditorInfo?) {
        if (editorInfo == null) {
            clipTextAllowedForField.value = false
            clipImageMimeTypesForField.value = emptyList()
            isFieldEmptyForClip.value = false
            return
        }
        val inputType = editorInfo.inputType
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        val isPassword = variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        val disabledByApp = editorInfo.privateImeOptions
            ?.contains("disableSmartCandidate", ignoreCase = true) == true

        clipTextAllowedForField.value = !isPassword && !disabledByApp
        clipImageMimeTypesForField.value = if (isPassword || disabledByApp) {
            emptyList()
        } else {
            EditorInfoCompat.getContentMimeTypes(editorInfo).toList()
        }
        val ic = currentInputConnection
        val beforeEmpty = ic?.getTextBeforeCursor(1, 0).isNullOrEmpty()
        val afterEmpty = ic?.getTextAfterCursor(1, 0).isNullOrEmpty()
        isFieldEmptyForClip.value = beforeEmpty && afterEmpty
    }

    override fun getNudgeHeaderHeight(): Int {
        val header = nudgeHeaderView ?: return 0
        if (header.visibility != View.VISIBLE) return 0
        val measured = header.height
        return if (isDrawerExpanded) {
            val expectedTotal = cachedCollapsedHeaderPx + cachedKeyboardHeightPx
            if (expectedTotal > 0) maxOf(measured, expectedTotal) else measured
        } else {
            if (cachedCollapsedHeaderPx > 0 && measured > cachedCollapsedHeaderPx * 2) {
                cachedCollapsedHeaderPx
            } else {
                measured
            }
        }
    }

    override fun getFallbackKeyboardHeight(): Int = cachedKeyboardHeightPx

    private fun updateCachedKeyboardHeight(heightPx: Int) {
        if (heightPx <= 0) return
        cachedKeyboardHeightPx = heightPx
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val measuredDp = (heightPx / density).dp.coerceIn(220.dp, 420.dp)
        if (drawerBodyHeightDp.value != measuredDp) {
            drawerBodyHeightDp.value = measuredDp
        }
        val navPx = if (Build.VERSION.SDK_INT >= 30) {
            window?.window?.decorView?.rootWindowInsets
                ?.getInsets(WindowInsets.Type.navigationBars())?.bottom ?: 0
        } else {
            0
        }
        val navDp = if (navPx > 0) (navPx / density).dp.coerceIn(32.dp, 64.dp) else 48.dp
        if (navBarHeightDp.value != navDp) {
            navBarHeightDp.value = navDp
        }
        refreshKeyboardModeState()
    }

    private fun refreshKeyboardModeState() {
        val values = runCatching { HeliSettings.getValues() }.getOrNull() ?: return
        currentKeyboardMode.value = when {
            values.mIsFloatingKeyboard -> "floating"
            values.mOneHandedModeEnabled -> "one_handed"
            else -> "standard"
        }
    }

    private fun selectKeyboardMode(mode: String) {
        val values = runCatching { HeliSettings.getValues() }.getOrNull()
        val isFloating = values?.mIsFloatingKeyboard == true
        val isOneHanded = values?.mOneHandedModeEnabled == true
        isDrawerExpanded = false
        keyboardWrapperView?.visibility = View.VISIBLE
        when (mode) {
            "standard" -> {
                if (isFloating) onCodeInput(KeyCode.TOGGLE_FLOATING_WINDOW, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                if (isOneHanded) onCodeInput(KeyCode.TOGGLE_ONE_HANDED_MODE, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
            }
            "one_handed" -> {
                if (isFloating) onCodeInput(KeyCode.TOGGLE_FLOATING_WINDOW, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                if (!isOneHanded) onCodeInput(KeyCode.TOGGLE_ONE_HANDED_MODE, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
            }
            "floating" -> {
                if (isOneHanded) onCodeInput(KeyCode.TOGGLE_ONE_HANDED_MODE, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                if (!isFloating) onCodeInput(KeyCode.TOGGLE_FLOATING_WINDOW, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
            }
        }
        currentKeyboardMode.value = mode
        nudgeHeaderView?.requestLayout()
    }

    override fun onCreateInputView(): View {
        val heliboardInputView = super.onCreateInputView()
        attachNudgeHeader(heliboardInputView)
        return heliboardInputView
    }

    override fun setInputView(view: View) {
        attachNudgeHeader(view)
        super.setInputView(view)
    }

    private fun attachNudgeHeader(inputView: View) {
        window?.window?.decorView?.let { decor ->
            decor.setViewTreeLifecycleOwner(this)
            decor.setViewTreeSavedStateRegistryOwner(this)
        }
        val mainFrame = inputView.findViewById<LinearLayout>(
            helium314.keyboard.latin.R.id.main_keyboard_frame,
        ) ?: return

        val newWrapper = inputView.findViewById<View>(
            helium314.keyboard.latin.R.id.keyboard_view_wrapper,
        )
        if (newWrapper !== keyboardWrapperView) {
            wrapperLayoutListener?.let { oldListener ->
                keyboardWrapperView?.removeOnLayoutChangeListener(oldListener)
            }
            keyboardWrapperView = newWrapper
            if (newWrapper != null) {
                val listener = View.OnLayoutChangeListener { v, _, top, _, bottom, _, _, _, _ ->
                    if (v.visibility == View.VISIBLE && !isDrawerExpanded) {
                        updateCachedKeyboardHeight(bottom - top)
                    }
                }
                wrapperLayoutListener = listener
                newWrapper.addOnLayoutChangeListener(listener)
                if (newWrapper.height > 0 && !isDrawerExpanded) {
                    updateCachedKeyboardHeight(newWrapper.height)
                }
            }
        }

        val existing = nudgeHeaderView
        if (existing != null && existing.parent === mainFrame) return
        (existing?.parent as? ViewGroup)?.removeView(existing)

        val header = existing ?: ComposeView(this).apply {
            addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
                val h = bottom - top
                if (!isDrawerExpanded && h > 0) {
                    cachedCollapsedHeaderPx = h
                }
            }
            setViewTreeLifecycleOwner(this@NudgeKeyboardService)
            setViewTreeSavedStateRegistryOwner(this@NudgeKeyboardService)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                OneUiTheme(darkTheme = isKeyboardDark.value) {
                    NudgeStripOverlay(
                        hasJarvisInstalled = isPackageInstalled(JARVIS_PACKAGE),
                        drawerBodyHeight = drawerBodyHeightDp.value,
                        navBarHeight = navBarHeightDp.value,
                        currentKeyboardMode = currentKeyboardMode.value,
                        suggestedWords = suggestedWordsState.value,
                        activePackage = activeEditorPackage.value,
                        nudgesAllowedForField = nudgesAllowedForField.value,
                        clipTextAllowedForField = clipTextAllowedForField.value,
                        clipImageMimeTypesForField = clipImageMimeTypesForField.value,
                        isFieldEmptyForClip = isFieldEmptyForClip.value,
                        drawerResetTick = drawerResetTick.intValue,
                        onPickSuggestion = { info -> pickSuggestionManually(info) },
                        onSelectKeyboardMode = { mode -> selectKeyboardMode(mode) },
                        onCommitText = { text -> currentInputConnection?.commitText(text, 1) },
                        onReplaceActiveText = { newText -> replaceActiveInputText(newText) },
                        onReadActiveText = { readActiveInputText() },
                        onBackspace = { currentInputConnection?.deleteSurroundingText(1, 0) },
                        onDrawerExpandedChange = { expanded ->
                            if (expanded) {
                                keyboardWrapperView?.height?.takeIf { it > 0 }?.let {
                                    updateCachedKeyboardHeight(it)
                                }
                                nudgeHeaderView?.height?.takeIf { !isDrawerExpanded && it > 0 }?.let {
                                    cachedCollapsedHeaderPx = it
                                }
                            }
                            isDrawerExpanded = expanded
                            keyboardWrapperView?.visibility = if (expanded) View.GONE else View.VISIBLE
                            nudgeHeaderView?.requestLayout()
                        },
                        onPasteClipboard = { entry -> pasteClipboardEntry(entry) },
                        onRunWritingAssist = { mode, text, tone, length ->
                            WritingAssistClient.run(
                                context = this@NudgeKeyboardService,
                                mode = mode,
                                text = text,
                                tone = tone,
                                length = length,
                                settings = NudgeRepository.settings.value,
                            )
                        },
                        onExecuteNudge = { nudge -> executeNudge(nudge) },
                        onInsertSuggestedReply = { reply ->
                            currentInputConnection?.commitText(reply, 1)
                            NudgeRepository.dismissSuggestedReplies()
                            isFieldEmptyForClip.value = false
                        },
                        onLoadPhotos = { query -> loadPhotosWithSiFallback(query) },
                        onAttachPhoto = { photo -> commitPhoto(photo) },
                        onAskJarvis = { askJarvisWithCurrentDraft() },
                        onOpenKeyboardSettings = { launchOpenNudgeSettings() },
                        onOpenHeliBoardSettings = { launchSettings() },
                    )
                }
            }
        }
        nudgeHeaderView = header
        mainFrame.addView(
            header,
            0,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
    }

    override fun onStartInputView(editorInfo: EditorInfo?, restarting: Boolean) {
        val prevPkg = activeEditorPackage.value
        val pkg = editorInfo?.packageName.orEmpty()
        currentEditorInfo = editorInfo
        refreshKeyboardDarkState()

        if (!restarting || prevPkg != pkg) {
            isDrawerExpanded = false
            drawerResetTick.intValue += 1
        }

        val eligible = isNudgeEligibleField(editorInfo)
        activeEditorPackage.value = pkg
        nudgesAllowedForField.value = eligible
        suggestedWordsState.value = emptyList()
        updateClipboardFieldPolicy(editorInfo)

        keyboardWrapperView?.visibility = if (isDrawerExpanded) View.GONE else View.VISIBLE
        safeLifecycleEvent(Lifecycle.Event.ON_START)
        safeLifecycleEvent(Lifecycle.Event.ON_RESUME)
        super.onStartInputView(editorInfo, restarting)
        SharedClipboardManager.refreshFromSystem(this)
        NudgeRepository.clearScreenContextIfDifferentPackage(pkg)

        if (eligible) {
            val before = currentInputConnection?.getTextBeforeCursor(200, 0)?.toString().orEmpty()
            if (before.length >= 8) {
                NudgeRepository.ingestContext(
                    text = before,
                    source = NudgeSource.DRAFT,
                    sourcePackage = pkg,
                )
            }
        }
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        val afterEmpty = currentInputConnection?.getTextAfterCursor(1, 0).isNullOrEmpty()
        isFieldEmptyForClip.value = (newSelStart == 0 && newSelEnd == 0 && afterEmpty)
    }

    override fun onEvent(event: Event) {
        super.onEvent(event)
        if (event.codePoint >= 32 || event.codePoint == Constants.CODE_ENTER) {
            SharedClipboardManager.dismissSuggestion()
            NudgeRepository.dismissSuggestedReplies()
            isFieldEmptyForClip.value = false
        }
        if (!nudgesAllowedForField.value) return
        if (event.codePoint == Constants.CODE_SPACE || event.codePoint == Constants.CODE_ENTER) {
            val before = currentInputConnection?.getTextBeforeCursor(160, 0)?.toString().orEmpty()
            if (before.length >= 10) {
                NudgeRepository.ingestContext(
                    text = before,
                    source = NudgeSource.DRAFT,
                    sourcePackage = currentEditorInfo?.packageName ?: "unknown",
                )
            }
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        if (finishingInput && isDrawerExpanded) {
            isDrawerExpanded = false
            drawerResetTick.intValue += 1
            keyboardWrapperView?.visibility = View.VISIBLE
        }
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            safeLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        wrapperLayoutListener?.let { keyboardWrapperView?.removeOnLayoutChangeListener(it) }
        wrapperLayoutListener = null
        keyboardWrapperView = null
        // Call super.onDestroy() FIRST because InputMethodService.onDestroy() triggers
        // finishViews() -> onFinishInputView(); destroying LifecycleRegistry before super
        // caused IllegalStateException on IME switch.
        super.onDestroy()
        safeLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    }

    private fun launchOpenNudgeSettings() {
        runCatching {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }
    }

    private fun readActiveInputText(): String {
        val ic = currentInputConnection ?: return ""
        val selected = ic.getSelectedText(0)?.toString()?.trim()
        if (!selected.isNullOrEmpty()) return selected
        val before = ic.getTextBeforeCursor(1600, 0)?.toString().orEmpty()
        val after = ic.getTextAfterCursor(600, 0)?.toString().orEmpty()
        return (before + after).trim()
    }

    private fun replaceActiveInputText(newText: String) {
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)?.toString()
        if (!selected.isNullOrEmpty()) {
            ic.commitText(newText, 1)
            return
        }
        val before = ic.getTextBeforeCursor(1600, 0)?.length ?: 0
        val after = ic.getTextAfterCursor(600, 0)?.length ?: 0
        ic.beginBatchEdit()
        if (before > 0 || after > 0) {
            ic.deleteSurroundingText(before, after)
        }
        ic.commitText(newText, 1)
        ic.endBatchEdit()
    }

    private suspend fun pasteClipboardEntry(entry: ClipboardEntry): Boolean {
        val ownedFile = SharedClipboardManager.getOwnedImageFile(this, entry)
        val uriStr = entry.imageUri
        if (ownedFile != null || !uriStr.isNullOrBlank()) {
            val sourceUri = uriStr?.let { runCatching { Uri.parse(it) }.getOrNull() }
            val ext = ImeImageCommitHelper.extensionForMime(entry.mimeType)
            val ok = commitImageWithOwnedFileProvider(
                sourceUri = sourceUri,
                sourceMime = entry.mimeType,
                displayName = "clipboard.$ext",
                ownedLocalFile = ownedFile,
            )
            if (ok) SharedClipboardManager.dismissSuggestion()
            return ok
        }
        if (entry.text.isNotEmpty()) {
            withContext(Dispatchers.Main.immediate) {
                currentInputConnection?.commitText(entry.text, 1)
                SharedClipboardManager.dismissSuggestion()
            }
            return true
        }
        return false
    }

    private fun executeNudge(nudge: NudgeItem) {
        when (nudge.kind) {
            NudgeKind.CALENDAR_EVENT -> NudgeActionExecutor.openCalendar(this, nudge)
            NudgeKind.OPEN_MAPS -> NudgeActionExecutor.openMaps(this, nudge)
            NudgeKind.SET_TIMER -> NudgeActionExecutor.startTimer(this, nudge)
            NudgeKind.CALENDAR_AVAILABILITY,
            NudgeKind.CONTACT_INFO,
            NudgeKind.BOOKING_RECALL,
            NudgeKind.MATH_RESULT,
            NudgeKind.AUTOFILL_SNIPPET,
            NudgeKind.QUICK_REPLY,
            -> {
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
        } else {
            Toast.makeText(this, "Jarvis app is not installed", Toast.LENGTH_SHORT).show()
        }
    }

    private suspend fun commitPhoto(photo: KeyboardPhoto): Boolean {
        return commitImageWithOwnedFileProvider(
            sourceUri = photo.uri,
            sourceMime = photo.mimeType,
            displayName = photo.displayName,
            ownedLocalFile = null,
        )
    }

    /**
     * Full Priority 0 image commit pipeline:
     * 1. Off main thread (`Dispatchers.IO`): materialize/transcode into OpenNudge's own `FileProvider`
     *    (`filesDir/clip_images/` or `cacheDir/shared_photos/`), negotiating against `EditorInfoCompat.getContentMimeTypes`.
     * 2. On main thread: `grantUriPermission(editorInfo.packageName, shareUri, FLAG_GRANT_READ_URI_PERMISSION)`
     *    and call `InputConnectionCompat.commitContent(...)`.
     * 3. If `commitContent` returns false (or editor exposes empty `contentMimeTypes`), fall back cleanly to
     *    setting `ClipData.newUri(...)` with capture suppressed + `performContextMenuAction(android.R.id.paste)`
     *    + restoring previous clip after 500 ms.
     * 4. If the target app still rejects images, show a brief Toast instead of failing silently.
     */
    private suspend fun commitImageWithOwnedFileProvider(
        sourceUri: Uri?,
        sourceMime: String,
        displayName: String,
        ownedLocalFile: File?,
    ): Boolean {
        val ei = currentEditorInfo ?: return false
        val acceptedMimeTypes = EditorInfoCompat.getContentMimeTypes(ei).toList()
        val prepared = ImeImageCommitHelper.materializeForCommit(
            context = this,
            sourceUri = sourceUri,
            sourceMime = sourceMime,
            displayName = displayName,
            ownedLocalFile = ownedLocalFile,
            acceptedMimeTypes = acceptedMimeTypes,
        )

        return withContext(Dispatchers.Main.immediate) {
            val ic = currentInputConnection
            val activeEi = currentEditorInfo
            if (prepared == null || ic == null || activeEi == null) {
                Toast.makeText(
                    this@NudgeKeyboardService,
                    "Unable to read image file",
                    Toast.LENGTH_SHORT,
                ).show()
                return@withContext false
            }

            val targetPkg = activeEi.packageName.orEmpty()
            if (targetPkg.isNotBlank()) {
                runCatching {
                    grantUriPermission(targetPkg, prepared.shareUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }

            if (prepared.useCommitContent) {
                val info = InputContentInfoCompat(
                    prepared.shareUri,
                    ClipDescription(prepared.displayName, arrayOf(prepared.mimeType)),
                    null,
                )
                val committed = runCatching {
                    InputConnectionCompat.commitContent(
                        ic,
                        activeEi,
                        info,
                        InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION,
                        null,
                    )
                }.getOrDefault(false)
                if (committed) return@withContext true
            }

            // Fallback: paste via system clipboard without mutating clipboard history or re-popping the Paste pill
            val pasted = fallbackPasteOwnedUri(ic, targetPkg, prepared)
            if (!pasted) {
                Toast.makeText(
                    this@NudgeKeyboardService,
                    "This app doesn't support pasting images here",
                    Toast.LENGTH_SHORT,
                ).show()
            }
            pasted
        }
    }

    private fun fallbackPasteOwnedUri(
        ic: android.view.inputmethod.InputConnection,
        targetPkg: String,
        prepared: ImeImageCommitHelper.PreparedImage,
    ): Boolean {
        val cm = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        val previousClip = runCatching { cm.primaryClip }.getOrNull()
        val tempClip = ClipData(
            ClipDescription(prepared.displayName, arrayOf(prepared.mimeType)),
            ClipData.Item(prepared.shareUri),
        )
        if (targetPkg.isNotBlank()) {
            runCatching {
                grantUriPermission(targetPkg, prepared.shareUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        val pasted = runCatching {
            SharedClipboardManager.runWithSuppressedCapture(holdMs = 800L) {
                cm.setPrimaryClip(tempClip)
                ic.performContextMenuAction(android.R.id.paste)
            }
        }.getOrDefault(false)

        if (previousClip != null) {
            serviceScope.launch {
                delay(500L)
                runCatching {
                    SharedClipboardManager.runWithSuppressedCapture(holdMs = 500L) {
                        cm.setPrimaryClip(previousClip)
                    }
                }
            }
        }
        return pasted
    }

    private suspend fun loadPhotosWithSiFallback(query: String?): List<KeyboardPhoto> = withContext(Dispatchers.IO) {
        val results = mutableListOf<KeyboardPhoto>()
        val seenUris = mutableSetOf<String>()
        val cleanQuery = query?.trim().orEmpty()

        if (cleanQuery.length >= 2 &&
            isPackageInstalled(SI_PACKAGE) &&
            ContextCompat.checkSelfPermission(this@NudgeKeyboardService, SI_PERMISSION) == PackageManager.PERMISSION_GRANTED
        ) {
            runCatching {
                val uri = Uri.parse("content://$SI_AUTHORITY/search").buildUpon()
                    .appendQueryParameter("q", cleanQuery)
                    .appendQueryParameter("type", "PHOTO")
                    .appendQueryParameter("semantic", "true")
                    .appendQueryParameter("limit", "12")
                    .build()
                contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val uriIdx = c.getColumnIndex("uri")
                    val titleIdx = c.getColumnIndex("title")
                    val mimeIdx = c.getColumnIndex("mime_type")
                    while (c.moveToNext() && results.size < 12) {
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

        if (results.size < 18) {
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

                    while (cursor.moveToNext() && results.size < 18) {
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
                        } else if (fallback.size < 9) {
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
        private val QUIET_NON_CHAT_PACKAGES = setOf(
            "com.sec.android.app.sbrowser",
            "com.android.chrome",
            "com.chrome.beta",
            "org.mozilla.firefox",
            "com.brave.browser",
            "com.microsoft.emmx",
            "com.opera.browser",
            "com.duckduckgo.mobile.android",
            "com.sec.android.app.launcher",
            "com.google.android.googlequicksearchbox",
            "com.android.settings",
            "com.android.vending",
        )
    }
}
