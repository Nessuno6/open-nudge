package io.github.nessuno6.opennudge.ime

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import io.github.nessuno6.opennudge.R
import io.github.nessuno6.opennudge.core.ClipboardEntry
import io.github.nessuno6.opennudge.core.NudgeItem
import io.github.nessuno6.opennudge.core.NudgeKind
import io.github.nessuno6.opennudge.core.NudgeRepository
import io.github.nessuno6.opennudge.core.SharedClipboardManager
import io.github.nessuno6.opennudge.core.SuggestedRepliesEngine
import io.github.nessuno6.opennudge.core.WritingAssistClient
import io.github.nessuno6.opennudge.ui.oneui.OneUi
import io.github.nessuno6.opennudge.ui.oneui.OneUiChip
import io.github.nessuno6.opennudge.ui.oneui.OneUiShapes
import io.github.nessuno6.opennudge.ui.oneui.RecoilKind
import io.github.nessuno6.opennudge.ui.oneui.recoilClickable
import kotlinx.coroutines.launch

// Exact Samsung One UI 9 Keyboard & Galaxy AI gradient tokens (measured from Galaxy S25 Ultra)
private val GalaxyAiCyan = Color(0xFF2FC6F5) // ONEUI-OK: Galaxy AI brand gradient
private val GalaxyAiBlue = Color(0xFF3E6BFF) // ONEUI-OK: Galaxy AI brand gradient
private val GalaxyAiViolet = Color(0xFF8A5CFF) // ONEUI-OK: Galaxy AI brand gradient
private val SamsungBlueActive = Color(0xFF387AFF) // ONEUI-OK: Samsung One UI 9 active accent blue
private val SamsungBlueText = Color(0xFF2E65D4) // ONEUI-OK: Samsung One UI 9 active text blue
private val SamsungToolbarLight = Color(0xFFF9F9FB) // ONEUI-OK: Samsung Honeyboard toolbar light bg
private val SamsungToolbarDark = Color(0xFF17171A) // ONEUI-OK: Samsung Honeyboard toolbar dark bg
private val SamsungToolbarCircleLight = Color(0xFFEFEFF2) // ONEUI-OK: Samsung Honeyboard toolbar circular pill light
private val SamsungToolbarCircleDark = Color(0xFF2D2D30) // ONEUI-OK: Samsung Honeyboard toolbar circular pill dark
private val SamsungToolbarHairlineLight = Color(0xFFE6E6EA) // ONEUI-OK: Samsung Honeyboard subtle divider
private val SamsungToolbarHairlineDark = Color(0xFF26262A) // ONEUI-OK: Samsung Honeyboard subtle divider dark
private val SamsungTrayLight = Color(0xFFE4E4E7) // ONEUI-OK: Samsung Honeyboard tray & nav apron light
private val SamsungTrayDark = Color(0xFF010102) // ONEUI-OK: Samsung Honeyboard tray & nav apron dark
private val SamsungClipCardLight = Color(0xFFF1F1F5) // ONEUI-OK: Samsung Clipboard card light
private val SamsungClipCardDark = Color(0xFF252528) // ONEUI-OK: Samsung Clipboard card dark
private val SamsungIconTintLight = Color(0xFF1D1D20) // ONEUI-OK: Samsung Honeyboard icon tint light
private val SamsungIconTintDark = Color(0xFFEAEAEB) // ONEUI-OK: Samsung Honeyboard icon tint dark
private val PasteGlowLightStart = Color(0xFFECECF9) // ONEUI-OK: Samsung Paste pill soft bluish fill
private val PasteGlowLightEnd = Color(0xFFE2EBF9) // ONEUI-OK: Samsung Paste pill soft bluish fill
private val PasteBorderLightTop = Color(0xFFD9E4FB) // ONEUI-OK: Samsung Paste pill luminous bluish rim
private val PasteBorderLightBottom = Color(0xFFC8DCFB) // ONEUI-OK: Samsung Paste pill luminous bluish rim
private val PasteAuraLight = Color(0x66C8DCFB) // ONEUI-OK: Samsung Paste pill soft outer aura
private val PasteGlowDarkStart = Color(0xFF1A2540) // ONEUI-OK: Samsung Paste pill dark bluish fill
private val PasteGlowDarkEnd = Color(0xFF162A44) // ONEUI-OK: Samsung Paste pill dark bluish fill
private val PasteBorderDarkTop = Color(0xFF2E4A80) // ONEUI-OK: Samsung Paste pill dark bluish rim
private val PasteBorderDarkBottom = Color(0xFF3A5C9E) // ONEUI-OK: Samsung Paste pill dark bluish rim
private val PasteAuraDark = Color(0x333E6BFF) // ONEUI-OK: Samsung Paste pill dark outer aura
private val GalaxyAiBgLightTop = Color(0xFFDEF7FC) // ONEUI-OK: Samsung Writing Assist aqua-cyan top glow
private val GalaxyAiBgLightMid = Color(0xFFECF3FF) // ONEUI-OK: Samsung Writing Assist soft blue mid glow
private val GalaxyAiBgLightBot = Color(0xFFEBF7F6) // ONEUI-OK: Samsung Writing Assist mint-ice bottom glow
private val GalaxyAiBgDarkTop = Color(0xFF0D223B) // ONEUI-OK: Galaxy AI panel dark bluish glow
private val GalaxyAiBgDarkMid = Color(0xFF131B33) // ONEUI-OK: Galaxy AI panel dark bluish glow
private val CheckboxUncheckedBg = Color(0x6645454A) // ONEUI-OK: Samsung Clipboard multi-select circle overlay

private enum class ActiveDrawer { NONE, WRITING_ASSIST, CLIPBOARD, EMOJI, MODE, MORE, PHOTOS }
private enum class ClipSelectionMode { NONE, PIN, DELETE }
private enum class EmojiSubTab { EMOJI, KAOMOJI, SYMBOLS }

/**
 * Exact Samsung Keyboard One UI 9 toolbar + fixed-height drawers:
 * - 44dp toolbar matching Samsung's circular pills + Paste aura + grounded Magic Cue pills
 * - Fixed-height Crossfade (150ms One UI Fast) locked to measured QWERTY height + system nav apron
 * - Full-parity Writing Assist (+ inline Composer), Multi-select Clipboard (Pin/Delete),
 *   Native Emoji/Kaomoji/Symbols drawer, Mode drawer, More drawer, and Photos drawer.
 */
@Composable
fun NudgeStripOverlay(
    hasJarvisInstalled: Boolean,
    drawerBodyHeight: Dp = 310.dp,
    navBarHeight: Dp = 48.dp,
    currentKeyboardMode: String = "standard",
    suggestedWords: List<SuggestedWordInfo> = emptyList(),
    activePackage: String = "",
    nudgesAllowedForField: Boolean = false,
    clipTextAllowedForField: Boolean = true,
    clipImageMimeTypesForField: List<String> = emptyList(),
    isFieldEmptyForClip: Boolean = true,
    drawerResetTick: Int = 0,
    onPickSuggestion: (SuggestedWordInfo) -> Unit = {},
    onSelectKeyboardMode: (String) -> Unit = {},
    onCommitText: (String) -> Unit,
    onReplaceActiveText: (String) -> Unit,
    onReadActiveText: () -> String,
    onBackspace: () -> Unit,
    onDrawerExpandedChange: (Boolean) -> Unit,
    onPasteClipboard: suspend (ClipboardEntry) -> Boolean,
    onRunWritingAssist: suspend (WritingAssistClient.Mode, String, String, String) -> WritingAssistClient.Response,
    onExecuteNudge: (NudgeItem) -> Unit,
    onInsertSuggestedReply: (String) -> Unit = {},
    onLoadPhotos: suspend (String?) -> List<KeyboardPhoto>,
    onAttachPhoto: suspend (KeyboardPhoto) -> Boolean,
    onAskJarvis: () -> Unit,
    onOpenKeyboardSettings: () -> Unit,
    onOpenHeliBoardSettings: () -> Unit,
) {
    val c = OneUi.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val nudges by NudgeRepository.nudges.collectAsState()
    val suggestedRepliesState by NudgeRepository.suggestedReplies.collectAsState()
    val settings by NudgeRepository.settings.collectAsState()
    val clipHistory by SharedClipboardManager.history.collectAsState()
    val clipSuggestion by SharedClipboardManager.suggestion.collectAsState()
    val recentEmojis by EmojiCatalog.recents.collectAsState()

    LaunchedEffect(Unit) { EmojiCatalog.init(context) }

    var activeDrawer by remember { mutableStateOf(ActiveDrawer.NONE) }

    LaunchedEffect(settings.showNudgeStrip) {
        if (!settings.showNudgeStrip && activeDrawer != ActiveDrawer.NONE) {
            activeDrawer = ActiveDrawer.NONE
            onDrawerExpandedChange(false)
        }
    }

    LaunchedEffect(drawerResetTick) {
        if (drawerResetTick > 0 && activeDrawer != ActiveDrawer.NONE) {
            activeDrawer = ActiveDrawer.NONE
            onDrawerExpandedChange(false)
        }
    }

    if (!settings.showNudgeStrip) return

    val toolbarBg = if (c.isDark) SamsungToolbarDark else SamsungToolbarLight
    val toolbarCircleBg = if (c.isDark) SamsungToolbarCircleDark else SamsungToolbarCircleLight
    val toolbarHairline = if (c.isDark) SamsungToolbarHairlineDark else SamsungToolbarHairlineLight
    val iconTint = if (c.isDark) SamsungIconTintDark else SamsungIconTintLight
    val trayBg = if (c.isDark) SamsungTrayDark else SamsungTrayLight
    val clipCardBg = if (c.isDark) SamsungClipCardDark else SamsungClipCardLight
    val activeBlue = if (c.isDark) Color(0xFF598FFF) else SamsungBlueText // ONEUI-OK: Samsung One UI 9 accent blue
    val aiBorderBrush = remember {
        Brush.linearGradient(listOf(GalaxyAiCyan, GalaxyAiBlue, GalaxyAiViolet))
    }
    val aiFillBrush = remember(c.isDark) {
        if (c.isDark) {
            Brush.horizontalGradient(listOf(PasteGlowDarkStart, PasteGlowDarkEnd))
        } else {
            Brush.horizontalGradient(listOf(PasteGlowLightStart, PasteGlowLightEnd))
        }
    }
    val pasteRimBrush = remember(c.isDark) {
        if (c.isDark) {
            Brush.verticalGradient(listOf(PasteBorderDarkTop, PasteBorderDarkBottom))
        } else {
            Brush.verticalGradient(listOf(PasteBorderLightTop, PasteBorderLightBottom))
        }
    }
    val pasteAuraColor = if (c.isDark) PasteAuraDark else PasteAuraLight
    val aiDrawerBgBrush = remember(c.isDark) {
        if (c.isDark) {
            Brush.verticalGradient(listOf(GalaxyAiBgDarkTop, GalaxyAiBgDarkMid, SamsungTrayDark))
        } else {
            Brush.verticalGradient(listOf(GalaxyAiBgLightTop, GalaxyAiBgLightMid, GalaxyAiBgLightBot))
        }
    }

    var forceIconToolbar by remember { mutableStateOf(false) }

    // Clipboard Samsung multi-select state (sk_live_clip_pin / sk_live_clip_del)
    var clipSelMode by remember { mutableStateOf(ClipSelectionMode.NONE) }
    var selectedClipIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    // Emoji native drawer state (sk_04_emoji)
    var emojiSubTab by remember { mutableStateOf(EmojiSubTab.EMOJI) }
    var emojiCategoryIdx by remember { mutableIntStateOf(1) } // 0 = Recents, 1 = Smileys (Samsung default)

    // Photos drawer state
    var activePhotoQuery by remember { mutableStateOf<String?>(null) }
    var photos by remember { mutableStateOf<List<KeyboardPhoto>>(emptyList()) }
    var isLoadingPhotos by remember { mutableStateOf(false) }
    var trayBanner by remember { mutableStateOf<String?>(null) }

    // Writing Assist state
    var activeMode by remember { mutableStateOf<WritingAssistClient.Mode?>(null) }
    var selectedTone by remember { mutableStateOf("Polite") }
    var selectedLength by remember { mutableStateOf("Medium") }
    var composerTopic by remember { mutableStateOf("") }
    var isRunningAssist by remember { mutableStateOf(false) }
    var assistResult by remember { mutableStateOf<WritingAssistClient.Response?>(null) }

    fun setDrawer(next: ActiveDrawer) {
        if (activeDrawer == next) return
        activeDrawer = next
        // Synchronously toggle keyboard wrapper in the same click frame so IME height never jumps
        onDrawerExpandedChange(next != ActiveDrawer.NONE)
        if (next != ActiveDrawer.CLIPBOARD) {
            clipSelMode = ClipSelectionMode.NONE
            selectedClipIds = emptySet()
        }
        if (next != ActiveDrawer.WRITING_ASSIST) {
            activeMode = null
            assistResult = null
            isRunningAssist = false
        }
    }

    LaunchedEffect(clipSuggestion?.id) {
        if (clipSuggestion != null) forceIconToolbar = false
    }

    LaunchedEffect(suggestedRepliesState?.lastIncomingHash, suggestedRepliesState?.timestampMs) {
        if (suggestedRepliesState != null) forceIconToolbar = false
    }

    LaunchedEffect(suggestedWords.firstOrNull()?.mWord, suggestedWords.size) {
        if (suggestedWords.isNotEmpty()) forceIconToolbar = false
    }

    fun triggerAssist(
        mode: WritingAssistClient.Mode,
        tone: String = selectedTone,
        length: String = selectedLength,
        overrideInput: String? = null,
    ) {
        activeMode = mode
        val input = (overrideInput ?: onReadActiveText()).trim()
        if (input.isBlank()) {
            assistResult = WritingAssistClient.Response(
                ok = false,
                error = if (mode == WritingAssistClient.Mode.COMPOSER) {
                    "Type a topic in your note or pick a quick prompt below, then tap Generate."
                } else {
                    "Type or select text in the message box first."
                },
            )
            return
        }
        scope.launch {
            isRunningAssist = true
            assistResult = null
            assistResult = onRunWritingAssist(mode, input, tone, length)
            isRunningAssist = false
        }
    }

    LaunchedEffect(activeDrawer, activePhotoQuery) {
        if (activeDrawer == ActiveDrawer.PHOTOS) {
            isLoadingPhotos = true
            trayBanner = null
            photos = onLoadPhotos(activePhotoQuery)
            isLoadingPhotos = false
            trayBanner = if (photos.isEmpty()) "Grant Photos or System Intelligence access in OpenNudge" else null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(toolbarBg),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(toolbarHairline),
        )

        // 1. Fixed 44dp Top Bar across ALL states (0dp height delta across every transition)
        when (activeDrawer) {
            ActiveDrawer.CLIPBOARD -> {
                if (clipSelMode == ClipSelectionMode.NONE) {
                    // Normal Clipboard bar: [Keyboard] | Clipboard     [Pin]  [Trash]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .background(c.surface)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ToolbarBareIconButton(
                            iconRes = R.drawable.oui_list_ic_keyboard,
                            contentDescription = "Back to keyboard",
                            tint = iconTint,
                            onClick = { setDrawer(ActiveDrawer.NONE) },
                        )
                        Spacer(Modifier.width(6.dp))
                        Box(Modifier.width(1.dp).height(18.dp).background(toolbarHairline))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "Clipboard",
                            style = OneUi.type.listPrimary.copy(fontSize = 18.sp, fontWeight = FontWeight.Normal),
                            color = iconTint,
                            modifier = Modifier.weight(1f),
                        )
                        ToolbarBareIconButton(
                            // ONEUI-FALLBACK: push_pin
                            iconRes = R.drawable.nudge_ic_pin,
                            contentDescription = "Pin items",
                            tint = iconTint,
                            onClick = {
                                clipSelMode = ClipSelectionMode.PIN
                                selectedClipIds = emptySet()
                            },
                        )
                        Spacer(Modifier.width(4.dp))
                        ToolbarBareIconButton(
                            // ONEUI-FALLBACK: delete
                            iconRes = R.drawable.nudge_ic_trash,
                            contentDescription = "Delete items",
                            tint = iconTint,
                            onClick = {
                                clipSelMode = ClipSelectionMode.DELETE
                                selectedClipIds = emptySet()
                            },
                        )
                    }
                } else {
                    // Exact Samsung Pin/Delete selection bar (sk_live_clip_pin / sk_live_clip_del):
                    // [<] | ( ) All                   <count> | Done/Delete
                    val allIds = clipHistory.map { it.id }.toSet()
                    val allSelected = allIds.isNotEmpty() && selectedClipIds.size == allIds.size
                    val actionLabel = if (clipSelMode == ClipSelectionMode.PIN) "Done" else "Delete"
                    val canApply = selectedClipIds.isNotEmpty()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .background(c.surface)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ToolbarBareIconButton(
                            // ONEUI-FALLBACK: keyboard_arrow_left
                            iconRes = R.drawable.nudge_ic_toolbar_toggle,
                            contentDescription = "Cancel selection",
                            tint = iconTint,
                            onClick = {
                                clipSelMode = ClipSelectionMode.NONE
                                selectedClipIds = emptySet()
                            },
                        )
                        Spacer(Modifier.width(6.dp))
                        Box(Modifier.width(1.dp).height(18.dp).background(toolbarHairline))
                        Spacer(Modifier.width(12.dp))
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .recoilClickable(RecoilKind.Button, CircleShape) {
                                    selectedClipIds = if (allSelected) emptySet() else allIds
                                }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SamsungSelectionCircle(
                                checked = allSelected,
                                onSurfaceVariant = c.onSurfaceVariant,
                                isHeader = true,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "All",
                                style = OneUi.type.listPrimary.copy(fontSize = 16.sp, fontWeight = FontWeight.Normal),
                                color = iconTint,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = selectedClipIds.size.toString(),
                            style = OneUi.type.listPrimary.copy(fontSize = 16.sp, fontWeight = FontWeight.Normal),
                            color = iconTint,
                        )
                        Spacer(Modifier.width(12.dp))
                        Box(Modifier.width(1.dp).height(18.dp).background(toolbarHairline))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = actionLabel,
                            style = OneUi.type.listPrimary.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
                            color = if (canApply) iconTint else c.onSurfaceTertiary,
                            modifier = Modifier
                                .clip(CircleShape)
                                .recoilClickable(RecoilKind.Button, CircleShape) {
                                    if (canApply) {
                                        if (clipSelMode == ClipSelectionMode.PIN) {
                                            SharedClipboardManager.applyPinSelection(selectedClipIds)
                                        } else {
                                            SharedClipboardManager.deleteEntries(selectedClipIds)
                                        }
                                        clipSelMode = ClipSelectionMode.NONE
                                        selectedClipIds = emptySet()
                                    }
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            ActiveDrawer.WRITING_ASSIST -> {
                // Exact Samsung Writing Assist top bar:
                // - 3-card home: ONLY [Keyboard] | on aqua-cyan Galaxy AI glow (NO title text!)
                // - Sub-tool active: [<] [Sparkle] <Tool name>
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .background(if (c.isDark) GalaxyAiBgDarkTop else GalaxyAiBgLightTop)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (activeMode == null) {
                        ToolbarBareIconButton(
                            iconRes = R.drawable.oui_list_ic_keyboard,
                            contentDescription = "Back to keyboard",
                            tint = iconTint,
                            onClick = { setDrawer(ActiveDrawer.NONE) },
                        )
                        Spacer(Modifier.width(6.dp))
                        Box(Modifier.width(1.dp).height(18.dp).background(toolbarHairline))
                    } else {
                        ToolbarBareIconButton(
                            // ONEUI-FALLBACK: arrow_back
                            iconRes = R.drawable.nudge_ic_back,
                            contentDescription = "Back to Writing assist",
                            tint = iconTint,
                            onClick = {
                                activeMode = null
                                assistResult = null
                                isRunningAssist = false
                            },
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            // ONEUI-FALLBACK: auto_awesome
                            painter = painterResource(R.drawable.nudge_ic_sparkle),
                            contentDescription = null,
                            tint = GalaxyAiBlue,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = activeMode?.label ?: "Writing assist",
                            style = OneUi.type.listPrimary.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
                            color = iconTint,
                            modifier = Modifier.weight(1f),
                        )
                        ToolbarBareIconButton(
                            iconRes = R.drawable.oui_list_ic_keyboard,
                            contentDescription = "Back to keyboard",
                            tint = iconTint,
                            onClick = { setDrawer(ActiveDrawer.NONE) },
                        )
                    }
                }
            }

            ActiveDrawer.EMOJI -> {
                // Exact Samsung Emoji top bar (sk_04_emoji.png): [Keyboard] | (Emoji) (:-) Kaomoji) (★ Symbols)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .background(toolbarBg)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ToolbarBareIconButton(
                        iconRes = R.drawable.oui_list_ic_keyboard,
                        contentDescription = "Back to keyboard",
                        tint = iconTint,
                        onClick = { setDrawer(ActiveDrawer.NONE) },
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.width(1.dp).height(18.dp).background(toolbarHairline))
                    Spacer(Modifier.width(14.dp))
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SamsungEmojiTabCircle(
                            label = "☺",
                            selected = emojiSubTab == EmojiSubTab.EMOJI,
                            circleBg = toolbarCircleBg,
                            activeColor = activeBlue,
                            onClick = { emojiSubTab = EmojiSubTab.EMOJI },
                        )
                        SamsungEmojiTabCircle(
                            label = ":-)",
                            selected = emojiSubTab == EmojiSubTab.KAOMOJI,
                            circleBg = toolbarCircleBg,
                            activeColor = activeBlue,
                            onClick = { emojiSubTab = EmojiSubTab.KAOMOJI },
                        )
                        SamsungEmojiTabCircle(
                            label = "★",
                            selected = emojiSubTab == EmojiSubTab.SYMBOLS,
                            circleBg = toolbarCircleBg,
                            activeColor = activeBlue,
                            onClick = { emojiSubTab = EmojiSubTab.SYMBOLS },
                        )
                    }
                }
            }

            ActiveDrawer.MODE -> {
                // Exact Samsung Mode top bar (sk_live_modes.png): [Keyboard] | Mode
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .background(c.surface)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ToolbarBareIconButton(
                        iconRes = R.drawable.oui_list_ic_keyboard,
                        contentDescription = "Back to keyboard",
                        tint = iconTint,
                        onClick = { setDrawer(ActiveDrawer.NONE) },
                    )
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.width(1.dp).height(18.dp).background(toolbarHairline))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Mode",
                        style = OneUi.type.listPrimary.copy(fontSize = 18.sp, fontWeight = FontWeight.Normal),
                        color = iconTint,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            ActiveDrawer.PHOTOS -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .background(c.surface)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ToolbarBareIconButton(
                        iconRes = R.drawable.oui_list_ic_keyboard,
                        contentDescription = "Back to keyboard",
                        tint = iconTint,
                        onClick = { setDrawer(ActiveDrawer.NONE) },
                    )
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.width(1.dp).height(18.dp).background(toolbarHairline))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = activePhotoQuery?.let { "Photos · $it" } ?: "Photos",
                        style = OneUi.type.listPrimary.copy(fontSize = 18.sp, fontWeight = FontWeight.Normal),
                        color = iconTint,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            ActiveDrawer.NONE, ActiveDrawer.MORE -> {
                // Strictly quiet Now Nudge: ONLY surface cues matching the current active app & eligible chat field
                val visibleNudges = if (nudgesAllowedForField && activePackage.isNotBlank()) {
                    nudges.filter { it.sourcePackage == activePackage }
                } else {
                    emptyList()
                }
                // Samsung-style Suggested Replies: ONLY inside allowlisted chat fields when input box is empty
                // and latest message in the active package is incoming.
                val visibleSuggestedReplies = if (
                    SuggestedRepliesEngine.isSuggestedRepliesVisible(
                        state = suggestedRepliesState,
                        nudgesAllowedForField = nudgesAllowedForField,
                        isFieldEmpty = isFieldEmptyForClip,
                        activePackage = activePackage,
                    )
                ) {
                    suggestedRepliesState?.replies.orEmpty()
                } else {
                    emptyList()
                }
                val showPredictions = activeDrawer == ActiveDrawer.NONE && !forceIconToolbar &&
                    suggestedWords.isNotEmpty()
                // Exact Samsung Honeyboard SmartCandidate visibility check:
                // - Field must be empty (cursor at 0, nothing after cursor) and allowed (not password / disableSmartCandidate)
                // - Image clip ONLY shown when active EditorInfo's contentMimeTypes accepts image/* or a compatible subtype
                val eligibleClip = clipSuggestion?.takeIf { entry ->
                    SharedClipboardManager.isPastePillEligible(
                        entry = entry,
                        clipTextAllowedForField = clipTextAllowedForField,
                        isFieldEmptyForClip = isFieldEmptyForClip,
                        acceptedMimeTypes = clipImageMimeTypesForField,
                    )
                }
                val showPasteCentered = activeDrawer == ActiveDrawer.NONE && !forceIconToolbar &&
                    !showPredictions && visibleNudges.isEmpty() && visibleSuggestedReplies.isEmpty() && eligibleClip != null
                val showSuggestedRepliesRow = activeDrawer == ActiveDrawer.NONE && !forceIconToolbar &&
                    !showPredictions && visibleSuggestedReplies.isNotEmpty()
                val showCuesRow = activeDrawer == ActiveDrawer.NONE && !forceIconToolbar &&
                    !showPredictions && !showSuggestedRepliesRow && visibleNudges.isNotEmpty()

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        showPredictions -> {
                            // Exact Samsung Keyboard live predictive text strip: [<]  word1  word2  word3  ...
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ToolbarBareIconButton(
                                    // ONEUI-FALLBACK: keyboard_arrow_left
                                    iconRes = R.drawable.nudge_ic_toolbar_toggle,
                                    contentDescription = "Toolbar",
                                    tint = iconTint,
                                    onClick = { forceIconToolbar = true },
                                )
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    suggestedWords.take(3).forEachIndexed { idx, info ->
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(40.dp)
                                                .clip(OneUiShapes.Thumb)
                                                .recoilClickable(RecoilKind.Button, OneUiShapes.Thumb) {
                                                    onPickSuggestion(info)
                                                }
                                                .padding(horizontal = 4.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = info.mWord,
                                                style = OneUi.type.listPrimary.copy(
                                                    fontSize = 16.sp,
                                                    fontWeight = if (idx == 1 && suggestedWords.size >= 2) {
                                                        FontWeight.Medium
                                                    } else {
                                                        FontWeight.Normal
                                                    },
                                                ),
                                                color = iconTint,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                                ToolbarBareIconButton(
                                    // ONEUI-FALLBACK: more_horiz
                                    iconRes = R.drawable.nudge_ic_more_dots,
                                    contentDescription = "More tools",
                                    tint = iconTint,
                                    onClick = { setDrawer(ActiveDrawer.MORE) },
                                )
                            }
                        }

                        showPasteCentered -> {
                            ToolbarBareIconButton(
                                // ONEUI-FALLBACK: keyboard_arrow_left
                                iconRes = R.drawable.nudge_ic_toolbar_toggle,
                                contentDescription = "Toolbar",
                                tint = iconTint,
                                modifier = Modifier.align(Alignment.CenterStart),
                                onClick = {
                                    // Match Samsung closeSmartCandidateAction (Llq/c;.a()): dismiss Paste pill permanently
                                    SharedClipboardManager.dismissSuggestion()
                                    forceIconToolbar = true
                                },
                            )
                            val sug = eligibleClip
                            SamsungCenteredPastePill(
                                entry = sug,
                                fillBrush = aiFillBrush,
                                rimBrush = pasteRimBrush,
                                auraColor = pasteAuraColor,
                                textColor = iconTint,
                                modifier = Modifier.align(Alignment.Center),
                                onClick = {
                                    SharedClipboardManager.dismissSuggestion()
                                    scope.launch { onPasteClipboard(sug) }
                                },
                            )
                        }

                        showSuggestedRepliesRow -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ToolbarBareIconButton(
                                    // ONEUI-FALLBACK: keyboard_arrow_left
                                    iconRes = R.drawable.nudge_ic_toolbar_toggle,
                                    contentDescription = "Toolbar",
                                    tint = iconTint,
                                    onClick = {
                                        NudgeRepository.dismissSuggestedReplies()
                                        forceIconToolbar = true
                                    },
                                )
                                Spacer(Modifier.width(6.dp))
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .horizontalScroll(rememberScrollState()),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    visibleSuggestedReplies.forEach { reply ->
                                        AiCuePill(
                                            text = reply,
                                            iconRes = R.drawable.oui_ic_foldable_send,
                                            borderBrush = aiBorderBrush,
                                            fillBrush = aiFillBrush,
                                            onClick = { onInsertSuggestedReply(reply) },
                                        )
                                    }
                                    visibleNudges
                                        .filterNot { it.kind == NudgeKind.QUICK_REPLY }
                                        .forEach { nudge ->
                                            AiCuePill(
                                                text = nudge.label,
                                                iconRes = when (nudge.kind) {
                                                    NudgeKind.CALENDAR_EVENT, NudgeKind.CALENDAR_AVAILABILITY -> R.drawable.oui_ic_summarize_notification
                                                    NudgeKind.OPEN_MAPS -> R.drawable.oui_subscreen_notification_icon_open_app
                                                    NudgeKind.PICK_PHOTOS -> R.drawable.oui_ic_screen_capture
                                                    NudgeKind.CONTACT_INFO, NudgeKind.AUTOFILL_SNIPPET -> R.drawable.oui_ic_stat_notify_email
                                                    NudgeKind.BOOKING_RECALL, NudgeKind.MATH_RESULT, NudgeKind.SET_TIMER -> R.drawable.oui_ic_info
                                                    NudgeKind.QUICK_REPLY -> R.drawable.oui_ic_foldable_send
                                                },
                                                borderBrush = aiBorderBrush,
                                                fillBrush = aiFillBrush,
                                                onClick = {
                                                    if (nudge.kind == NudgeKind.PICK_PHOTOS) {
                                                        activePhotoQuery = nudge.photoQuery
                                                        setDrawer(ActiveDrawer.PHOTOS)
                                                    } else {
                                                        onExecuteNudge(nudge)
                                                    }
                                                },
                                            )
                                        }
                                }
                            }
                        }

                        showCuesRow -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ToolbarBareIconButton(
                                    // ONEUI-FALLBACK: keyboard_arrow_left
                                    iconRes = R.drawable.nudge_ic_toolbar_toggle,
                                    contentDescription = "Toolbar",
                                    tint = iconTint,
                                    onClick = { forceIconToolbar = true },
                                )
                                Spacer(Modifier.width(6.dp))
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .horizontalScroll(rememberScrollState()),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    visibleNudges.forEach { nudge ->
                                        AiCuePill(
                                            text = nudge.label,
                                            iconRes = when (nudge.kind) {
                                                NudgeKind.CALENDAR_EVENT, NudgeKind.CALENDAR_AVAILABILITY -> R.drawable.oui_ic_summarize_notification
                                                NudgeKind.OPEN_MAPS -> R.drawable.oui_subscreen_notification_icon_open_app
                                                NudgeKind.PICK_PHOTOS -> R.drawable.oui_ic_screen_capture
                                                NudgeKind.CONTACT_INFO, NudgeKind.AUTOFILL_SNIPPET -> R.drawable.oui_ic_stat_notify_email
                                                NudgeKind.BOOKING_RECALL, NudgeKind.MATH_RESULT, NudgeKind.SET_TIMER -> R.drawable.oui_ic_info
                                                NudgeKind.QUICK_REPLY -> R.drawable.oui_ic_foldable_send
                                            },
                                            borderBrush = aiBorderBrush,
                                            fillBrush = aiFillBrush,
                                            onClick = {
                                                if (nudge.kind == NudgeKind.PICK_PHOTOS) {
                                                    activePhotoQuery = nudge.photoQuery
                                                    setDrawer(ActiveDrawer.PHOTOS)
                                                } else {
                                                    onExecuteNudge(nudge)
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        else -> {
                            // Exact Samsung Keyboard One UI 9 circular-pill toolbar (sk_01_main.png)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceAround,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SamsungCircleToolbarButton(
                                    // ONEUI-FALLBACK: sentiment_satisfied
                                    iconRes = R.drawable.nudge_ic_emoji_outlined,
                                    contentDescription = "Emoji",
                                    circleBg = toolbarCircleBg,
                                    tint = iconTint,
                                    onClick = { setDrawer(ActiveDrawer.EMOJI) },
                                )
                                SamsungCircleToolbarButton(
                                    // ONEUI-FALLBACK: auto_awesome
                                    iconRes = R.drawable.nudge_ic_sparkle,
                                    contentDescription = "Writing assist",
                                    circleBg = toolbarCircleBg,
                                    tint = iconTint,
                                    onClick = { setDrawer(ActiveDrawer.WRITING_ASSIST) },
                                )
                                if (hasJarvisInstalled) {
                                    SamsungCircleToolbarButton(
                                        // ONEUI-FALLBACK: translate
                                        iconRes = R.drawable.nudge_ic_translate_outlined,
                                        contentDescription = "Jarvis",
                                        circleBg = toolbarCircleBg,
                                        tint = iconTint,
                                        onClick = {
                                            setDrawer(ActiveDrawer.NONE)
                                            onAskJarvis()
                                        },
                                    )
                                } else {
                                    SamsungCircleToolbarButton(
                                        iconRes = R.drawable.oui_ic_screen_capture,
                                        contentDescription = "Photos",
                                        circleBg = toolbarCircleBg,
                                        tint = iconTint,
                                        onClick = {
                                            activePhotoQuery = null
                                            setDrawer(ActiveDrawer.PHOTOS)
                                        },
                                    )
                                }
                                SamsungCircleToolbarButton(
                                    // ONEUI-FALLBACK: content_paste
                                    iconRes = R.drawable.nudge_ic_clipboard,
                                    contentDescription = "Clipboard",
                                    circleBg = toolbarCircleBg,
                                    tint = iconTint,
                                    onClick = { setDrawer(ActiveDrawer.CLIPBOARD) },
                                )
                                SamsungCircleToolbarButton(
                                    // ONEUI-FALLBACK: keyboard_modes
                                    iconRes = R.drawable.nudge_ic_modes,
                                    contentDescription = "Mode",
                                    circleBg = toolbarCircleBg,
                                    tint = iconTint,
                                    onClick = { setDrawer(ActiveDrawer.MODE) },
                                )
                                SamsungCircleToolbarButton(
                                    // ONEUI-FALLBACK: settings
                                    iconRes = R.drawable.nudge_ic_setting_outlined,
                                    contentDescription = "Settings",
                                    circleBg = toolbarCircleBg,
                                    tint = iconTint,
                                    onClick = {
                                        setDrawer(ActiveDrawer.NONE)
                                        onOpenKeyboardSettings()
                                    },
                                )
                                ToolbarBareIconButton(
                                    // ONEUI-FALLBACK: more_horiz
                                    iconRes = R.drawable.nudge_ic_more_dots,
                                    contentDescription = "More tools",
                                    tint = iconTint,
                                    onClick = {
                                        setDrawer(
                                            if (activeDrawer == ActiveDrawer.MORE) ActiveDrawer.NONE else ActiveDrawer.MORE,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Fixed-height drawer body matching exact measured QWERTY height + bottom system nav apron
        if (activeDrawer != ActiveDrawer.NONE) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(drawerBodyHeight),
            ) {
                Crossfade(
                    targetState = activeDrawer,
                    animationSpec = tween(durationMillis = 150),
                    label = "samsung_drawer_crossfade",
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) { drawer ->
                    when (drawer) {
                        ActiveDrawer.WRITING_ASSIST -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(aiDrawerBgBrush)
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (activeMode == null) {
                                    // Exact Samsung Writing Assist 3-card layout (Card 1: 3 tools, Card 2: 2 tools, Card 3: Composer)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(108.dp)
                                            .clip(OneUiShapes.Card)
                                            .background(c.surface),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        AssistGridItem(
                                            label = "Spelling and\ngrammar",
                                            // ONEUI-FALLBACK: spellcheck
                                            iconRes = R.drawable.nudge_ic_spell,
                                            selected = false,
                                            modifier = Modifier.weight(1f).fillMaxHeight(),
                                            onClick = { triggerAssist(WritingAssistClient.Mode.SPELLING_GRAMMAR) },
                                        )
                                        VerticalHairline(height = 56.dp)
                                        AssistGridItem(
                                            label = "Writing style",
                                            // ONEUI-FALLBACK: auto_fix_high
                                            iconRes = R.drawable.nudge_ic_style,
                                            selected = false,
                                            modifier = Modifier.weight(1f).fillMaxHeight(),
                                            onClick = { triggerAssist(WritingAssistClient.Mode.WRITING_STYLE) },
                                        )
                                        VerticalHairline(height = 56.dp)
                                        AssistGridItem(
                                            label = "Summarise",
                                            // ONEUI-FALLBACK: notes
                                            iconRes = R.drawable.nudge_ic_summarise,
                                            selected = false,
                                            modifier = Modifier.weight(1f).fillMaxHeight(),
                                            onClick = { triggerAssist(WritingAssistClient.Mode.SUMMARISE) },
                                        )
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp)
                                            .clip(OneUiShapes.Card)
                                            .background(c.surface),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        AssistInlineItem(
                                            label = "Bullet point",
                                            // ONEUI-FALLBACK: format_list_bulleted
                                            iconRes = R.drawable.nudge_ic_bullets,
                                            selected = false,
                                            modifier = Modifier.weight(1f).fillMaxHeight(),
                                            onClick = { triggerAssist(WritingAssistClient.Mode.BULLET_POINT) },
                                        )
                                        VerticalHairline(height = 22.dp)
                                        AssistInlineItem(
                                            label = "Table",
                                            // ONEUI-FALLBACK: table_chart
                                            iconRes = R.drawable.nudge_ic_table,
                                            selected = false,
                                            modifier = Modifier.weight(1f).fillMaxHeight(),
                                            onClick = { triggerAssist(WritingAssistClient.Mode.TABLE) },
                                        )
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp)
                                            .clip(OneUiShapes.Card)
                                            .background(c.surface)
                                            .recoilClickable(RecoilKind.Card, OneUiShapes.Card) {
                                                composerTopic = onReadActiveText().take(125)
                                                activeMode = WritingAssistClient.Mode.COMPOSER
                                                assistResult = null
                                            },
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            // ONEUI-FALLBACK: edit_square
                                            painter = painterResource(R.drawable.nudge_ic_composer),
                                            contentDescription = null,
                                            tint = iconTint,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "Composer",
                                            style = OneUi.type.listPrimary.copy(fontSize = 15.sp),
                                            color = iconTint,
                                        )
                                    }
                                } else if (activeMode == WritingAssistClient.Mode.COMPOSER && assistResult == null && !isRunningAssist) {
                                    // Exact Samsung Composer inline view (sk_live_06_assist_composer.png)
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(OneUiShapes.Card)
                                            .background(c.surface)
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = composerTopic.ifBlank {
                                                "Type your main idea in the message box, or pick a starter below."
                                            },
                                            style = OneUi.type.body,
                                            color = if (composerTopic.isBlank()) c.onSurfaceTertiary else c.onSurface,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            listOf(
                                                "Polite follow-up",
                                                "Reschedule meeting",
                                                "Quick thank you",
                                                "Running 10 min late",
                                            ).forEach { starter ->
                                                OneUiChip(
                                                    text = starter,
                                                    selected = composerTopic == starter,
                                                    onClick = { composerTopic = starter },
                                                )
                                            }
                                        }
                                    }

                                    // Side-by-side Length & Tone capsule selectors (sk_live_06_assist_composer.png)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        SamsungCyclePill(
                                            label = selectedLength,
                                            modifier = Modifier.weight(1f),
                                            onClick = {
                                                val idx = WritingAssistClient.LENGTHS.indexOf(selectedLength)
                                                selectedLength = WritingAssistClient.LENGTHS[(idx + 1) % WritingAssistClient.LENGTHS.size]
                                            },
                                        )
                                        SamsungCyclePill(
                                            label = selectedTone,
                                            modifier = Modifier.weight(1f),
                                            onClick = {
                                                val idx = WritingAssistClient.TONES.indexOf(selectedTone)
                                                selectedTone = WritingAssistClient.TONES[(idx + 1) % WritingAssistClient.TONES.size]
                                            },
                                        )
                                    }

                                    val canGenerate = composerTopic.isNotBlank() || onReadActiveText().isNotBlank()
                                    Box(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .height(42.dp)
                                                .clip(CircleShape)
                                                .background(if (canGenerate) c.surface else c.surfaceContainer)
                                                .recoilClickable(RecoilKind.Button, CircleShape) {
                                                    val topic = composerTopic.ifBlank { onReadActiveText() }
                                                    triggerAssist(
                                                        mode = WritingAssistClient.Mode.COMPOSER,
                                                        tone = selectedTone,
                                                        length = selectedLength,
                                                        overrideInput = topic,
                                                    )
                                                }
                                                .padding(horizontal = 32.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = "Generate",
                                                style = OneUi.type.listPrimary.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                                                color = if (canGenerate) iconTint else c.onSurfaceTertiary,
                                            )
                                        }
                                    }
                                } else {
                                    // Writing Assist active tool result view (with Tone strip for Writing Style)
                                    if (activeMode == WritingAssistClient.Mode.WRITING_STYLE) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            WritingAssistClient.TONES.forEach { tone ->
                                                OneUiChip(
                                                    text = tone,
                                                    selected = selectedTone == tone,
                                                    onClick = {
                                                        selectedTone = tone
                                                        triggerAssist(WritingAssistClient.Mode.WRITING_STYLE, tone = tone)
                                                    },
                                                )
                                            }
                                        }
                                    }

                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(OneUiShapes.Card)
                                            .background(c.surface)
                                            .border(1.dp, aiBorderBrush, OneUiShapes.Card)
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            text = if (isRunningAssist) {
                                                "Generating with Writing assist..."
                                            } else {
                                                assistResult?.engine ?: (activeMode?.label ?: "Writing assist")
                                            },
                                            style = OneUi.type.caption,
                                            color = GalaxyAiBlue,
                                        )

                                        val res = assistResult
                                        if (res != null) {
                                            if (res.ok) {
                                                Text(
                                                    text = res.text,
                                                    style = OneUi.type.body,
                                                    color = c.onSurface,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(max = 115.dp)
                                                        .verticalScroll(rememberScrollState()),
                                                )
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.End,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .height(34.dp)
                                                            .clip(CircleShape)
                                                            .background(c.surfaceContainer)
                                                            .recoilClickable(RecoilKind.Button, CircleShape) {
                                                                onCommitText(res.text)
                                                                setDrawer(ActiveDrawer.NONE)
                                                            }
                                                            .padding(horizontal = 14.dp),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Text("Insert", style = OneUi.type.chip, color = c.onSurface)
                                                    }
                                                    Spacer(Modifier.width(8.dp))
                                                    AiCuePill(
                                                        text = "Replace",
                                                        iconRes = R.drawable.oui_ms_check_circle,
                                                        borderBrush = aiBorderBrush,
                                                        fillBrush = aiFillBrush,
                                                        onClick = {
                                                            onReplaceActiveText(res.text)
                                                            setDrawer(ActiveDrawer.NONE)
                                                        },
                                                    )
                                                }
                                            } else {
                                                Text(res.error, style = OneUi.type.body, color = c.onSurfaceVariant)
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.End,
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .height(34.dp)
                                                            .clip(CircleShape)
                                                            .background(c.surfaceContainer)
                                                            .recoilClickable(RecoilKind.Button, CircleShape) {
                                                                val m = activeMode ?: return@recoilClickable
                                                                triggerAssist(
                                                                    mode = m,
                                                                    tone = selectedTone,
                                                                    length = selectedLength,
                                                                    overrideInput = if (m == WritingAssistClient.Mode.COMPOSER) {
                                                                        composerTopic.ifBlank { onReadActiveText() }
                                                                    } else {
                                                                        null
                                                                    },
                                                                )
                                                            }
                                                            .padding(horizontal = 14.dp),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Text("Retry", style = OneUi.type.chip, color = c.onSurface)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        ActiveDrawer.CLIPBOARD -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(c.surface),
                            ) {
                                if (clipHistory.isEmpty()) {
                                    Box(
                                        modifier = Modifier.fillMaxSize().padding(24.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "No copied items yet. Copied text and screenshots appear here and sync across your OpenNudge devices on Wi-Fi.",
                                            style = OneUi.type.body,
                                            color = c.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                } else {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        clipHistory.chunked(3).forEach { rowItems ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                rowItems.forEach { entry ->
                                                    val isSel = entry.id in selectedClipIds
                                                    SamsungClipboardTile(
                                                        entry = entry,
                                                        cardBg = clipCardBg,
                                                        textColor = iconTint,
                                                        selectionMode = clipSelMode != ClipSelectionMode.NONE,
                                                        selected = isSel,
                                                        modifier = Modifier.weight(1f),
                                                        onClick = {
                                                            if (clipSelMode != ClipSelectionMode.NONE) {
                                                                selectedClipIds = if (isSel) {
                                                                    selectedClipIds - entry.id
                                                                } else {
                                                                    selectedClipIds + entry.id
                                                                }
                                                            } else {
                                                                scope.launch {
                                                                    val ok = onPasteClipboard(entry)
                                                                    if (ok) setDrawer(ActiveDrawer.NONE)
                                                                }
                                                            }
                                                        },
                                                    )
                                                }
                                                repeat(3 - rowItems.size) {
                                                    Spacer(Modifier.weight(1f))
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(52.dp))
                                    }
                                }

                                FloatingBackspacePill(
                                    isDark = c.isDark,
                                    iconTint = iconTint,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(end = 14.dp, bottom = 10.dp),
                                    onClick = onBackspace,
                                )
                            }
                        }

                        ActiveDrawer.EMOJI -> {
                            // Native Samsung One UI 9 Emoji / Kaomoji / Symbols drawer (sk_04_emoji.png)
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(c.surface),
                            ) {
                                Column(Modifier.fillMaxSize()) {
                                    if (emojiSubTab == EmojiSubTab.EMOJI) {
                                        // Category tab row (Recents + 8 categories)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(34.dp)
                                                .background(c.surface)
                                                .padding(horizontal = 6.dp),
                                            horizontalArrangement = Arrangement.SpaceAround,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            val tabBadges = listOf("🕒") + EmojiCatalog.categories.map { it.badge }
                                            tabBadges.forEachIndexed { idx, badge ->
                                                val isActive = emojiCategoryIdx == idx
                                                Box(
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .clip(CircleShape)
                                                        .background(if (isActive) activeBlue.copy(alpha = 0.14f) else Color.Transparent)
                                                        .recoilClickable(RecoilKind.Button, CircleShape) {
                                                            emojiCategoryIdx = idx
                                                        },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(
                                                        text = badge,
                                                        fontSize = 15.sp,
                                                        color = if (isActive) activeBlue else c.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }
                                        Box(Modifier.fillMaxWidth().height(0.5.dp).background(toolbarHairline))

                                        val emojiList = if (emojiCategoryIdx == 0) {
                                            recentEmojis
                                        } else {
                                            EmojiCatalog.categories[(emojiCategoryIdx - 1).coerceIn(0, EmojiCatalog.categories.lastIndex)].emojis
                                        }
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(1f)
                                                .verticalScroll(rememberScrollState())
                                                .padding(horizontal = 6.dp, vertical = 4.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            emojiList.chunked(8).forEach { rowEmojis ->
                                                Row(Modifier.fillMaxWidth()) {
                                                    rowEmojis.forEach { emoji ->
                                                        Box(
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .height(38.dp)
                                                                .clip(CircleShape)
                                                                .recoilClickable(RecoilKind.Button, CircleShape) {
                                                                    EmojiCatalog.recordRecent(context, emoji)
                                                                    onCommitText(emoji)
                                                                },
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            Text(text = emoji, fontSize = 23.sp)
                                                        }
                                                    }
                                                    repeat(8 - rowEmojis.size) { Spacer(Modifier.weight(1f)) }
                                                }
                                            }
                                            Spacer(Modifier.height(48.dp))
                                        }
                                    } else if (emojiSubTab == EmojiSubTab.KAOMOJI) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .verticalScroll(rememberScrollState())
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            EmojiCatalog.kaomoji.chunked(3).forEach { rowItems ->
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    rowItems.forEach { item ->
                                                        Box(
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .height(40.dp)
                                                                .clip(RoundedCornerShape(12.dp))
                                                                .background(clipCardBg)
                                                                .recoilClickable(RecoilKind.Button, RoundedCornerShape(12.dp)) {
                                                                    onCommitText(item)
                                                                },
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            Text(
                                                                text = item,
                                                                style = OneUi.type.body.copy(fontSize = 13.sp),
                                                                color = iconTint,
                                                                maxLines = 1,
                                                            )
                                                        }
                                                    }
                                                    repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                                                }
                                            }
                                            Spacer(Modifier.height(48.dp))
                                        }
                                    } else {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .verticalScroll(rememberScrollState())
                                                .padding(horizontal = 8.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            EmojiCatalog.quickSymbols.chunked(8).forEach { rowSyms ->
                                                Row(Modifier.fillMaxWidth()) {
                                                    rowSyms.forEach { sym ->
                                                        Box(
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .height(40.dp)
                                                                .clip(CircleShape)
                                                                .recoilClickable(RecoilKind.Button, CircleShape) {
                                                                    onCommitText(sym)
                                                                },
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            Text(text = sym, fontSize = 20.sp, color = iconTint)
                                                        }
                                                    }
                                                    repeat(8 - rowSyms.size) { Spacer(Modifier.weight(1f)) }
                                                }
                                            }
                                            Spacer(Modifier.height(48.dp))
                                        }
                                    }
                                }

                                FloatingBackspacePill(
                                    isDark = c.isDark,
                                    iconTint = iconTint,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(end = 14.dp, bottom = 10.dp),
                                    onClick = onBackspace,
                                )
                            }
                        }

                        ActiveDrawer.MODE -> {
                            // Exact Samsung Mode drawer (sk_live_modes.png)
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(c.surface)
                                    .padding(horizontal = 24.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SamsungModeOption(
                                    label = "Standard\nkeyboard",
                                    iconRes = R.drawable.oui_list_ic_keyboard,
                                    selected = currentKeyboardMode == "standard",
                                    activeColor = activeBlue,
                                    inactiveColor = iconTint,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        setDrawer(ActiveDrawer.NONE)
                                        onSelectKeyboardMode("standard")
                                    },
                                )
                                SamsungModeOption(
                                    label = "One-handed\nkeyboard",
                                    // ONEUI-FALLBACK: keyboard_modes
                                    iconRes = R.drawable.nudge_ic_modes,
                                    selected = currentKeyboardMode == "one_handed",
                                    activeColor = activeBlue,
                                    inactiveColor = iconTint,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        setDrawer(ActiveDrawer.NONE)
                                        onSelectKeyboardMode("one_handed")
                                    },
                                )
                                SamsungModeOption(
                                    label = "Floating\nkeyboard",
                                    iconRes = R.drawable.oui_ic_quick_settings,
                                    selected = currentKeyboardMode == "floating",
                                    activeColor = activeBlue,
                                    inactiveColor = iconTint,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        setDrawer(ActiveDrawer.NONE)
                                        onSelectKeyboardMode("floating")
                                    },
                                )
                            }
                        }

                        ActiveDrawer.MORE -> {
                            // Exact Samsung More drawer (sk_06_more_real.png)
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(toolbarBg)
                                    .padding(horizontal = 16.dp, vertical = 22.dp),
                                verticalArrangement = Arrangement.spacedBy(20.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceAround,
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    SamsungMoreTile(
                                        label = "Settings",
                                        // ONEUI-FALLBACK: settings
                                        iconRes = R.drawable.nudge_ic_setting_outlined,
                                        circleBg = toolbarCircleBg,
                                        tint = iconTint,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            setDrawer(ActiveDrawer.NONE)
                                            onOpenKeyboardSettings()
                                        },
                                    )
                                    SamsungMoreTile(
                                        label = "One-handed\nkeyboard",
                                        // ONEUI-FALLBACK: keyboard_modes
                                        iconRes = R.drawable.nudge_ic_modes,
                                        circleBg = toolbarCircleBg,
                                        tint = iconTint,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            setDrawer(ActiveDrawer.NONE)
                                            onSelectKeyboardMode(
                                                if (currentKeyboardMode == "one_handed") "standard" else "one_handed",
                                            )
                                        },
                                    )
                                    SamsungMoreTile(
                                        label = "Photos",
                                        iconRes = R.drawable.oui_ic_screen_capture,
                                        circleBg = toolbarCircleBg,
                                        tint = iconTint,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            activePhotoQuery = null
                                            setDrawer(ActiveDrawer.PHOTOS)
                                        },
                                    )
                                    SamsungMoreTile(
                                        label = "Keyboard\nengine",
                                        iconRes = R.drawable.oui_ic_quick_settings,
                                        circleBg = toolbarCircleBg,
                                        tint = iconTint,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            setDrawer(ActiveDrawer.NONE)
                                            onOpenHeliBoardSettings()
                                        },
                                    )
                                }
                            }
                        }

                        ActiveDrawer.PHOTOS -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(c.surface),
                            ) {
                                when {
                                    isLoadingPhotos -> {
                                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            Text("Loading photos...", style = OneUi.type.body, color = c.onSurfaceVariant)
                                        }
                                    }
                                    trayBanner != null && photos.isEmpty() -> {
                                        Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                                            Text(trayBanner!!, style = OneUi.type.body, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
                                        }
                                    }
                                    else -> {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .verticalScroll(rememberScrollState())
                                                .padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            if (trayBanner != null) {
                                                Text(
                                                    text = trayBanner!!,
                                                    style = OneUi.type.caption,
                                                    color = c.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                            photos.chunked(3).forEach { rowPhotos ->
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    rowPhotos.forEach { photo ->
                                                        Box(
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .aspectRatio(1f)
                                                                .clip(RoundedCornerShape(16.dp))
                                                                .background(clipCardBg)
                                                                .recoilClickable(RecoilKind.Card, RoundedCornerShape(16.dp)) {
                                                                    scope.launch {
                                                                        val ok = onAttachPhoto(photo)
                                                                        if (ok) setDrawer(ActiveDrawer.NONE)
                                                                        else trayBanner = "This field does not accept image attachments"
                                                                    }
                                                                },
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            if (photo.thumbnail != null) {
                                                                Image(
                                                                    bitmap = photo.thumbnail.asImageBitmap(),
                                                                    contentDescription = photo.displayName,
                                                                    contentScale = ContentScale.Crop,
                                                                    modifier = Modifier.fillMaxSize(),
                                                                )
                                                            } else {
                                                                Text(
                                                                    text = photo.displayName.take(10),
                                                                    style = OneUi.type.caption,
                                                                    color = c.onSurfaceVariant,
                                                                    textAlign = TextAlign.Center,
                                                                    modifier = Modifier.padding(6.dp),
                                                                )
                                                            }
                                                        }
                                                    }
                                                    repeat(3 - rowPhotos.size) {
                                                        Spacer(Modifier.weight(1f))
                                                    }
                                                }
                                            }
                                            Spacer(Modifier.height(12.dp))
                                        }
                                    }
                                }
                            }
                        }

                        ActiveDrawer.NONE -> Unit
                    }
                }

                // Bottom system IME nav-bar apron (#E4E4E7 / #010102) so drawer content & Backspace never overlap [keyboard] / [v]
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(navBarHeight)
                        .background(trayBg),
                )
            }
        }
    }
}

@Composable
private fun FloatingBackspacePill(
    isDark: Boolean,
    iconTint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = OneUi.colors
    Box(
        modifier = modifier
            .size(46.dp)
            .shadow(elevation = if (isDark) 0.dp else 4.dp, shape = CircleShape)
            .clip(CircleShape)
            .background(if (isDark) SamsungToolbarCircleDark else c.surface)
            .then(if (isDark) Modifier.border(0.75.dp, c.glassRim, CircleShape) else Modifier)
            .recoilClickable(RecoilKind.Button, CircleShape, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            // ONEUI-FALLBACK: backspace
            painter = painterResource(R.drawable.nudge_ic_backspace_key),
            contentDescription = "Backspace",
            tint = iconTint,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun SamsungSelectionCircle(
    checked: Boolean,
    onSurfaceVariant: Color,
    isHeader: Boolean = false,
) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(
                when {
                    checked -> SamsungBlueActive
                    isHeader -> Color.Transparent
                    else -> CheckboxUncheckedBg
                },
            )
            .border(
                width = 1.5.dp,
                color = when {
                    checked -> SamsungBlueActive
                    isHeader -> onSurfaceVariant
                    else -> Color(0xFFFCFCFF)
                },
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                // ONEUI-FALLBACK: check
                painter = painterResource(R.drawable.nudge_ic_check),
                contentDescription = "Selected",
                tint = Color.White,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun SamsungEmojiTabCircle(
    label: String,
    selected: Boolean,
    circleBg: Color,
    activeColor: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(if (selected) SamsungBlueActive.copy(alpha = 0.22f) else circleBg)
            .border(
                width = if (selected) 1.5.dp else 0.dp,
                color = if (selected) SamsungBlueActive else Color.Transparent,
                shape = CircleShape,
            )
            .recoilClickable(RecoilKind.Button, CircleShape, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = if (label.length > 1) 12.sp else 17.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) activeColor else OneUi.colors.onSurface,
        )
    }
}

@Composable
private fun SamsungCyclePill(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = OneUi.colors
    Row(
        modifier = modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(c.surface)
            .recoilClickable(RecoilKind.Button, CircleShape, onClick = onClick)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = OneUi.type.listPrimary.copy(fontSize = 14.5.sp, fontWeight = FontWeight.Medium),
            color = c.onSurface,
        )
        Text(
            text = "▾",
            fontSize = 14.sp,
            color = c.onSurfaceVariant,
        )
    }
}

@Composable
private fun SamsungModeOption(
    label: String,
    iconRes: Int,
    selected: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tint = if (selected) activeColor else inactiveColor
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .recoilClickable(RecoilKind.Button, RoundedCornerShape(16.dp), onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(30.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = label,
            style = OneUi.type.caption.copy(
                fontSize = 13.5.sp,
                lineHeight = 18.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            ),
            color = tint,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SamsungCircleToolbarButton(
    iconRes: Int,
    contentDescription: String,
    circleBg: Color,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(35.dp)
            .clip(CircleShape)
            .background(circleBg)
            .recoilClickable(RecoilKind.Button, CircleShape, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
private fun ToolbarBareIconButton(
    iconRes: Int,
    contentDescription: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(CircleShape)
            .recoilClickable(RecoilKind.Button, CircleShape, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(21.dp),
        )
    }
}

@Composable
private fun SamsungMoreTile(
    label: String,
    iconRes: Int,
    circleBg: Color,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = OneUi.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .recoilClickable(RecoilKind.Button, RoundedCornerShape(16.dp), onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(circleBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = label,
            style = OneUi.type.caption.copy(fontSize = 12.5.sp, lineHeight = 16.sp),
            color = c.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}

@Composable
private fun SamsungCenteredPastePill(
    entry: ClipboardEntry,
    fillBrush: Brush,
    rimBrush: Brush,
    auraColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val thumb by produceState(initialValue = SharedClipboardManager.thumbnailFor(entry.id), entry.id) {
        if (value == null && entry.imageUri != null) {
            value = SharedClipboardManager.loadThumbnail(context, entry)
        }
    }
    val label = when {
        entry.imageUri != null -> "Paste"
        entry.sensitive -> "Paste"
        else -> {
            val clean = entry.text.replace('\n', ' ').trim()
            if (clean.length <= 18 && clean.isNotEmpty()) clean else "Paste"
        }
    }

    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(auraColor)
            .padding(2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(34.dp)
                .clip(CircleShape)
                .background(fillBrush)
                .border(1.dp, rimBrush, CircleShape)
                .recoilClickable(RecoilKind.Button, CircleShape, onClick = onClick)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val thumbBmp = thumb
            if (thumbBmp != null) {
                Image(
                    bitmap = thumbBmp.asImageBitmap(),
                    contentDescription = "Copied image",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(20.dp).clip(OneUiShapes.Thumb),
                )
            } else {
                Icon(
                    // ONEUI-FALLBACK: content_paste
                    painter = painterResource(R.drawable.nudge_ic_clipboard),
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(Modifier.width(7.dp))
            Text(
                text = label,
                style = OneUi.type.chip.copy(fontSize = 14.5.sp, fontWeight = FontWeight.Normal),
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AiCuePill(
    text: String,
    iconRes: Int,
    borderBrush: Brush,
    fillBrush: Brush,
    onClick: () -> Unit,
) {
    val c = OneUi.colors
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(CircleShape)
            .background(fillBrush)
            .border(1.dp, borderBrush, CircleShape)
            .recoilClickable(RecoilKind.Button, CircleShape, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = GalaxyAiBlue,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            style = OneUi.type.chip.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
            color = c.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SamsungClipboardTile(
    entry: ClipboardEntry,
    cardBg: Color,
    textColor: Color,
    selectionMode: Boolean,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val thumb by produceState(initialValue = SharedClipboardManager.thumbnailFor(entry.id), entry.id) {
        if (value == null && entry.imageUri != null) {
            value = SharedClipboardManager.loadThumbnail(context, entry)
        }
    }
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .aspectRatio(0.92f)
            .clip(shape)
            .background(cardBg)
            .recoilClickable(RecoilKind.Card, shape, onClick = onClick),
    ) {
        val thumbBmp = thumb
        if (thumbBmp != null) {
            Image(
                bitmap = thumbBmp.asImageBitmap(),
                contentDescription = "Clipboard image",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (entry.imageUri != null) {
            // Clean photo placeholder when Android revoked temporary URI permission on an older clip
            Column(
                modifier = Modifier.fillMaxSize().padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.oui_ic_screen_capture),
                    contentDescription = "Saved image",
                    tint = OneUi.colors.onSurfaceVariant,
                    modifier = Modifier.size(26.dp),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Screenshot",
                    style = OneUi.type.caption,
                    color = OneUi.colors.onSurfaceVariant,
                )
            }
        } else {
            Text(
                text = entry.text.trim().ifBlank { "Copied clip" },
                style = OneUi.type.body.copy(fontSize = 14.sp, lineHeight = 19.sp),
                color = textColor,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(10.dp),
            )
        }

        // Exact Samsung Pin/Delete top-left circular checkbox overlay (sk_live_clip_pin / sk_live_clip_del)
        if (selectionMode) {
            Box(modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
                SamsungSelectionCircle(
                    checked = selected,
                    onSurfaceVariant = OneUi.colors.onSurfaceVariant,
                )
            }
        } else if (entry.pinned) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color(0x991D1D20)), // ONEUI-OK: Samsung Clipboard pin badge
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    // ONEUI-FALLBACK: push_pin
                    painter = painterResource(R.drawable.nudge_ic_pin),
                    contentDescription = "Pinned",
                    tint = Color.White,
                    modifier = Modifier.size(12.dp),
                )
            }
        }

        // Cross-device sync badge in bottom-right ONLY for clips synced from another device
        if (SharedClipboardManager.isFromRemoteDevice(entry)) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xA64A4A4F)), // ONEUI-OK: Samsung Clipboard sync badge
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.oui_list_ic_mobile),
                    contentDescription = "Synced from ${entry.sourceDevice}",
                    tint = Color.White,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

@Composable
private fun AssistGridItem(
    label: String,
    iconRes: Int,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = OneUi.colors
    Column(
        modifier = modifier
            .clip(OneUiShapes.Thumb)
            .recoilClickable(RecoilKind.Button, OneUiShapes.Thumb, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = label,
            tint = if (selected) GalaxyAiBlue else c.onSurface,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = label,
            style = OneUi.type.body.copy(fontSize = 13.5.sp, lineHeight = 17.sp),
            color = if (selected) GalaxyAiBlue else c.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}

@Composable
private fun AssistInlineItem(
    label: String,
    iconRes: Int,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = OneUi.colors
    Row(
        modifier = modifier
            .clip(OneUiShapes.Thumb)
            .recoilClickable(RecoilKind.Button, OneUiShapes.Thumb, onClick = onClick)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = label,
            tint = if (selected) GalaxyAiBlue else c.onSurface,
            modifier = Modifier.size(19.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = OneUi.type.listPrimary.copy(fontSize = 15.sp),
            color = if (selected) GalaxyAiBlue else c.onSurface,
        )
    }
}

@Composable
private fun VerticalHairline(height: Dp = 24.dp) {
    Box(
        modifier = Modifier
            .width(0.75.dp)
            .height(height)
            .background(OneUi.colors.divider),
    )
}
