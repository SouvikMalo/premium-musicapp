package com.sonix.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonix.player.data.Playlist
import com.sonix.player.data.Song
import com.sonix.player.ui.theme.SonixBackground
import com.sonix.player.ui.theme.SonixGreen
import com.sonix.player.ui.theme.SonixTextSecondary

/** One album, artist or playlist opened as its own page. */
data class Detail(
    val kind: String,                      // "Album", "Artist" or "Playlist"
    val title: String,
    val subtitle: String,
    val songs: List<Song>,
    val playlistId: String? = null,        // set for the user's own playlists (can be deleted)
    val aiPlaylist: Playlist? = null       // set for Gemini's mixes (can be saved)
)

@Composable
fun DetailScreen(
    detail: Detail,
    onBack: () -> Unit,
    onPlay: (Song) -> Unit,
    onSongMenu: (Song) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onSaveAiPlaylist: (Playlist) -> Unit
) {
    val cover = detail.songs.firstOrNull()
    val playlistId = detail.playlistId
    val aiPlaylist = detail.aiPlaylist
    var saved by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SonixBackground),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item(key = "detail_header") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xFF1E4D34), SonixBackground)))
                    .statusBarsPadding()
            ) {
                IconButton(onClick = onBack, modifier = Modifier.padding(4.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (cover != null) {
                        Artwork(
                            song = cover,
                            modifier = Modifier.size(200.dp),
                            shape = if (detail.kind == "Artist") CircleShape else RoundedCornerShape(8.dp)
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = detail.title,
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = detail.subtitle,
                        color = SonixTextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(SonixGreen)
                            .clickable(enabled = cover != null) { cover?.let(onPlay) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Play",
                            tint = Color.Black,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (playlistId != null) {
                        TextButton(onClick = { onDeletePlaylist(playlistId) }) {
                            Text("Delete playlist", color = SonixTextSecondary)
                        }
                    }
                    if (aiPlaylist != null) {
                        TextButton(
                            onClick = {
                                if (!saved) {
                                    onSaveAiPlaylist(aiPlaylist)
                                    saved = true
                                }
                            }
                        ) {
                            Text(
                                text = if (saved) "Saved" else "Save playlist",
                                color = SonixGreen
                            )
                        }
                    }
                }
            }
        }

        if (detail.songs.isEmpty()) {
            item(key = "detail_empty") {
                Text(
                    text = "No songs yet. Tap the three dots on any song and choose \"New playlist\" or pick this playlist.",
                    color = SonixTextSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }

        items(detail.songs, key = { it.id }) { song ->
            SongRow(
                song = song,
                subtitle = songSubtitle(song),
                onClick = { onPlay(song) },
                onMenu = { onSongMenu(song) }
            )
        }
    }
}
