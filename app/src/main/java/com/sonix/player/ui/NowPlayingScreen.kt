package com.sonix.player.ui

import android.content.Intent
import android.graphics.Bitmap
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonix.player.data.Song
import com.sonix.player.playback.DEFAULT_ACCENT
import com.sonix.player.playback.PlayerViewModel
import com.sonix.player.ui.theme.SonixGreen
import com.sonix.player.ui.theme.SonixTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The full-screen player. Looks like Spotify's: gradient from the artwork colour. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    player: PlayerViewModel,
    liked: Boolean,
    onToggleLike: (Song) -> Unit,
    onMenu: (Song) -> Unit,
    onClose: () -> Unit
) {
    val state by player.state.collectAsState()
    val song = state.song ?: return
    val context = LocalContext.current
    val audioRoute = rememberAudioRoute()

    var showQueue by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }

    // Back closes the lyrics screen first
    BackHandler(enabled = showLyrics) { showLyrics = false }

    val accent = state.accent ?: DEFAULT_ACCENT
    val colors = remember(accent) { gradientFor(accent) }
    val top by animateColorAsState(colors.first, tween(700), label = "npTop")
    val bottom by animateColorAsState(colors.second, tween(700), label = "npBottom")

    val lyrics = state.lyrics
    // With lyrics the player part is a little shorter, so the lyrics card peeks in at the bottom
    val peek = if (lyrics != null) 140.dp else 0.dp

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(top, bottom)))
    ) {
    val screenHeight = maxHeight

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(screenHeight - peek)
            .statusBarsPadding()
            .then(if (lyrics == null) Modifier.navigationBarsPadding() else Modifier)
            .padding(horizontal = 20.dp)
    ) {
        // ---------- top bar ----------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Close",
                    tint = Color.White,
                    modifier = Modifier.size(32.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Playing from ${state.source.type}",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (state.source.name.isNotBlank()) {
                    Text(
                        text = state.source.name,
                        color = Color.White,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
            IconButton(onClick = { onMenu(song) }) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "More",
                    tint = Color.White
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        // ---------- artwork ----------
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.TopCenter
        ) {
            LargeArtwork(
                song = song,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
            )
        }

        if (lyrics != null && lyrics.synced) {
            CurrentLyricLine(player = player, lyrics = lyrics)
        } else {
            Spacer(Modifier.height(16.dp))
        }

        // ---------- title, artist, like ----------
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    color = Color.White,
                    fontSize = 20.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (song.artist.isNotBlank()) {
                    Text(
                        text = song.artist,
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            LikeButton(liked = liked, onClick = { onToggleLike(song) })
        }

        Spacer(Modifier.height(10.dp))

        // ---------- seek bar + times ----------
        ProgressSection(player = player, durationMs = state.durationMs)

        Spacer(Modifier.height(4.dp))

        // ---------- main controls ----------
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = player::toggleShuffle, modifier = Modifier.size(48.dp)) {
                val shuffleTint by animateColorAsState(
                    targetValue = if (state.shuffle) SonixGreen else Color.White,
                    animationSpec = tween(220),
                    label = "shuffleTint"
                )
                val dotScale by animateFloatAsState(
                    targetValue = if (state.shuffle) 1f else 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    ),
                    label = "shuffleDot"
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Filled.Shuffle,
                        contentDescription = "Shuffle",
                        tint = shuffleTint,
                        modifier = Modifier.size(24.dp)
                    )
                    Box(
                        Modifier
                            .padding(top = 3.dp)
                            .size(4.dp)
                            .graphicsLayer {
                                scaleX = dotScale
                                scaleY = dotScale
                            }
                            .clip(CircleShape)
                            .background(SonixGreen)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(56.dp)
                    .pressClickable(pressedScale = 0.8f, onClick = player::previous),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.SkipPrevious,
                    contentDescription = "Previous",
                    tint = Color.White,
                    modifier = Modifier
                        .size(42.dp)
                        .alpha(if (state.hasPrevious) 1f else 0.4f)
                )
            }

            Box(
                modifier = Modifier
                    .pressClickable(pressedScale = 0.9f, onClick = player::togglePlay)
                    .size(66.dp)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                PlayPauseIcon(isPlaying = state.isPlaying, tint = Color.Black, size = 38.dp)
            }

            Box(
                modifier = Modifier
                    .size(56.dp)
                    .pressClickable(pressedScale = 0.8f, onClick = player::next),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.SkipNext,
                    contentDescription = "Next",
                    tint = Color.White,
                    modifier = Modifier
                        .size(42.dp)
                        .alpha(if (state.hasNext) 1f else 0.4f)
                )
            }

            IconButton(onClick = { showSleep = true }, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Timer,
                    contentDescription = "Sleep timer",
                    tint = if (state.sleepLabel != null) SonixGreen else Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // ---------- bottom row: devices | share, queue ----------
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Shows where the sound goes (phone / Bluetooth device / wired). Not a button.
            AudioRouteIndicator(route = audioRoute, modifier = Modifier.weight(1f))
            IconButton(
                onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "audio/*"
                        putExtra(Intent.EXTRA_STREAM, song.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(send, "Share song"))
                }
            ) {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = "Share",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            IconButton(onClick = { showQueue = true }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                    contentDescription = "Queue",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }

    if (lyrics != null) {
        LyricsPreviewCard(
            player = player,
            lyrics = lyrics,
            accent = accent,
            onShow = { showLyrics = true }
        )
        Spacer(Modifier.navigationBarsPadding().height(24.dp))
    }
    }

    AnimatedVisibility(
        visible = showLyrics && lyrics != null,
        enter = slideInVertically(animationSpec = tween(300), initialOffsetY = { it }),
        exit = slideOutVertically(animationSpec = tween(300), targetOffsetY = { it })
    ) {
        if (lyrics != null) {
            LyricsScreen(
                player = player,
                state = state,
                lyrics = lyrics,
                onClose = { showLyrics = false },
                onMenu = onMenu
            )
        }
    }
    }

    if (showSleep) {
        SleepTimerDialog(
            selected = state.sleepLabel,
            onPick = { minutes ->
                player.setSleepTimer(minutes)
                showSleep = false
            },
            onDismiss = { showSleep = false }
        )
    }

    if (showQueue) {
        val snapshot = remember { player.queueSnapshot() }
        val currentPosition = snapshot.entries.indexOfFirst { it.index == snapshot.currentIndex }
        val listState = rememberLazyListState(
            initialFirstVisibleItemIndex = (currentPosition - 1).coerceAtLeast(0)
        )
        ModalBottomSheet(
            onDismissRequest = { showQueue = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF181818)
        ) {
            Text(
                text = "Queue",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
                items(snapshot.entries, key = { it.index }) { entry ->
                    val isCurrent = entry.index == snapshot.currentIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                player.skipToQueueIndex(entry.index)
                                showQueue = false
                            }
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Artwork(entry.song, Modifier.size(44.dp), RoundedCornerShape(4.dp))
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 12.dp)
                        ) {
                            Text(
                                text = entry.song.title,
                                color = if (isCurrent) SonixGreen else Color.White,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (entry.song.artist.isNotBlank()) {
                                Text(
                                    text = entry.song.artist,
                                    color = SonixTextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------

@Composable
private fun LikeButton(liked: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        AnimatedContent(
            targetState = liked,
            transitionSpec = {
                (scaleIn(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    ),
                    initialScale = 0.4f
                ) + fadeIn(tween(120)))
                    .togetherWith(
                        scaleOut(animationSpec = tween(100), targetScale = 0.6f) + fadeOut(tween(100))
                    )
            },
            label = "like"
        ) { isLiked ->
            if (isLiked) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(SonixGreen),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Remove from Liked Songs",
                        tint = Color.Black,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .border(1.5.dp, Color.White.copy(alpha = 0.8f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "Add to Liked Songs",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/** Seek bar + the two time labels. Reads the position here so the rest of the screen stays still. */
@Composable
fun ProgressSection(player: PlayerViewModel, durationMs: Long) {
    val position by player.position.collectAsState()
    var dragFraction by remember { mutableStateOf<Float?>(null) }

    val duration = durationMs.coerceAtLeast(1L)
    val drag = dragFraction
    // the bar glides smoothly instead of jumping 4 times a second
    val playedFraction by animateFloatAsState(
        targetValue = (position.toFloat() / duration).coerceIn(0f, 1f),
        animationSpec = tween(260, easing = LinearEasing),
        label = "seekFraction"
    )
    val fraction = drag ?: playedFraction
    val thumbRadius by animateDpAsState(
        targetValue = if (drag != null) 9.dp else 6.dp,
        animationSpec = tween(150),
        label = "seekThumb"
    )
    val shownMs = if (drag != null) (drag * duration).toLong() else position

    Column(Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(duration) {
                    detectTapGestures { offset ->
                        val f = (offset.x / size.width).coerceIn(0f, 1f)
                        player.seekTo((f * duration).toLong())
                    }
                }
                .pointerInput(duration) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragFraction = (offset.x / size.width).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            dragFraction?.let { player.seekTo((it * duration).toLong()) }
                            dragFraction = null
                        },
                        onDragCancel = { dragFraction = null },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                        }
                    )
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val trackHeight = 4.dp.toPx()
                val centerY = size.height / 2f
                val radius = CornerRadius(trackHeight / 2f)
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.3f),
                    topLeft = Offset(0f, centerY - trackHeight / 2f),
                    size = Size(size.width, trackHeight),
                    cornerRadius = radius
                )
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(0f, centerY - trackHeight / 2f),
                    size = Size(size.width * fraction, trackHeight),
                    cornerRadius = radius
                )
                drawCircle(
                    color = Color.White,
                    radius = thumbRadius.toPx(),
                    center = Offset(size.width * fraction, centerY)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(formatClock(shownMs), color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
            Text(formatClock(durationMs), color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
        }
    }
}

private fun formatClock(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

// ---------------------------------------------------------------------------------------------

private object LargeArtCache {
    val cache = LruCache<Long, ImageBitmap>(6)
}

/** Big, sharp cover for Now Playing. Keeps the old cover on screen until the new one is ready. */
@Composable
private fun LargeArtwork(song: Song, modifier: Modifier) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf(LargeArtCache.cache.get(song.id)) }

    LaunchedEffect(song.id) {
        val cached = LargeArtCache.cache.get(song.id)
        shown = cached ?: withContext(Dispatchers.IO) {
            try {
                val loaded = context.contentResolver
                    .loadThumbnail(song.uri, android.util.Size(1024, 1024), null)
                val bitmap = if (loaded.config == Bitmap.Config.HARDWARE) {
                    loaded.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    loaded
                }
                val image = bitmap.asImageBitmap()
                LargeArtCache.cache.put(song.id, image)
                image
            } catch (e: Exception) {
                null
            }
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF3C3C3C), Color(0xFF1E1E1E)))),
        contentAlignment = Alignment.Center
    ) {
        Crossfade(
            targetState = shown,
            modifier = Modifier.fillMaxSize(),
            animationSpec = tween(400),
            label = "nowPlayingArt"
        ) { art ->
            if (art != null) {
                Image(
                    bitmap = art,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.6f),
                        modifier = Modifier.size(80.dp)
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------

@Composable
private fun SleepTimerDialog(
    selected: String?,
    onPick: (Int?) -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf<Pair<String, Int?>>(
        "Off" to null,
        "5 minutes" to 5,
        "10 minutes" to 10,
        "15 minutes" to 15,
        "30 minutes" to 30,
        "45 minutes" to 45,
        "1 hour" to 60,
        "End of track" to 0
    )
    fun labelOf(minutes: Int?): String? = when (minutes) {
        null -> null
        0 -> PlayerViewModel.SLEEP_END_OF_TRACK
        else -> "$minutes min"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF282828),
        title = { Text("Sleep timer", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                options.forEach { (label, minutes) ->
                    val isSelected = labelOf(minutes) == selected
                    Text(
                        text = label,
                        color = if (isSelected) SonixGreen else Color.White,
                        fontSize = 16.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(minutes) }
                            .padding(vertical = 11.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = SonixTextSecondary) }
        }
    )
}

