package io.github.akrishna87.podcasts.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import io.github.akrishna87.podcasts.Load
import io.github.akrishna87.podcasts.PodcastViewModel
import io.github.akrishna87.podcasts.SPEEDS
import io.github.akrishna87.podcasts.Screen
import io.github.akrishna87.podcasts.Section
import io.github.akrishna87.podcasts.Settings
import io.github.akrishna87.podcasts.SleepTimer
import io.github.akrishna87.podcasts.data.Chapter
import io.github.akrishna87.podcasts.data.Episode
import io.github.akrishna87.podcasts.feed.Transcript
import io.github.akrishna87.podcasts.feed.formatClock
import io.github.akrishna87.podcasts.feed.showNotes
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class PlayerTab(val label: String) { NOW("Now playing"), CHAPTERS("Chapters"), TRANSCRIPT("Transcript"), NOTES("Notes") }

/** The full player. */
@Composable
fun PlayerScreen(vm: PodcastViewModel) {
    val e = vm.current ?: return
    val show = vm.podcastTitle(e.podcastId)
    val art = vm.artworkOf(e)
    val tint = artTint(vm, art, show)
    LaunchedEffect(e.id) { vm.ensureChapters(e) }
    val chapters = vm.chaptersOf(e)
    val chapter = vm.chapterIndex(chapters)
    var tab by remember(e.id) { mutableStateOf(PlayerTab.NOW) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    val context = LocalContext.current
    val prefs = vm.prefs()
    val back = Settings.skipBackSec(prefs)
    val forward = Settings.skipForwardSec(prefs)
    val fx = vm.effects()
    val scope = rememberCoroutineScope()
    // Swipe down anywhere to close the player (lists and the seek bar keep their own drags).
    val dragDown = remember { Animatable(0f) }

    // Dark in every theme, tinted by the artwork. (The dialogs below follow the app's theme.)
    AlwaysDark {
        Box(
            Modifier
                .fillMaxSize()
                // Detected outside the offset below, so the finger is measured against the screen
                // rather than against the player that's moving along with it.
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (dragDown.value > size.height * 0.2f) vm.showPlayer = false
                            else scope.launch { dragDown.animateTo(0f) }
                        },
                        onDragCancel = { scope.launch { dragDown.animateTo(0f) } },
                    ) { change, dy ->
                        change.consume()
                        scope.launch { dragDown.snapTo((dragDown.value + dy).coerceAtLeast(0f)) }
                    }
                }
                .offset { IntOffset(0, dragDown.value.roundToInt()) }
                .background(Brush.verticalGradient(listOf(tint.deep(0.35f), tint.deep(0.8f), LocalAppColors.current.background)))
                // Keep taps from reaching the screen underneath.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) {
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.showPlayer = false }, modifier = Modifier.offset(x = (-12).dp)) {
                        Icon(Icons.Rounded.KeyboardArrowDown, "Close player", modifier = Modifier.size(32.dp))
                    }
                    Column(Modifier.weight(1f).clickable { vm.openPodcast(e.podcastId) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("NOW PLAYING", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f))
                        Text(show, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    StarButton(vm, e)
                    Box(Modifier.offset(x = 12.dp)) {
                        EpisodeMenu(vm, e) { close ->
                            MenuItem("Episode details", Icons.Rounded.Info) { close(); vm.openEpisode(e) }
                            MenuItem("Skip to next episode", Icons.Rounded.SkipNext) { close(); vm.nextEpisode() }
                        }
                    }
                }

                // Tabs for what fills the middle.
                val tabs = PlayerTab.entries.filter {
                    when (it) {
                        PlayerTab.CHAPTERS -> chapters.isNotEmpty()
                        PlayerTab.TRANSCRIPT -> e.bestTranscript != null
                        PlayerTab.NOTES -> e.description.isNotBlank()
                        else -> true
                    }
                }
                if (tabs.size > 1) {
                    Row(Modifier.fillMaxWidth().horizontalScrollIfNeeded().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        tabs.forEach { t ->
                            val on = t == tab
                            Text(
                                t.label,
                                Modifier
                                    .clip(CircleShape)
                                    .background(if (on) Color.White.copy(alpha = 0.18f) else Color.Transparent)
                                    .clickable {
                                        tab = t
                                        if (t == PlayerTab.TRANSCRIPT) vm.loadTranscript(e)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                                fontSize = 13.sp,
                                fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                                color = if (on) Color.White else Color.White.copy(alpha = 0.65f),
                            )
                        }
                    }
                }

                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    when (tab) {
                        PlayerTab.NOW -> if (e.isVideo) VideoPanel(vm, e) else NowPanel(vm, e, art, show, chapters.getOrNull(chapter))
                        PlayerTab.CHAPTERS -> ChaptersPanel(vm, chapters, chapter)
                        PlayerTab.TRANSCRIPT -> TranscriptPanel(vm, e)
                        PlayerTab.NOTES -> NotesPanel(vm, e)
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text(e.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                chapters.getOrNull(chapter)?.let { c ->
                    Text(c.title, color = LocalAppColors.current.gold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
                Spacer(Modifier.height(10.dp))

                val duration = vm.durationMs
                val shown = dragging ?: if (duration > 0) (vm.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
                Slider(
                    value = shown,
                    onValueChange = { dragging = it },
                    onValueChangeFinished = {
                        dragging?.let { vm.seekTo((it * duration).toLong()) }
                        dragging = null
                    },
                    enabled = duration > 0,
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.22f)),
                    modifier = Modifier.semantics { contentDescription = "Position in the episode" },
                )
                Row(Modifier.fillMaxWidth()) {
                    val pos = if (dragging != null) (shown * duration).toLong() else vm.positionMs
                    Text(formatClock(pos), color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
                    Spacer(Modifier.weight(1f))
                    if (duration > 0) {
                        val left = ((duration - pos) / fx.speed).toLong()
                        Text("-" + formatClock(left) + if (fx.speed != 1f) " at ${speedLabel(fx.speed)}" else "", color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
                    }
                }

                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (chapters.isNotEmpty()) {
                        IconButton(onClick = { vm.previousChapter(chapters) }) { Icon(Icons.Rounded.SkipPrevious, "Previous chapter", modifier = Modifier.size(30.dp)) }
                    } else {
                        Spacer(Modifier.size(48.dp))
                    }
                    IconButton(onClick = vm::seekBack, modifier = Modifier.size(60.dp)) {
                        Icon(skipBackIcon(back), "Back $back seconds", modifier = Modifier.size(38.dp))
                    }
                    Box(
                        Modifier.size(76.dp).clip(CircleShape).background(Color.White).clickable(onClickLabel = if (vm.isPlaying) "Pause" else "Play", onClick = vm::togglePlay),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (vm.isBuffering) {
                            CircularProgressIndicator(Modifier.size(34.dp), color = Color.Black, strokeWidth = 3.dp)
                        } else {
                            Icon(
                                if (vm.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                if (vm.isPlaying) "Pause" else "Play",
                                tint = Color.Black,
                                modifier = Modifier.size(44.dp),
                            )
                        }
                    }
                    IconButton(onClick = vm::seekForward, modifier = Modifier.size(60.dp)) {
                        Icon(skipForwardIcon(forward), "Forward $forward seconds", modifier = Modifier.size(38.dp))
                    }
                    if (chapters.isNotEmpty()) {
                        IconButton(onClick = { vm.nextChapter(chapters) }, enabled = chapter < chapters.size - 1) {
                            Icon(Icons.Rounded.SkipNext, "Next chapter", modifier = Modifier.size(30.dp))
                        }
                    } else {
                        IconButton(onClick = vm::nextEpisode) { Icon(Icons.Rounded.SkipNext, "Next episode", modifier = Modifier.size(30.dp)) }
                    }
                }

                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    PlayerPill(Icons.Rounded.Speed, speedLabel(fx.speed), "Playback speed", active = fx.speed != 1f) { dialog = "speed" }
                    PlayerPill(
                        Icons.Rounded.Bedtime,
                        when {
                            vm.sleepEndOfEpisode -> "Episode"
                            vm.sleepEndOfChapter -> "Chapter"
                            vm.sleepLeftMs > 0 -> formatClock(vm.sleepLeftMs)
                            else -> null
                        },
                        "Sleep timer",
                        active = vm.sleepEndOfEpisode || vm.sleepEndOfChapter || vm.sleepLeftMs > 0,
                    ) { dialog = "sleep" }
                PlayerPill(Icons.Rounded.GraphicEq, null, "Trim silence and volume boost", active = fx.trimSilence || fx.boostLevel > 0 || vm.equaliser.choice.enabled) { dialog = "effects" }
                    PlayerPill(Icons.Rounded.ContentCut, null, "Clip this part") { dialog = "clip" }
                    PlayerPill(Icons.Rounded.BookmarkAdd, null, "Bookmark this moment") { dialog = "bookmark" }
                    PlayerPill(Icons.Rounded.QueueMusic, (vm.snap.queue.size - 1).takeIf { it > 0 }?.toString(), "Up Next") {
                        vm.selectSection(Section.UP_NEXT)
                    }
                }
            }
        }
    }

    when (dialog) {
        "speed" -> SpeedDialog(fx.speed, vm::changeSpeed, { dialog = null }, note = if (vm.showHasCustomEffects()) "For “$show” only" else "For every show without its own speed")
        "sleep" -> SleepDialog(vm, hasChapters = chapters.isNotEmpty()) { dialog = null }
        "effects" -> EffectsDialog(vm, show) { dialog = null }
        "clip" -> ClipDialog(vm, e) { dialog = null }
        "bookmark" -> {
            var note by remember { mutableStateOf("") }
            val at = remember { vm.positionMs }
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text("Bookmark at ${formatClock(at)}") },
                text = {
                    OutlinedTextField(value = note, onValueChange = { note = it }, placeholder = { Text("A note (optional)") }, minLines = 2)
                },
                confirmButton = {
                    TextButton(onClick = {
                        vm.lib.addBookmark(e, at, note)
                        vm.say("Bookmarked at ${formatClock(at)}")
                        dialog = null
                    }) { Text("Save") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        context.openOutside(vm.shareIntent(e, at))
                        dialog = null
                    }) { Text("Share moment") }
                },
            )
        }
    }
}

private fun skipBackIcon(sec: Int): ImageVector = when (sec) {
    5 -> Icons.Rounded.Replay5
    10 -> Icons.Rounded.Replay10
    30 -> Icons.Rounded.Replay30
    else -> Icons.Rounded.Replay
}

private fun skipForwardIcon(sec: Int): ImageVector = when (sec) {
    5 -> Icons.Rounded.Forward5
    10 -> Icons.Rounded.Forward10
    30 -> Icons.Rounded.Forward30
    else -> Icons.Rounded.FastForward
}

/**
 * The episode before this one: the latest in History that isn't in Up Next. The one playing stays
 * at the top of Up Next, so swiping back again keeps going further back, and swiping forward
 * ([PodcastViewModel.nextEpisode]) returns through them in order.
 */
internal fun previousEpisode(vm: PodcastViewModel) {
    if (vm.currentId == null) return
    val queued = vm.snap.queue.map { it.id }.toSet()
    val before = vm.snap.history.firstOrNull { it.id !in queued }
    if (before == null) {
        vm.say("Nothing played before this")
        return
    }
    vm.lib.playNow(before, play = vm.isPlaying)
    vm.ensureController()
}

@Composable
private fun NowPanel(vm: PodcastViewModel, e: Episode, art: String?, show: String, chapter: Chapter?) {
    val image = chapter?.imageUrl ?: art
    val prefs = vm.prefs()
    val back = Settings.skipBackSec(prefs)
    val forward = Settings.skipForwardSec(prefs)
    // Swipe the artwork sideways to change episode.
    var swipeX by remember { mutableFloatStateOf(0f) }
    // Double-tap its left or right half to skip back or forward; a bubble says how far, briefly.
    var jumpFlash by remember { mutableStateOf<Pair<Int, Long>?>(null) }
    LaunchedEffect(jumpFlash) {
        if (jumpFlash != null) {
            delay(650)
            jumpFlash = null
        }
    }
    Box(
        Modifier
            .fillMaxHeight()
            .aspectRatio(1f, matchHeightConstraintsFirst = true)
            .semantics { contentDescription = "Episode artwork" }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val threshold = 80.dp.toPx()
                        if (swipeX < -threshold) vm.nextEpisode() else if (swipeX > threshold) previousEpisode(vm)
                        swipeX = 0f
                    },
                    onDragCancel = { swipeX = 0f },
                ) { change, dx ->
                    change.consume()
                    swipeX += dx
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { at ->
                    val dir = if (at.x < size.width / 2f) -1 else 1
                    if (dir < 0) vm.seekBack() else vm.seekForward()
                    jumpFlash = dir to System.nanoTime()
                })
            }
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Artwork(
            image,
            show,
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = swipeX * 0.6f
                    alpha = 1f - (abs(swipeX) / 1200f).coerceAtMost(0.4f)
                }
                .clip(RoundedCornerShape(18.dp)),
            RoundedCornerShape(18.dp),
            titleSize = 22,
        )
        jumpFlash?.let { (dir, _) ->
            JumpBadge(
                if (dir < 0) skipBackIcon(back) else skipForwardIcon(forward),
                if (dir < 0) "−$back s" else "+$forward s",
                Modifier.align(if (dir < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 20.dp),
            )
        }
        val url = chapter?.url
        if (url != null) {
            val context = LocalContext.current
            Box(
                Modifier.align(Alignment.BottomEnd).padding(10.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f))
                    .clickable { context.openOutside(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text("Chapter link", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** A video episode: its picture in place of the artwork, with double-tap to skip and a full-screen button. */
@OptIn(UnstableApi::class)
@Composable
private fun VideoPanel(vm: PodcastViewModel, e: Episode) {
    val player = vm.videoPlayer
    var fullScreen by remember { mutableStateOf(false) }
    var jumpFlash by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(jumpFlash) {
        if (jumpFlash != null) {
            delay(650)
            jumpFlash = null
        }
    }
    val prefs = vm.prefs()
    val back = Settings.skipBackSec(prefs)
    val forward = Settings.skipForwardSec(prefs)
    // The view showing the picture. Going full screen and back hands the player from one view to
    // the other (the new one first), so the view going away can't take the picture with it.
    val target = remember { arrayOfNulls<PlayerView>(1) }
    val attach = { view: PlayerView, p: Player ->
        val old = target[0]
        if (old !== view && old?.player === p) PlayerView.switchTargetView(p, old, view)
        else if (view.player !== p) view.player = p
        target[0] = view
    }
    val detach = { view: PlayerView ->
        if (target[0] === view) {
            view.player = null
            target[0] = null
        }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black)
            .semantics { contentDescription = "Video of ${e.title}" }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { at ->
                    val dir = if (at.x < size.width / 2f) -1 else 1
                    if (dir < 0) vm.seekBack() else vm.seekForward()
                    jumpFlash = dir
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        if (player != null && !fullScreen) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                    }
                },
                update = { attach(it, player) },
                onRelease = detach,
                modifier = Modifier.fillMaxSize(),
            )
        }
        jumpFlash?.let { dir ->
            JumpBadge(
                if (dir < 0) skipBackIcon(back) else skipForwardIcon(forward),
                if (dir < 0) "−$back s" else "+$forward s",
                Modifier.align(if (dir < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 20.dp),
            )
        }
        IconButton(
            onClick = { fullScreen = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
        ) { Icon(Icons.Rounded.Fullscreen, "Full screen", tint = Color.White) }
    }
    if (fullScreen && player != null) FullScreenVideo(player, attach, detach) { fullScreen = false }
}

/** The video over the whole screen, turned sideways, with the player's own controls. */
@OptIn(UnstableApi::class)
@Composable
private fun FullScreenVideo(player: Player, attach: (PlayerView, Player) -> Unit, detach: (PlayerView) -> Unit, onClose: () -> Unit) {
    val activity = LocalContext.current as? android.app.Activity
    DisposableEffect(Unit) {
        val before = activity?.requestedOrientation ?: android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { activity?.requestedOrientation = before }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = true
                        controllerShowTimeoutMs = 3000
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                    }
                },
                update = { attach(it, player) },
                onRelease = detach,
                modifier = Modifier.fillMaxSize(),
            )
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp)) {
                Icon(Icons.Rounded.FullscreenExit, "Exit full screen", tint = Color.White)
            }
        }
    }
}

/** The "−10 s" / "+30 s" bubble shown after double-tapping the artwork. */
@Composable
private fun JumpBadge(icon: ImageVector, label: String, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
        Text(label, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ChaptersPanel(vm: PodcastViewModel, chapters: List<Chapter>, current: Int) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (current - 2).coerceAtLeast(0))
    LazyColumn(Modifier.fillMaxSize(), state = state) {
        itemsIndexed(chapters) { i, c ->
            val on = i == current
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(if (on) Color.White.copy(alpha = 0.12f) else Color.Transparent)
                    .clickable { vm.seekTo(c.startMs) }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (c.imageUrl != null) {
                    AsyncImage(c.imageUrl, contentDescription = null, modifier = Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)))
                    Spacer(Modifier.width(10.dp))
                }
                Text(c.title.ifBlank { "Chapter ${i + 1}" }, Modifier.weight(1f), fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(formatClock(c.startMs), color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
            }
        }
    }
}

/** The transcript, following along: the line being spoken is lit, and tapping a line jumps there. */
@Composable
private fun TranscriptPanel(vm: PodcastViewModel, e: Episode) {
    LaunchedEffect(e.id) { vm.loadTranscript(e) }
    when (val t = vm.transcripts[e.id] ?: Load.Loading) {
        is Load.Loading -> CircularProgressIndicator(color = Color.White)
        is Load.Failed -> LoadFailed(t.message, { vm.transcripts.remove(e.id); vm.loadTranscript(e) })
        is Load.Ready -> TranscriptLines(vm, t.value)
    }
}

@Composable
private fun TranscriptLines(vm: PodcastViewModel, t: Transcript) {
    val state = rememberLazyListState()
    val current = t.indexAt(vm.positionMs + 300)
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(current, follow) {
        if (follow && current >= 0) state.animateScrollToItem((current - 1).coerceAtLeast(0))
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = state) {
            itemsIndexed(t.lines) { i, line ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = line.startMs >= 0) { vm.seekTo(line.startMs); follow = true }
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                ) {
                    if (line.speaker != null && (i == 0 || t.lines[i - 1].speaker != line.speaker)) {
                        Text(line.speaker, color = LocalAppColors.current.gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        line.text,
                        fontSize = 19.sp,
                        lineHeight = 27.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            !t.timed -> Color.White.copy(alpha = 0.9f)
                            i == current -> Color.White
                            i < current -> Color.White.copy(alpha = 0.55f)
                            else -> Color.White.copy(alpha = 0.35f)
                        },
                    )
                }
            }
            item { Spacer(Modifier.height(120.dp)) }
        }
        if (t.timed) {
            Row(Modifier.align(Alignment.BottomEnd).padding(8.dp)) {
                FilterChip(selected = follow, onClick = { follow = !follow }, label = { Text("Follow along") })
            }
        }
    }
}

@Composable
private fun NotesPanel(vm: PodcastViewModel, e: Episode) {
    val notes = remember(e.description, vm.durationMs > 0) { showNotes(e.description, vm.durationMs) }
    Column(Modifier.fillMaxSize().verticalScrollable()) {
        NotesText(notes, onTime = vm::seekTo)
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun PlayerPill(icon: ImageVector, label: String?, description: String, active: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.1f))
            .clickable(onClickLabel = description, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(19.dp), tint = if (active) MaterialTheme.colorScheme.primary else LocalContentColor.current)
        if (label != null) {
            Spacer(Modifier.width(5.dp))
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Speed from 0.5× to 3×, in small steps, with the usual choices one tap away. */
@Composable
fun SpeedDialog(current: Float, onChange: (Float) -> Unit, onDismiss: () -> Unit, note: String? = null) {
    var value by remember { mutableFloatStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Playback speed") },
        text = {
            Column {
                Text(speedLabel(value), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.align(Alignment.CenterHorizontally))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { value = (value - 0.05f).coerceAtLeast(0.5f).roundTo(); onChange(value) }) { Icon(Icons.Rounded.Remove, "Slower") }
                    Slider(
                        value = value,
                        onValueChange = { value = it.roundTo() },
                        onValueChangeFinished = { onChange(value) },
                        valueRange = 0.5f..3f,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { value = (value + 0.05f).coerceAtMost(3f).roundTo(); onChange(value) }) { Icon(Icons.Rounded.Add, "Faster") }
                }
                Row(Modifier.fillMaxWidth().horizontalScrollIfNeeded(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.8f, 1f, 1.2f, 1.5f, 1.8f, 2f, 2.5f).forEach { s ->
                        FilterChip(selected = value == s, onClick = { value = s; onChange(s) }, label = { Text(speedLabel(s)) })
                    }
                }
                if (note != null) Text(note, color = Palette.SubText, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

/** Rounds to the nearest 0.05. */
private fun Float.roundTo(): Float = ((this * 20).roundToInt() / 20f).coerceIn(SPEEDS.first(), SPEEDS.last())

@Composable
private fun SleepDialog(vm: PodcastViewModel, hasChapters: Boolean, onDismiss: () -> Unit) {
    val on = vm.sleepEndOfEpisode || vm.sleepEndOfChapter || vm.sleepLeftMs > 0
    val choices = buildList {
        add(5 to "5 minutes"); add(10 to "10 minutes"); add(15 to "15 minutes"); add(30 to "30 minutes"); add(45 to "45 minutes"); add(60 to "1 hour")
        if (hasChapters) add(SleepTimer.END_OF_CHAPTER to "End of this chapter")
        add(SleepTimer.END_OF_EPISODE to "End of this episode")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sleep timer") },
        text = {
            Column(Modifier.verticalScrollable()) {
                if (on) {
                    Text(
                        when {
                            vm.sleepEndOfEpisode -> "Pausing at the end of this episode."
                            vm.sleepEndOfChapter -> "Pausing at the end of this chapter."
                            else -> "Pausing in ${formatClock(vm.sleepLeftMs)}. The sound fades out over the last few seconds."
                        },
                        color = Palette.SubText,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                        if (vm.sleepLeftMs > 0) OutlinedButton(onClick = { vm.extendSleep() }) { Text("+5 min") }
                        OutlinedButton(onClick = { vm.setSleep(0); onDismiss() }) { Text("Turn off") }
                    }
                }
                choices.forEach { (minutes, label) ->
                    Text(
                        label,
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { vm.setSleep(minutes); onDismiss() }.padding(vertical = 12.dp, horizontal = 4.dp),
                    )
                }
                Text(
                    "Fell asleep too soon? Press play within 5 minutes of it stopping and the same timer starts again.",
                    color = Palette.Faint,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun EffectsDialog(vm: PodcastViewModel, show: String, onDismiss: () -> Unit) {
    val fx = vm.effects()
    val custom = vm.showHasCustomEffects()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sound") },
        text = {
            Column {
                Toggle("Trim silence", fx.trimSilence, "Shortens pauses, so episodes finish sooner") { vm.setTrimSilence(it) }
                BoostPicker(fx.boostLevel, vm::setBoost)
                SettingRow("Equaliser", if (vm.equaliser.choice.enabled) "On" else "Off", "Presets and bass boost, for every show") {
                    onDismiss()
                    vm.open(Screen.EqualiserPage(fromPlayer = true))
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Toggle("Only for “$show”", custom, "Keep this show's speed and sound separate from the rest") { vm.setCustomEffects(it) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
