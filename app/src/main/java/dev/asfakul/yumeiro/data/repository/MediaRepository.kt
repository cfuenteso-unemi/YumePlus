/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.data.repository

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import dev.asfakul.yumeiro.data.model.Album
import dev.asfakul.yumeiro.data.model.Artist
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.data.model.MediaFolder
import dev.asfakul.yumeiro.data.model.MusicFolder
import dev.asfakul.yumeiro.data.model.Playlist
import dev.asfakul.yumeiro.data.model.StorageStats
import dev.asfakul.yumeiro.data.model.VideoFolder
import dev.asfakul.yumeiro.data.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File

// Precompiled once (never during composition, scrolling or per call): see docs/STABILITY-R15.md.
private val RX_MEDIAREPOSITORY_1 = Regex("^[0-9A-F]{4}-[0-9A-F]{4}$")

interface MediaRepository {
    val storageStats: Flow<StorageStats>
    val audioTracks: Flow<List<AudioTrack>>
    val videoItems: Flow<List<VideoItem>>
    val albums: Flow<List<Album>>
    val artists: Flow<List<Artist>>
    val musicFolders: Flow<List<MusicFolder>>
    val folders: Flow<List<MediaFolder>>
    val playlists: Flow<List<Playlist>>
    val recentlyPlayedTracks: Flow<List<AudioTrack>>
    val mostPlayedTracks: Flow<List<AudioTrack>>

    // Video specific flows
    val favoriteVideoIds: Flow<Set<String>>
    val hiddenVideoFolderPaths: Flow<Set<String>>
    val videoFolders: Flow<List<VideoFolder>>
    val recentlyWatchedVideos: Flow<List<VideoItem>>
    val continueWatchingVideos: Flow<List<VideoItem>>
    val favoriteVideos: Flow<List<VideoItem>>

    suspend fun scanDeviceMedia()
    suspend fun toggleFavorite(trackId: String)
    /** R35: likes [track] even when it is not in the library (YouTube Music, Telegram, shared files). */
    suspend fun toggleFavorite(track: AudioTrack) = toggleFavorite(track.id)
    /** Every liked track id, library or not. */
    val favoriteTrackIds: Flow<Set<String>> get() = kotlinx.coroutines.flow.flowOf(emptySet())
    /** Liked songs that are not in the library, newest first. */
    val favoriteOutsideTracks: Flow<List<AudioTrack>> get() = kotlinx.coroutines.flow.flowOf(emptyList())
    suspend fun addFavorites(trackIds: List<String>)
    /**
     * r50 item 25 (owner: "songs added to playlists must appear in their Library sections"): keeps the details of
     * songs outside the library (YouTube Music, Telegram, shared files) that go into a playlist, so the playlist can
     * list and play them. Library songs need nothing.
     */
    suspend fun rememberOutsideTracks(tracks: List<AudioTrack>) {}
    /** r50 item 25: songs outside the library that sit in a playlist (details kept by [rememberOutsideTracks]). */
    val playlistOutsideTracks: Flow<List<AudioTrack>> get() = kotlinx.coroutines.flow.flowOf(emptyList())
    suspend fun createPlaylist(name: String, trackIds: List<String> = emptyList())
    suspend fun renamePlaylist(playlistId: String, newName: String)
    suspend fun deletePlaylist(playlistId: String)
    suspend fun addTracksToPlaylist(playlistId: String, trackIds: List<String>)
    suspend fun removeTrackFromPlaylist(playlistId: String, trackId: String)
    suspend fun reorderPlaylist(playlistId: String, fromIndex: Int, toIndex: Int)
    suspend fun recordTrackPlayed(trackId: String)
    fun updatePermissionStatus(granted: Boolean, permanentlyDenied: Boolean = false)

    // Video specific actions
    suspend fun toggleVideoFavorite(videoId: String)
    suspend fun hideVideoFolder(folderPath: String)
    suspend fun unhideVideoFolder(folderPath: String)
    suspend fun unhideAllVideoFolders()
    suspend fun updateVideoProgress(videoId: String, positionMs: Long, durationMs: Long)
    suspend fun clearVideoProgress(videoId: String)
    /** BUG-1 (D1): the saved resume position of [videoId] (device file, YouTube, link), if any. */
    fun savedVideoPosition(videoId: String): Long? = null
    /** Forgets every resume position and "last watched" time (Continue / Recently watched). */
    suspend fun clearWatchHistory() {}
    /** Forgets recently played tracks and play counts (Continue listening / Most played). */
    suspend fun clearListeningHistory() {}
    /** r36 B5: the ids of "Played recently", newest first. */
    fun recentlyPlayedIds(): List<String> = emptyList()
    /** r36 B5: replaces "Played recently" (remove one song, Clear, or Undo); play counts stay. */
    suspend fun setRecentlyPlayedIds(ids: List<String>) {}
}

class OfflineMediaRepository(
    private val context: Context
) : MediaRepository {

    private val _storageStats = MutableStateFlow(StorageStats())
    override val storageStats = _storageStats.asStateFlow()

    private val _audioTracks = MutableStateFlow<List<AudioTrack>>(emptyList())
    override val audioTracks = _audioTracks.asStateFlow()

    private val _albums = MutableStateFlow<List<Album>>(emptyList())
    override val albums = _albums.asStateFlow()

    private val _artists = MutableStateFlow<List<Artist>>(emptyList())
    override val artists = _artists.asStateFlow()

    private val _musicFolders = MutableStateFlow<List<MusicFolder>>(emptyList())
    override val musicFolders = _musicFolders.asStateFlow()

    private val videoPrefs = context.getSharedPreferences("mt_player_video_prefs", Context.MODE_PRIVATE)

    private val _favoriteVideoIds = MutableStateFlow<Set<String>>(
        videoPrefs.getStringSet("favorite_video_ids", emptySet())?.toSet() ?: emptySet()
    )
    override val favoriteVideoIds = _favoriteVideoIds.asStateFlow()

    private val _hiddenFolderPaths = MutableStateFlow<Set<String>>(
        videoPrefs.getStringSet("hidden_video_folders", emptySet())?.toSet() ?: emptySet()
    )
    override val hiddenVideoFolderPaths = _hiddenFolderPaths.asStateFlow()

    private val _videoProgress = MutableStateFlow<Map<String, Long>>(loadVideoProgress())
    private val _videoLastWatched = MutableStateFlow<Map<String, Long>>(loadVideoLastWatched())

    private val _allScannedVideos = MutableStateFlow<List<VideoItem>>(emptyList())

    override val videoItems: Flow<List<VideoItem>> = combine(
        _allScannedVideos,
        _hiddenFolderPaths,
        _favoriteVideoIds,
        _videoProgress,
        _videoLastWatched
    ) { allVideos, hiddenFolders, favIds, progressMap, watchedMap ->
        allVideos
            .filter { video ->
                !hiddenFolders.contains(video.folderPath) && !hiddenFolders.contains(video.folderName)
            }
            .map { video ->
                video.copy(
                    isFavorite = favIds.contains(video.id),
                    playbackPositionMs = progressMap[video.id] ?: 0L,
                    lastWatchedTimestamp = watchedMap[video.id] ?: 0L
                )
            }
    }

    override val videoFolders: Flow<List<VideoFolder>> = combine(
        _allScannedVideos,
        _hiddenFolderPaths,
        _favoriteVideoIds,
        _videoProgress,
        _videoLastWatched
    ) { allVideos, hiddenFolders, favIds, progressMap, watchedMap ->
        val mappedVideos = allVideos.map { video ->
            video.copy(
                isFavorite = favIds.contains(video.id),
                playbackPositionMs = progressMap[video.id] ?: 0L,
                lastWatchedTimestamp = watchedMap[video.id] ?: 0L
            )
        }
        mappedVideos.groupBy { if (it.folderPath.isNotBlank()) it.folderPath else it.folderName }
            .map { (pathKey, videosInFolder) ->
                val folderName = videosInFolder.firstOrNull()?.folderName ?: "Videos"
                val isHidden = hiddenFolders.contains(pathKey) || hiddenFolders.contains(folderName)
                VideoFolder(
                    id = pathKey,
                    name = folderName,
                    path = pathKey,
                    videoCount = videosInFolder.size,
                    totalSizeBytes = videosInFolder.sumOf { it.sizeBytes },
                    isHidden = isHidden,
                    videos = videosInFolder
                )
            }.sortedBy { it.name.lowercase() }
    }

    override val continueWatchingVideos: Flow<List<VideoItem>> = videoItems.map { videos ->
        videos.filter { it.playbackPositionMs > 0 && it.durationMs > 0 && it.playbackPositionMs < (it.durationMs * 0.95).toLong() }
            .sortedByDescending { it.lastWatchedTimestamp }
    }

    override val recentlyWatchedVideos: Flow<List<VideoItem>> = videoItems.map { videos ->
        videos.filter { it.lastWatchedTimestamp > 0 }
            .sortedByDescending { it.lastWatchedTimestamp }
    }

    override val favoriteVideos: Flow<List<VideoItem>> = videoItems.map { videos ->
        videos.filter { it.isFavorite }
    }

    private val _folders = MutableStateFlow<List<MediaFolder>>(emptyList())
    override val folders = _folders.asStateFlow()

    // Music library state (favourites, playlists, history) is persisted so it survives restarts.
    private val musicPrefs = context.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, dev.asfakul.yumeiro.data.MusicPlayHistory.PREFS), Context.MODE_PRIVATE) // B20-A2: favourites, playlists, plays per profile

    private val favoriteIds: MutableSet<String> = java.util.Collections.synchronizedSet(
        (musicPrefs.getStringSet(KEY_FAVORITES, emptySet()) ?: emptySet()).toMutableSet()
    )

    private val _favoriteIds = MutableStateFlow<Set<String>>(HashSet(favoriteIds))
    override val favoriteTrackIds: Flow<Set<String>> = _favoriteIds.asStateFlow()

    /** R35: details of liked songs outside the library, so Favorites can list and play them. */
    private val _outsideSaved = MutableStateFlow(dev.asfakul.yumeiro.data.music.FavoriteLook.fromJson(musicPrefs.getString(KEY_FAVORITE_OUTSIDE, null)))
    override val favoriteOutsideTracks: Flow<List<AudioTrack>> =
        kotlinx.coroutines.flow.combine(_outsideSaved, _favoriteIds, _audioTracks) { saved, favs, lib ->
            dev.asfakul.yumeiro.data.music.FavoriteLook.outside(saved, favs, lib.mapTo(HashSet()) { it.id })
        }

    private val _playlistOutside = MutableStateFlow(dev.asfakul.yumeiro.data.music.FavoriteLook.fromJson(musicPrefs.getString(KEY_PLAYLIST_OUTSIDE, null)))
    override val playlistOutsideTracks: Flow<List<AudioTrack>> by lazy {
        kotlinx.coroutines.flow.combine(_playlistOutside, _playlists, _audioTracks) { saved, pls, lib ->
            dev.asfakul.yumeiro.data.music.FavoriteLook.inPlaylists(saved, pls.flatMapTo(HashSet()) { it.trackIds }, lib.mapTo(HashSet()) { it.id })
        }
    }

    override suspend fun rememberOutsideTracks(tracks: List<AudioTrack>) {
        val lib = _audioTracks.value.mapTo(HashSet()) { it.id }
        val add = tracks.filter { it.id !in lib }
        if (add.isEmpty()) return
        _playlistOutside.update { cur -> dev.asfakul.yumeiro.data.music.FavoriteLook.keep(cur, add) }
        musicPrefs.edit().putString(KEY_PLAYLIST_OUTSIDE, dev.asfakul.yumeiro.data.music.FavoriteLook.toJson(_playlistOutside.value)).apply()
    }

    override suspend fun toggleFavorite(track: AudioTrack) {
        val liked = synchronized(favoriteIds) { if (!favoriteIds.remove(track.id)) { favoriteIds.add(track.id); true } else false }
        if (_audioTracks.value.none { it.id == track.id }) {
            _outsideSaved.update { cur ->
                val rest = cur.filter { it.id != track.id }
                if (liked) listOf(track.copy(isFavorite = true)) + rest else rest
            }
            musicPrefs.edit().putString(KEY_FAVORITE_OUTSIDE, dev.asfakul.yumeiro.data.music.FavoriteLook.toJson(_outsideSaved.value)).apply()
        }
        updateTrackFavoriteState()
    }

    private val _playlists = MutableStateFlow(loadPlaylists())
    override val playlists = _playlists.asStateFlow()

    private val _recentlyPlayedIds = MutableStateFlow(
        musicPrefs.getString(KEY_RECENT, null).orEmpty().split('\n').filter { it.isNotBlank() }
    )
    private val _playCounts = MutableStateFlow(loadPlayCounts())

    // Round 2: no demo playlists. "Workout Energy" and "Late Night Chill" were seeded on first run
    // and looked like the user's own; only the internal liked-songs list is created here.
    private fun defaultPlaylists() = listOf(
        Playlist(id = "favorites_default", name = "Favorite Tracks", trackIds = favoriteIds.toList()),
    )

    private fun loadPlaylists(): List<Playlist> = runCatching {
        val raw = musicPrefs.getString(KEY_PLAYLISTS, null) ?: return defaultPlaylists()
        val array = org.json.JSONArray(raw)
        // R16 (G5): one bad entry used to drop to the defaults, and the next save then wrote only
        // "Favorite Tracks" over every playlist the user made. Bad entries are skipped instead.
        val loaded = (0 until array.length()).mapNotNull { i ->
            runCatching {
                val obj = array.getJSONObject(i)
                val ids = obj.optJSONArray("trackIds")
                Playlist(
                    id = obj.getString("id"),
                    name = obj.optString("name", "Playlist"),
                    trackIds = if (ids == null) emptyList() else (0 until ids.length()).mapNotNull { ids.optString(it).ifBlank { null } },
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                )
            }.getOrNull()
        }
        // Seeded demo playlists the user never filled are removed (kept if songs were added).
        val cleaned = loaded.filterNot { it.id in SEEDED_DEMO && it.trackIds.isEmpty() }
        if (cleaned.none { it.id == "favorites_default" }) {
            listOf(Playlist(id = "favorites_default", name = "Favorite Tracks", trackIds = favoriteIds.toList())) + cleaned
        } else cleaned
    }.getOrElse { defaultPlaylists() }

    private fun loadPlayCounts(): Map<String, Int> = runCatching {
        val obj = org.json.JSONObject(musicPrefs.getString(KEY_PLAY_COUNTS, null) ?: "{}")
        obj.keys().asSequence().associateWith { obj.optInt(it, 0) }
    }.getOrElse { emptyMap() }

    private fun persistPlaylists() {
        runCatching {
            val array = org.json.JSONArray()
            _playlists.value.forEach { pl ->
                array.put(
                    org.json.JSONObject()
                        .put("id", pl.id)
                        .put("name", pl.name)
                        .put("createdAt", pl.createdAt)
                        .put("trackIds", org.json.JSONArray(pl.trackIds))
                )
            }
            musicPrefs.edit().putString(KEY_PLAYLISTS, array.toString()).apply()
        }
    }

    private fun persistFavorites() {
        musicPrefs.edit().putStringSet(KEY_FAVORITES, HashSet(favoriteIds)).apply()
    }

    private fun persistHistory() {
        runCatching {
            musicPrefs.edit()
                .putString(KEY_RECENT, _recentlyPlayedIds.value.joinToString("\n"))
                .putString(KEY_PLAY_COUNTS, org.json.JSONObject(_playCounts.value as Map<*, *>).toString())
                .apply()
        }
    }

    override val recentlyPlayedTracks: Flow<List<AudioTrack>> = combine(
        _audioTracks,
        _recentlyPlayedIds
    ) { tracks, recentIds ->
        val trackMap = tracks.associateBy { it.id }
        recentIds.mapNotNull { trackMap[it] }
    }

    override val mostPlayedTracks: Flow<List<AudioTrack>> = combine(
        _audioTracks,
        _playCounts
    ) { tracks, counts ->
        tracks.filter { (counts[it.id] ?: 0) > 0 }
            .sortedByDescending { counts[it.id] ?: 0 }
    }

    override fun updatePermissionStatus(granted: Boolean, permanentlyDenied: Boolean) {
        _storageStats.value = _storageStats.value.copy(
            hasStoragePermission = granted,
            permissionPermanentlyDenied = permanentlyDenied
        )
    }

    /**
     * G13 M1-1: one MediaStore scan for the same permission state at a time. Every cold start with
     * media access already granted asked twice at once (MainViewModel.init and the startup
     * permission check in MTPlayerApp; three times when the notification prompt also answered),
     * so a low-RAM phone read the whole library two or three times in parallel and held as many
     * copies of it. A request that arrives while a scan with the same access runs now waits for
     * that scan; a request after the access changed (first grant) still runs its own, after it.
     */
    private val scanScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private val scanOrder = kotlinx.coroutines.sync.Mutex()
    private val scanLock = Any()
    private var scanRunning: kotlinx.coroutines.Deferred<Unit>? = null
    private var scanRunningKey: String? = null

    /** Tests only: called once at the start of every real scan. */
    @androidx.annotation.VisibleForTesting
    internal var scanProbe: (() -> Unit)? = null

    private fun mediaAccessKey(): String {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(android.Manifest.permission.READ_MEDIA_AUDIO, android.Manifest.permission.READ_MEDIA_VIDEO)
        } else listOf(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        return perms.joinToString(",") { p ->
            if (androidx.core.content.ContextCompat.checkSelfPermission(context, p) == android.content.pm.PackageManager.PERMISSION_GRANTED) "1" else "0"
        }
    }

    override suspend fun scanDeviceMedia() {
        val key = mediaAccessKey()
        val job = synchronized(scanLock) {
            scanRunning?.takeIf { it.isActive && scanRunningKey == key }
                ?: scanScope.async { scanOrder.withLock { scanNow() } }.also { scanRunning = it; scanRunningKey = key }
        }
        job.await()
    }

    private suspend fun scanNow() = withContext(Dispatchers.IO) {
        scanProbe?.invoke()
        _storageStats.value = _storageStats.value.copy(isScanning = true)

        val scannedAudio = mutableListOf<AudioTrack>()
        val scannedVideos = mutableListOf<VideoItem>()

        try {
            val resolver: ContentResolver = context.contentResolver

            // Query Audio from MediaStore
            val audioUri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }

            val audioProjection = mutableListOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.DATE_ADDED
            ).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(MediaStore.Audio.Media.RELATIVE_PATH)
                    add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                }
                add(MediaStore.Audio.Media.DATA)
            }.toTypedArray()

            val audioSelection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} > 10000"

            val audioCursor: Cursor? = resolver.query(
                audioUri,
                audioProjection,
                audioSelection,
                null,
                "${MediaStore.Audio.Media.TITLE} ASC"
            )

            audioCursor?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val durationCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                val dateAddedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else -1
                val bucketCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                } else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val title = if (titleCol >= 0) cursor.getString(titleCol) ?: tr(R.string.unknown_title, "Unknown Title") else tr(R.string.unknown_title, "Unknown Title")
                    val artist = if (artistCol >= 0) cursor.getString(artistCol) ?: "Unknown Artist" else "Unknown Artist"
                    val album = if (albumCol >= 0) cursor.getString(albumCol) ?: "Unknown Album" else "Unknown Album"
                    val duration = if (durationCol >= 0) cursor.getLong(durationCol) else 0L
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                    val albumId = if (albumIdCol >= 0) cursor.getLong(albumIdCol) else 0L
                    val dateAdded = if (dateAddedCol >= 0) cursor.getLong(dateAddedCol) * 1000L else 0L

                    var folderName = "Music"
                    var folderPath = ""

                    if (bucketCol >= 0 && !cursor.isNull(bucketCol)) {
                        folderName = cursor.getString(bucketCol) ?: "Music"
                    } else if (relPathCol >= 0 && !cursor.isNull(relPathCol)) {
                        val rel = cursor.getString(relPathCol) ?: ""
                        val parts = rel.trim('/').split('/')
                        folderName = parts.lastOrNull()?.ifBlank { "Music" } ?: "Music"
                        folderPath = rel
                    } else if (dataCol >= 0 && !cursor.isNull(dataCol)) {
                        val path = cursor.getString(dataCol) ?: ""
                        val parentFile = File(path).parentFile
                        if (parentFile != null) {
                            folderName = parentFile.name
                            folderPath = parentFile.absolutePath
                        }
                    }

                    if (folderPath.isBlank() && dataCol >= 0 && !cursor.isNull(dataCol)) {
                        folderPath = File(cursor.getString(dataCol) ?: "").parentFile?.absolutePath ?: ""
                    }

                    val contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    val albumArtUri = if (albumId > 0) {
                        ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId).toString()
                    } else null

                    val cleanArtist = if (artist.contains("<unknown>", ignoreCase = true)) "Unknown Artist" else artist
                    val cleanAlbum = if (album.contains("<unknown>", ignoreCase = true)) "Unknown Album" else album
                    val isFav = favoriteIds.contains(id.toString())
                    val playCount = _playCounts.value[id.toString()] ?: 0

                    scannedAudio.add(
                        AudioTrack(
                            id = id.toString(),
                            title = title,
                            artist = cleanArtist,
                            album = cleanAlbum,
                            durationMs = duration,
                            uri = contentUri.toString(),
                            albumArtUri = albumArtUri,
                            albumId = albumId,
                            sizeBytes = size,
                            isFavorite = isFav,
                            folderName = displayFolderName(folderName, folderPath),
                            folderPath = folderPath,
                            dateAdded = dateAdded,
                            playCount = playCount
                        )
                    )
                }
            }

            // Grouping: Albums, Artists, Folders (ids must be unique for list keys)
            val uniqueAudio = scannedAudio.distinctBy { it.id }
            scannedAudio.clear(); scannedAudio.addAll(uniqueAudio)
            val groupedAlbums = scannedAudio.groupBy { it.albumId to it.album.trim().lowercase() }
                .map { (key, tracks) ->
                    val (albumId, _) = key
                    Album(
                        id = albumId,
                        name = tracks.first().album,
                        artist = tracks.firstOrNull()?.artist ?: tr(R.string.various_artists, "Various Artists"),
                        trackCount = tracks.size,
                        albumArtUri = tracks.firstOrNull { it.albumArtUri != null }?.albumArtUri,
                        tracks = tracks
                    )
                }.sortedBy { it.name.lowercase() }

            val groupedArtists = scannedAudio.groupBy { it.artist }
                .map { (artistName, tracks) ->
                    Artist(
                        name = artistName,
                        trackCount = tracks.size,
                        albumCount = tracks.map { it.album }.distinct().size,
                        tracks = tracks
                    )
                }.sortedBy { it.name.lowercase() }

            val groupedFolders = scannedAudio.groupBy { it.folderPath.ifBlank { it.folderName } }
                .map { (_, tracks) ->
                    val folderName = tracks.first().folderName
                    MusicFolder(
                        name = folderName,
                        path = tracks.firstOrNull()?.folderPath ?: "",
                        trackCount = tracks.size,
                        tracks = tracks
                    )
                }.sortedBy { it.name.lowercase() }

            _albums.value = groupedAlbums
            _artists.value = groupedArtists
            _musicFolders.value = groupedFolders

            // Query Videos from MediaStore
            val videoUri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }

            val videoProjectionList = mutableListOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.TITLE,
                MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.DATE_ADDED,
                MediaStore.Video.Media.DATA
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                videoProjectionList.add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                videoProjectionList.add(MediaStore.Video.Media.RELATIVE_PATH)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
                videoProjectionList.add(MediaStore.Video.Media.WIDTH)
                videoProjectionList.add(MediaStore.Video.Media.HEIGHT)
            }

            val videoCursor: Cursor? = resolver.query(
                videoUri,
                videoProjectionList.toTypedArray(),
                null,
                null,
                "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )

            videoCursor?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val titleCol = cursor.getColumnIndex(MediaStore.Video.Media.TITLE)
                val durationCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
                val dateCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
                val dataCol = cursor.getColumnIndex(MediaStore.Video.Media.DATA)
                val widthCol = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
                val bucketCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                } else -1
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
                } else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val rawTitle = if (titleCol >= 0) cursor.getString(titleCol) else null
                    val duration = if (durationCol >= 0) cursor.getLong(durationCol) else 0L
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                    val dateAdded = if (dateCol >= 0) cursor.getLong(dateCol) * 1000L else System.currentTimeMillis()
                    val dataPath = if (dataCol >= 0) cursor.getString(dataCol) ?: "" else ""
                    val width = if (widthCol >= 0) cursor.getInt(widthCol) else 0
                    val height = if (heightCol >= 0) cursor.getInt(heightCol) else 0

                    val bucketName = if (bucketCol >= 0) cursor.getString(bucketCol) else null
                    val relativePath = if (relPathCol >= 0) cursor.getString(relPathCol) else null

                    val folderName = displayFolderName(when {
                        !bucketName.isNullOrBlank() -> bucketName
                        dataPath.isNotBlank() -> File(dataPath).parentFile?.name ?: "Videos"
                        !relativePath.isNullOrBlank() -> relativePath.trim('/').split('/').lastOrNull() ?: "Videos"
                        else -> "Videos"
                    }, dataPath)

                    val folderPath = when {
                        dataPath.isNotBlank() -> File(dataPath).parentFile?.absolutePath ?: ""
                        !relativePath.isNullOrBlank() -> relativePath
                        else -> folderName
                    }

                    val title = when {
                        !rawTitle.isNullOrBlank() -> rawTitle
                        dataPath.isNotBlank() -> File(dataPath).nameWithoutExtension
                        else -> "Video_${id}"
                    }

                    val resolution = when {
                        (width >= 3840 && height >= 2160) || (width >= 2160 && height >= 3840) -> "4K"
                        (width >= 1920 && height >= 1080) || (width >= 1080 && height >= 1920) -> "1080p"
                        (width >= 1280 && height >= 720) || (width >= 720 && height >= 1280) -> "720p"
                        (width >= 854 && height >= 480) || (width >= 480 && height >= 854) -> "480p"
                        width > 0 && height > 0 -> "${width}x${height}"
                        else -> "HD"
                    }

                    val contentUri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)

                    scannedVideos.add(
                        VideoItem(
                            id = id.toString(),
                            title = title,
                            durationMs = duration,
                            uri = contentUri.toString(),
                            thumbnailUri = contentUri.toString(),
                            sizeBytes = size,
                            resolution = resolution,
                            width = width,
                            height = height,
                            folderName = folderName,
                            folderPath = folderPath,
                            dateAdded = dateAdded
                        )
                    )
                }
            }

        } catch (e: Exception) {
            // Handled gracefully if no storage permissions or empty storage
        }

        val totalDuration = scannedAudio.sumOf { it.durationMs }
        val totalSize = scannedAudio.sumOf { it.sizeBytes } + scannedVideos.sumOf { it.sizeBytes }

        _audioTracks.value = scannedAudio.distinctBy { it.id }
        _allScannedVideos.value = scannedVideos.distinctBy { it.id }
        val hiddenSet = _hiddenFolderPaths.value
        val visibleVideoCount = scannedVideos.count { !hiddenSet.contains(it.folderPath) && !hiddenSet.contains(it.folderName) }
        _storageStats.value = _storageStats.value.copy(
            audioCount = scannedAudio.size,
            videoCount = visibleVideoCount,
            totalAudioDurationMs = totalDuration,
            totalStorageUsedBytes = totalSize,
            isScanning = false
        )
    }

    override suspend fun toggleFavorite(trackId: String) {
        // G5 (R17): check-then-act under the set's lock, so two quick taps cannot both add.
        synchronized(favoriteIds) { if (!favoriteIds.remove(trackId)) favoriteIds.add(trackId) }
        updateTrackFavoriteState()
    }

    override suspend fun addFavorites(trackIds: List<String>) {
        favoriteIds.addAll(trackIds)
        updateTrackFavoriteState()
    }

    private fun updateTrackFavoriteState() {
        _favoriteIds.value = synchronized(favoriteIds) { HashSet(favoriteIds) }
        _audioTracks.value = _audioTracks.value.map { track ->
            track.copy(isFavorite = favoriteIds.contains(track.id))
        }
        // Update default favorites playlist
        // G5 (R17): the liked set is a StringSet, whose order is lost on restart. The saved
        // "Favorite Tracks" list is the order source: keep its order, append new likes at the end.
        val liked = synchronized(favoriteIds) { favoriteIds.toList() }
        _playlists.update { cur -> cur.map { pl ->
            if (pl.id == "favorites_default") pl.copy(trackIds = likedInOrder(pl.trackIds, liked)) else pl
        } }
        persistFavorites()
        persistPlaylists()
    }

    override suspend fun createPlaylist(name: String, trackIds: List<String>) {
        // r33: two playlists made in the same millisecond got the same id and crashed the Library list
        // (duplicate LazyColumn key); the id now skips any id already taken.
        _playlists.update { cur ->
            val taken = cur.mapTo(HashSet()) { it.id }
            var stamp = System.currentTimeMillis()
            while ("playlist_$stamp" in taken) stamp++
            cur + Playlist(id = "playlist_$stamp", name = name, trackIds = trackIds.distinct())
        }
        persistPlaylists()
    }

    override suspend fun renamePlaylist(playlistId: String, newName: String) {
        _playlists.update { cur -> cur.map { pl ->
            if (pl.id == playlistId) pl.copy(name = newName) else pl
        } }
        persistPlaylists()
    }

    override suspend fun deletePlaylist(playlistId: String) {
        _playlists.update { cur -> cur.filter { it.id != playlistId } }
        persistPlaylists()
    }

    override suspend fun addTracksToPlaylist(playlistId: String, trackIds: List<String>) {
        _playlists.update { cur -> cur.map { pl ->
            if (pl.id == playlistId) {
                val updatedIds = (pl.trackIds + trackIds).distinct()
                pl.copy(trackIds = updatedIds)
            } else pl
        } }
        persistPlaylists()
    }

    override suspend fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        _playlists.update { cur -> cur.map { pl ->
            if (pl.id == playlistId) {
                pl.copy(trackIds = pl.trackIds.filter { it != trackId })
            } else pl
        } }
        persistPlaylists()
    }

    override suspend fun reorderPlaylist(playlistId: String, fromIndex: Int, toIndex: Int) {
        _playlists.update { cur -> cur.map { pl ->
            if (pl.id == playlistId) {
                val list = pl.trackIds.toMutableList()
                if (fromIndex in list.indices && toIndex in list.indices) {
                    val item = list.removeAt(fromIndex)
                    list.add(toIndex, item)
                }
                pl.copy(trackIds = list)
            } else pl
        } }
        persistPlaylists()
    }

    override suspend fun recordTrackPlayed(trackId: String) {
        if (dev.asfakul.yumeiro.security.Privacy.incognito.value) return
        dev.asfakul.yumeiro.stats.ActivityLog.addPlay(context, dev.asfakul.yumeiro.stats.StatsMath.Kind.MUSIC)
        // Recently played (front, max 50) and play counts. The same rule records plays made with
        // no screen listening (G5-PC1, MusicPlayHistory).
        val (recent, counts) = dev.asfakul.yumeiro.data.MusicPlayHistory.next(_recentlyPlayedIds.value, _playCounts.value, trackId)
        _recentlyPlayedIds.value = recent
        _playCounts.value = counts
        val count = counts[trackId] ?: 0

        _audioTracks.value = _audioTracks.value.map { track ->
            if (track.id == trackId) track.copy(playCount = count) else track
        }
        persistHistory()
    }

    override suspend fun toggleVideoFavorite(videoId: String) {
        val current = _favoriteVideoIds.value.toMutableSet()
        if (current.contains(videoId)) {
            current.remove(videoId)
        } else {
            current.add(videoId)
        }
        videoPrefs.edit().putStringSet("favorite_video_ids", current).apply()
        _favoriteVideoIds.value = current
    }

    override suspend fun hideVideoFolder(folderPath: String) {
        if (folderPath.isBlank()) return
        val current = _hiddenFolderPaths.value.toMutableSet()
        current.add(folderPath)
        videoPrefs.edit().putStringSet("hidden_video_folders", current).apply()
        _hiddenFolderPaths.value = current

        // Update stats
        val totalSize = _audioTracks.value.sumOf { it.sizeBytes } + _allScannedVideos.value.sumOf { it.sizeBytes }
        _storageStats.value = _storageStats.value.copy(
            videoCount = _allScannedVideos.value.count { !current.contains(it.folderPath) && !current.contains(it.folderName) },
            totalStorageUsedBytes = totalSize
        )
    }

    override suspend fun unhideVideoFolder(folderPath: String) {
        val current = _hiddenFolderPaths.value.toMutableSet()
        current.remove(folderPath)
        videoPrefs.edit().putStringSet("hidden_video_folders", current).apply()
        _hiddenFolderPaths.value = current

        // Update stats
        val totalSize = _audioTracks.value.sumOf { it.sizeBytes } + _allScannedVideos.value.sumOf { it.sizeBytes }
        _storageStats.value = _storageStats.value.copy(
            videoCount = _allScannedVideos.value.count { !current.contains(it.folderPath) && !current.contains(it.folderName) },
            totalStorageUsedBytes = totalSize
        )
    }

    override suspend fun unhideAllVideoFolders() {
        videoPrefs.edit().remove("hidden_video_folders").apply()
        _hiddenFolderPaths.value = emptySet()

        val totalSize = _audioTracks.value.sumOf { it.sizeBytes } + _allScannedVideos.value.sumOf { it.sizeBytes }
        _storageStats.value = _storageStats.value.copy(
            videoCount = _allScannedVideos.value.size,
            totalStorageUsedBytes = totalSize
        )
    }

    override fun savedVideoPosition(videoId: String): Long? = _videoProgress.value[videoId]

    override suspend fun updateVideoProgress(videoId: String, positionMs: Long, durationMs: Long) {
        if (dev.asfakul.yumeiro.security.Privacy.incognito.value) return
        // BUG-1 (D2): a player that never loaded (position 0, duration unknown) used to delete the
        // resume point here; ResumeRules skips that write.
        val write = dev.asfakul.yumeiro.data.ResumeRules.decide(positionMs, durationMs)
        if (write == dev.asfakul.yumeiro.data.ResumeRules.Write.SKIP) return
        val now = System.currentTimeMillis()
        val isCompleted = write == dev.asfakul.yumeiro.data.ResumeRules.Write.CLEAR

        val editor = videoPrefs.edit()
        editor.putLong("watched_$videoId", now)
        if (isCompleted) {
            editor.remove("pos_$videoId")
        } else {
            editor.putLong("pos_$videoId", positionMs)
        }
        editor.apply()

        val updatedProgress = _videoProgress.value.toMutableMap()
        if (isCompleted) {
            updatedProgress.remove(videoId)
        } else {
            updatedProgress[videoId] = positionMs
        }
        _videoProgress.value = updatedProgress

        val updatedWatched = _videoLastWatched.value.toMutableMap()
        updatedWatched[videoId] = now
        _videoLastWatched.value = updatedWatched
    }

    override suspend fun clearWatchHistory() {
        val editor = videoPrefs.edit()
        videoPrefs.all.keys.filter { it.startsWith("pos_") || it.startsWith("watched_") }.forEach { editor.remove(it) }
        editor.apply()
        _videoProgress.value = emptyMap()
        _videoLastWatched.value = emptyMap()
        // R28 item 40: device video plays leave Home's Most played with the history.
        runCatching { dev.asfakul.yumeiro.data.PlayCounts.forget(context) { it.kind == dev.asfakul.yumeiro.data.PlayCounts.Kind.DEVICE } }
    }

    override fun recentlyPlayedIds(): List<String> = _recentlyPlayedIds.value

    override suspend fun setRecentlyPlayedIds(ids: List<String>) {
        _recentlyPlayedIds.value = ids.distinct().take(dev.asfakul.yumeiro.data.MusicPlayHistory.MAX_RECENT)
        persistHistory()
    }

    override suspend fun clearListeningHistory() {
        _recentlyPlayedIds.value = emptyList()
        _playCounts.value = emptyMap()
        _audioTracks.value = _audioTracks.value.map { if (it.playCount != 0) it.copy(playCount = 0) else it }
        persistHistory()
    }

    override suspend fun clearVideoProgress(videoId: String) {
        // R28 item 40: removing a video from Continue watching / history removes its plays from Most played too.
        runCatching { dev.asfakul.yumeiro.data.PlayCounts.forget(context) { it.kind == dev.asfakul.yumeiro.data.PlayCounts.Kind.DEVICE && it.id == videoId } }
        videoPrefs.edit().remove("pos_$videoId").apply()
        val updatedProgress = _videoProgress.value.toMutableMap()
        updatedProgress.remove(videoId)
        _videoProgress.value = updatedProgress
    }

    private fun loadVideoProgress(): Map<String, Long> {
        val map = mutableMapOf<String, Long>()
        try {
            videoPrefs.all.forEach { (key, value) ->
                if (key.startsWith("pos_")) {
                    when (value) {
                        is Long -> map[key.removePrefix("pos_")] = value
                        is Int -> map[key.removePrefix("pos_")] = value.toLong()
                    }
                }
            }
        } catch (e: Exception) {
            // A damaged preferences file: the positions read so far are kept, the rest start from 0.
            dev.asfakul.yumeiro.diagnostics.DiagLog.error("positions: read", e, dev.asfakul.yumeiro.diagnostics.DiagLog.Cat.STORAGE)
        }
        return map
    }

    private fun loadVideoLastWatched(): Map<String, Long> {
        val map = mutableMapOf<String, Long>()
        try {
            videoPrefs.all.forEach { (key, value) ->
                if (key.startsWith("watched_")) {
                    when (value) {
                        is Long -> map[key.removePrefix("watched_")] = value
                        is Int -> map[key.removePrefix("watched_")] = value.toLong()
                    }
                }
            }
        } catch (e: Exception) {
            // As above, for the watched dates.
            dev.asfakul.yumeiro.diagnostics.DiagLog.error("watched dates: read", e, dev.asfakul.yumeiro.diagnostics.DiagLog.Cat.STORAGE)
        }
        return map
    }

    private companion object {
        const val KEY_FAVORITES = "favorite_track_ids"
        const val KEY_FAVORITE_OUTSIDE = "favorite_outside_tracks"
        const val KEY_PLAYLIST_OUTSIDE = "playlist_outside_tracks"
        val SEEDED_DEMO = setOf("workout_mix", "chill_vibes")
        const val KEY_PLAYLISTS = "playlists_json"
        const val KEY_RECENT = dev.asfakul.yumeiro.data.MusicPlayHistory.KEY_RECENT
        const val KEY_PLAY_COUNTS = dev.asfakul.yumeiro.data.MusicPlayHistory.KEY_PLAY_COUNTS
    }

}

/**
 * A folder name people can read: MediaStore reports "<unknown>" (or nothing) for some files and
 * the storage root's own name ("0", "1234-ABCD") for files saved at the top of a drive.
 */
internal fun displayFolderName(name: String?, path: String = ""): String {
    val n = name?.trim().orEmpty()
    val parent = java.io.File(path).parentFile?.parentFile?.name.orEmpty()
    return when {
        n.isEmpty() || n.equals("<unknown>", true) || n.equals("unknown", true) -> tr(R.string.internal_storage_2, "Internal storage")
        n == "0" && (path.contains("/emulated/") || parent == "emulated") -> tr(R.string.internal_storage_2, "Internal storage")
        RX_MEDIAREPOSITORY_1.matches(n) -> "SD card"
        else -> n
    }
}

/** G5 (R17): liked songs in the order they were liked: [saved] order first, then new likes. */
internal fun likedInOrder(saved: List<String>, liked: Collection<String>): List<String> {
    val set = liked.toHashSet()
    val kept = saved.filter { it in set }.distinct()
    val keptSet = kept.toHashSet()
    return kept + liked.filter { it !in keptSet }.distinct()
}
