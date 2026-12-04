package com.sonix.player.ui

import android.util.LruCache
import android.util.Size
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.sonix.player.data.Song
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

private const val THUMB_SIZE = 256

private object ArtCache {
    private val cache = LruCache<Long, ImageBitmap>(150)
    private val misses: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    // Only 3 covers load at the same time, so scrolling never floods the phone
    val loadLimiter = Semaphore(3)

    fun get(id: Long): ImageBitmap? = cache.get(id)
    fun put(id: Long, bitmap: ImageBitmap) { cache.put(id, bitmap) }
    fun markMiss(id: Long) { misses.add(id) }
    fun isMiss(id: Long): Boolean = misses.contains(id)
}

private val placeholderPalette = listOf(
    Color(0xFF3A1C71) to Color(0xFFD76D77),
    Color(0xFF0F2027) to Color(0xFF2C7A7B),
    Color(0xFF42275A) to Color(0xFF734B6D),
    Color(0xFF1D4350) to Color(0xFFA43931),
    Color(0xFF283C86) to Color(0xFF45A247),
    Color(0xFF614385) to Color(0xFF516395)
)

@Composable
fun Artwork(
    song: Song,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(6.dp)
) {
    val context = LocalContext.current

    // remember(song.id): every song gets a fresh state, so an Artwork that stays on screen
    // (like the one in the mini player) never keeps showing the previous song's cover.
    var bitmap by remember(song.id) { mutableStateOf(ArtCache.get(song.id)) }

    LaunchedEffect(song.id) {
        if (bitmap == null && !ArtCache.isMiss(song.id)) {
            bitmap = ArtCache.loadLimiter.withPermit {
                // If this cover already scrolled off screen, skip the work
                ensureActive()
                ArtCache.get(song.id) ?: withContext(Dispatchers.IO) {
                    try {
                        val bmp = context.contentResolver
                            .loadThumbnail(song.uri, Size(THUMB_SIZE, THUMB_SIZE), null)
                            .asImageBitmap()
                        ArtCache.put(song.id, bmp)
                        bmp
                    } catch (e: Exception) {
                        ArtCache.markMiss(song.id)
                        null
                    }
                }
            }
        }
    }

    // covers fade in when they finish loading (no fade when they come straight from the cache)
    val artAlpha by animateFloatAsState(
        targetValue = if (bitmap != null) 1f else 0f,
        animationSpec = tween(250),
        label = "artAlpha"
    )

    val (c1, c2) = placeholderPalette[
        Math.floorMod(song.albumId, placeholderPalette.size.toLong()).toInt()
    ]

    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.linearGradient(listOf(c1, c2))),
        contentAlignment = Alignment.Center
    ) {
        val art = bitmap
        if (art != null) {
            Image(
                bitmap = art,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = artAlpha },
                contentScale = ContentScale.Crop
            )
        } else {
            Icon(
                imageVector = Icons.Filled.MusicNote,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxSize(0.4f)
            )
        }
    }
}
