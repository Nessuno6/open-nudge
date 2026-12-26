// Archetype A screen shell: hero header (34.8% of height, auto-collapsed when height < 480dp)
// that collapses with scroll into a top action pill, glass floating bottom bar, progressive edge veils, go-to-top.
package io.github.nessuno6.opennudge.ui.oneui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch

@Composable
fun OneUiHeroScaffold(
    title: String,
    subtitle: String? = null,
    actions: List<OneUiAction>,
    upIcon: Painter,
    hazeState: HazeState = remember { HazeState() },
    listState: LazyListState = rememberLazyListState(),
    bottomBar: (@Composable (Modifier) -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val c = OneUi.colors
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxSize().background(c.background)) {
        // Mandatory rule 09 §7.2: when window height < 480dp (phone landscape / compact split), collapse hero header.
        val isShortHeight = maxHeight < 480.dp
        val heroHeight = if (isShortHeight) OneUiDimens.ToolbarHeight + 36.dp else maxHeight * OneUiDimens.HeroFraction
        val heroPx = with(LocalDensity.current) { heroHeight.toPx() }
        val collapse by remember(isShortHeight, heroPx) {
            derivedStateOf {
                if (isShortHeight) {
                    if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 24) 1f else 0f
                } else if (listState.firstVisibleItemIndex > 0) {
                    1f
                } else {
                    (listState.firstVisibleItemScrollOffset / (heroPx - 64f).coerceAtLeast(1f)).coerceIn(0f, 1f)
                }
            }
        }
        val showGoTop by remember { derivedStateOf { listState.firstVisibleItemIndex > 6 } }
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val bottomClear = if (bottomBar != null) OneUiDimens.BottomNavHeight + OneUiDimens.BottomNavOffset + 16.dp else 24.dp

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().hazeSource(hazeState),
            contentPadding = PaddingValues(start = OneUiDimens.PageMargin, end = OneUiDimens.PageMargin, bottom = navBottom + bottomClear),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            item(key = "oneui-hero") {
                if (isShortHeight) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .height(OneUiDimens.ToolbarHeight)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(title, style = OneUi.type.toolbarTitle, color = c.onSurface, maxLines = 1)
                            if (subtitle != null) {
                                Text(subtitle, style = OneUi.type.caption, color = c.onSurfaceVariant, maxLines = 1)
                            }
                        }
                        actions.forEach { a ->
                            Box(
                                Modifier.size(OneUiDimens.ActionSlot).recoilClickable(RecoilKind.Button, CircleShape, onClick = a.onClick),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(a.icon, a.label, tint = c.onSurface, modifier = Modifier.size(OneUiDimens.IconSize))
                            }
                        }
                    }
                } else {
                    Box(Modifier.fillMaxWidth().height(heroHeight)) {
                        Column(
                            Modifier.align(Alignment.Center).graphicsLayer {
                                val s = 1f - 0.4f * collapse; scaleX = s; scaleY = s
                                alpha = (1f - collapse * 1.6f).coerceIn(0f, 1f)
                            },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(title, style = OneUi.type.hero, color = c.onSurface, textAlign = TextAlign.Center)
                            if (subtitle != null) {
                                Spacer(Modifier.height(6.dp))
                                Text(subtitle, style = OneUi.type.heroSubtitle, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
                            }
                        }
                        Row(
                            Modifier.align(Alignment.BottomEnd).height(OneUiDimens.ToolbarHeight).padding(end = 2.dp)
                                .graphicsLayer { alpha = 1f - collapse },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            actions.forEach { a ->
                                Box(
                                    Modifier.size(OneUiDimens.ActionSlot).recoilClickable(RecoilKind.Button, CircleShape, onClick = a.onClick),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(a.icon, a.label, tint = c.onSurface, modifier = Modifier.size(OneUiDimens.IconSize))
                                }
                            }
                        }
                    }
                }
            }
            content()
        }

        OneUiTopEdgeVeil(hazeState, Modifier.align(Alignment.TopCenter))
        if (bottomBar != null) OneUiBottomEdgeVeil(hazeState, Modifier.align(Alignment.BottomCenter))

        val pillAlpha = if (isShortHeight) collapse else ((collapse - 0.7f) / 0.3f).coerceIn(0f, 1f)
        if (pillAlpha > 0f && actions.isNotEmpty()) {
            OneUiTopActionPill(
                actions, hazeState,
                Modifier.align(Alignment.TopEnd).statusBarsPadding()
                    .padding(top = OneUiDimens.TopPillTopOffset, end = OneUiDimens.TopPillEndMargin)
                    .graphicsLayer { alpha = pillAlpha },
            )
        }

        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            OneUiGoToTop(showGoTop, upIcon, hazeState) { scope.launch { listState.animateScrollToItem(0) } }
            Spacer(Modifier.height(8.dp))
            if (bottomBar != null) {
                bottomBar(Modifier.padding(bottom = OneUiDimens.BottomNavOffset))
            }
        }
    }
}

