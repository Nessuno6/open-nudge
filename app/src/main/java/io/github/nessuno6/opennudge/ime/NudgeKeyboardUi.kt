package io.github.nessuno6.opennudge.ime

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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

// Official Samsung One UI 9 Galaxy AI bluish brand gradient (references/02-color.md §3)
private val GalaxyAiCyan = Color(0xFF2FC6F5) // ONEUI-OK: Galaxy AI brand gradient
private val GalaxyAiBlue = Color(0xFF3E6BFF) // ONEUI-OK: Galaxy AI brand gradient
private val GalaxyAiViolet = Color(0xFF8A5CFF) // ONEUI-OK: Galaxy AI brand gradient
private val SamsungTrayLight = Color(0xFFEAECEF) // ONEUI-OK: Samsung Keyboard tray background
private val SamsungTrayDark = Color(0xFF121214) // ONEUI-OK: Samsung Keyboard dark tray background
private val GalaxyAiBgLightTop = Color(0xFFE2F3FF) // ONEUI-OK: Galaxy AI panel bluish glow
private val GalaxyAiBgLightMid = Color(0xFFE9EEFF) // ONEUI-OK: Galaxy AI panel bluish glow
private val GalaxyAiBgDarkTop = Color(0xFF0D223B) // ONEUI-OK: Galaxy AI panel dark bluish glow
private val GalaxyAiBgDarkMid = Color(0xFF131B33) // ONEUI-OK: Galaxy AI panel dark bluish glow

private enum class ActiveDrawer { NONE, WRITING_ASSIST, CLIPBOARD, PHOTOS }

/**
 * Samsung Keyboard One UI 9 top toolbar + drawers mounted directly above HeliBoard:
 *  - Bluish Galaxy AI gradient on all AI surfaces (`Assist`, active Magic Cue pills, Writing Assist backdrop)
 *  - Instant Samsung-style `Paste` clipboard suggestion pill (with thumbnail for images & peer badge for synced clips)
 *  - 2-column shared cross-device Clipboard History drawer (pin / delete / paste)
 *  - 6-tool Writing Assist drawer powered by AICore Gemini Nano via System Intelligence
 *  - Inline photo picker (System Intelligence semantic search + MediaStore)
 */
@Composable
fun NudgeStripOverlay(
    hasJarvisInstalled: Boolean,
    onCommitText: (String) -> Unit,
    onReplaceActiveText: (String) -> Unit,
    onReadActiveText: () -> String,
    onPasteClipboard: (ClipboardEntry) -> Boolean,
    onRunWritingAssist: suspend (WritingAssistClient.Mode, String, String, String) -> WritingAssistClient.Response,
    onExecuteNudge: (NudgeItem) -> Unit,
    onLoadPhotos: suspend (String?) -> List<KeyboardPhoto>,
    onAttachPhoto: (KeyboardPhoto) -> Boolean,
    onAskJarvis: () -> Unit,
    onOpenKeyboardSettings: () -> Unit,
) {
    val c = OneUi.colors
    val scope = rememberCoroutineScope()
    val nudges by NudgeRepository.nudges.collectAsState()
    val settings by NudgeRepository.settings.collectAsState()
    val clipHistory by SharedClipboardManager.history.collectAsState()
    val clipSuggestion by SharedClipboardManager.suggestion.collectAsState()
    val clipSyncStatus by SharedClipboardManager.lastSyncStatus.collectAsState()

    if (!settings.showNudgeStrip) return

    val trayBg = if (c.isDark) SamsungTrayDark else SamsungTrayLight
    val aiBorderBrush = remember {
        Brush.linearGradient(listOf(GalaxyAiCyan, GalaxyAiBlue, GalaxyAiViolet))
    }
    val aiFillBrush = remember(c.isDark) {
        if (c.isDark) {
            Brush.linearGradient(listOf(GalaxyAiBgDarkTop, GalaxyAiBgDarkMid))
        } else {
            Brush.linearGradient(listOf(GalaxyAiBgLightTop, GalaxyAiBgLightMid))
        }
    }
    val aiDrawerBgBrush = remember(c.isDark) {
        if (c.isDark) {
            Brush.verticalGradient(listOf(GalaxyAiBgDarkTop, GalaxyAiBgDarkMid, SamsungTrayDark))
        } else {
            Brush.verticalGradient(listOf(GalaxyAiBgLightTop, GalaxyAiBgLightMid, SamsungTrayLight))
        }
    }

    var activeDrawer by remember { mutableStateOf(ActiveDrawer.NONE) }
    var activePhotoQuery by remember { mutableStateOf<String?>(null) }
    var photos by remember { mutableStateOf<List<KeyboardPhoto>>(emptyList()) }
    var trayBanner by remember { mutableStateOf<String?>(null) }

    var activeMode by remember { mutableStateOf<WritingAssistClient.Mode?>(null) }
    var selectedTone by remember { mutableStateOf("Casual") }
    var selectedLength by remember { mutableStateOf("Medium") }
    var isRunningAssist by remember { mutableStateOf(false) }
    var assistResult by remember { mutableStateOf<WritingAssistClient.Response?>(null) }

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
            .background(trayBg)
            .padding(top = 4.dp, bottom = 4.dp),
    ) {
        // 1. Samsung Keyboard One UI 9 Top Strip (AI Assist + Paste Suggestion + Active Cues + Clipboard + Photos + Settings)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Galaxy AI Assist button (bluish gradient)
            AiGradientPill(
                text = "Assist",
                selected = activeDrawer == ActiveDrawer.WRITING_ASSIST,
                // ONEUI-FALLBACK: auto_awesome
                iconRes = R.drawable.nudge_ic_sparkle,
                borderBrush = aiBorderBrush,
                fillBrush = aiFillBrush,
                onClick = {
                    activeDrawer = if (activeDrawer == ActiveDrawer.WRITING_ASSIST) {
                        activeMode = null
                        assistResult = null
                        ActiveDrawer.NONE
                    } else {
                        ActiveDrawer.WRITING_ASSIST
                    }
                },
            )

            // Instant Samsung-style Clipboard Paste Suggestion Pill (text or thumbnail image)
            val sug = clipSuggestion
            if (sug != null) {
                ClipboardPasteSuggestionPill(
                    entry = sug,
                    onClick = { onPasteClipboard(sug) },
                )
            }

            // Active AI Magic Cue / Now Nudge pills (bluish AI gradient styling)
            if (nudges.isNotEmpty()) {
                nudges.forEach { nudge ->
                    AiGradientPill(
                        text = nudge.label,
                        selected = true,
                        iconRes = when (nudge.kind) {
                            NudgeKind.CALENDAR_EVENT, NudgeKind.CALENDAR_AVAILABILITY -> R.drawable.oui_ic_summarize_notification
                            NudgeKind.OPEN_MAPS -> R.drawable.oui_subscreen_notification_icon_open_app
                            NudgeKind.PICK_PHOTOS -> R.drawable.oui_ic_notifications_sound
                            NudgeKind.CONTACT_INFO, NudgeKind.AUTOFILL_SNIPPET -> R.drawable.oui_ic_stat_notify_email
                            NudgeKind.BOOKING_RECALL, NudgeKind.MATH_RESULT, NudgeKind.SET_TIMER -> R.drawable.oui_ic_info
                            NudgeKind.QUICK_REPLY -> R.drawable.oui_ic_foldable_send
                        },
                        borderBrush = aiBorderBrush,
                        fillBrush = aiFillBrush,
                        onClick = {
                            if (nudge.kind == NudgeKind.PICK_PHOTOS) {
                                activePhotoQuery = nudge.photoQuery
                                activeDrawer = if (activeDrawer == ActiveDrawer.PHOTOS) ActiveDrawer.NONE else ActiveDrawer.PHOTOS
                            } else {
                                onExecuteNudge(nudge)
                            }
                        },
                    )
                }
            }

            // Monochrome Clipboard History toggle
            NeutralStripPill(
                text = if (clipHistory.isNotEmpty()) "Clipboard" else "Clip",
                selected = activeDrawer == ActiveDrawer.CLIPBOARD,
                // ONEUI-FALLBACK: content_paste
                iconRes = R.drawable.nudge_ic_clipboard,
                onClick = {
                    activeDrawer = if (activeDrawer == ActiveDrawer.CLIPBOARD) ActiveDrawer.NONE else ActiveDrawer.CLIPBOARD
                },
            )

            // Monochrome Photos picker
            NeutralStripPill(
                text = "Photos",
                selected = activeDrawer == ActiveDrawer.PHOTOS,
                iconRes = R.drawable.oui_subscreen_notification_icon_open_app,
                onClick = {
                    activePhotoQuery = null
                    activeDrawer = if (activeDrawer == ActiveDrawer.PHOTOS) ActiveDrawer.NONE else ActiveDrawer.PHOTOS
                },
            )

            if (hasJarvisInstalled) {
                AiGradientPill(
                    text = "Jarvis",
                    selected = false,
                    iconRes = R.drawable.oui_ic_summarize_notification,
                    borderBrush = aiBorderBrush,
                    fillBrush = aiFillBrush,
                    onClick = onAskJarvis,
                )
            }

            NeutralStripPill(
                text = "Settings",
                selected = false,
                iconRes = R.drawable.oui_tw_ic_ab_setting_mtrl,
                onClick = onOpenKeyboardSettings,
            )
        }

        // 2. Writing Assist Panel (exact Samsung 3-card layout + bluish Galaxy AI atmospheric glow)
        AnimatedVisibility(visible = activeDrawer == ActiveDrawer.WRITING_ASSIST) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(aiDrawerBgBrush)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Card 1: Spelling and grammar | Writing style | Summarise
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

                // Card 2: Bullet point | Table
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

                // Card 3: Composer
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
                        tint = c.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Composer",
                        style = OneUi.type.listPrimary.copy(fontSize = 15.sp),
                        color = c.onSurface,
                    )
                }

                // Tone & Length chips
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
                                        triggerAssist(WritingAssistClient.Mode.COMPOSER, tone = selectedTone, length = len)
                                    },
                                )
                            }
                        }
                    }
                }

                // Live AICore preview card with bluish Galaxy AI border
                if (isRunningAssist || assistResult != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(OneUiShapes.Card)
                            .background(c.surface)
                            .border(1.dp, aiBorderBrush, OneUiShapes.Card)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (isRunningAssist) {
                                    "Running on AICore (Gemini Nano)…"
                                } else {
                                    assistResult?.engine?.ifBlank { activeMode?.label ?: "Writing Assist" } ?: "Writing Assist"
                                },
                                style = TextStyle(
                                    brush = aiBorderBrush,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            )
                            Text(
                                text = "Close",
                                style = OneUi.type.chip,
                                color = c.onSurface,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .recoilClickable(RecoilKind.Button, CircleShape) {
                                        assistResult = null
                                        activeMode = null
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
                                        .heightIn(max = 120.dp)
                                        .verticalScroll(rememberScrollState()),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    NeutralStripPill(
                                        text = "Insert",
                                        selected = false,
                                        iconRes = R.drawable.oui_ic_foldable_send,
                                        onClick = {
                                            onCommitText(res.text)
                                            activeDrawer = ActiveDrawer.NONE
                                            assistResult = null
                                        },
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    AiGradientPill(
                                        text = "Replace",
                                        selected = true,
                                        iconRes = R.drawable.oui_ms_check_circle,
                                        borderBrush = aiBorderBrush,
                                        fillBrush = aiFillBrush,
                                        onClick = {
                                            onReplaceActiveText(res.text)
                                            activeDrawer = ActiveDrawer.NONE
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

        // 3. Shared Cross-Device Clipboard History Drawer (Samsung 2-column grid)
        AnimatedVisibility(visible = activeDrawer == ActiveDrawer.CLIPBOARD) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .clip(OneUiShapes.Card)
                    .background(c.surface)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            text = "Clipboard (${clipHistory.size})",
                            style = OneUi.type.sectionLabel,
                            color = c.onSurface,
                        )
                        Text(
                            text = clipSyncStatus,
                            style = OneUi.type.caption,
                            color = c.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (clipHistory.any { !it.pinned }) {
                            Text(
                                text = "Clear",
                                style = OneUi.type.chip,
                                color = c.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .recoilClickable(RecoilKind.Button, CircleShape) {
                                        SharedClipboardManager.clearUnpinned()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                        Text(
                            text = "Close",
                            style = OneUi.type.chip,
                            color = c.onSurface,
                            modifier = Modifier
                                .clip(CircleShape)
                                .recoilClickable(RecoilKind.Button, CircleShape) { activeDrawer = ActiveDrawer.NONE }
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }

                if (clipHistory.isEmpty()) {
                    Text(
                        text = "Copied text and screenshots appear here and sync automatically across your OpenNudge devices on Wi-Fi.",
                        style = OneUi.type.caption,
                        color = c.onSurfaceVariant,
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 176.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        clipHistory.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                pair.forEach { entry ->
                                    ClipboardGridCard(
                                        entry = entry,
                                        modifier = Modifier.weight(1f),
                                        onPaste = {
                                            onPasteClipboard(entry)
                                            activeDrawer = ActiveDrawer.NONE
                                        },
                                        onTogglePin = { SharedClipboardManager.togglePin(entry.id) },
                                        onDelete = { SharedClipboardManager.deleteEntry(entry.id) },
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // 4. Inline Photo Picker Tray (System Intelligence semantic search + MediaStore)
        AnimatedVisibility(visible = activeDrawer == ActiveDrawer.PHOTOS) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .clip(OneUiShapes.Card)
                    .background(c.surface)
                    .padding(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = activePhotoQuery?.let { "Photos matching \"$it\"" } ?: "Recent photos",
                        style = OneUi.type.sectionLabel,
                        color = c.onSurfaceVariant,
                    )
                    Text(
                        text = "Close",
                        style = OneUi.type.chip,
                        color = c.onSurface,
                        modifier = Modifier
                            .clip(CircleShape)
                            .recoilClickable(RecoilKind.Button, CircleShape) { activeDrawer = ActiveDrawer.NONE }
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (trayBanner != null) {
                    Text(trayBanner!!, style = OneUi.type.caption, color = c.onSurfaceVariant)
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(photos, key = { it.uri.toString() }) { photo ->
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(OneUiShapes.Thumb)
                                    .background(c.surfaceContainer)
                                    .recoilClickable(RecoilKind.Card, OneUiShapes.Thumb) {
                                        val ok = onAttachPhoto(photo)
                                        trayBanner = if (ok) "Attached ${photo.displayName}" else "Field does not accept images"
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
    }
}

@Composable
private fun ClipboardPasteSuggestionPill(
    entry: ClipboardEntry,
    onClick: () -> Unit,
) {
    val c = OneUi.colors
    val thumb = remember(entry.id) { SharedClipboardManager.thumbnailFor(entry.id) }
    val label = when {
        entry.imageUri != null -> "Paste"
        entry.sensitive -> "Paste · ••••••"
        entry.syncedFromPeer -> "Paste · ${entry.text.replace('\n', ' ').take(18)}"
        else -> "Paste · ${entry.text.replace('\n', ' ').take(20)}"
    }

    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(CircleShape)
            .background(c.surface)
            .border(0.75.dp, c.divider, CircleShape)
            .recoilClickable(RecoilKind.Button, CircleShape, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (thumb != null) {
            Image(
                bitmap = thumb.asImageBitmap(),
                contentDescription = "Copied image",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(20.dp).clip(OneUiShapes.Thumb),
            )
        } else {
            Icon(
                // ONEUI-FALLBACK: content_paste
                painter = painterResource(R.drawable.nudge_ic_clipboard),
                contentDescription = null,
                tint = c.onSurface,
                modifier = Modifier.size(15.dp),
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = OneUi.type.chip.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
            color = c.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ClipboardGridCard(
    entry: ClipboardEntry,
    modifier: Modifier = Modifier,
    onPaste: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = OneUi.colors
    val thumb = remember(entry.id) { SharedClipboardManager.thumbnailFor(entry.id) }
    Column(
        modifier = modifier
            .clip(OneUiShapes.TileSmall)
            .background(c.surfaceContainer)
            .recoilClickable(RecoilKind.Card, OneUiShapes.TileSmall, onClick = onPaste)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (thumb != null) {
            Image(
                bitmap = thumb.asImageBitmap(),
                contentDescription = "Copied image",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(54.dp).clip(OneUiShapes.Thumb),
            )
        } else {
            Text(
                text = if (entry.sensitive) "•••••• (sensitive)" else entry.text,
                style = OneUi.type.caption.copy(fontSize = 12.sp),
                color = c.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = when {
                    entry.pinned -> "Pinned"
                    entry.syncedFromPeer -> entry.sourceDevice.take(12)
                    else -> "Local"
                },
                style = OneUi.type.caption.copy(fontSize = 10.sp),
                color = c.onSurfaceVariant,
                maxLines = 1,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    // ONEUI-FALLBACK: push_pin
                    painter = painterResource(R.drawable.nudge_ic_pin),
                    contentDescription = "Pin",
                    tint = if (entry.pinned) c.accent else c.onSurfaceVariant,
                    modifier = Modifier
                        .size(14.dp)
                        .recoilClickable(RecoilKind.Button, CircleShape, onClick = onTogglePin),
                )
                Icon(
                    painter = painterResource(R.drawable.oui_fab_sys_close),
                    contentDescription = "Delete",
                    tint = c.onSurfaceVariant,
                    modifier = Modifier
                        .size(14.dp)
                        .recoilClickable(RecoilKind.Button, CircleShape, onClick = onDelete),
                )
            }
        }
    }
}

@Composable
private fun AiGradientPill(
    text: String,
    selected: Boolean,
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
            .then(
                if (selected) Modifier.background(fillBrush) else Modifier.background(c.surface),
            )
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
private fun NeutralStripPill(
    text: String,
    selected: Boolean,
    iconRes: Int,
    onClick: () -> Unit,
) {
    val c = OneUi.colors
    val bg = if (selected) c.selectedCapsule else c.surface
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(CircleShape)
            .background(bg)
            .border(0.5.dp, c.divider, CircleShape)
            .recoilClickable(RecoilKind.Button, CircleShape, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = if (selected) c.onSurface else c.onSurfaceVariant,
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
            .clip(OneUiShapes.TileSmall)
            .background(if (selected) c.selectedCapsule else Color.Transparent)
            .recoilClickable(RecoilKind.Button, OneUiShapes.TileSmall, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = c.onSurface,
            modifier = Modifier.size(22.dp),
        )
        Text(
            text = label,
            style = OneUi.type.caption.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
            color = c.onSurface,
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
            .clip(OneUiShapes.TileSmall)
            .background(if (selected) c.selectedCapsule else Color.Transparent)
            .recoilClickable(RecoilKind.Button, OneUiShapes.TileSmall, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = c.onSurface,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = OneUi.type.listPrimary.copy(fontSize = 14.sp),
            color = c.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
private fun VerticalHairline() {
    Box(
        modifier = Modifier
            .width(0.5.dp)
            .fillMaxHeight()
            .padding(vertical = 4.dp)
            .background(OneUi.colors.divider),
    )
}
