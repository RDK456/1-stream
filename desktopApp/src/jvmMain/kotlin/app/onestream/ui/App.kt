@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package app.onestream.ui

import androidx.compose.ui.input.pointer.onPointerEvent

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.focusable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowState
import app.onestream.APP_NAME
import app.onestream.AppState
import app.onestream.download.DlState
import app.onestream.Screen
import app.onestream.Tab

@Composable
fun App(app: AppState, windowState: WindowState, onQuit: () -> Unit = {}) {
    val data by app.store.data.collectAsState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = (maxWidth * 0.04f).coerceIn(14.dp, 56.dp)
        CompositionLocalProvider(LocalSide provides side, LocalCompact provides (maxWidth < 720.dp)) {
            Content(app, windowState, data.noticeAccepted, onQuit)
        }
    }
}

@Composable
private fun Content(app: AppState, windowState: WindowState, noticeAccepted: Boolean, onQuit: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Surface(
        Modifier.fillMaxSize().onPreviewKeyEvent { e ->
            // Ctrl+1 to Ctrl+6 jump between the main tabs; the player has its own keys
            val n = listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six).indexOf(e.key)
            if (e.type == KeyEventType.KeyDown && e.isCtrlPressed && n in Tab.entries.indices && app.stack.isEmpty()) { app.tab = Tab.entries[n]; true } else false
        }.onPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press) { e ->
            if (e.button == androidx.compose.ui.input.pointer.PointerButton.Back && app.stack.isNotEmpty()) { app.fullscreen = false; app.pop() }
        }.focusRequester(focus).focusable(),
        color = MaterialTheme.colorScheme.background,
    ) {
        AnimatedContent(
            app.stack.lastOrNull(),
            transitionSpec = {
                // Fade only: sliding a whole screen is what made navigation feel heavy
                (fadeIn(Motion.fade(Motion.Ms.normal)) + androidx.compose.animation.scaleIn(Motion.fade(Motion.Ms.normal), initialScale = if (LocalReduceMotionSnapshot.value) 1f else 0.98f)) togetherWith fadeOut(Motion.fade(Motion.Ms.instant))
            },
            label = "screen",
        ) { top ->
            when (top) {
                is Screen.Details -> DetailsScreen(app, top)
                is Screen.Play -> PlayerScreen(app, top, windowState)
                is Screen.Shelf -> ShelfScreen(app, top)
                null -> {
                    val compact = LocalCompact.current
                    val body: @Composable (Modifier) -> Unit = { m ->
                        Box(m) {
                            AnimatedContent(
                                app.tab,
                                transitionSpec = { fadeIn(Motion.fade(Motion.Ms.normal)) togetherWith fadeOut(Motion.fade(Motion.Ms.instant)) },
                                label = "tab",
                            ) { t ->
                                when (t) {
                                    Tab.Search -> SearchScreen(app)
                                    Tab.Library -> LibraryScreen(app)
                                    Tab.History -> HistoryScreen(app)
                                    Tab.Downloads -> DownloadsScreen(app)
                                    Tab.Plugins -> PluginsScreen(app)
                                    Tab.About -> AboutScreen(app)
                                }
                            }
                                        }
                    }
                    // Wide windows: pill navigation on top; narrow ones keep the icon top bar
                    if (compact) Column(Modifier.fillMaxSize()) { TopBar(app); body(Modifier.weight(1f).fillMaxWidth()) }
                    else Column(Modifier.fillMaxSize()) { TopNav(app); body(Modifier.weight(1f).fillMaxWidth()) }
                }
            }
        }
        if (app.confirmClose) {
            val running = app.downloader.jobs.count { it.state == DlState.Running }
            AlertDialog(
                onDismissRequest = { app.confirmClose = false },
                containerColor = Brand.Panel,
                shape = RoundedCornerShape(14.dp),
                title = { Text("Quit 1-stream?", fontWeight = FontWeight.SemiBold) },
                text = {
                    Text(
                        if (running > 0) "$running download${if (running > 1) "s are" else " is"} still running and will stop. You can retry them next time."
                        else "Your library and history are saved.",
                        color = Brand.Muted,
                    )
                },
                confirmButton = { GradientButton("Quit", onQuit) },
                dismissButton = { GhostButton("Stay", { app.confirmClose = false }) },
            )
        }
        if (!noticeAccepted) {
            AlertDialog(
                onDismissRequest = {},
                containerColor = Brand.Panel,
                shape = RoundedCornerShape(14.dp),
                title = { Text("Before you start", fontWeight = FontWeight.SemiBold) },
                text = {
                    Text(
                        "1-stream does not include or host any content. It plays what the plugins you install provide. " +
                            "Only install plugins from sources you trust, and only watch content you have the right to access.",
                        color = Brand.Muted,
                    )
                },
                confirmButton = { GradientButton("I understand", { app.store.acceptNotice() }) },
            )
        }
    }
}

/** Read inside AnimatedContent's transitionSpec, which cannot read composition locals directly. */
internal object LocalReduceMotionSnapshot { @Volatile var value = false }

/** Narrow windows: the rail turns into a slim top bar of icons, so nothing wraps or clips at any width. */
@Composable
private fun TopBar(app: AppState) {
    Row(
        Modifier.fillMaxWidth().height(52.dp).background(Brand.Rail).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        BrandMark(32.dp, Modifier.clip(RoundedCornerShape(10.dp)).clickable { app.tab = Tab.Search }.pointerHoverIcon(PointerIcon.Hand))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { UpdateBits(app) }
        Tab.entries.forEach { t ->
            Box(Modifier.size(40.dp)) { RailItem(t.icon(), "", 0f, app.tab == t, if (t == Tab.Downloads) app.downloader.jobs.size else 0, 40.dp) { app.tab = t } }
        }
    }
}

/** Default-plugin install progress and the one-click update control. */
@Composable
private fun UpdateBits(app: AppState) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        app.defaultInstall?.let { Text(if (it.total > 0) "${it.phase} ${it.done}/${it.total}" else it.phase, color = Brand.Muted, maxLines = 1, style = MaterialTheme.typography.labelMedium) }
        // One click: download (a small patch when possible) and restart into the new version
        val update = when (val st = app.updates.status) {
            is app.onestream.update.UpdateStatus.Ready -> "Restart to update"
            is app.onestream.update.UpdateStatus.Available -> "Update to ${st.feed.version}"
            else -> null
        }
        if (update != null) {
            Text(
                update, color = Brand.Ink, fontWeight = FontWeight.SemiBold, maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Brand.Signal)
                    .clickable { app.updates.updateNow() }
                    .pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
        (app.updates.status as? app.onestream.update.UpdateStatus.Downloading)?.let {
            Text("Updating ${(it.progress * 100).toInt()}%", color = Brand.Muted, maxLines = 1, style = MaterialTheme.typography.labelMedium)
        }
    }
}

private fun Tab.icon() = when (this) {
    Tab.Search -> IconKind.Home
    Tab.Library -> IconKind.Library
    Tab.History -> IconKind.History
    Tab.Downloads -> IconKind.Download
    Tab.Plugins -> IconKind.Plugins
    Tab.About -> IconKind.Settings
}

/** Wide windows: brand on the left, the tabs as one pill in the middle, update controls on the right. */
@Composable
private fun TopNav(app: AppState) {
    Row(Modifier.fillMaxWidth().padding(horizontal = LocalSide.current, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BrandMark(36.dp, Modifier.clip(RoundedCornerShape(10.dp)).clickable { app.tab = Tab.Search }.pointerHoverIcon(PointerIcon.Hand))
            Text(APP_NAME, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Brand.Panel).border(1.dp, Brand.Line, RoundedCornerShape(50)).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            // Search opens the Home search bar, like the old rail
            NavPill(IconKind.Search, "Search", app.tab == Tab.Search && app.searchOpen, 0) {
                if (app.tab == Tab.Search) app.searchOpen = !app.searchOpen else { app.tab = Tab.Search; app.searchOpen = true }
            }
            Tab.entries.forEach { t ->
                NavPill(t.icon(), t.label, app.tab == t && !(t == Tab.Search && app.searchOpen), if (t == Tab.Downloads) app.downloader.jobs.size else 0) {
                    app.tab = t; if (t == Tab.Search) app.searchOpen = false
                }
            }
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { UpdateBits(app) }
    }
}

@Composable
private fun NavPill(icon: IconKind, label: String, selected: Boolean, badge: Int, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val hover by src.hoverAmount()
    val sel by animateFloatAsState(if (selected) 1f else 0f, Motion.fade(Motion.Ms.fast))
    val tint = lerp(lerp(Brand.Muted, Brand.Text, hover), Brand.Ink, sel)
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(lerp(Color.White.copy(alpha = 0.07f * hover), Brand.Signal, sel))
            .clickable(src, null, onClick = onClick).pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Glyph(icon, tint, 18.dp)
        Text(label, color = tint, maxLines = 1, softWrap = false, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.labelLarge)
        if (badge > 0) Text(
            "$badge", color = Brand.Ink, fontSize = 10.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.Signal).padding(horizontal = 5.dp),
        )
    }
}

@Composable
private fun RailItem(icon: IconKind, label: String, open: Float, selected: Boolean, badge: Int, size: androidx.compose.ui.unit.Dp = 44.dp, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val hover by src.hoverAmount()
    val sel by animateFloatAsState(if (selected) 1f else 0f, Motion.fade(Motion.Ms.fast))
    val tint = lerp(lerp(Brand.Muted, Color.White, hover), Brand.Signal, sel)
    Row(
        Modifier.fillMaxWidth().height(size).clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.10f * sel + 0.06f * hover * (1f - sel)))
            .clickable(src, null, onClick = onClick).pointerHoverIcon(PointerIcon.Hand),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Glyph(icon, tint, 22.dp)
            if (badge > 0) Text(
                "$badge", color = Brand.Ink, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).clip(RoundedCornerShape(14.dp)).background(Brand.Signal).padding(horizontal = 4.dp),
            )
        }
        if (label.isNotEmpty()) Text(label, color = tint, maxLines = 1, softWrap = false, fontWeight = FontWeight.Medium, modifier = Modifier.graphicsLayer { alpha = open })
    }
}

