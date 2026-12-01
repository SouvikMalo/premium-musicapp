package com.sonix.player.data

import android.net.Uri

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val dateAdded: Long,
    val uri: Uri
)

data class Album(
    val id: Long,
    val name: String,
    val artist: String,
    val cover: Song,
    val trackCount: Int
)
