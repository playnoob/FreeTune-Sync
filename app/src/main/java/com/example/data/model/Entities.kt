package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val coverUrl: String,
    val trackCount: Int,
    val sourceType: String = "SPOTIFY", // "SPOTIFY", "CUSTOM", "GEMINI"
    val createdAt: Long = System.currentTimeMillis(),
    val isFavorite: Boolean = false,
    val originalSpotifyUrl: String? = null
)

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val id: String,
    val playlistId: String,
    val title: String,
    val artist: String,
    val album: String = "Single",
    val coverUrl: String = "",
    val durationMs: Long = 180000L,
    val audioStreamUrl: String,
    val freeSourceType: String = "Free Archive",
    val spotifyUri: String? = null,
    val lyrics: String? = null,
    val genre: String? = null,
    val isFavorite: Boolean = false
)

@Entity(tableName = "favorite_tracks")
data class FavoriteTrackEntity(
    @PrimaryKey val trackId: String,
    val addedAt: Long = System.currentTimeMillis()
)
