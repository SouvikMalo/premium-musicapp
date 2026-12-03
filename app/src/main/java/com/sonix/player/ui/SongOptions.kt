package com.sonix.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonix.player.data.Song
import com.sonix.player.data.SongDetails
import com.sonix.player.ui.theme.SonixCard
import com.sonix.player.ui.theme.SonixGreen
import com.sonix.player.ui.theme.SonixTextSecondary

private val DeleteRed = Color(0xFFFF5A5F)

/** The menu that opens from the three dots next to a song (and from Now Playing). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongOptionsSheet(
    song: Song,
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit,
    onGoToAlbum: (() -> Unit)?
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF282828)
    ) {
        // who this menu is about
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Artwork(song, Modifier.size(52.dp), RoundedCornerShape(4.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp)
            ) {
                Text(
                    text = song.title,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (song.artist.isNotBlank()) {
                    Text(
                        text = song.artist,
                        color = SonixTextSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color.White.copy(alpha = 0.1f))
        )

        OptionRow(Icons.AutoMirrored.Filled.PlaylistPlay, "Play next", onClick = onPlayNext)
        OptionRow(Icons.AutoMirrored.Filled.QueueMusic, "Add to queue", onClick = onAddToQueue)
        OptionRow(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist", onClick = onAddToPlaylist)
        OptionRow(Icons.Outlined.Info, "Details", onClick = onDetails)
        OptionRow(Icons.Outlined.Delete, "Delete from device", color = DeleteRed, onClick = onDelete)
        if (onGoToAlbum != null) {
            OptionRow(Icons.Outlined.Album, "Go to album", onClick = onGoToAlbum)
        }

        Spacer(Modifier.navigationBarsPadding().height(16.dp))
    }
}

@Composable
private fun OptionRow(
    icon: ImageVector,
    label: String,
    color: Color = Color.White,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(24.dp)
        )
        Text(
            text = label,
            color = color,
            fontSize = 16.sp,
            modifier = Modifier.padding(start = 20.dp)
        )
    }
}

// ---------------------------------------------------------------------------------------------

private const val NONE = "—"

@Composable
fun SongDetailsDialog(
    song: Song,
    load: suspend (Song) -> SongDetails,
    onDismiss: () -> Unit
) {
    val info by produceState<SongDetails?>(initialValue = null, key1 = song.id) {
        value = load(song)
    }
    val loaded = info
    val waiting = "…"

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SonixCard,
        title = { Text("Details", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            SelectionContainer {
                Column(
                    Modifier
                        .heightIn(max = 440.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    DetailRow("Title", song.title)
                    DetailRow("Artists", song.artists.joinToString(", ").ifBlank { NONE })
                    DetailRow("Format", if (loaded == null) waiting else formatOf(loaded))
                    DetailRow("Size", if (loaded == null) waiting else formatBytes(loaded.sizeBytes))
                    DetailRow("Duration", formatTrackTime(song.durationMs))
                    DetailRow("Album", song.album.ifBlank { NONE })
                    DetailRow("Track number", (song.track % 1000).takeIf { it > 0 }?.toString() ?: NONE)
                    DetailRow("File name", if (loaded == null) waiting else loaded.fileName.ifBlank { NONE })
                    DetailRow("Location", if (loaded == null) waiting else loaded.location.ifBlank { NONE })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = SonixGreen) }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(text = label, color = SonixTextSecondary, fontSize = 12.sp)
        Text(text = value, color = Color.White, fontSize = 15.sp)
    }
}

/** Always asks before a file is deleted from the phone. */
@Composable
fun DeleteConfirmDialog(
    song: Song,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SonixCard,
        title = {
            Text("Delete from device?", color = Color.White, fontWeight = FontWeight.Bold)
        },
        text = {
            Text(
                text = "\"${song.title}\" will be permanently deleted from your phone. " +
                    "This can't be undone.",
                color = SonixTextSecondary
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Delete", color = DeleteRed, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = SonixTextSecondary) }
        }
    )
}

// ---------------------------------------------------------------------------------------------

private fun formatOf(info: SongDetails): String {
    val extension = info.fileName.substringAfterLast('.', "").uppercase()
    val type = info.mimeType
    return when {
        extension.isNotBlank() && type.isNotBlank() -> "$extension ($type)"
        extension.isNotBlank() -> extension
        type.isNotBlank() -> type
        else -> NONE
    }
}

fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 20 -> "%.2f MB".format(bytes / 1048576.0)
    bytes >= 1L shl 10 -> "%.1f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

fun formatTrackTime(ms: Long): String {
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
