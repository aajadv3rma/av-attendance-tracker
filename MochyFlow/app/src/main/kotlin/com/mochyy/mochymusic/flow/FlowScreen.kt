package com.mochyy.mochymusic.flow

import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.lyrics.LyricsUtils
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.ui.component.navigateToTab
import com.mochyy.mochymusic.ui.launch.launchMarkTarget
import com.mochyy.mochymusic.ui.player.share.song.SongShare
import com.mochyy.mochymusic.ui.player.models.QueueState
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.utils.resize
import com.mochyy.mochymusic.utils.OfflineMode
import com.mochyy.mochymusic.viewmodels.HomeViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

private val Rose = Color(0xFFFF315C)
private val White = Color.White
private val Ink = Color(0xFF0E0B13)

/** Take a snapshot on demand rather than keeping the whole Room library observed during playback. */
private suspend fun HomeViewModel.candidates() = withContext(Dispatchers.IO) {
    val local = database.localSongsByCreateDateAsc().first().shuffled().take(200)
    val offline = OfflineMode.isOn
    buildList<MediaMetadata> {
        addAll(local.map { it.toMediaMetadata() })
        addAll(database.downloadedSongsByCreateDateAsc().first().shuffled().take(150).map { it.toMediaMetadata() })
        if (!offline) {
            addAll(database.likedSongsByCreateDateAsc().first().shuffled().take(100).map { it.toMediaMetadata() })
            addAll(database.songsByCreateDateAsc().first().shuffled().take(150).map { it.toMediaMetadata() })
            addAll(recentHistorySongs.value.orEmpty().map { it.toMediaMetadata() })
            addAll(starterSongs.value.orEmpty().map { it.song.toMediaMetadata() })
            addAll(dailyDiscover.value.orEmpty().mapNotNull { (it.recommendation as? SongItem)?.toMediaMetadata() })
            addAll(userRecommendedSongs.value.map { it.toMediaMetadata() })
            homePage.value?.sections?.forEach { section ->
                addAll(section.items.filterIsInstance<SongItem>().map { it.toMediaMetadata() })
            }
        }
    }.distinctBy { it.id }
}

@Composable
internal fun FlowScreen(nav: NavController, home: HomeViewModel) {
    val connection = LocalPlayerConnection.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val taste = remember { Taste(context.applicationContext) }
    var busy by remember { mutableStateOf(false) }
    val clips = remember(context) { context.getSharedPreferences("flow_clips", android.content.Context.MODE_PRIVATE) }
    var clipRevision by remember { mutableIntStateOf(0) }
    val chooseClip = rememberClipPicker { clipRevision++ }
    var showQueue by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var lyrics by rememberSaveable { mutableStateOf(true) }
    val discover = { nav.navigate("flow_discover") { launchSingleTop = true } }
    val start: () -> Unit = {
        if (!busy && connection != null) {
            busy = true
            scope.launch {
                try {
                    val queue = FlowQueue(context, home.candidates())
                    val ready = withContext(Dispatchers.IO) { queue.getInitialStatus().items.isNotEmpty() }
                    if (ready) connection.playQueue(queue) else {
                        Toast.makeText(context, "Play a song or import music to seed your mix", Toast.LENGTH_LONG).show()
                        discover()
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    Toast.makeText(context, "Could not start this mix. Try a track in Discover.", Toast.LENGTH_LONG).show()
                } finally {
                    busy = false
                }
            }
        }
    }
    CompositionLocalProvider(LocalContentColor provides White) {
        Box(Modifier.fillMaxSize().background(Ink)) {
            if (connection != null) {
                LaunchedEffect(connection) { home.attachPlayer(connection) }
                val queue by connection.queueSnapshot.collectAsState()
                if (queue.currentIndex in queue.items.indices) {
                    if (showQueue) QueueDialog(queue, connection) { showQueue = false }
                    val id = queue.items[queue.currentIndex].mediaId
                    val clip = remember(id, clipRevision) { clips.getString(id, null) }
                    SongPager(connection, queue, taste, clip, lyrics, { lyrics = !lyrics }, { menu = true })
                } else {
                    Welcome(start, discover) { nav.navigate(com.mochyy.mochymusic.ui.screens.settings.importsync.ImportSyncRoute) }
                }
            }
            Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Action(R.drawable.search_outline, "Search") { nav.navigateToTab(Screens.Search.route) }
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.launchMarkTarget().clickable { menu = true }.padding(12.dp)) {
                    Text("For You", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Spacer(Modifier.padding(top = 5.dp).size(22.dp, 3.dp).background(Rose, CircleShape))
                }
                Spacer(Modifier.weight(1f))
                Box {
                    Action(R.drawable.more_horiz, "Mix options") { menu = true }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        val snapshot = connection?.queueSnapshot?.value
                        val id = snapshot?.items?.getOrNull(snapshot.currentIndex)?.mediaId
                        if (connection != null && id != null) {
                            DropdownMenuItem(text = { Text("Choose a video vibe") }, onClick = {
                                menu = false; chooseClip(id)
                            })
                            if (clips.contains(id)) {
                                DropdownMenuItem(text = { Text("Remove my video vibe") }, onClick = {
                                    menu = false; clips.edit().remove(id).apply(); clipRevision++
                                })
                            }
                            DropdownMenuItem(text = { Text("Play queue") }, onClick = { menu = false; showQueue = true })
                            DropdownMenuItem(text = { Text("Not interested in this song") }, onClick = {
                                menu = false
                                connection.stopRecommendingCurrent()
                            })
                        }
                        DropdownMenuItem(text = { Text("Music sources") }, onClick = {
                            menu = false; nav.navigate(com.mochyy.mochymusic.ui.screens.settings.modules.ModulesRoute)
                        })
                        DropdownMenuItem(text = { Text("Start a new mix") }, onClick = { menu = false; start() })
                        DropdownMenuItem(text = { Text(if (lyrics) "Hide lyrics" else "Show lyrics") },
                            onClick = { menu = false; lyrics = !lyrics })
                        DropdownMenuItem(text = { Text("Reset feed preferences") }, onClick = {
                            menu = false
                            taste.clear()
                            Toast.makeText(context, "Feed scores cleared", Toast.LENGTH_SHORT).show()
                        })
                        DropdownMenuItem(text = { Text("Settings") }, onClick = {
                            menu = false; nav.navigate(Screens.Settings.route)
                        })
                    }
                }
            }
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Ink).navigationBarsPadding()
                .height(62.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                TabButton(R.drawable.equalizer, "Music", Rose) { menu = true }
                TabButton(R.drawable.explore_outlined, "Discover", White, discover)
                TabButton(R.drawable.person, "Me", White) { nav.navigateToTab(Screens.Library.route) }
            }
            if (busy || connection == null) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Rose)
        }
    }
}

@Composable
private fun Welcome(start: () -> Unit, discover: () -> Unit, importMusic: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF831B46), Color(0xFF351538), Ink)))) {
        Column(Modifier.align(Alignment.Center).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(124.dp).background(White.copy(.08f), CircleShape)
                .border(1.dp, White.copy(.25f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.music_note), null, Modifier.size(58.dp))
            }
            Spacer(Modifier.height(24.dp))
            Text("Your daily mix", fontSize = 30.sp, fontWeight = FontWeight.Black)
            Text("Swipe up for the next song", color = White.copy(.76f))
            Spacer(Modifier.height(24.dp))
            Button(onClick = start, colors = ButtonDefaults.buttonColors(containerColor = Rose, contentColor = White)) {
                Text("Play my mix", Modifier.padding(horizontal = 22.dp, vertical = 6.dp))
            }
            TextButton(onClick = discover) { Text("Choose a song", color = White) }
            TextButton(onClick = importMusic) { Text("Import music", color = White) }
        }
    }
}

@Composable
private fun TabButton(icon: Int, label: String, color: Color, onClick: () -> Unit) {
    Column(Modifier.fillMaxHeight().width(90.dp).clickable(onClick = onClick),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(painterResource(icon), null, Modifier.size(24.dp), tint = color)
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

@Composable
private fun Action(icon: Int, label: String, tint: Color = White, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(painterResource(icon), label, Modifier.size(29.dp), tint = tint) }
}

@Composable
private fun SongPager(
    connection: PlayerConnection, queue: QueueState, taste: Taste, clip: String?, lyrics: Boolean,
    toggleLyrics: () -> Unit, options: () -> Unit,
) {
    val current = queue.items[queue.currentIndex]
    val latest by rememberUpdatedState(queue)
    val pager = rememberPagerState(initialPage = queue.currentIndex) { queue.items.size }
    val playing by connection.isEffectivelyPlaying.collectAsState()
    val song by connection.currentSong.collectAsState(initial = null)
    val liked = song?.id == current.mediaId && song?.song?.liked == true
    val failed by connection.error.collectAsState()
    val state by connection.effectivePlaybackState.collectAsState()
    var notes by remember(current.uid) { mutableStateOf(false) }
    if (notes) Moments(current, connection) { notes = false }
    // Only a completed finger drag can send a queue command. Auto-advance must not feed back into Media3.
    LaunchedEffect(pager, connection) {
        pager.interactionSource.interactions.collect { event ->
            if (event is DragInteraction.Stop) {
                snapshotFlow { pager.isScrollInProgress }.first { !it }
                val snapshot = latest
                val from = snapshot.items.getOrNull(snapshot.currentIndex) ?: return@collect
                val target = snapshot.items.getOrNull(pager.settledPage) ?: return@collect
                if (target.uid != from.uid) {
                    if (pager.settledPage > snapshot.currentIndex && connection.effectivePositionMs in 0L..11999L &&
                        connection.isEffectivelyPlayingNow && connection.error.value == null) {
                        taste.signal(from.mediaId, from.artist, -2)
                    }
                    connection.playQueueItem(target.uid)
                }
            }
        }
    }
    LaunchedEffect(current.uid, queue.currentIndex) {
        if (pager.currentPage != queue.currentIndex) pager.animateScrollToPage(queue.currentIndex)
    }
    LaunchedEffect(current.uid, connection) {
        // Count actual playback ticks, not the position after seeking.
        var ticks = 0
        while (ticks < 30) {
            delay(1000)
            if (connection.isEffectivelyPlayingNow && connection.effectivePlaybackState.value == Player.STATE_READY) ticks++
        }
        taste.signal(current.mediaId, current.artist, 1)
    }
    val like: () -> Unit = {
        connection.toggleLike()
        taste.signal(current.mediaId, current.artist, if (liked) -4 else 4)
    }
    val tap by rememberUpdatedState(like)
    val isLiked by rememberUpdatedState(liked)
    var pulse by remember(current.uid) { mutableIntStateOf(0) }
    val clock = connection.progressState.collectAsState()
    VerticalPager(state = pager, modifier = Modifier.fillMaxSize()) { index ->
        val item = queue.items[index]
        val active = item.uid == current.uid
        val art = item.artworkUri?.toString()?.resize(1080)
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF93324B), Color(0xFF311E56), Ink)))) {
            AsyncImage(model = art, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    val drift = if (active && playing) (clock.value.position % 40000L) / 40000f else 0f
                    val zoom = 1.04f - .04f * kotlin.math.cos(drift * 6.283185f)
                    scaleX = zoom; scaleY = zoom
                })
            if (active) key(item.uid) { Vibe(item, playing, clip) }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(.52f),
                Color.Black.copy(.12f), Color.Black.copy(.56f), Ink))).pointerInput(item.uid, active) {
                if (active) detectTapGestures(onTap = { connection.togglePlayPause() }, onDoubleTap = {
                    if (!isLiked) tap()
                    pulse++
                }, onLongPress = { options() })
            })
            if (active && pulse > 0) key(pulse) {
                val burst = remember { Animatable(0f) }
                LaunchedEffect(Unit) { burst.animateTo(1f, tween(650)) }
                Icon(painterResource(R.drawable.ic_heart), null, Modifier.align(Alignment.Center).size(112.dp)
                    .graphicsLayer { scaleX = .5f + burst.value; scaleY = scaleX; alpha = 1f - burst.value }, tint = Rose)
            }
            Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 62.dp)
                .fillMaxWidth().padding(start = 20.dp, end = 10.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        if (active && lyrics) LiveLines(connection, item.mediaId)
                        Spacer(Modifier.height(32.dp))
                        Text(item.title, fontSize = 26.sp, fontWeight = FontWeight.Black, lineHeight = 31.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(item.artist, color = White.copy(.82f), fontSize = 16.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    }
                    if (active) Column(horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Action(if (liked) R.drawable.ic_heart else R.drawable.ic_heart_outline,
                            if (liked) "Unlike" else "Like", if (liked) Rose else White, like)
                        Action(R.drawable.chat_msg, "My private moments") { notes = true }
                        Action(R.drawable.lyrics, "Toggle lyrics", if (lyrics) Rose else White, toggleLyrics)
                        Action(R.drawable.share, "Share") {
                            connection.mediaMetadata.value?.let { SongShare.open(it) }
                        }
                        Action(R.drawable.playlist_add, "Toggle library",
                            if (song?.song?.inLibrary != null) Rose else White) { connection.toggleLibrary() }
                    }
                }
                if (active) {
                    if (failed != null) Text("Playback unavailable · Try another track", color = White.copy(.8f), fontSize = 13.sp)
                    Transport(connection, playing, state == Player.STATE_BUFFERING)
                } else Spacer(Modifier.height(70.dp))
            }
        }
    }
}

@Composable
private fun LiveLines(connection: PlayerConnection, id: String) {
    val meta by connection.mediaMetadata.collectAsState()
    if (meta?.id != id) return
    val row by connection.currentLyrics.collectAsState(initial = null)
    val raw = row?.takeIf { it.id == id && it.stillStands() }?.lyrics
    LaunchedEffect(id, raw) {
        if (raw == null) {
            delay(600)
            meta?.takeIf { it.id == id }?.let { connection.fetchLyricsForMixIt(it.toMediaItem()) }
        }
    }
    if (raw.isNullOrBlank() || raw == com.mochyy.mochymusic.db.entities.LyricsEntity.LYRICS_NOT_FOUND) return
    val lines by produceState<List<com.mochyy.mochymusic.lyrics.LyricsEntry>>(emptyList(), raw) {
        value = withContext(Dispatchers.Default) { LyricsUtils.parseLyricsCached(raw) }
    }
    if (lines.isEmpty() || LyricsUtils.isUnsynced(lines)) return
    val progress = connection.progressState.collectAsState()
    val offset = connection.lyricsOffsetMs.collectAsState()
    val index by remember(lines) { derivedStateOf { LyricsUtils.findCurrentLineIndex(lines, progress.value.position + offset.value) } }
    Crossfade(targetState = index, label = "Lyric") { i ->
        Column {
            Text(lines.getOrNull(i)?.text.orEmpty(), fontSize = 24.sp, lineHeight = 30.sp,
                fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(lines.getOrNull(i + 1)?.text.orEmpty(), fontSize = 17.sp, color = White.copy(.63f),
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Transport(connection: PlayerConnection, playing: Boolean, buffering: Boolean) {
    val progress by connection.progressState.collectAsState()
    val duration = progress.duration.coerceAtLeast(1L)
    var drag by remember { mutableStateOf<Float?>(null) }
    Row(Modifier.height(70.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Slider(value = drag ?: (progress.position.toFloat() / duration).coerceIn(0f, 1f),
            onValueChange = { drag = it }, onValueChangeFinished = {
                drag?.let { connection.seekTo((duration * it).toLong()) }; drag = null
            }, enabled = duration > 1, modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = White, activeTrackColor = Rose, inactiveTrackColor = White.copy(.26f)))
        Action(R.drawable.skip_previous, "Previous") { connection.skipToPreviousSong() }
        Box(contentAlignment = Alignment.Center) {
            if (buffering) CircularProgressIndicator(Modifier.size(44.dp), strokeWidth = 2.dp, color = Rose)
            Action(if (playing) R.drawable.pause else R.drawable.play, if (playing) "Pause" else "Play") {
                connection.togglePlayPause()
            }
        }
        Action(R.drawable.skip_next, "Next") { connection.seekToNext() }
    }
}
