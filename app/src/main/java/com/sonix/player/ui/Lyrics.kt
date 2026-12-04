package com.sonix.player.ui

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import com.sonix.player.data.Lyrics
import com.sonix.player.data.Song
import com.sonix.player.playback.DEFAULT_ACCENT
import com.sonix.player.playback.PlayerUiState
import com.sonix.player.playback.PlayerViewModel

/** Colours for everything lyrics-related, all taken from the artwork colour. */
private class LyricsPalette(
    val cardStart: Color,
    val cardEnd: Color,
    val background: Color,
    val text: Color
)

private fun lyricsPalette(accent: Int): LyricsPalette {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(accent, hsl)
    val hue = hsl[0]
    val saturation = hsl[1].coerceAtMost(0.85f)

    fun colorAt(lightness: Float, sat: Float = saturation) =
        Color(ColorUtils.HSLToColor(floatArrayOf(hue, sat, lightness)))

    return LyricsPalette(
        cardStart = colorAt(0.22f),
        cardEnd = colorAt(0.34f),
        background = colorAt(0.19f),
        text = colorAt(0.88f, saturation.coerceAtMost(0.75f))
    )
}

/**
 * The line that is being sung, shown above the song title (only for time-synced lyrics).
 */
@Composable
fun CurrentLyricLine(player: PlayerViewModel, lyrics: Lyrics) {
    val index by remember(lyrics) { player.lineIndexFlow(lyrics) }.collectAsState(initial = -1)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        // each new line slides up into place while the old one fades away
        AnimatedContent(
            targetState = index,
            transitionSpec = {
                (slideInVertically(tween(300)) { it / 2 } + fadeIn(tween(300)))
                    .togetherWith(slideOutVertically(tween(200)) { -it / 2 } + fadeOut(tween(200)))
            },
            label = "currentLyric"
        ) { i ->
            if (i >= 0 && i < lyrics.lines.size) {
                Text(
                    text = lyrics.lines[i].text,
                    color = Color.White,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** The "Lyrics preview" container at the bottom of Now Playing. */
@Composable
fun LyricsPreviewCard(
    player: PlayerViewModel,
    lyrics: Lyrics,
    accent: Int,
    onShow: () -> Unit
) {
    val palette = remember(accent) { lyricsPalette(accent) }
    val start by animateColorAsState(palette.cardStart, tween(700), label = "cardStart")
    val end by animateColorAsState(palette.cardEnd, tween(700), label = "cardEnd")
    val index by remember(lyrics) { player.lineIndexFlow(lyrics) }.collectAsState(initial = -1)

    // blank lines are skipped in the preview; remember where each line sat in the full lyrics
    val shown = remember(lyrics) { lyrics.lines.withIndex().filter { it.value.text.isNotBlank() } }
    val current = if (lyrics.synced) shown.indexOfLast { it.index <= index }.coerceAtLeast(0) else 0
    val previewState = rememberLazyListState()

    // new song: jump straight to the right place; then glide line by line as the song plays
    LaunchedEffect(lyrics) { previewState.scrollToItem(current) }
    LaunchedEffect(current) {
        if (lyrics.synced) previewState.animateScrollToItem(current)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(start, end)))
            .padding(20.dp)
    ) {
        Text(
            text = "Lyrics preview",
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(14.dp))
        // a fixed window of about 5 lines; the lines glide up as the song moves on
        LazyColumn(
            state = previewState,
            userScrollEnabled = false,
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
        ) {
            itemsIndexed(shown) { position, entry ->
                val target = when {
                    !lyrics.synced -> palette.text
                    position == current -> palette.text
                    else -> palette.text.copy(alpha = 0.5f)
                }
                val color by animateColorAsState(target, tween(300), label = "previewLine")
                Text(
                    text = entry.value.text,
                    color = color,
                    fontSize = 18.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .pressClickable(pressedScale = 0.94f, onClick = onShow)
                .clip(RoundedCornerShape(50))
                .background(Color.White)
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Text(
                text = "Show lyrics",
                color = Color.Black,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * The full lyrics screen.
 * Time-synced lyrics follow the song (the current line is bright and the list scrolls by itself,
 * tap a line to jump there). Lyrics without timing are plain text: no highlight, no auto-scroll.
 */
@Composable
fun LyricsScreen(
    player: PlayerViewModel,
    state: PlayerUiState,
    lyrics: Lyrics,
    onClose: () -> Unit,
    onMenu: (Song) -> Unit
) {
    val song = state.song ?: return
    val context = LocalContext.current

    val palette = remember(state.accent) { lyricsPalette(state.accent ?: DEFAULT_ACCENT) }
    val background by animateColorAsState(palette.background, tween(500), label = "lyricsBackground")
    val index by remember(lyrics) { player.lineIndexFlow(lyrics) }.collectAsState(initial = -1)
    val listState = rememberLazyListState()

    // follow the song, but never fight the user while they are scrolling
    LaunchedEffect(index, lyrics) {
        if (lyrics.synced && index >= 0 && !listState.isScrollInProgress) {
            listState.animateScrollToItem((index - 2).coerceAtLeast(0))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(background)
            // swallow taps so nothing underneath gets pressed by accident
            .pointerInput(Unit) { detectTapGestures { } }
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // ---------- top bar ----------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Close lyrics",
                    tint = Color.White,
                    modifier = Modifier.size(32.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = song.title,
                    color = Color.White,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                if (song.artist.isNotBlank()) {
                    Text(
                        text = song.artist,
                        color = Color.White,
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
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

        // ---------- the lyrics ----------
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp)
        ) {
            itemsIndexed(lyrics.lines) { i, line ->
                if (line.text.isBlank()) {
                    Spacer(Modifier.height(18.dp))
                } else {
                    val targetColor = when {
                        !lyrics.synced -> palette.text.copy(alpha = 0.92f)
                        i == index -> palette.text
                        else -> palette.text.copy(alpha = 0.5f)
                    }
                    // the line being sung lights up smoothly, the old one fades back
                    val color by animateColorAsState(targetColor, tween(300), label = "lyricLine")
                    Text(
                        text = line.text,
                        color = color,
                        fontSize = 24.sp,
                        lineHeight = 34.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = lyrics.synced) { player.seekTo(line.timeMs) }
                            .padding(vertical = 8.dp)
                    )
                }
            }
        }

        // ---------- share, seek bar, play / pause ----------
        Column(Modifier.padding(horizontal = 24.dp)) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.25f))
                    .clickable {
                        val text = buildString {
                            appendLine(if (song.artist.isBlank()) song.title else "${song.title} - ${song.artist}")
                            appendLine()
                            lyrics.lines.forEach { appendLine(it.text) }
                        }
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(Intent.createChooser(send, "Share lyrics"))
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Share",
                    color = Color.White,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(start = 10.dp)
                )
            }

            Spacer(Modifier.height(12.dp))
            ProgressSection(player = player, durationMs = state.durationMs)
            Spacer(Modifier.height(8.dp))

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .pressClickable(pressedScale = 0.9f, onClick = player::togglePlay)
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center
                ) {
                    PlayPauseIcon(isPlaying = state.isPlaying, tint = Color.Black, size = 40.dp)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
