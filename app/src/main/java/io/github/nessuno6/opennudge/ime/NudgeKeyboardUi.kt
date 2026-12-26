package io.github.nessuno6.opennudge.ime

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nessuno6.opennudge.R
import io.github.nessuno6.opennudge.core.NudgeItem
import io.github.nessuno6.opennudge.core.NudgeKind
import io.github.nessuno6.opennudge.core.NudgeRepository
import io.github.nessuno6.opennudge.ui.oneui.OneUi
import io.github.nessuno6.opennudge.ui.oneui.OneUiShapes
import io.github.nessuno6.opennudge.ui.oneui.RecoilKind
import io.github.nessuno6.opennudge.ui.oneui.recoilClickable

/**
 * Calm, monochrome One UI 9 Now Nudge suggestion strip + expandable inline photo picker
 * mounted directly above HeliBoard's suggestion strip inside `main_keyboard_frame`.
 */
@Composable
fun NudgeStripOverlay(
    hasJarvisInstalled: Boolean,
    onCommitText: (String) -> Unit,
    onExecuteNudge: (NudgeItem) -> Unit,
    onLoadPhotos: suspend (String?) -> List<KeyboardPhoto>,
    onAttachPhoto: (KeyboardPhoto) -> Boolean,
    onAskJarvis: () -> Unit,
    onOpenKeyboardSettings: () -> Unit,
) {
    val c = OneUi.colors
    val nudges by NudgeRepository.nudges.collectAsState()
    val settings by NudgeRepository.settings.collectAsState()

    if (!settings.showNudgeStrip) return

    var showPhotoTray by remember { mutableStateOf(false) }
    var activePhotoQuery by remember { mutableStateOf<String?>(null) }
    var photos by remember { mutableStateOf<List<KeyboardPhoto>>(emptyList()) }
    var trayBanner by remember { mutableStateOf<String?>(null) }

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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (nudges.isEmpty()) {
                NudgePill(
                    text = "Photos",
                    emphasized = false,
                    iconRes = R.drawable.oui_subscreen_notification_icon_open_app,
                    onClick = {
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
