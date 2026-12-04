package com.example.data.repository

import com.example.data.local.FavoriteDao
import com.example.data.local.PlaylistDao
import com.example.data.local.TrackDao
import com.example.data.model.FavoriteTrackEntity
import com.example.data.model.PlaylistEntity
import com.example.data.model.TrackEntity
import com.example.service.GeminiMusicService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.UUID

class MusicRepository(
    private val playlistDao: PlaylistDao,
    private val trackDao: TrackDao,
    private val favoriteDao: FavoriteDao,
    private val geminiService: GeminiMusicService
) {

    val allPlaylists: Flow<List<PlaylistEntity>> = playlistDao.getAllPlaylists()
    val favoriteTracks: Flow<List<TrackEntity>> = trackDao.getFavoriteTracks()

    fun getTracksForPlaylist(playlistId: String): Flow<List<TrackEntity>> =
        trackDao.getTracksForPlaylist(playlistId)

    fun searchTracks(query: String): Flow<List<TrackEntity>> =
        trackDao.searchTracks(query)

    suspend fun importSpotifyPlaylist(inputUrlOrText: String, backendUrl: String = ""): PlaylistEntity = withContext(Dispatchers.IO) {
        val parsed = if (backendUrl.isNotBlank() && backendUrl.startsWith("http")) {
            geminiService.getSongsFromBackend(backendUrl.trim().removeSuffix("/"), inputUrlOrText) ?: geminiService.parseSpotifyOrText(inputUrlOrText)
        } else {
            geminiService.parseSpotifyOrText(inputUrlOrText)
        }
        val playlistId = "spotify_" + UUID.randomUUID().toString().take(8)

        val playlist = PlaylistEntity(
            id = playlistId,
            title = parsed.playlistTitle,
            description = parsed.description,
            coverUrl = parsed.coverUrl,
            trackCount = parsed.tracks.size,
            sourceType = "SPOTIFY",
            originalSpotifyUrl = inputUrlOrText
        )

        val tracks = parsed.tracks.mapIndexed { idx, pTrack ->
            TrackEntity(
                id = "track_${playlistId}_$idx",
                playlistId = playlistId,
                title = pTrack.title,
                artist = pTrack.artist,
                album = pTrack.album,
                coverUrl = parsed.coverUrl,
                durationMs = pTrack.durationMs,
                audioStreamUrl = pTrack.freeStreamUrl ?: "https://ia801503.us.archive.org/15/items/chill-lofi-song/Chill%20Lofi%20Song.mp3",
                freeSourceType = "Free Open Archive",
                genre = pTrack.genre
            )
        }

        playlistDao.insertPlaylist(playlist)
        trackDao.insertTracks(tracks)
        playlist
    }

    suspend fun createCustomPlaylist(title: String, description: String): PlaylistEntity = withContext(Dispatchers.IO) {
        val playlistId = "custom_" + UUID.randomUUID().toString().take(8)
        val playlist = PlaylistEntity(
            id = playlistId,
            title = title,
            description = description,
            coverUrl = "https://images.unsplash.com/photo-1511671782779-c97d3d27a1d4?w=600&auto=format&fit=crop&q=80",
            trackCount = 0,
            sourceType = "CUSTOM"
        )
        playlistDao.insertPlaylist(playlist)
        playlist
    }

    suspend fun addTrackToPlaylist(playlistId: String, track: TrackEntity) = withContext(Dispatchers.IO) {
        trackDao.insertTrack(track.copy(playlistId = playlistId))
        val currentTracks = trackDao.getTracksForPlaylistSync(playlistId)
        val existingPlaylist = playlistDao.getPlaylistById(playlistId)
        if (existingPlaylist != null) {
            playlistDao.insertPlaylist(existingPlaylist.copy(trackCount = currentTracks.size))
        }
    }

    suspend fun toggleFavoriteTrack(track: TrackEntity) = withContext(Dispatchers.IO) {
        val newFav = !track.isFavorite
        trackDao.updateTrackFavorite(track.id, newFav)
        if (newFav) {
            favoriteDao.addFavorite(FavoriteTrackEntity(trackId = track.id))
        } else {
            favoriteDao.removeFavorite(track.id)
        }
    }

    suspend fun deletePlaylist(playlistId: String) = withContext(Dispatchers.IO) {
        trackDao.deleteTracksForPlaylist(playlistId)
        playlistDao.deletePlaylist(playlistId)
    }

    suspend fun fetchLyricsForTrack(title: String, artist: String): String =
        geminiService.fetchLyricsAndStory(title, artist)

    suspend fun seedInitialDataIfNeeded() = withContext(Dispatchers.IO) {
        val existing = playlistDao.getPlaylistById("seed_lofi_1")
        if (existing == null) {
            val p1 = PlaylistEntity(
                id = "seed_lofi_1",
                title = "Lo-Fi Beats & Study Chill",
                description = "Relaxing royalty-free instrumental streams for focus and work.",
                coverUrl = "https://images.unsplash.com/photo-1518609878373-06d740f60d8b?w=600&auto=format&fit=crop&q=80",
                trackCount = 4,
                sourceType = "CURATED"
            )

            val t1 = listOf(
                TrackEntity(
                    id = "t_seed_1",
                    playlistId = "seed_lofi_1",
                    title = "Midnight Coffee Lofi",
                    artist = "Lofi Archive Project",
                    album = "Late Night Session",
                    coverUrl = "https://images.unsplash.com/photo-1518609878373-06d740f60d8b?w=600&auto=format&fit=crop&q=80",
                    durationMs = 180000L,
                    audioStreamUrl = "https://ia801503.us.archive.org/15/items/chill-lofi-song/Chill%20Lofi%20Song.mp3",
                    freeSourceType = "Internet Archive",
                    genre = "Lo-Fi"
                ),
                TrackEntity(
                    id = "t_seed_2",
                    playlistId = "seed_lofi_1",
                    title = "George Street Jazz",
                    artist = "Kevin MacLeod",
                    album = "Royalty Free Standards",
                    coverUrl = "https://images.unsplash.com/photo-1511671782779-c97d3d27a1d4?w=600&auto=format&fit=crop&q=80",
                    durationMs = 210000L,
                    audioStreamUrl = "https://upload.wikimedia.org/wikipedia/commons/e/e8/Kevin_MacLeod_-_George_Street_Shuffle.ogg",
                    freeSourceType = "Wikimedia Commons",
                    genre = "Jazz"
                ),
                TrackEntity(
                    id = "t_seed_3",
                    playlistId = "seed_lofi_1",
                    title = "Campfire Acoustic Chords",
                    artist = "Open Acoustic Lab",
                    album = "Unplugged Sessions",
                    coverUrl = "https://images.unsplash.com/photo-1470225620780-dba8ba36b745?w=600&auto=format&fit=crop&q=80",
                    durationMs = 195000L,
                    audioStreamUrl = "https://ia800301.us.archive.org/24/items/AcousticGuitars1/Acoustic%20Guitar.mp3",
                    freeSourceType = "Free Music Archive",
                    genre = "Acoustic"
                ),
                TrackEntity(
                    id = "t_seed_4",
                    playlistId = "seed_lofi_1",
                    title = "Study Session Ambient",
                    artist = "Chillout Collective",
                    album = "Deep Focus Vol. 1",
                    coverUrl = "https://images.unsplash.com/photo-1514525253161-7a46d19cd819?w=600&auto=format&fit=crop&q=80",
                    durationMs = 240000L,
                    audioStreamUrl = "https://ia802808.us.archive.org/3/items/ChillMusicForStudying/ChillOut.mp3",
                    freeSourceType = "Internet Archive",
                    genre = "Ambient"
                )
            )

            playlistDao.insertPlaylist(p1)
            trackDao.insertTracks(t1)
        }
    }
}
