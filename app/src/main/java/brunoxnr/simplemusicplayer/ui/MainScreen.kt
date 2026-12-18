package brunoxnr.simplemusicplayer.ui

import android.app.Activity
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import brunoxnr.simplemusicplayer.R
import brunoxnr.simplemusicplayer.data.GroupType
import brunoxnr.simplemusicplayer.data.PlaylistFile
import brunoxnr.simplemusicplayer.data.Song
import brunoxnr.simplemusicplayer.data.SongFiles
import brunoxnr.simplemusicplayer.data.SongSort
import brunoxnr.simplemusicplayer.data.fileBaseName
import brunoxnr.simplemusicplayer.data.fileExtension
import brunoxnr.simplemusicplayer.data.groupedBy
import brunoxnr.simplemusicplayer.data.sortedBy
import brunoxnr.simplemusicplayer.ui.components.ConfirmDialog
import brunoxnr.simplemusicplayer.ui.components.ImportResultDialog
import brunoxnr.simplemusicplayer.ui.components.NameDialog
import brunoxnr.simplemusicplayer.ui.components.PlaylistPickerSheet
import brunoxnr.simplemusicplayer.ui.components.SongActionsSheet
import brunoxnr.simplemusicplayer.ui.components.sharePlaylistsFile
import brunoxnr.simplemusicplayer.ui.components.shareSongList
import brunoxnr.simplemusicplayer.ui.screens.AboutScreen
import brunoxnr.simplemusicplayer.ui.screens.AddSongsScreen
import brunoxnr.simplemusicplayer.ui.screens.MiniPlayer
import brunoxnr.simplemusicplayer.ui.screens.NowPlayingScreen
import brunoxnr.simplemusicplayer.ui.screens.PlaylistsScreen
import brunoxnr.simplemusicplayer.ui.screens.QueueScreen
import brunoxnr.simplemusicplayer.ui.screens.SettingsScreen
import brunoxnr.simplemusicplayer.ui.screens.SongCollectionScreen
import brunoxnr.simplemusicplayer.ui.screens.SongsScreen
import java.text.Collator
import java.time.LocalDate
import kotlinx.coroutines.launch

// Simple string routes, kept in a saveable back stack
private const val ROUTE_HOME = "home"
private const val ROUTE_FAVORITES = "favorites"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_ABOUT = "about"
private const val PREFIX_PLAYLIST = "playlist/"
private const val PREFIX_ADD_SONGS = "add/"
/** group/<FOLDER|ALBUM|ARTIST>/<url-encoded key> */
private const val PREFIX_GROUP = "group/"

private val backStackSaver = listSaver<SnapshotStateList<String>, String>(
    save = { it.toList() },
    restore = { it.toMutableStateList() },
)

private class PlaylistSortOption(val sort: SongSort, val ascending: Boolean, @StringRes val labelRes: Int)

/** Sorts offered inside a playlist; "recently added" is left out since it is the file's date, not the playlist's */
private val PLAYLIST_SORTS = listOf(
    PlaylistSortOption(SongSort.TITLE, true, R.string.sort_title),
    PlaylistSortOption(SongSort.ARTIST, true, R.string.sort_artist),
    PlaylistSortOption(SongSort.ALBUM, true, R.string.sort_album),
    PlaylistSortOption(SongSort.DURATION, true, R.string.sort_duration_shortest),
    PlaylistSortOption(SongSort.DURATION, false, R.string.sort_duration_longest),
)

/** Song whose "⋮" menu is open; [playlistId] is set when opened from inside a playlist */
private data class ActionTarget(val song: Song, val playlistId: Long?)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: MusicViewModel) {
    val songs by vm.songs.collectAsStateWithLifecycle()
    val libraryLoaded by vm.libraryLoaded.collectAsStateWithLifecycle()
    val songsById by vm.songsById.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val importResult by vm.importResult.collectAsStateWithLifecycle()
    val playerState by vm.player.state.collectAsStateWithLifecycle()
    val player = vm.player

    val backStack = rememberSaveable(saver = backStackSaver) { mutableStateListOf(ROUTE_HOME) }
    val route = backStack.last()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    var showQueue by rememberSaveable { mutableStateOf(false) }

    var actionTarget by remember { mutableStateOf<ActionTarget?>(null) }
    var pickerSong by remember { mutableStateOf<Song?>(null) }
    var showCreatePlaylist by rememberSaveable { mutableStateOf(false) }
    var renamePlaylistId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deletePlaylistId by rememberSaveable { mutableStateOf<Long?>(null) }
    var renameFileSongId by rememberSaveable { mutableStateOf<Long?>(null) }
    // Waiting for the system consent dialog; saved in case the activity is recreated meanwhile
    var pendingRenameSongId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingRenameName by rememberSaveable { mutableStateOf("") }
    var pendingTrashSongId by rememberSaveable { mutableStateOf<Long?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val context = LocalContext.current
    fun notify(
        message: String,
        actionLabel: String? = null,
        duration: SnackbarDuration = SnackbarDuration.Short,
        onAction: () -> Unit = {},
    ) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(message, actionLabel, duration = duration)
            if (result == SnackbarResult.ActionPerformed) onAction()
        }
    }

    val renameConsent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val song = pendingRenameSongId?.let { songsById[it] }
        val newName = pendingRenameName
        pendingRenameSongId = null
        if (result.resultCode == Activity.RESULT_OK && song != null) {
            vm.renameSongFile(song, newName) { renamed ->
                notify(
                    if (renamed) resources.getString(R.string.message_file_renamed, newName + song.fileExtension)
                    else resources.getString(R.string.message_file_rename_failed)
                )
            }
        }
    }
    val trashConsent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val songId = pendingTrashSongId
        pendingTrashSongId = null
        if (result.resultCode == Activity.RESULT_OK && songId != null) {
            vm.onSongTrashed(songId)
            notify(resources.getString(R.string.message_file_trashed))
        }
    }

    val exportFile = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(PlaylistFile.MIME_TYPE)
    ) { uri ->
        if (uri != null) {
            vm.exportPlaylists(uri) { count ->
                if (count == null) {
                    notify(resources.getString(R.string.message_export_failed))
                } else {
                    notify(
                        resources.getQuantityString(R.plurals.message_playlists_exported, count, count),
                        actionLabel = resources.getString(R.string.action_share),
                        duration = SnackbarDuration.Long,
                        onAction = { context.sharePlaylistsFile(uri) },
                    )
                }
            }
        }
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            vm.importPlaylists(uri) { result ->
                when {
                    result == null -> notify(resources.getString(R.string.message_import_failed))
                    // With missing songs, ImportResultDialog tells the outcome
                    result.missing.isEmpty() -> notify(
                        resources.getQuantityString(
                            R.plurals.message_playlists_imported, result.playlistCount, result.playlistCount,
                        )
                    )
                }
            }
        }
    }

    val currentSong = playerState.currentSongId?.let { songsById[it] }
    val play: (List<Song>, Int) -> Unit = { list, index -> player.playSongs(list, index) }
    val openActions: (Song, Long?) -> Unit = { song, playlistId -> actionTarget = ActionTarget(song, playlistId) }

    BackHandler(enabled = showQueue || showPlayer || backStack.size > 1) {
        when {
            showQueue -> showQueue = false
            showPlayer -> showPlayer = false
            else -> backStack.removeAt(backStack.lastIndex)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                if (route == ROUTE_HOME) {
                    TopAppBar(
                        title = { Text(stringResource(R.string.app_name)) },
                        actions = {
                            IconButton(onClick = { backStack.add(ROUTE_SETTINGS) }) {
                                Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings_title))
                            }
                            if (tab == 1) {
                                var menuOpen by remember { mutableStateOf(false) }
                                Box {
                                    IconButton(onClick = { menuOpen = true }) {
                                        Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.action_more_options))
                                    }
                                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.action_export_playlists)) },
                                            enabled = playlists.isNotEmpty(),
                                            onClick = {
                                                menuOpen = false
                                                exportFile.launch("playlists-${LocalDate.now()}.json")
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.action_import_playlists)) },
                                            onClick = {
                                                menuOpen = false
                                                // Any type: files received from other apps often lose the JSON one
                                                importFile.launch(arrayOf("*/*"))
                                            },
                                        )
                                    }
                                }
                            }
                        },
                    )
                }
            },
            bottomBar = {
                Column {
                    if (currentSong != null) {
                        MiniPlayer(
                            song = currentSong,
                            state = playerState,
                            onClick = { showPlayer = true },
                            onPlayPause = player::togglePlayPause,
                            onNext = player::skipNext,
                            modifier = if (route == ROUTE_HOME) Modifier else Modifier.navigationBarsPadding(),
                        )
                    }
                    if (route == ROUTE_HOME) {
                        NavigationBar {
                            NavigationBarItem(
                                selected = tab == 0,
                                onClick = { tab = 0 },
                                icon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = null) },
                                label = { Text(stringResource(R.string.tab_songs)) },
                            )
                            NavigationBarItem(
                                selected = tab == 1,
                                onClick = { tab = 1 },
                                icon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null) },
                                label = { Text(stringResource(R.string.tab_playlists)) },
                            )
                        }
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { padding ->
            val contentModifier = Modifier.padding(padding)
            when {
                route == ROUTE_HOME && tab == 0 -> SongsScreen(
                    songs = songs,
                    libraryLoaded = libraryLoaded,
                    favoriteIds = favoriteIds,
                    currentSongId = playerState.currentSongId,
                    isPlaying = playerState.isPlaying,
                    onPlay = play,
                    onShuffle = player::shuffleAll,
                    onMore = { openActions(it, null) },
                    onOpenGroup = { type, key -> backStack.add(PREFIX_GROUP + type.name + "/" + Uri.encode(key)) },
                    modifier = contentModifier,
                )

                route == ROUTE_HOME -> PlaylistsScreen(
                    playlists = playlists,
                    favoritesCount = songs.count { it.id in favoriteIds },
                    onOpenFavorites = { backStack.add(ROUTE_FAVORITES) },
                    onOpenPlaylist = { backStack.add(PREFIX_PLAYLIST + it.id) },
                    onCreatePlaylist = { showCreatePlaylist = true },
                    onReorder = vm::reorderPlaylists,
                    onSortByName = {
                        val previousOrder = playlists.map { it.id }
                        val collator = Collator.getInstance()
                        vm.reorderPlaylists(playlists.sortedWith(compareBy(collator) { it.name }).map { it.id })
                        notify(
                            resources.getString(R.string.message_playlists_sorted),
                            actionLabel = resources.getString(R.string.action_undo),
                            onAction = { vm.reorderPlaylists(previousOrder) },
                        )
                    },
                    modifier = contentModifier,
                )

                route == ROUTE_SETTINGS -> {
                    val themeMode by vm.settings.themeMode.collectAsStateWithLifecycle()
                    val themeColor by vm.settings.themeColor.collectAsStateWithLifecycle()
                    SettingsScreen(
                        themeMode = themeMode,
                        themeColor = themeColor,
                        language = vm.settings.language,
                        onThemeModeChange = vm.settings::setThemeMode,
                        onThemeColorChange = vm.settings::setThemeColor,
                        onLanguageChange = vm.settings::setLanguage,
                        onOpenAbout = { backStack.add(ROUTE_ABOUT) },
                        onBack = { backStack.removeAt(backStack.lastIndex) },
                        modifier = contentModifier,
                    )
                }

                route == ROUTE_ABOUT -> AboutScreen(
                    onBack = { backStack.removeAt(backStack.lastIndex) },
                    modifier = contentModifier,
                )

                route == ROUTE_FAVORITES -> {
                    val title = stringResource(R.string.favorites)
                    val favoriteSongs = songs.filter { it.id in favoriteIds }.sortedBy(SongSort.TITLE, true)
                    SongCollectionScreen(
                        title = title,
                        songs = favoriteSongs,
                        currentSongId = playerState.currentSongId,
                        isPlaying = playerState.isPlaying,
                        onBack = { backStack.removeAt(backStack.lastIndex) },
                        onPlay = play,
                        onShuffle = player::shuffleAll,
                        onMore = { openActions(it, null) },
                        emptyMessage = stringResource(R.string.empty_favorites_message),
                        modifier = contentModifier,
                        actions = {
                            if (favoriteSongs.isNotEmpty()) {
                                IconButton(onClick = { context.shareSongList(title, favoriteSongs) }) {
                                    Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.action_share))
                                }
                            }
                        },
                    )
                }

                route.startsWith(PREFIX_PLAYLIST) -> {
                    val playlistId = route.removePrefix(PREFIX_PLAYLIST).toLong()
                    val playlist = playlists.find { it.id == playlistId }
                    if (playlist == null) {
                        LaunchedEffect(route) { backStack.remove(route) }
                    } else {
                        var menuOpen by remember { mutableStateOf(false) }
                        var sortMenuOpen by remember { mutableStateOf(false) }
                        val playlistSongs = playlist.songIds.mapNotNull { songsById[it] }
                        SongCollectionScreen(
                            title = playlist.name,
                            songs = playlistSongs,
                            currentSongId = playerState.currentSongId,
                            isPlaying = playerState.isPlaying,
                            onBack = { backStack.removeAt(backStack.lastIndex) },
                            onPlay = play,
                            onShuffle = player::shuffleAll,
                            onMore = { openActions(it, playlist.id) },
                            emptyMessage = stringResource(R.string.empty_playlist_message),
                            onReorder = { ids -> vm.reorderPlaylist(playlist.id, ids) },
                            modifier = contentModifier,
                            actions = {
                                IconButton(onClick = { backStack.add(PREFIX_ADD_SONGS + playlist.id) }) {
                                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.add_songs_title))
                                }
                                if (playlistSongs.isNotEmpty()) {
                                    IconButton(onClick = { context.shareSongList(playlist.name, playlistSongs) }) {
                                        Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.action_share))
                                    }
                                }
                                IconButton(onClick = { menuOpen = true }) {
                                    Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.action_more_options))
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    if (playlistSongs.size > 1) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.action_sort_by)) },
                                            onClick = {
                                                menuOpen = false
                                                sortMenuOpen = true
                                            },
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_rename)) },
                                        onClick = {
                                            menuOpen = false
                                            renamePlaylistId = playlist.id
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_delete_playlist)) },
                                        onClick = {
                                            menuOpen = false
                                            deletePlaylistId = playlist.id
                                        },
                                    )
                                }
                                // Sorting rewrites the saved order once; songs can still be dragged afterwards
                                DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                                    PLAYLIST_SORTS.forEach { option ->
                                        DropdownMenuItem(
                                            text = { Text(stringResource(option.labelRes)) },
                                            onClick = {
                                                sortMenuOpen = false
                                                val previousOrder = playlist.songIds
                                                val sorted = playlistSongs.sortedBy(option.sort, option.ascending)
                                                vm.reorderPlaylist(playlist.id, sorted.map { it.id })
                                                notify(
                                                    resources.getString(R.string.message_playlist_sorted, playlist.name),
                                                    actionLabel = resources.getString(R.string.action_undo),
                                                    onAction = { vm.reorderPlaylist(playlist.id, previousOrder) },
                                                )
                                            },
                                        )
                                    }
                                }
                            },
                        )
                    }
                }

                route.startsWith(PREFIX_GROUP) -> {
                    val (typeName, encodedKey) = route.removePrefix(PREFIX_GROUP).split('/', limit = 2)
                    val type = GroupType.valueOf(typeName)
                    val key = Uri.decode(encodedKey)
                    val variousArtists = stringResource(R.string.various_artists)
                    val rootFolder = stringResource(R.string.internal_storage)
                    val group = remember(songs, route, variousArtists, rootFolder) {
                        songs.groupedBy(type, variousArtists, rootFolder).find { it.key == key }
                    }
                    if (group == null) {
                        // The folder / album / artist no longer exists on the device
                        if (libraryLoaded) LaunchedEffect(route) { backStack.remove(route) }
                    } else {
                        SongCollectionScreen(
                            title = group.title,
                            subtitle = group.subtitle,
                            songs = group.songs,
                            currentSongId = playerState.currentSongId,
                            isPlaying = playerState.isPlaying,
                            onBack = { backStack.removeAt(backStack.lastIndex) },
                            onPlay = play,
                            onShuffle = player::shuffleAll,
                            onMore = { openActions(it, null) },
                            emptyMessage = "",
                            modifier = contentModifier,
                        )
                    }
                }

                route.startsWith(PREFIX_ADD_SONGS) -> {
                    val playlistId = route.removePrefix(PREFIX_ADD_SONGS).toLong()
                    val playlist = playlists.find { it.id == playlistId }
                    if (playlist != null) {
                        AddSongsScreen(
                            playlistName = playlist.name,
                            allSongs = songs,
                            currentSongIds = playlist.songIds,
                            onSave = { songIds ->
                                val added = songIds.count { it !in playlist.songIds }
                                val removed = playlist.songIds.count { it !in songIds }
                                vm.reorderPlaylist(playlist.id, songIds)
                                notify(
                                    if (added > 0 && removed == 0) {
                                        resources.getQuantityString(R.plurals.message_songs_added, added, added, playlist.name)
                                    } else {
                                        resources.getString(R.string.message_playlist_updated, playlist.name)
                                    }
                                )
                                backStack.removeAt(backStack.lastIndex)
                            },
                            onCancel = { backStack.removeAt(backStack.lastIndex) },
                            modifier = contentModifier,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showPlayer && currentSong != null,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
        ) {
            // Keep showing the last song while the exit animation runs
            val song = currentSong ?: return@AnimatedVisibility
            NowPlayingScreen(
                song = song,
                state = playerState,
                isFavorite = song.id in favoriteIds,
                onCollapse = { showPlayer = false },
                onOpenQueue = { showQueue = true },
                onToggleFavorite = { vm.toggleFavorite(song.id) },
                onAddToPlaylist = { pickerSong = song },
                onPlayPause = player::togglePlayPause,
                onNext = player::skipNext,
                onPrevious = player::skipPrevious,
                onSeek = player::seekTo,
                onToggleShuffle = player::toggleShuffle,
                onCycleRepeat = player::cycleRepeatMode,
            )
        }

        AnimatedVisibility(
            visible = showQueue,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
        ) {
            QueueScreen(
                queue = playerState.queue,
                songsById = songsById,
                currentIndex = playerState.currentIndex,
                isPlaying = playerState.isPlaying,
                onClose = { showQueue = false },
                onPlayIndex = player::playQueueItem,
                onRemoveIndex = player::removeQueueItem,
                onMove = player::moveQueueItem,
                onClear = player::clearQueue,
            )
        }
    }

    // Sheets and dialogs

    actionTarget?.let { target ->
        val song = target.song
        SongActionsSheet(
            song = song,
            isFavorite = song.id in favoriteIds,
            onDismiss = { actionTarget = null },
            onPlayNext = {
                player.playNext(song)
                notify(resources.getString(R.string.message_play_next, song.title))
            },
            onAddToQueue = {
                player.addToQueue(song)
                notify(resources.getString(R.string.message_added_to_queue, song.title))
            },
            onAddToPlaylist = { pickerSong = song },
            onToggleFavorite = { vm.toggleFavorite(song.id) },
            onRemoveFromPlaylist = target.playlistId?.let { playlistId ->
                { vm.removeFromPlaylist(playlistId, song.id) }
            },
            onRenameFile = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                { renameFileSongId = song.id }
            } else null,
            onDeleteFile = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                {
                    pendingTrashSongId = song.id
                    trashConsent.launch(IntentSenderRequest.Builder(vm.songFiles.trashRequest(listOf(song))).build())
                }
            } else null,
        )
    }

    renameFileSongId?.let { id ->
        val song = songsById[id]
        if (song == null) {
            renameFileSongId = null
        } else {
            // Other files in the same folder, to catch name clashes before asking the system
            val takenNames = remember(songs, song) {
                songs.filter { it.folder == song.folder && it.id != song.id }.map { it.fileName.lowercase() }.toSet()
            }
            val invalidName = stringResource(R.string.error_invalid_file_name)
            val nameTaken = stringResource(R.string.error_file_name_taken)
            NameDialog(
                title = stringResource(R.string.action_rename_file),
                confirmLabel = stringResource(R.string.action_rename),
                initialValue = song.fileBaseName,
                label = stringResource(R.string.file_name),
                suffix = song.fileExtension.ifEmpty { null },
                validate = { name ->
                    when {
                        !SongFiles.isValidBaseName(name) -> invalidName
                        (name + song.fileExtension).lowercase() in takenNames -> nameTaken
                        else -> null
                    }
                },
                onConfirm = { name ->
                    renameFileSongId = null
                    if (name != song.fileBaseName && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        pendingRenameSongId = song.id
                        pendingRenameName = name
                        renameConsent.launch(IntentSenderRequest.Builder(vm.songFiles.writeRequest(song)).build())
                    }
                },
                onDismiss = { renameFileSongId = null },
            )
        }
    }

    pickerSong?.let { song ->
        PlaylistPickerSheet(
            song = song,
            playlists = playlists,
            onDismiss = { pickerSong = null },
            onSetIncluded = { playlistId, included ->
                vm.setSongInPlaylist(playlistId, song.id, included)
                val name = playlists.find { it.id == playlistId }?.name.orEmpty()
                notify(
                    resources.getString(
                        if (included) R.string.message_added_to_playlist else R.string.message_removed_from_playlist,
                        name,
                    )
                )
            },
            onCreatePlaylist = { name -> vm.createPlaylist(name, listOf(song.id)) },
        )
    }

    importResult?.let { ImportResultDialog(it, onDismiss = vm::dismissImportResult) }

    if (showCreatePlaylist) {
        NameDialog(
            title = stringResource(R.string.action_new_playlist),
            confirmLabel = stringResource(R.string.action_create),
            onConfirm = { name ->
                vm.createPlaylist(name)
                showCreatePlaylist = false
            },
            onDismiss = { showCreatePlaylist = false },
        )
    }

    renamePlaylistId?.let { id ->
        val playlist = playlists.find { it.id == id }
        if (playlist == null) {
            renamePlaylistId = null
        } else {
            NameDialog(
                title = stringResource(R.string.action_rename),
                confirmLabel = stringResource(R.string.action_save),
                initialValue = playlist.name,
                onConfirm = { name ->
                    vm.renamePlaylist(id, name)
                    renamePlaylistId = null
                },
                onDismiss = { renamePlaylistId = null },
            )
        }
    }

    deletePlaylistId?.let { id ->
        val playlist = playlists.find { it.id == id }
        if (playlist == null) {
            deletePlaylistId = null
        } else {
            ConfirmDialog(
                title = stringResource(R.string.delete_playlist_title),
                text = stringResource(R.string.delete_playlist_message, playlist.name),
                confirmLabel = stringResource(R.string.action_delete),
                onConfirm = {
                    vm.deletePlaylist(id)
                    deletePlaylistId = null
                    backStack.remove(PREFIX_PLAYLIST + id)
                },
                onDismiss = { deletePlaylistId = null },
            )
        }
    }
}
