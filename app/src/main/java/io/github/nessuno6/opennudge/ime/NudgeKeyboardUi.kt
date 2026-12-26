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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nessuno6.opennudge.R
import io.github.nessuno6.opennudge.core.NudgeItem
import io.github.nessuno6.opennudge.core.NudgeKind
import io.github.nessuno6.opennudge.core.NudgeRepository
import io.github.nessuno6.opennudge.core.WritingAssistClient
import io.github.nessuno6.opennudge.ui.oneui.OneUi
import io.github.nessuno6.opennudge.ui.oneui.OneUiChip
import io.github.nessuno6.opennudge.ui.oneui.OneUiShapes
import io.github.nessuno6.opennudge.ui.oneui.RecoilKind
import io.github.nessuno6.opennudge.ui.oneui.recoilClickable
import kotlinx.coroutines.launch

/**
 * Calm, monochrome One UI 9 Now Nudge strip + Writing Assist panel (powered by AICore Gemini Nano
 * inside System Intelligence) + expandable inline photo picker mounted directly above HeliBoard.
 */
@Composable
fun NudgeStripOverlay(
    hasJarvisInstalled: Boolean,
    onCommitText: (String) -> Unit,
    onReplaceActiveText: (String) -> Unit,
    onReadActiveText: () -> String,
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

    if (!settings.showNudgeStrip) return

    var showPhotoTray by remember { mutableStateOf(false) }
    var activePhotoQuery by remember { mutableStateOf<String?>(null) }
    var photos by remember { mutableStateOf<List<KeyboardPhoto>>(emptyList()) }
    var trayBanner by remember { mutableStateOf<String?>(null) }

    var showWritingAssist by remember { mutableStateOf(false) }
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

    LaunchedEffect(showPhotoTray, activePhotoQuery) {
        if (showPhotoTray) {
            photos = onLoadPhotos(activePhotoQuery)
            trayBanner = if (photos.isEmpty()) "Grant Photos or System Intelligence access in OpenNudge" else null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(c.background)
            .padding(top = 4.dp, bottom = 4.dp),
    ) {
        // 1. Live Now Nudge + Writing Assist strip above HeliBoard
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NudgePill(
                text = "Assist",
                emphasized = showWritingAssist,
                // ONEUI-FALLBACK: edit_note
                iconRes = R.drawable.nudge_ic_style,
                onClick = {
                    showPhotoTray = false
                    showWritingAssist = !showWritingAssist
                    if (!showWritingAssist) {
                        activeMode = null
                        assistResult = null
                    }
                },
            )

            if (nudges.isEmpty()) {
                NudgePill(
                    text = "Photos",
                    emphasized = showPhotoTray,
                    iconRes = R.drawable.oui_subscreen_notification_icon_open_app,
                    onClick = {
                        showWritingAssist = false
                        activePhotoQuery = null
                        showPhotoTray = !showPhotoTray
                    },
                )
                if (hasJarvisInstalled) {
                    NudgePill(
                        text = "Jarvis",
                        emphasized = false,
                        iconRes = R.drawable.oui_ic_summarize_notification,
                        onClick = onAskJarvis,
                    )
                }
                if (settings.snippetEmail.isNotBlank()) {
                    NudgePill(
                        text = "Email",
                        emphasized = false,
                        iconRes = R.drawable.oui_ic_stat_notify_email,
                        onClick = { onCommitText(settings.snippetEmail) },
                    )
                }
                NudgePill(
                    text = "Settings",
                    emphasized = false,
                    iconRes = R.drawable.oui_tw_ic_ab_setting_mtrl,
                    onClick = onOpenKeyboardSettings,
                )
            } else {
                nudges.forEach { nudge ->
                    NudgePill(
                        text = nudge.label,
                        emphasized = true,
                        iconRes = when (nudge.kind) {
                            NudgeKind.CALENDAR_EVENT, NudgeKind.CALENDAR_AVAILABILITY -> R.drawable.oui_ic_summarize_notification
                            NudgeKind.OPEN_MAPS -> R.drawable.oui_subscreen_notification_icon_open_app
                            NudgeKind.PICK_PHOTOS -> R.drawable.oui_ic_notifications_sound
                            NudgeKind.CONTACT_INFO, NudgeKind.AUTOFILL_SNIPPET -> R.drawable.oui_ic_stat_notify_email
                            NudgeKind.BOOKING_RECALL, NudgeKind.MATH_RESULT, NudgeKind.SET_TIMER -> R.drawable.oui_ic_info
                            NudgeKind.QUICK_REPLY -> R.drawable.oui_ic_foldable_send
                        },
                        onClick = {
                            if (nudge.kind == NudgeKind.PICK_PHOTOS) {
                                showWritingAssist = false
                                activePhotoQuery = nudge.photoQuery
                                showPhotoTray = !showPhotoTray
                            } else {
                                onExecuteNudge(nudge)
                            }
                        },
                    )
                }
                if (hasJarvisInstalled) {
                    NudgePill(
                        text = "Jarvis",
                        emphasized = false,
                        iconRes = R.drawable.oui_ic_summarize_notification,
                        onClick = onAskJarvis,
                    )
                }
            }
        }

        // 2. Monochrome One UI 9 Writing Assist Panel (AICore Gemini Nano via System Intelligence)
        AnimatedVisibility(visible = showWritingAssist) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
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

                // Tone & Length selector chips when Writing Style or Composer is active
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

                // Live AICore result preview card
                if (isRunningAssist || assistResult != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(OneUiShapes.Card)
                            .background(c.surface)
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
                                style = OneUi.type.caption,
                                color = c.onSurfaceVariant,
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
                                    NudgePill(
                                        text = "Insert",
                                        emphasized = false,
                                        iconRes = R.drawable.oui_ic_foldable_send,
                                        onClick = {
                                            onCommitText(res.text)
                                            showWritingAssist = false
                                            assistResult = null
                                        },
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    NudgePill(
                                        text = "Replace",
                                        emphasized = true,
                                        iconRes = R.drawable.oui_ms_check_circle,
                                        onClick = {
                                            onReplaceActiveText(res.text)
                                            showWritingAssist = false
                                            assistResult = null
                                        },
                                    )
                                }
                            } else {
                                Text(
                                    text = res.error,
                                    style = OneUi.type.caption,
                                    color = c.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Inline Photo Picker Tray (System Intelligence semantic search + MediaStore commitContent)
        AnimatedVisibility(visible = showPhotoTray) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .clip(OneUiShapes.TileSmall)
                    .background(c.surface)
                    .padding(10.dp),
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
                            .recoilClickable(RecoilKind.Button, CircleShape) { showPhotoTray = false }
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
                                        trayBanner = if (ok) {
                                            "Attached ${photo.displayName}"
                                        } else {
                                            "Field does not accept images"
                                        }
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
            .background(if (selected) c.selectedCapsule else androidx.compose.ui.graphics.Color.Transparent)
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
            .background(if (selected) c.selectedCapsule else androidx.compose.ui.graphics.Color.Transparent)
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

@Composable
private fun NudgePill(
    text: String,
    emphasized: Boolean,
    iconRes: Int,
    onClick: () -> Unit,
) {
    val c = OneUi.colors
    val bg = if (emphasized) c.selectedCapsule else c.surface
    val fg = c.onSurface

    Row(
        modifier = Modifier
            .height(32.dp)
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
            tint = if (emphasized) fg else c.onSurfaceVariant,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            style = OneUi.type.chip.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
