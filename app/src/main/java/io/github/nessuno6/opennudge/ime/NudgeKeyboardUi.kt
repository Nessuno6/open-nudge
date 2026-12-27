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
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import io.github.nessuno6.opennudge.R
import io.github.nessuno6.opennudge.core.ClipboardEntry
import io.github.nessuno6.opennudge.core.NudgeItem
import io.github.nessuno6.opennudge.core.NudgeKind
import io.github.nessuno6.opennudge.core.NudgeRepository
import io.github.nessuno6.opennudge.core.SharedClipboardManager
import io.github.nessuno6.opennudge.core.WritingAssistClient
import io.github.nessuno6.opennudge.ui.oneui.OneUi
import io.github.nessuno6.opennudge.ui.oneui.OneUiChip
import io.github.nessuno6.opennudge.ui.oneui.OneUiShapes
import io.github.nessuno6.opennudge.ui.oneui.RecoilKind
import io.github.nessuno6.opennudge.ui.oneui.recoilClickable
import kotlinx.coroutines.launch

// Exact Samsung One UI 9 Keyboard & Galaxy AI bluish gradient tokens (measured from S25 Ultra)
private val GalaxyAiCyan = Color(0xFF2FC6F5) // ONEUI-OK: Galaxy AI brand gradient
private val GalaxyAiBlue = Color(0xFF3E6BFF) // ONEUI-OK: Galaxy AI brand gradient
private val GalaxyAiViolet = Color(0xFF8A5CFF) // ONEUI-OK: Galaxy AI brand gradient
private val SamsungToolbarLight = Color(0xFFF6F6F8) // ONEUI-OK: Samsung Honeyboard toolbar light bg
private val SamsungToolbarDark = Color(0xFF17171A) // ONEUI-OK: Samsung Honeyboard toolbar dark bg
private val SamsungToolbarCircleLight = Color(0xFFE9E9EC) // ONEUI-OK: Samsung Honeyboard toolbar circular pill light
private val SamsungToolbarCircleDark = Color(0xFF2D2D30) // ONEUI-OK: Samsung Honeyboard toolbar circular pill dark
private val SamsungToolbarHairlineLight = Color(0xFFE6E6EA) // ONEUI-OK: Samsung Honeyboard top divider
private val SamsungToolbarHairlineDark = Color(0xFF26262A) // ONEUI-OK: Samsung Honeyboard top divider dark
private val SamsungTrayLight = Color(0xFFE4E4E7) // ONEUI-OK: Samsung Honeyboard tray light bg
private val SamsungTrayDark = Color(0xFF010102) // ONEUI-OK: Samsung Honeyboard tray dark bg
private val SamsungClipCardLight = Color(0xFFF0F0F4) // ONEUI-OK: Samsung Clipboard card light
private val SamsungClipCardDark = Color(0xFF252528) // ONEUI-OK: Samsung Clipboard card dark
private val SamsungIconTintLight = Color(0xFF252528) // ONEUI-OK: Samsung Honeyboard icon tint light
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
private val GalaxyAiBgLightTop = Color(0xFFE2F3FF) // ONEUI-OK: Galaxy AI panel bluish glow
private val GalaxyAiBgLightMid = Color(0xFFE9EEFF) // ONEUI-OK: Galaxy AI panel bluish glow
private val GalaxyAiBgDarkTop = Color(0xFF0D223B) // ONEUI-OK: Galaxy AI panel dark bluish glow
private val GalaxyAiBgDarkMid = Color(0xFF131B33) // ONEUI-OK: Galaxy AI panel dark bluish glow

private enum class ActiveDrawer { NONE, WRITING_ASSIST, CLIPBOARD, MORE, PHOTOS }

/**
 * Exact Samsung Keyboard One UI 9 toolbar + drawers:
 * - 44dp toolbar: 6 circular `#E9E9EC`/`#2D2D30` One UI icon pills + bare `...` More button
 * - Centered soft-bluish-aura `Paste` pill when clipboard has a fresh item
 * - Grounded bluish-gradient Magic Cue pills only when real active chat context matches
 * - Full-height (262dp) Samsung Clipboard 3-column grid, 4-column More drawer, and 3-card Writing Assist drawer.
 */
@Composable
fun NudgeStripOverlay(
    hasJarvisInstalled: Boolean,
    drawerBodyHeight: Dp = 262.dp,
    onCommitText: (String) -> Unit,
    onReplaceActiveText: (String) -> Unit,
    onReadActiveText: () -> String,
    onBackspace: () -> Unit,
    onOpenEmoji: () -> Unit,
    onDrawerExpandedChange: (Boolean) -> Unit,
    onPasteClipboard: (ClipboardEntry) -> Boolean,
    onRunWritingAssist: suspend (WritingAssistClient.Mode, String, String, String) -> WritingAssistClient.Response,
    onExecuteNudge: (NudgeItem) -> Unit,
    onLoadPhotos: suspend (String?) -> List<KeyboardPhoto>,
    onAttachPhoto: (KeyboardPhoto) -> Boolean,
    onAskJarvis: () -> Unit,
    onOpenKeyboardSettings: () -> Unit,
    onOpenHeliBoardSettings: () -> Unit,
) {
    val c = OneUi.colors
    val scope = rememberCoroutineScope()
    val nudges by NudgeRepository.nudges.collectAsState()
    val settings by NudgeRepository.settings.collectAsState()
    val clipHistory by SharedClipboardManager.history.collectAsState()
    val clipSuggestion by SharedClipboardManager.suggestion.collectAsState()

    if (!settings.showNudgeStrip) return

    val toolbarBg = if (c.isDark) SamsungToolbarDark else SamsungToolbarLight
    val toolbarCircleBg = if (c.isDark) SamsungToolbarCircleDark else SamsungToolbarCircleLight
    val toolbarHairline = if (c.isDark) SamsungToolbarHairlineDark else SamsungToolbarHairlineLight
    val iconTint = if (c.isDark) SamsungIconTintDark else SamsungIconTintLight
    val trayBg = if (c.isDark) SamsungTrayDark else SamsungTrayLight
    val clipCardBg = if (c.isDark) SamsungClipCardDark else SamsungClipCardLight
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
            Brush.verticalGradient(listOf(GalaxyAiBgLightTop, GalaxyAiBgLightMid, SamsungTrayLight))
        }
    }

    var activeDrawer by remember { mutableStateOf(ActiveDrawer.NONE) }
    var forceIconToolbar by remember { mutableStateOf(false) }
    var clipPinMode by remember { mutableStateOf(false) }
    var clipDeleteMode by remember { mutableStateOf(false) }
    var activePhotoQuery by remember { mutableStateOf<String?>(null) }
    var photos by remember { mutableStateOf<List<KeyboardPhoto>>(emptyList()) }
    var trayBanner by remember { mutableStateOf<String?>(null) }

    var activeMode by remember { mutableStateOf<WritingAssistClient.Mode?>(null) }
    var selectedTone by remember { mutableStateOf("Casual") }
    var selectedLength by remember { mutableStateOf("Medium") }
    var isRunningAssist by remember { mutableStateOf(false) }
    var assistResult by remember { mutableStateOf<WritingAssistClient.Response?>(null) }

    fun setDrawer(next: ActiveDrawer) {
        if (activeDrawer == next) return
        activeDrawer = next
        // Synchronously toggle keyboard wrapper in the same frame so total height stays locked (zero jump/collapse)
        onDrawerExpandedChange(next != ActiveDrawer.NONE)
        if (next != ActiveDrawer.CLIPBOARD) {
            clipPinMode = false
            clipDeleteMode = false
        }
    }

    LaunchedEffect(clipSuggestion?.id) {
        if (clipSuggestion != null) forceIconToolbar = false
    }

    fun triggerAssist(mode: WritingAssistClient.Mode, tone: String = selectedTone, length: String = selectedLength) {
        activeMode = mode
        val input = onReadActiveText()
        if (input.isBlank()) {
            assistResult = WritingAssistClient.Response(
                ok = false,
                error = if (mode == WritingAssistClient.Mode.COMPOSER) {
                    "Type a short topic in the message box, then tap Composer"
                } else {
                    "Type or select text in the box first"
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
            photos = onLoadPhotos(activePhotoQuery)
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

        // 1. Fixed 44dp Top Bar across ALL states (total height stays locked at 44dp + 262dp = 306dp, zero jump)
        when (activeDrawer) {
            ActiveDrawer.CLIPBOARD -> {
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
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(18.dp)
                            .background(toolbarHairline),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = when {
                            clipDeleteMode -> "Tap item to delete"
                            clipPinMode -> "Tap item to pin"
                            else -> "Clipboard"
                        },
                        style = OneUi.type.listPrimary.copy(fontSize = 18.sp, fontWeight = FontWeight.Normal),
                        color = iconTint,
                        modifier = Modifier.weight(1f),
                    )
                    ToolbarBareIconButton(
                        // ONEUI-FALLBACK: push_pin
                        iconRes = R.drawable.nudge_ic_pin,
                        contentDescription = "Pin items",
                        tint = if (clipPinMode) GalaxyAiBlue else iconTint,
                        onClick = {
                            clipPinMode = !clipPinMode
                            if (clipPinMode) clipDeleteMode = false
                        },
                    )
                    Spacer(Modifier.width(4.dp))
                    ToolbarBareIconButton(
                        // ONEUI-FALLBACK: delete
                        iconRes = R.drawable.nudge_ic_trash,
                        contentDescription = "Delete items",
                        tint = if (clipDeleteMode) GalaxyAiBlue else iconTint,
                        onClick = {
                            clipDeleteMode = !clipDeleteMode
                            if (clipDeleteMode) clipPinMode = false
                        },
                    )
                }
            }

            ActiveDrawer.WRITING_ASSIST -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .background(if (c.isDark) GalaxyAiBgDarkTop else GalaxyAiBgLightTop)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ToolbarBareIconButton(
                        iconRes = R.drawable.oui_list_ic_keyboard,
                        contentDescription = "Back to keyboard",
                        tint = iconTint,
                        onClick = {
                            activeMode = null
                            assistResult = null
                            setDrawer(ActiveDrawer.NONE)
                        },
                    )
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(18.dp)
                            .background(toolbarHairline),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Writing assist",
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
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(18.dp)
                            .background(toolbarHairline),
                    )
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
                val showPasteCentered = activeDrawer == ActiveDrawer.NONE && !forceIconToolbar &&
                    nudges.isEmpty() && clipSuggestion != null
                val showCuesRow = activeDrawer == ActiveDrawer.NONE && !forceIconToolbar &&
                    nudges.isNotEmpty()

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        showPasteCentered -> {
                            ToolbarBareIconButton(
                                // ONEUI-FALLBACK: keyboard_arrow_left
                                iconRes = R.drawable.nudge_ic_toolbar_toggle,
                                contentDescription = "Toolbar",
                                tint = iconTint,
                                modifier = Modifier.align(Alignment.CenterStart),
                                onClick = { forceIconToolbar = true },
                            )
                            val sug = clipSuggestion!!
                            SamsungCenteredPastePill(
                                entry = sug,
                                fillBrush = aiFillBrush,
                                rimBrush = pasteRimBrush,
                                auraColor = pasteAuraColor,
                                textColor = iconTint,
                                modifier = Modifier.align(Alignment.Center),
                                onClick = { onPasteClipboard(sug) },
                            )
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
                                    nudges.forEach { nudge ->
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
                                    onClick = {
                                        setDrawer(ActiveDrawer.NONE)
                                        onOpenEmoji()
                                    },
                                )
                                SamsungCircleToolbarButton(
                                    // ONEUI-FALLBACK: auto_awesome
                                    iconRes = R.drawable.nudge_ic_sparkle,
                                    contentDescription = "Writing assist",
                                    circleBg = toolbarCircleBg,
                                    tint = iconTint,
                                    onClick = { setDrawer(ActiveDrawer.WRITING_ASSIST) },
                                )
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
                                SamsungCircleToolbarButton(
                                    // ONEUI-FALLBACK: content_paste
                                    iconRes = R.drawable.nudge_ic_clipboard,
                                    contentDescription = "Clipboard",
                                    circleBg = toolbarCircleBg,
                                    tint = iconTint,
                                    onClick = { setDrawer(ActiveDrawer.CLIPBOARD) },
                                )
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
                                    tint = if (activeDrawer == ActiveDrawer.MORE) GalaxyAiBlue else iconTint,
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

        // 2. Single Fixed-Height Drawer Slot (matches exact measured QWERTY height) with pure opacity Crossfade
        if (activeDrawer != ActiveDrawer.NONE) {
            Crossfade(
                targetState = activeDrawer,
                animationSpec = tween(durationMillis = 150),
                label = "samsung_drawer_crossfade",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(drawerBodyHeight),
            ) { drawer ->
                when (drawer) {
                    ActiveDrawer.WRITING_ASSIST -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(aiDrawerBgBrush)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                                    .clip(OneUiShapes.Card)
                                    .background(c.surface)
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AssistGridItem(
                                    label = "Spelling and\ngrammar",
                                    // ONEUI-FALLBACK: spellcheck
                                    iconRes = R.drawable.nudge_ic_spell,
                                    selected = activeMode == WritingAssistClient.Mode.SPELLING_GRAMMAR,
                                    modifier = Modifier.weight(1f),
                                    onClick = { triggerAssist(WritingAssistClient.Mode.SPELLING_GRAMMAR) },
                                )
                                VerticalHairline()
                                AssistGridItem(
                                    label = "Writing style",
                                    // ONEUI-FALLBACK: auto_fix_high
                                    iconRes = R.drawable.nudge_ic_style,
                                    selected = activeMode == WritingAssistClient.Mode.WRITING_STYLE,
                                    modifier = Modifier.weight(1f),
                                    onClick = { triggerAssist(WritingAssistClient.Mode.WRITING_STYLE) },
                                )
                                VerticalHairline()
                                AssistGridItem(
                                    label = "Summarise",
                                    // ONEUI-FALLBACK: notes
                                    iconRes = R.drawable.nudge_ic_summarise,
                                    selected = activeMode == WritingAssistClient.Mode.SUMMARISE,
                                    modifier = Modifier.weight(1f),
                                    onClick = { triggerAssist(WritingAssistClient.Mode.SUMMARISE) },
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                                    .clip(OneUiShapes.Card)
                                    .background(c.surface)
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AssistInlineItem(
                                    label = "Bullet point",
                                    // ONEUI-FALLBACK: format_list_bulleted
                                    iconRes = R.drawable.nudge_ic_bullets,
                                    selected = activeMode == WritingAssistClient.Mode.BULLET_POINT,
                                    modifier = Modifier.weight(1f),
                                    onClick = { triggerAssist(WritingAssistClient.Mode.BULLET_POINT) },
                                )
                                VerticalHairline()
                                AssistInlineItem(
                                    label = "Table",
                                    // ONEUI-FALLBACK: table_chart
                                    iconRes = R.drawable.nudge_ic_table,
                                    selected = activeMode == WritingAssistClient.Mode.TABLE,
                                    modifier = Modifier.weight(1f),
                                    onClick = { triggerAssist(WritingAssistClient.Mode.TABLE) },
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(OneUiShapes.Card)
                                    .background(c.surface)
                                    .recoilClickable(RecoilKind.Card, OneUiShapes.Card) {
                                        triggerAssist(WritingAssistClient.Mode.COMPOSER)
                                    }
                                    .padding(vertical = 13.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    // ONEUI-FALLBACK: edit_square
                                    painter = painterResource(R.drawable.nudge_ic_composer),
                                    contentDescription = null,
                                    tint = iconTint,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Composer",
                                    style = OneUi.type.listPrimary.copy(fontSize = 15.sp),
                                    color = iconTint,
                                )
                            }

                            if (activeMode == WritingAssistClient.Mode.WRITING_STYLE ||
                                activeMode == WritingAssistClient.Mode.COMPOSER
                            ) {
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
                                                activeMode?.let { triggerAssist(it, tone = tone, length = selectedLength) }
                                            },
                                        )
                                    }
                                    if (activeMode == WritingAssistClient.Mode.COMPOSER) {
                                        WritingAssistClient.LENGTHS.forEach { len ->
                                            OneUiChip(
                                                text = len,
                                                selected = selectedLength == len,
                                                onClick = {
                                                    selectedLength = len
                                                    triggerAssist(WritingAssistClient.Mode.COMPOSER, selectedTone, len)
                                                },
                                            )
                                        }
                                    }
                                }
                            }

                            if (isRunningAssist || assistResult != null) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(OneUiShapes.Card)
                                        .background(c.surface)
                                        .border(1.dp, aiBorderBrush, OneUiShapes.Card)
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = if (isRunningAssist) {
                                                "Running on Gemini Nano (AICore)..."
                                            } else {
                                                assistResult?.engine ?: "Writing assist"
                                            },
                                            style = OneUi.type.caption,
                                            color = GalaxyAiBlue,
                                        )
                                        Text(
                                            text = "Close",
                                            style = OneUi.type.chip,
                                            color = c.onSurfaceVariant,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .recoilClickable(RecoilKind.Button, CircleShape) {
                                                    activeMode = null
                                                    assistResult = null
                                                }
                                                .padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }

                                    val res = assistResult
                                    if (res != null) {
                                        if (res.ok) {
                                            Text(
                                                text = res.text,
                                                style = OneUi.type.body,
                                                color = c.onSurface,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(max = 110.dp)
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
                                                            assistResult = null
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
                                                        assistResult = null
                                                    },
                                                )
                                            }
                                        } else {
                                            Text(res.error, style = OneUi.type.caption, color = c.onSurfaceVariant)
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
                                                SamsungClipboardTile(
                                                    entry = entry,
                                                    cardBg = clipCardBg,
                                                    textColor = iconTint,
                                                    pinMode = clipPinMode,
                                                    deleteMode = clipDeleteMode,
                                                    modifier = Modifier.weight(1f),
                                                    onClick = {
                                                        when {
                                                            clipDeleteMode -> SharedClipboardManager.deleteEntry(entry.id)
                                                            clipPinMode -> SharedClipboardManager.togglePin(entry.id)
                                                            else -> {
                                                                onPasteClipboard(entry)
                                                                setDrawer(ActiveDrawer.NONE)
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
                                    Spacer(Modifier.height(48.dp))
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 14.dp, bottom = 14.dp)
                                    .size(46.dp)
                                    .shadow(elevation = if (c.isDark) 0.dp else 4.dp, shape = CircleShape)
                                    .clip(CircleShape)
                                    .background(if (c.isDark) SamsungToolbarCircleDark else c.surface)
                                    .recoilClickable(RecoilKind.Button, CircleShape, onClick = onBackspace),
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
                    }

                    ActiveDrawer.MORE -> {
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
                                    label = "Writing\nassist",
                                    // ONEUI-FALLBACK: auto_awesome
                                    iconRes = R.drawable.nudge_ic_sparkle,
                                    circleBg = toolbarCircleBg,
                                    tint = iconTint,
                                    modifier = Modifier.weight(1f),
                                    onClick = { setDrawer(ActiveDrawer.WRITING_ASSIST) },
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
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(c.surface)
                                .padding(12.dp),
                        ) {
                            if (trayBanner != null) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(trayBanner!!, style = OneUi.type.body, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
                                }
                            } else {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(photos, key = { it.uri.toString() }) { photo ->
                                        Box(
                                            modifier = Modifier
                                                .size(96.dp)
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(clipCardBg)
                                                .recoilClickable(RecoilKind.Card, RoundedCornerShape(16.dp)) {
                                                    val ok = onAttachPhoto(photo)
                                                    if (ok) setDrawer(ActiveDrawer.NONE)
                                                    else trayBanner = "This field does not accept image attachments"
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (photo.thumbnail != null) {
                                                Image(
                                                    bitmap = photo.thumbnail.asImageBitmap(),
                                                    contentDescription = photo.displayName,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.matchParentSize(),
                                                )
                                            } else {
                                                Text(
                                                    text = photo.displayName.take(8),
                                                    style = OneUi.type.caption,
                                                    color = c.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ActiveDrawer.NONE -> Unit
                }
            }
        }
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
            .size(34.dp)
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
                .size(50.dp)
                .clip(CircleShape)
                .background(circleBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(23.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = OneUi.type.caption.copy(fontSize = 12.sp, lineHeight = 15.sp),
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
    pinMode: Boolean,
    deleteMode: Boolean,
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
            .then(
                if (entry.pinned || pinMode || deleteMode) {
                    Modifier.border(
                        width = if (entry.pinned) 1.5.dp else 1.dp,
                        color = if (deleteMode) Color(0xFFD93E36) else if (entry.pinned) GalaxyAiBlue else Color.Transparent, // ONEUI-OK: Samsung destructive red / Galaxy AI blue
                        shape = shape,
                    )
                } else {
                    Modifier
                },
            )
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
        } else {
            Text(
                text = entry.text.trim().ifBlank { "Image clip" },
                style = OneUi.type.body.copy(fontSize = 14.sp, lineHeight = 19.sp),
                color = textColor,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(10.dp),
            )
        }

        // Cross-device sync badge in bottom-right ONLY for clips synced from another device
        if (SharedClipboardManager.isFromRemoteDevice(entry)) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xB34A4A4F)), // ONEUI-OK: Samsung dark translucent sync badge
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
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = label,
            tint = if (selected) GalaxyAiBlue else c.onSurface,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = OneUi.type.caption.copy(fontSize = 12.5.sp, lineHeight = 16.sp),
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
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = label,
            tint = if (selected) GalaxyAiBlue else c.onSurface,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = OneUi.type.listPrimary.copy(fontSize = 14.5.sp),
            color = if (selected) GalaxyAiBlue else c.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
private fun VerticalHairline() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .fillMaxHeight()
            .padding(vertical = 6.dp)
            .background(OneUi.colors.divider),
    )
}
