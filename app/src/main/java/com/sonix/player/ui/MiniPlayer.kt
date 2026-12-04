package com.sonix.player.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import com.sonix.player.playback.DEFAULT_ACCENT
import com.sonix.player.playback.PlayerViewModel

/** Top and bottom colour of the Now Playing gradient, matched to the artwork colour. */
fun gradientFor(accent: Int): Pair<Color, Color> {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(accent, hsl)
    val top = floatArrayOf(hsl[0], hsl[1].coerceAtMost(0.70f), hsl[2].coerceIn(0.22f, 0.38f))
    val bottom = floatArrayOf(hsl[0], hsl[1].coerceAtMost(0.60f), top[2] * 0.40f)
    return Color(ColorUtils.HSLToColor(top)) to Color(ColorUtils.HSLToColor(bottom))
}

/** The small player above the bottom bar. Tap it to open Now Playing. */
@Composable
fun MiniPlayer(player: PlayerViewModel, onOpen: () -> Unit) {
    val state by player.state.collectAsState()
    val song = state.song ?: return

    val accent = state.accent ?: DEFAULT_ACCENT
    val target = remember(accent) { gradientFor(accent).first }
    val miniColor by animateColorAsState(target, tween(500), label = "miniColor")

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, bottom = 4.dp)
            .pressClickable(pressedScale = 0.98f, onClick = onOpen)
            .clip(RoundedCornerShape(8.dp))
            .background(miniColor)
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Artwork(song, Modifier.size(40.dp), RoundedCornerShape(4.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
            ) {
                Text(
                    text = song.title,
                    color = Color.White,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (song.artist.isNotBlank()) {
                    Text(
                        text = song.artist,
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = player::togglePlay) {
                PlayPauseIcon(isPlaying = state.isPlaying, tint = Color.White, size = 30.dp)
            }
        }
        MiniProgress(
            player = player,
            durationMs = state.durationMs,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

/** Thin progress line at the bottom of the mini player. Reads the position on its own. */
@Composable
private fun MiniProgress(player: PlayerViewModel, durationMs: Long, modifier: Modifier) {
    val position by player.position.collectAsState()
    val target = if (durationMs > 0) (position.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    // glides instead of jumping 4 times a second
    val fraction by animateFloatAsState(target, tween(260, easing = LinearEasing), label = "miniProgress")

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(2.dp)
            .clip(RoundedCornerShape(1.dp))
            .background(Color.White.copy(alpha = 0.25f))
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction)
                .background(Color.White)
        )
    }
}
