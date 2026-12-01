package com.sonix.player.ui

import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.sonix.player.data.Song
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object ArtCache {
    private val cache = LruCache<Long, ImageBitmap>(100)
    private val misses: MutableSet<Long> = ConcurrentHashMap.newKeySet()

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

    val bitmap by produceState<ImageBitmap?>(initialValue = ArtCache.get(song.id), key1 = song.id) {
        if (value == null && !ArtCache.isMiss(song.id)) {
            value = withContext(Dispatchers.IO) {
                try {
                    val bmp = context.contentResolver
                        .loadThumbnail(song.uri, Size(300, 300), null)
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
                modifier = Modifier.fillMaxSize(),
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
