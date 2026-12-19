/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.video

import dev.asfakul.yumeiro.ui.components.tabSwipe
import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.components.PillTabRow
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.data.model.VideoFolder
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.data.model.VideoSort
import dev.asfakul.yumeiro.ui.components.ContinueWatchingCard
import dev.asfakul.yumeiro.ui.components.EmptyMediaView
import dev.asfakul.yumeiro.ui.components.VideoFolderCard
import dev.asfakul.yumeiro.ui.components.VideoGridCard
import dev.asfakul.yumeiro.ui.components.VideoRowCard
import dev.asfakul.yumeiro.ui.components.formatFileSize
import dev.asfakul.yumeiro.ui.theme.DarkOutline
import dev.asfakul.yumeiro.ui.theme.DarkSurface
import dev.asfakul.yumeiro.ui.theme.DarkSurfaceContainerHigh
import dev.asfakul.yumeiro.ui.theme.DarkSurfaceVariant
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound

@Composable
fun VideoScreen(
    videos: List<VideoItem>,
    folders: List<VideoFolder>,
    continueWatching: List<VideoItem>,
    recentlyWatched: List<VideoItem>,
    favorites: List<VideoItem>,
    hiddenFolderPaths: Set<String>,
    activeTab: Int,
    currentSort: VideoSort,
    isGridView: Boolean,
    selectedFolder: VideoFolder?,
    searchQuery: String,
    onTabChange: (Int) -> Unit,
    onSortChange: (VideoSort) -> Unit,
    onToggleLayout: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onVideoClick: (VideoItem, List<VideoItem>) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOptionsClick: (VideoItem) -> Unit,
    onFolderClick: (VideoFolder) -> Unit,
    onBackFromFolder: () -> Unit,
    onHideFolder: (String) -> Unit,
    onManageHiddenFoldersClick: () -> Unit,
    onRescanClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Issue #91: every device video (for "My titles"), opening a title, and "Make this folder a title". */
    allVideos: List<VideoItem> = videos,
    onOpenLocalTitle: (String) -> Unit = {},
    onFolderToTitle: ((VideoFolder) -> Unit)? = null,
    /** Issue #91 (comment): Settings → Video → "Show device videos" off leaves only My titles here. */
    showDeviceVideos: Boolean = dev.asfakul.yumeiro.ui.screens.library.rememberShowDeviceVideos(),
) {
    if (!showDeviceVideos) {
        Column(modifier.fillMaxSize().testTag("video_screen_root")) {
            Text(
                tr(R.string.device_videos_hidden_note, "Device videos are hidden (Settings → Video). Your titles stay here."),
                color = TextTertiary, fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("device_videos_hidden_note"),
            )
            dev.asfakul.yumeiro.ui.screens.library.LocalTitlesGrid(allVideos, onOpen = onOpenLocalTitle, modifier = Modifier.weight(1f))
        }
        return
    }
    val tabs = listOf(
        tr(R.string.all_videos, "All videos"),
        tr(R.string.folders, "Folders"),
        if (continueWatching.isEmpty()) tr(R.string.label_continue, "Continue") else "Continue · ${continueWatching.size}",
        if (recentlyWatched.isEmpty()) tr(R.string.recent, "Recent") else "Recent · ${recentlyWatched.size}",
        if (favorites.isEmpty()) tr(R.string.favorites, "Favorites") else "Favorites · ${favorites.size}",
        tr(R.string.my_titles, "My titles"),
    )

    // r53 item 28: videos already in one of My titles stay out of All videos (Settings → Video).
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.library.LocalLibrary.init(context) } }
    val hideTitled by dev.asfakul.yumeiro.player.PlayerSettings.hideTitledVideos.collectAsState()
    val storedTitles by dev.asfakul.yumeiro.library.LocalLibrary.titles.collectAsState()
    val titled = remember(storedTitles, allVideos) {
        dev.asfakul.yumeiro.library.LocalTitleShelf.inTitles(dev.asfakul.yumeiro.library.LocalLibrary.withAuto(storedTitles, allVideos), allVideos)
    }
    // r62 item 28: a video hidden in its title stays out of All videos too (whatever the setting).
    val hiddenInTitles = remember(storedTitles) { dev.asfakul.yumeiro.library.LocalTitleShelf.hiddenIn(storedTitles) }
    val allTabVideos = remember(videos, titled, hideTitled, hiddenInTitles) { dev.asfakul.yumeiro.library.LocalTitleShelf.visible(videos, titled, hideTitled, hiddenInTitles) }
    var showSortMenu by remember { mutableStateOf(false) }

    // Intercept back button if viewing folder detail
    BackHandler(enabled = selectedFolder != null) {
        onBackFromFolder()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("video_screen_root")
            // r33 item 28: swipe left / right switches tabs.
            .tabSwipe(activeTab, tabs.size, onTabChange, enabled = selectedFolder == null)
    ) {
        // Search is the top-bar magnifier (same query), so the page starts with its tabs.
        // Tab Row (only if not drilling down in folder)
        if (selectedFolder == null) {
            PillTabRow(tabs = tabs, selectedIndex = activeTab, onSelect = onTabChange, tagPrefix = "video_tab")
        }

        // Subheader with Count, Sort, and View Mode Toggle (My titles has its own page, no sort or count).
        if (selectedFolder != null || activeTab != 5) Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectedFolder != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = onBackFromFolder,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .testTag("folder_detail_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back_to_folders),
                            tint = Color.White
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                        Text(
                            text = selectedFolder.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${if (selectedFolder.videoCount == 1) "1 video" else "${selectedFolder.videoCount} videos"} · ${formatFileSize(selectedFolder.totalSizeBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextTertiary,
                            fontSize = 11.sp
                        )
                    }
                }
            } else {
                val countText = when (activeTab) {
                    0 -> "${allTabVideos.size} offline videos"
                    1 -> "${folders.size} folders"
                    2 -> "${continueWatching.size} in progress"
                    3 -> "${recentlyWatched.size} watched recently"
                    4 -> "${favorites.size} favorite videos"
                    else -> "${videos.size} videos"
                }
                Text(
                    text = countText,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary
                )
            }

            // Right actions (Sort dropdown & Grid toggle & Rescan)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Sort menu button (for video tabs)
                if (activeTab != 1 || selectedFolder != null) {
                    Box {
                        TextButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier.testTag("video_sort_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = stringResource(R.string.sort_videos),
                                tint = SpotifyGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            val sortLabel = when (currentSort) {
                                VideoSort.NAME_ASC -> "A-Z"
                                VideoSort.NAME_DESC -> "Z-A"
                                VideoSort.DATE_DESC -> tr(R.string.bs9_sort_newest, "Newest")
                                VideoSort.DATE_ASC -> tr(R.string.oldest, "Oldest")
                                VideoSort.DURATION_DESC -> tr(R.string.duration, "Duration")
                                VideoSort.DURATION_ASC -> tr(R.string.shortest, "Shortest")
                                VideoSort.SIZE_DESC -> tr(R.string.size, "Size")
                            }
                            Text(
                                text = sortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = SpotifyGreen,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        dev.asfakul.yumeiro.ui.components.YuMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            listOf(
                                VideoSort.DATE_DESC to tr(R.string.date_added_newest, "Date Added (Newest)"),
                                VideoSort.DATE_ASC to tr(R.string.date_added_oldest, "Date Added (Oldest)"),
                                VideoSort.NAME_ASC to tr(R.string.name_a_to_z, "Name (A to Z)"),
                                VideoSort.NAME_DESC to tr(R.string.name_z_to_a, "Name (Z to A)"),
                                VideoSort.DURATION_DESC to tr(R.string.duration_longest, "Duration (Longest)"),
                                VideoSort.DURATION_ASC to tr(R.string.duration_shortest, "Duration (Shortest)"),
                                VideoSort.SIZE_DESC to tr(R.string.file_size_largest, "File Size (Largest)")
                            ).forEach { (sort, label) ->
                                dev.asfakul.yumeiro.ui.components.YuMenuItem(
                                    text = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = label,
                                                fontWeight = if (currentSort == sort) FontWeight.Bold else FontWeight.Normal,
                                                color = if (currentSort == sort) SpotifyGreen else Color.Unspecified
                                            )
                                            if (currentSort == sort) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = SpotifyGreen,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        onSortChange(sort)
                                        showSortMenu = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Layout toggle (Grid vs List)
                IconButton(
                    onClick = onToggleLayout,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(36.dp)
                        .testTag("video_layout_toggle")
                ) {
                    Icon(
                        imageVector = if (isGridView) Icons.AutoMirrored.Filled.List else Icons.Default.GridView,
                        contentDescription = tr(R.string.toggle_grid_list, "Toggle Grid/List"),
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Rescan button
                IconButton(
                    onClick = onRescanClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(36.dp)
                        .testTag("video_rescan_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = stringResource(R.string.rescan_offline_videos),
                        tint = SpotifyGreen,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Main Tab Content
        Box(modifier = Modifier.weight(1f)) {
            when {
                // Folder detail view
                selectedFolder != null -> {
                    val folderVideos = selectedFolder.videos.filter {
                        if (searchQuery.isBlank()) true
                        else it.title.contains(searchQuery, ignoreCase = true)
                    }
                    if (folderVideos.isEmpty()) {
                        EmptyMediaView(
                            title = tr(R.string.no_videos_in, "No videos in %1\$s", selectedFolder.name),
                            subtitle = tr(R.string.nothing_in_this_folder_matches_try, "Nothing in this folder matches. Try another folder."),
                            buttonText = tr(R.string.back_to_folders, "Back to folders"),
                            onButtonClick = onBackFromFolder,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        VideoListOrGrid(
                            videos = folderVideos,
                            isGridView = isGridView,
                            onVideoClick = { onVideoClick(it, folderVideos) },
                            onToggleFavorite = onToggleFavorite,
                            onOptionsClick = onOptionsClick
                        )
                    }
                }

                // Tab 0: All Videos
                activeTab == 0 -> {
                    if (videos.isEmpty()) {
                        EmptyMediaView(
                            title = tr(R.string.no_offline_videos_found, "No offline videos found"),
                            subtitle = tr(R.string.copy_mp4_mkv_or_webm_files, "Copy MP4, MKV or WebM files to this phone, then scan again."),
                            buttonText = tr(R.string.scan_again, "Scan again"),
                            onButtonClick = onRescanClick,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (allTabVideos.isEmpty()) {
                        EmptyMediaView(
                            title = tr(R.string.all_videos_in_titles, "All your videos are in My titles"),
                            subtitle = tr(R.string.hide_titled_videos_desc, "Videos you grouped into a title stay out of All videos. Open them from the title"),
                            buttonText = tr(R.string.my_titles, "My titles"),
                            onButtonClick = { onTabChange(5) },
                            modifier = Modifier.fillMaxSize().testTag("all_videos_in_titles")
                        )
                    } else {
                        val showContinue = continueWatching.isNotEmpty() && searchQuery.isBlank()
                        // Continue Watching is the first item of the list/grid so it scrolls away
                        // with the content instead of staying pinned.
                        VideoListOrGrid(
                            videos = allTabVideos,
                            isGridView = isGridView,
                            onVideoClick = { onVideoClick(it, allTabVideos) },
                            onToggleFavorite = onToggleFavorite,
                            onOptionsClick = onOptionsClick,
                            header = if (!showContinue) null else {
                                {
                                    Column(modifier = Modifier.padding(bottom = 6.dp).testTag("continue_watching_strip")) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = stringResource(R.string.widget_name),
                                                style = MaterialTheme.typography.headlineSmall,
                                                color = TextPrimary
                                            )
                                            TextButton(onClick = { onTabChange(2) }) {
                                                Text(stringResource(R.string.see_all), color = SpotifyGreen, style = MaterialTheme.typography.labelLarge)
                                            }
                                        }
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            items(continueWatching.take(8), key = { "cw_${it.id}" }) { video ->
                                                ContinueWatchingCard(
                                                    video = video,
                                                    onResumeClick = { onVideoClick(video, continueWatching) },
                                                    onToggleFavorite = { onToggleFavorite(video.id) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        )
                    }
                }

                // Tab 1: Folders
                activeTab == 1 -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Hidden folders management bar
                        if (hiddenFolderPaths.isNotEmpty()) {
                            Surface(
                                color = DarkSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                                    .clip(yuRound(12))
                                    .clickable { onManageHiddenFoldersClick() }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.VisibilityOff,
                                            contentDescription = null,
                                            tint = SpotifyGreen,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = stringResource(R.string.hidden_folder_s, hiddenFolderPaths.size),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextPrimary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Text(
                                        text = stringResource(R.string.manage),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SpotifyGreen,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        val visibleFolders = folders.filter { !it.isHidden }
                        if (visibleFolders.isEmpty()) {
                            EmptyMediaView(
                                title = tr(R.string.no_video_folders_found, "No video folders found"),
                                subtitle = tr(R.string.folders_that_hold_videos_show_up, "Folders that hold videos show up here."),
                                buttonText = tr(R.string.scan_again, "Scan again"),
                                onButtonClick = onRescanClick,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("video_folders_list"),
                                contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(horizontal = 16.dp, vertical = 8.dp)),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(visibleFolders, key = { "vf_${it.id}" }) { folder ->
                                    VideoFolderCard(
                                        folder = folder,
                                        onFolderClick = { onFolderClick(folder) },
                                        onHideFolder = { onHideFolder(folder.path) },
                                        onMakeTitle = onFolderToTitle?.let { f -> { f(folder) } },
                                    )
                                }
                                item {
                                    Spacer(modifier = Modifier.height(110.dp))
                                }
                            }
                        }
                    }
                }

                // Tab 2: Continue Watching
                activeTab == 2 -> {
                    if (continueWatching.isEmpty()) {
                        EmptyMediaView(
                            title = tr(R.string.no_videos_in_progress, "No videos in progress"),
                            subtitle = tr(R.string.stop_a_video_part_way_and, "Stop a video part-way and it waits for you here."),
                            buttonText = tr(R.string.browse_videos, "Browse videos"),
                            onButtonClick = { onTabChange(0) },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        VideoListOrGrid(
                            videos = continueWatching,
                            isGridView = isGridView,
                            onVideoClick = { onVideoClick(it, continueWatching) },
                            onToggleFavorite = onToggleFavorite,
                            onOptionsClick = onOptionsClick
                        )
                    }
                }

                // Tab 3: Recently Watched
                activeTab == 3 -> {
                    if (recentlyWatched.isEmpty()) {
                        EmptyMediaView(
                            title = tr(R.string.no_watch_history_yet, "No watch history yet"),
                            subtitle = tr(R.string.videos_you_play_show_up_here, "Videos you play show up here, newest first."),
                            buttonText = tr(R.string.browse_videos, "Browse videos"),
                            onButtonClick = { onTabChange(0) },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        VideoListOrGrid(
                            videos = recentlyWatched,
                            isGridView = isGridView,
                            onVideoClick = { onVideoClick(it, recentlyWatched) },
                            onToggleFavorite = onToggleFavorite,
                            onOptionsClick = onOptionsClick
                        )
                    }
                }

                // Tab 5: My titles (issue #91)
                activeTab == 5 -> {
                    dev.asfakul.yumeiro.ui.screens.library.LocalTitlesGrid(allVideos, onOpen = onOpenLocalTitle)
                }

                // Tab 4: Favorites
                activeTab == 4 -> {
                    if (favorites.isEmpty()) {
                        EmptyMediaView(
                            title = tr(R.string.no_favorite_videos_yet, "No favorite videos yet"),
                            subtitle = tr(R.string.tap_the_heart_on_any_video, "Tap the heart on any video to keep it here."),
                            buttonText = tr(R.string.browse_videos, "Browse videos"),
                            onButtonClick = { onTabChange(0) },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        VideoListOrGrid(
                            videos = favorites,
                            isGridView = isGridView,
                            onVideoClick = { onVideoClick(it, favorites) },
                            onToggleFavorite = onToggleFavorite,
                            onOptionsClick = onOptionsClick
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun VideoListOrGrid(
    videos: List<VideoItem>,
    isGridView: Boolean,
    onVideoClick: (VideoItem) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOptionsClick: (VideoItem) -> Unit,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
) {
    if (isGridView) {
        BoxWithConstraints(modifier = modifier.fillMaxSize()) {
            val columns = when {
                maxWidth >= 1000.dp -> 5
                maxWidth >= 800.dp -> 4
                maxWidth >= 560.dp -> 3
                else -> 2
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("video_grid"),
                contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(horizontal = 16.dp, vertical = 8.dp)),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (header != null) item(key = "header", span = { GridItemSpan(columns) }, contentType = "header") { header() }
                items(videos, key = { "v_${it.id}" }, contentType = { "video" }) { video ->
                    VideoGridCard(
                        video = video,
                        onVideoClick = { onVideoClick(video) },
                        onToggleFavorite = { onToggleFavorite(video.id) },
                        onOptionsClick = { onOptionsClick(video) }
                    )
                }

                item(span = { GridItemSpan(columns) }) {
                    Spacer(modifier = Modifier.height(110.dp))
                }
            }
        }
    } else {
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .testTag("video_list"),
            contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(horizontal = 16.dp, vertical = 8.dp)),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (header != null) item(key = "header", contentType = "header") { header() }
            items(videos, key = { "v_${it.id}" }, contentType = { "video" }) { video ->
                VideoRowCard(
                    video = video,
                    onVideoClick = { onVideoClick(video) },
                    onToggleFavorite = { onToggleFavorite(video.id) },
                    onOptionsClick = { onOptionsClick(video) }
                )
            }

            item {
                Spacer(modifier = Modifier.height(110.dp))
            }
        }
    }
}
