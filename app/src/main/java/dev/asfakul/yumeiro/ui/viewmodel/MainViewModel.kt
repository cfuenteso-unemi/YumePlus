/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.asfakul.yumeiro.data.model.Album
import dev.asfakul.yumeiro.data.model.Artist
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.data.model.MusicFolder
import dev.asfakul.yumeiro.data.model.PlaybackState
import dev.asfakul.yumeiro.data.model.Playlist
import dev.asfakul.yumeiro.data.model.StorageStats
import dev.asfakul.yumeiro.data.model.TrackSort
import dev.asfakul.yumeiro.data.model.VideoFolder
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.data.model.VideoSort
import dev.asfakul.yumeiro.data.repository.MediaRepository
import dev.asfakul.yumeiro.data.repository.OfflineMediaRepository
import dev.asfakul.yumeiro.player.MusicPlayerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: MediaRepository = OfflineMediaRepository(application.applicationContext)
    private val playerManager: MusicPlayerManager = MusicPlayerManager(
        context = application.applicationContext,
        onTrackChanged = { trackId ->
            viewModelScope.launch {
                repository.recordTrackPlayed(trackId)
            }
        }
    )

    private val equalizerManager: dev.asfakul.yumeiro.player.equalizer.EqualizerManager =
        dev.asfakul.yumeiro.player.equalizer.EqualizerManager.getInstance(application.applicationContext)

    /**
     * Playback state enriched with the live library so favourite toggles (and other metadata
     * changes) are reflected immediately in the mini player and Now Playing screen. The player
     * keeps its own copy of the track objects, which otherwise go stale.
     */
    val playbackState: StateFlow<PlaybackState> = combine(
        // Position ticks are split out (see [playbackPositionMs]) so the whole app does not
        // recompose every 300 ms while music plays — only the progress bars read them.
        playerManager.playbackState
            .map { it.copy(currentPositionMs = 0L, bufferedPositionMs = 0L) }
            .distinctUntilChanged(),
        repository.audioTracks,
        repository.favoriteTrackIds,
    ) { state, tracks, favs ->
        // R35 item 1: the heart comes from the liked set for every track, so songs outside the library
        // (YouTube Music, Telegram, shared files) fill it too.
        val byId = tracks.associateBy { it.id }
        state.copy(
            currentTrack = state.currentTrack?.let { dev.asfakul.yumeiro.data.music.FavoriteLook.mark(it, byId, favs) },
            queue = state.queue.map { dev.asfakul.yumeiro.data.music.FavoriteLook.mark(it, byId, favs) }
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, playerManager.playbackState.value)

    /** Live playback position, read only by progress UI (keeps recomposition scoped & cheap). */
    val playbackPositionMs: StateFlow<Long> = playerManager.playbackState
        .map { it.currentPositionMs }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, playerManager.playbackState.value.currentPositionMs)
    val equalizerState: StateFlow<dev.asfakul.yumeiro.player.equalizer.EqualizerState> = equalizerManager.equalizerState

    val storageStats: StateFlow<StorageStats> = repository.storageStats
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StorageStats())

    // r44 music ("Edit song"): the names the user gave songs replace the file's tags everywhere in Music.
    val rawAudioTracks: StateFlow<List<AudioTrack>> = combine(repository.audioTracks, dev.asfakul.yumeiro.music.SongEdits.edits) { tracks, edits ->
        if (edits.isEmpty()) tracks else tracks.map { dev.asfakul.yumeiro.music.SongEdits.apply(it, edits) }
    }.flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rawAlbums: StateFlow<List<Album>> = repository.albums
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rawArtists: StateFlow<List<Artist>> = repository.artists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rawMusicFolders: StateFlow<List<MusicFolder>> = repository.musicFolders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rawVideoItems: StateFlow<List<VideoItem>> = repository.videoItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val videoFolders: StateFlow<List<VideoFolder>> = repository.videoFolders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val continueWatchingVideos: StateFlow<List<VideoItem>> = repository.continueWatchingVideos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentlyWatchedVideos: StateFlow<List<VideoItem>> = repository.recentlyWatchedVideos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoriteVideos: StateFlow<List<VideoItem>> = repository.favoriteVideos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val hiddenVideoFolderPaths: StateFlow<Set<String>> = repository.hiddenVideoFolderPaths
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val playlists: StateFlow<List<Playlist>> = repository.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentlyPlayedTracks: StateFlow<List<AudioTrack>> = repository.recentlyPlayedTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val mostPlayedTracks: StateFlow<List<AudioTrack>> = repository.mostPlayedTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()

    // R16 (G5): the chosen sort orders were forgotten on every app start. Saved in "yu_sort".
    private val sortPrefs = application.getSharedPreferences("yu_sort", android.content.Context.MODE_PRIVATE)

    private val _trackSort = MutableStateFlow(
        runCatching { TrackSort.valueOf(sortPrefs.getString("tracks", null)!!) }.getOrDefault(TrackSort.TITLE_ASC)
    )
    val trackSort = _trackSort.asStateFlow()

    private val _videoSort = MutableStateFlow(
        runCatching { VideoSort.valueOf(sortPrefs.getString("videos", null)!!) }.getOrDefault(VideoSort.DATE_DESC)
    )
    val videoSort = _videoSort.asStateFlow()

    private val _activeMusicTab = MutableStateFlow(0) // 0: Tracks, 1: Albums, 2: Artists, 3: Folders, 4: Favorites
    val activeMusicTab = _activeMusicTab.asStateFlow()

    private val _activeVideoTab = MutableStateFlow(0) // 0: All Videos, 1: Folders, 2: Continue, 3: Recent, 4: Favorites
    val activeVideoTab = _activeVideoTab.asStateFlow()

    private val _selectedVideoFolder = MutableStateFlow<VideoFolder?>(null)
    val selectedVideoFolder = _selectedVideoFolder.asStateFlow()

    private val _activePlayingVideo = MutableStateFlow<VideoItem?>(null)
    val activePlayingVideo = _activePlayingVideo.asStateFlow()

    private val _videoForDetails = MutableStateFlow<VideoItem?>(null)
    val videoForDetails = _videoForDetails.asStateFlow()

    private val _showManageHiddenFoldersDialog = MutableStateFlow(false)
    val showManageHiddenFoldersDialog = _showManageHiddenFoldersDialog.asStateFlow()

    private val _isVideoGridView = MutableStateFlow(true)
    val isVideoGridView = _isVideoGridView.asStateFlow()

    private val _isNowPlayingExpanded = MutableStateFlow(false)
    val isNowPlayingExpanded = _isNowPlayingExpanded.asStateFlow()

    // Multi-select state
    private val _isSelectionMode = MutableStateFlow(false)
    val isSelectionMode = _isSelectionMode.asStateFlow()

    private val _selectedTrackIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedTrackIds = _selectedTrackIds.asStateFlow()

    // Context song options sheet
    private val _actionTrack = MutableStateFlow<AudioTrack?>(null)
    val actionTrack = _actionTrack.asStateFlow()

    // Add to playlist modal state
    private val _pendingPlaylistTrackIds = MutableStateFlow<List<String>>(emptyList())
    val pendingPlaylistTrackIds = _pendingPlaylistTrackIds.asStateFlow()

    private val _showAddToPlaylistDialog = MutableStateFlow(false)
    val showAddToPlaylistDialog = _showAddToPlaylistDialog.asStateFlow()

    // Filtered & Sorted Tracks
    val filteredAudioTracks: StateFlow<List<AudioTrack>> = combine(
        rawAudioTracks,
        _searchQuery,
        _trackSort
    ) { tracks, query, sort ->
        val filtered = if (query.isBlank()) tracks
        else tracks.filter {
            it.title.contains(query, ignoreCase = true) ||
            it.artist.contains(query, ignoreCase = true) ||
            it.album.contains(query, ignoreCase = true)
        }

        when (sort) {
            TrackSort.TITLE_ASC -> filtered.sortedBy { it.title.lowercase() }
            TrackSort.TITLE_DESC -> filtered.sortedByDescending { it.title.lowercase() }
            TrackSort.RECENTLY_ADDED -> filtered.sortedByDescending { it.dateAdded }
            TrackSort.DURATION -> filtered.sortedByDescending { it.durationMs }
            TrackSort.ARTIST -> filtered.sortedBy { it.artist.lowercase() }
            TrackSort.ALBUM -> filtered.sortedBy { it.album.lowercase() }
        }
    }.flowOn(kotlinx.coroutines.Dispatchers.Default) // R16 (G5): filter + sort of the whole library ran on main per keystroke
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredAlbums: StateFlow<List<Album>> = combine(
        rawAlbums,
        _searchQuery
    ) { albums, query ->
        if (query.isBlank()) albums
        else albums.filter {
            it.name.contains(query, ignoreCase = true) ||
            it.artist.contains(query, ignoreCase = true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredArtists: StateFlow<List<Artist>> = combine(
        rawArtists,
        _searchQuery
    ) { artists, query ->
        if (query.isBlank()) artists
        else artists.filter {
            it.name.contains(query, ignoreCase = true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredFolders: StateFlow<List<MusicFolder>> = combine(
        rawMusicFolders,
        _searchQuery
    ) { folders, query ->
        if (query.isBlank()) folders
        else folders.filter {
            it.name.contains(query, ignoreCase = true) ||
            it.path.contains(query, ignoreCase = true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredVideoItems: StateFlow<List<VideoItem>> = combine(
        rawVideoItems,
        _searchQuery,
        _videoSort
    ) { videos, query, sort ->
        val filtered = if (query.isBlank()) videos
        else videos.filter {
            it.title.contains(query, ignoreCase = true) ||
            it.folderName.contains(query, ignoreCase = true)
        }

        when (sort) {
            VideoSort.NAME_ASC -> filtered.sortedBy { it.title.lowercase() }
            VideoSort.NAME_DESC -> filtered.sortedByDescending { it.title.lowercase() }
            VideoSort.DATE_DESC -> filtered.sortedByDescending { it.dateAdded }
            VideoSort.DATE_ASC -> filtered.sortedBy { it.dateAdded }
            VideoSort.DURATION_DESC -> filtered.sortedByDescending { it.durationMs }
            VideoSort.DURATION_ASC -> filtered.sortedBy { it.durationMs }
            VideoSort.SIZE_DESC -> filtered.sortedByDescending { it.sizeBytes }
        }
    }.flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { dev.asfakul.yumeiro.music.SongEdits.load(getApplication()) } }
        scanMedia()
        // Round 13: Home → Continue keeps the song really played last and where it was left
        // (saved every 5 s of playback and on every pause / track change, off the main thread).
        dev.asfakul.yumeiro.player.LastPlayed.init(application)
        // Round 2, order 5: Home → Jump back in reads online watch history too; it used to load
        // only when a Yumix page opened, so the card was stale until then.
        // B21: the assistant's context knows this profile's most played artists (play counts are per profile).
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            repository.mostPlayedTracks.collect { tracks ->
                dev.asfakul.yumeiro.intel.ai.AiContext.musicArtists = tracks.take(100).map { it.artist }
                    .filter { it.isNotBlank() && !it.equals("<unknown>", true) && !it.equals("Unknown artist", true) }
                    .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(10).map { it.key }
            }
        }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { dev.asfakul.yumeiro.online.OnlineHistory.ensureLoaded(application) }
            runCatching { dev.asfakul.yumeiro.youtube.YtHistory.load(application) }
            // G6-QP: the queue Home Continue plays after a process death (file read, so on IO).
            runCatching { dev.asfakul.yumeiro.player.LastPlayed.loadQueue(application) }
        }
        // Real music listening time for Library: counted by the shared player (PlaybackService),
        // so it keeps counting after this screen is gone. Only the saved total is loaded here.
        dev.asfakul.yumeiro.player.ListeningTime.load(application)
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            playerManager.playbackState
                .map { st -> Triple(st.currentTrack, st.isPlaying, st.currentPositionMs / 5000) }
                .distinctUntilChanged()
                .collect { (t, _, _) ->
                    val st = playerManager.playbackState.value
                    if (t != null && st.currentPositionMs >= 0) dev.asfakul.yumeiro.player.LastPlayed.saveAudio(application, t, st.currentPositionMs, st.durationMs)
                }
        }
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun onSortChange(sort: TrackSort) {
        _trackSort.value = sort
        sortPrefs.edit().putString("tracks", sort.name).apply()
    }

    fun onMusicTabChange(tabIndex: Int) {
        _activeMusicTab.value = tabIndex
    }

    fun onVideoTabChange(tabIndex: Int) {
        _activeVideoTab.value = tabIndex
        if (_selectedVideoFolder.value != null && tabIndex != 1) {
            _selectedVideoFolder.value = null
        }
    }

    fun onVideoSortChange(sort: VideoSort) {
        _videoSort.value = sort
        sortPrefs.edit().putString("videos", sort.name).apply()
    }

    fun toggleVideoLayout() {
        _isVideoGridView.value = !_isVideoGridView.value
    }

    fun toggleVideoFavorite(videoId: String) {
        viewModelScope.launch {
            repository.toggleVideoFavorite(videoId)
        }
    }

    fun hideVideoFolder(folderPath: String) {
        viewModelScope.launch {
            repository.hideVideoFolder(folderPath)
            if (_selectedVideoFolder.value?.path == folderPath) {
                _selectedVideoFolder.value = null
            }
        }
    }

    fun unhideVideoFolder(folderPath: String) {
        viewModelScope.launch {
            repository.unhideVideoFolder(folderPath)
        }
    }

    fun unhideAllVideoFolders() {
        viewModelScope.launch {
            repository.unhideAllVideoFolders()
        }
    }

    fun selectVideoFolder(folder: VideoFolder?) {
        _selectedVideoFolder.value = folder
    }

    /**
     * Video "queue": the list the video was opened from (folder, tab, home grid...). When opened
     * without a list (details dialog), the other videos of the same folder are used, in the
     * current sort order. Streams / shared links have no queue.
     */
    private val _videoQueue = MutableStateFlow<List<VideoItem>>(emptyList())
    val videoQueue = _videoQueue.asStateFlow()

    fun playVideo(video: VideoItem) = playVideo(video, emptyList())

    fun playVideo(videoIn: VideoItem, queue: List<VideoItem>) {
        dev.asfakul.yumeiro.player.PlaybackSession.opening() // r76: keep a closed player through its grace
        // BUG-1 (D1): YouTube videos and links arrive without a position (IncomingMedia); start them
        // where they were left. Online titles bring their own position from OnlineHistory.
        val start = dev.asfakul.yumeiro.data.ResumeRules.startPosition(videoIn.id, videoIn.playbackPositionMs, repository::savedVideoPosition)
        val video = if (start != videoIn.playbackPositionMs) videoIn.copy(playbackPositionMs = start) else videoIn
        // Pause music playback if active
        if (playbackState.value.isPlaying) {
            playerManager.pause()
        }
        val q = queue.ifEmpty {
            if (video.folderPath.isBlank()) emptyList()
            else filteredVideoItems.value.filter { it.folderPath == video.folderPath }
        }.distinctBy { it.id }
        _videoQueue.value = if (q.any { it.id == video.id }) q else listOf(video)
        _activePlayingVideo.value = video
        dev.asfakul.yumeiro.data.PlayCounts.record(getApplication(), dev.asfakul.yumeiro.data.PlayCounts.Kind.DEVICE, video.id, video.title, video.folderName, video.uri)
    }

    private fun queueNeighbor(offset: Int): VideoItem? {
        val current = _activePlayingVideo.value ?: return null
        val q = _videoQueue.value
        val i = q.indexOfFirst { it.id == current.id }
        if (i < 0) return null
        val target = q.getOrNull(i + offset) ?: return null
        // Use the freshest copy (latest resume position / favourite flag) when available.
        return rawVideoItems.value.firstOrNull { it.id == target.id } ?: target
    }

    fun nextVideoInQueue(): VideoItem? = queueNeighbor(1)
    fun previousVideoInQueue(): VideoItem? = queueNeighbor(-1)

    /** Moves to the next video of the queue. Returns false when there is none. */
    fun playNextVideo(): Boolean {
        val next = queueNeighbor(1) ?: return false
        _activePlayingVideo.value = next
        return true
    }

    fun playPreviousVideo(): Boolean {
        val prev = queueNeighbor(-1) ?: return false
        _activePlayingVideo.value = prev
        return true
    }

    fun closeVideoPlayer() {
        _activePlayingVideo.value = null
        _videoQueue.value = emptyList()
    }

    fun updateVideoPlaybackProgress(videoId: String, positionMs: Long, durationMs: Long) {
        viewModelScope.launch {
            repository.updateVideoProgress(videoId, positionMs, durationMs)
        }
    }

    fun clearWatchHistory() { viewModelScope.launch { repository.clearWatchHistory() } }
    fun clearListeningHistory() { dev.asfakul.yumeiro.intel.MusicTaste.clear(getApplication()); viewModelScope.launch { repository.clearListeningHistory() } }
    /** r36 B5: drops [ids] from "Played recently" (null = all of it) and returns the list before, for Undo. */
    fun removeRecentlyPlayed(ids: Set<String>?): List<String> {
        val before = repository.recentlyPlayedIds()
        viewModelScope.launch { repository.setRecentlyPlayedIds(if (ids == null) emptyList() else before.filterNot { it in ids }) }
        return before
    }
    fun restoreRecentlyPlayed(ids: List<String>) { viewModelScope.launch { repository.setRecentlyPlayedIds(ids) } }

    fun clearVideoPlaybackProgress(videoId: String) {
        viewModelScope.launch {
            repository.clearVideoProgress(videoId)
        }
    }

    fun showVideoDetails(video: VideoItem) {
        _videoForDetails.value = video
    }

    fun dismissVideoDetails() {
        _videoForDetails.value = null
    }

    fun setShowManageHiddenFolders(show: Boolean) {
        _showManageHiddenFoldersDialog.value = show
    }

    // Playback actions
    fun playTrack(track: AudioTrack, queue: List<AudioTrack> = filteredAudioTracks.value, startMs: Long = 0L) {
        playerManager.playTrack(track, queue, startMs)
        // Selecting a song opens the full player page; the mini player is the collapsed form.
        _isNowPlayingExpanded.value = true
    }

    /** Stops playback entirely and dismisses the mini player / Now Playing page. */
    fun stopPlayback() {
        _isNowPlayingExpanded.value = false
        playerManager.stop()
    }

    fun playNext(track: AudioTrack) {
        playerManager.playNext(track)
    }

    fun addToQueue(track: AudioTrack) {
        playerManager.addToQueue(track)
    }

    fun removeFromQueue(index: Int) {
        playerManager.removeFromQueue(index)
    }

    fun togglePlayPause() {
        playerManager.togglePlayPause()
    }

    /**
     * Music sleep timer (countdown with fade-out, or end of the current song). G6-ST1: process-wide and
     * driven by the shared player, so it still fires after this ViewModel is cleared (swipe from recents).
     */
    val sleepTimer: dev.asfakul.yumeiro.player.SleepTimer get() = dev.asfakul.yumeiro.player.MusicSleepTimer.timer

    fun seekTo(positionMs: Long) {
        playerManager.seekTo(positionMs)
    }

    fun next() {
        playerManager.next()
    }

    fun previous() {
        playerManager.previous()
    }

    fun toggleShuffle() {
        playerManager.toggleShuffle()
    }

    fun cycleRepeatMode() {
        playerManager.cycleRepeatMode()
    }

    fun playQueueIndex(index: Int) {
        playerManager.playQueueIndex(index)
    }

    /** 22-Dec item 60-A. */
    fun moveInQueue(from: Int, to: Int) {
        playerManager.moveInQueue(from, to)
    }

    fun openNowPlaying() {
        _isNowPlayingExpanded.value = true
    }

    fun closeNowPlaying() {
        _isNowPlayingExpanded.value = false
    }

    fun clearPlaybackError() {
        playerManager.clearError()
    }

    // Track Action Sheet
    fun openTrackOptions(track: AudioTrack) {
        _actionTrack.value = track
    }

    fun closeTrackOptions() {
        _actionTrack.value = null
    }

    /** r44 music: saves the user's names for [track]; the song playing now shows them at once. */
    fun editTrack(track: AudioTrack, edit: dev.asfakul.yumeiro.music.SongEdits.Edit) {
        val app = getApplication<Application>()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            dev.asfakul.yumeiro.music.SongEdits.set(app, track.id, edit)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { playerManager.refreshNames() }
        }
    }

    // Multi-Selection
    fun toggleSelectionMode(initialTrackId: String? = null) {
        val newMode = !_isSelectionMode.value
        _isSelectionMode.value = newMode
        if (newMode && initialTrackId != null) {
            _selectedTrackIds.value = setOf(initialTrackId)
        } else if (!newMode) {
            _selectedTrackIds.value = emptySet()
        }
    }

    fun toggleTrackSelection(trackId: String) {
        val current = _selectedTrackIds.value.toMutableSet()
        if (current.contains(trackId)) {
            current.remove(trackId)
        } else {
            current.add(trackId)
        }
        _selectedTrackIds.value = current
        if (current.isEmpty()) {
            _isSelectionMode.value = false
        }
    }

    fun selectAllTracks(tracks: List<AudioTrack>) {
        _selectedTrackIds.value = tracks.map { it.id }.toSet()
    }

    fun clearSelection() {
        _selectedTrackIds.value = emptySet()
        _isSelectionMode.value = false
    }

    fun playSelectedTracks() {
        val selected = rawAudioTracks.value.filter { _selectedTrackIds.value.contains(it.id) }
        if (selected.isNotEmpty()) {
            playTrack(selected.first(), selected)
            clearSelection()
        }
    }

    fun addSelectedToFavorites() {
        viewModelScope.launch {
            repository.addFavorites(_selectedTrackIds.value.toList())
            clearSelection()
        }
    }

    fun addSelectedToQueue() {
        val selected = rawAudioTracks.value.filter { _selectedTrackIds.value.contains(it.id) }
        playerManager.addMultipleToQueue(selected)
        clearSelection()
    }

    // Playlist actions
    fun openAddToPlaylist(trackIds: List<String>) {
        _pendingPlaylistTrackIds.value = trackIds
        _showAddToPlaylistDialog.value = true
    }

    /** r50 item 25: a song outside the library (YouTube Music, Telegram) keeps its details, so the playlist shows it. */
    fun openAddToPlaylistTracks(tracks: List<AudioTrack>) {
        viewModelScope.launch { repository.rememberOutsideTracks(tracks) }
        openAddToPlaylist(tracks.map { it.id })
    }

    /** r50 item 25: playlist songs that are not in the library. */
    val playlistOutsideTracks: StateFlow<List<AudioTrack>> = repository.playlistOutsideTracks
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun closeAddToPlaylist() {
        _showAddToPlaylistDialog.value = false
        _pendingPlaylistTrackIds.value = emptyList()
    }

    fun createPlaylist(name: String, trackIds: List<String> = emptyList()) {
        viewModelScope.launch {
            repository.createPlaylist(name, trackIds)
        }
    }

    fun renamePlaylist(playlistId: String, newName: String) {
        viewModelScope.launch {
            repository.renamePlaylist(playlistId, newName)
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            repository.deletePlaylist(playlistId)
        }
    }

    fun addTracksToPlaylist(playlistId: String, trackIds: List<String>) {
        viewModelScope.launch {
            repository.addTracksToPlaylist(playlistId, trackIds)
            closeAddToPlaylist()
        }
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        viewModelScope.launch {
            repository.removeTrackFromPlaylist(playlistId, trackId)
        }
    }

    fun reorderPlaylist(playlistId: String, fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            repository.reorderPlaylist(playlistId, fromIndex, toIndex)
        }
    }

    fun onToggleFavorite(trackId: String) {
        viewModelScope.launch {
            // R35 item 1: keep a song's details when it is not in the library, so Favorites can play it.
            val ps = playerManager.playbackState.value
            val track = ps.currentTrack?.takeIf { it.id == trackId } ?: ps.queue.firstOrNull { it.id == trackId }
                ?: favoriteOutsideTracks.value.firstOrNull { it.id == trackId }
            if (track != null) repository.toggleFavorite(track) else repository.toggleFavorite(trackId)
        }
    }

    /** R35b item 1: the song menu passes the whole track, so a song that is neither playing nor in the library keeps its details. */
    fun onToggleFavorite(track: AudioTrack) {
        viewModelScope.launch { repository.toggleFavorite(track) }
    }

    /** Liked songs that are not in the phone's library (YouTube Music, Telegram, shared files). */
    val favoriteOutsideTracks: StateFlow<List<AudioTrack>> = repository.favoriteOutsideTracks
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun onPermissionResult(granted: Boolean, permanentlyDenied: Boolean = false) {
        repository.updatePermissionStatus(granted, permanentlyDenied)
        if (granted) {
            scanMedia()
        }
    }

    fun scanMedia() {
        viewModelScope.launch {
            repository.scanDeviceMedia()
        }
    }

    fun setEqualizerEnabled(enabled: Boolean) {
        equalizerManager.setEnabled(enabled)
    }

    fun setEqualizerBandLevel(bandIndex: Short, levelMb: Short) {
        equalizerManager.setBandLevel(bandIndex, levelMb)
    }

    fun applyEqualizerPreset(presetName: String) {
        equalizerManager.applyPreset(presetName)
    }

    fun setBassBoostStrength(strength: Int) {
        equalizerManager.setBassBoostStrength(strength)
    }

    fun setVirtualizerStrength(strength: Int) {
        equalizerManager.setVirtualizerStrength(strength)
    }

    fun resetEqualizerToDefault() {
        equalizerManager.resetToDefault()
    }

    override fun onCleared() {
        super.onCleared()
        playerManager.release()
    }
}
