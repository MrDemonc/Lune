package com.demonlab.lune.ui.viewmodels

import android.app.Application
import android.app.RecoverableSecurityException
import android.content.IntentSender
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import java.io.File
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.demonlab.lune.data.MusicDatabase
import com.demonlab.lune.data.PlaylistSong
import com.demonlab.lune.tools.MusicProvider
import com.demonlab.lune.tools.Song
import com.demonlab.lune.tools.SettingsManager
import com.demonlab.lune.tools.MetadataManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collect

class MusicViewModel(application: Application) : AndroidViewModel(application) {
    private val musicProvider = MusicProvider(application)
    private val metadataManager = MetadataManager(application)

    var allSongs by mutableStateOf<List<Song>>(emptyList())
        private set

    var randomResumeArtistNames by mutableStateOf<List<String>>(emptyList())
        private set

    val visuallyDeletedIds = androidx.compose.runtime.mutableStateListOf<Long>()

    val filteredSongs: List<Song>
        get() {
            val settings = SettingsManager.getInstance(getApplication())
            val hiddenIds = settings.hiddenSongIds
            val hiddenPaths = settings.hiddenSongPaths
            val filterDurationEnabled = settings.isFilterDurationEnabled
            val minDurationMs = if (filterDurationEnabled) settings.filterMinDurationSeconds * 1000L else 0L

            return allSongs.filter { song ->
                song.id !in visuallyDeletedIds &&
                song.id.toString() !in hiddenIds &&
                (song.path.isBlank() || song.path !in hiddenPaths) &&
                (!filterDurationEnabled || song.duration >= minDurationMs)
            }
        }

    var isLoading by mutableStateOf(false)
        private set

    fun updateRandomResumeArtists(songs: List<Song>, force: Boolean = false) {
        if (force || randomResumeArtistNames.isEmpty()) {
            val validArtists = songs
                .filter { it.artist.isNotBlank() && !it.artist.equals("<unknown>", ignoreCase = true) && !it.artist.equals("unknown", ignoreCase = true) }
                .groupBy { it.artist.trim() }
                .filter { (_, artistSongs) ->
                    val distinctAlbums = artistSongs
                        .filter { it.album.isNotBlank() && !it.album.equals("<unknown>", ignoreCase = true) && !it.album.equals("unknown", ignoreCase = true) }
                        .map { it.album.trim().lowercase(java.util.Locale.getDefault()) }
                        .distinct()
                    distinctAlbums.size > 3
                }
                .keys
                .toList()
            if (validArtists.isNotEmpty()) {
                randomResumeArtistNames = validArtists.shuffled().take(3)
            } else {
                randomResumeArtistNames = emptyList()
            }
        }
    }

    fun loadSongs() {
        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) {
                musicProvider.getCachedSongs()
            }
            if (cached.isNotEmpty() && allSongs.isEmpty()) {
                allSongs = cached
                updateRandomResumeArtists(filteredSongs)
            } else if (allSongs.isEmpty()) {
                isLoading = true
            }
            
            syncSongsInternal()
            isLoading = false
        }
    }

    fun refreshLibrary() {
        viewModelScope.launch {
            isLoading = true
            val refreshed = musicProvider.refreshLibrary()
            if (refreshed.isNotEmpty()) {
                allSongs = refreshed
                updateRandomResumeArtists(filteredSongs, force = false)
            }
            isLoading = false
        }
    }

    private suspend fun syncSongsInternal() {
        val synced = musicProvider.syncSongs()
        
        if (synced.isNotEmpty()) {
            val settingsManager = SettingsManager.getInstance(getApplication())
            if (settingsManager.isInitialFolderScanPending) {
                if (!settingsManager.showAllFoldersOnStart) {
                    val uriStr = settingsManager.musicFolderUri
                    if (!uriStr.isNullOrBlank()) {
                        try {
                            val uri = android.net.Uri.parse(uriStr)
                            val pathSegment = uri.lastPathSegment?.substringAfterLast(":")
                            if (!pathSegment.isNullOrBlank()) {
                                val targetFolder = pathSegment.substringAfterLast("/")
                                val allowedFolderNames = synced.filter { song ->
                                    song.path.contains("/$pathSegment/", ignoreCase = true) ||
                                    song.path.contains("/$targetFolder/", ignoreCase = true)
                                }.map { it.folderName }.toSet()

                                val allFolderNames = synced.map { it.folderName }.toSet()
                                val foldersToHide = allFolderNames - allowedFolderNames
                                // Choosing the music folder must not silently re-include folders
                                // the user excluded by hand inside that folder.
                                val manualExclusions = settingsManager.hiddenFolders intersect allowedFolderNames
                                settingsManager.hiddenFolders = foldersToHide + manualExclusions
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                }
                settingsManager.isInitialFolderScanPending = false
            }
            
            if (synced != allSongs) {
                allSongs = synced
            }
            updateRandomResumeArtists(filteredSongs)
        } else {
            // If sync returned empty but we already had songs, don't clear the list.
            // This prevents the "no songs" bug when permissions or MediaStore fail temporarily.
            if (allSongs.isEmpty()) {
                allSongs = emptyList()
            }
        }
    }

    fun updateMetadata(
        song: Song,
        title: String,
        artist: String,
        album: String,
        genre: String?,
        coverUri: android.net.Uri?,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            val success = metadataManager.updateSongMetadata(
                songId = song.id,
                title = title,
                artist = artist,
                album = album,
                genre = genre,
                coverUri = coverUri?.toString()
            )
            if (success) {
                allSongs = allSongs.map {
                    if (it.id == song.id) it.copy(
                        title = title,
                        artist = artist,
                        album = album,
                        genre = genre ?: it.genre,
                        coverUrl = coverUri?.toString() ?: it.coverUrl
                    ) else it
                }
                onSuccess()
                syncSongsInternal()
            }
        }
    }

    fun restoreOriginalMetadata(song: Song, onSuccess: () -> Unit) {
        viewModelScope.launch {
            val success = metadataManager.clearMetadataOverride(song.id)
            if (success) {
                syncSongsInternal()
                onSuccess()
            }
        }
    }

    fun toggleFavorite(song: Song) {
        viewModelScope.launch {
            val success = metadataManager.updateFavoriteStatus(song.id, !song.isFavorite)
            if (success) {
                allSongs = allSongs.map {
                    if (it.id == song.id) it.copy(isFavorite = !song.isFavorite) else it
                }
            }
        }
    }

    fun syncFavoriteStatusInMemory(songId: Long, isFavorite: Boolean) {
        allSongs = allSongs.map {
            if (it.id == songId) it.copy(isFavorite = isFavorite) else it
        }
    }

    // PLAYLISTS
    var playlists by mutableStateOf<List<com.demonlab.lune.data.Playlist>>(emptyList())
        private set

    var playlistMappings by mutableStateOf<List<com.demonlab.lune.data.PlaylistSong>>(emptyList())
        private set

    var topSongStats by mutableStateOf<List<com.demonlab.lune.data.PlaybackStats>>(emptyList())
        private set
    var topPlaylistStats by mutableStateOf<List<com.demonlab.lune.data.PlaybackStats>>(emptyList())
        private set
    var topArtistStats by mutableStateOf<List<com.demonlab.lune.data.PlaybackStats>>(emptyList())
        private set
    var topGenreStats by mutableStateOf<List<com.demonlab.lune.data.PlaybackStats>>(emptyList())
        private set

    fun loadPlaylists() {
        viewModelScope.launch {
            val (newPlaylists, newMappings) = withContext(Dispatchers.IO) {
                val db = com.demonlab.lune.data.MusicDatabase.getDatabase(getApplication())
                Pair(db.playlistDao().getAllPlaylists(), db.playlistDao().getAllPlaylistMappings())
            }
            playlists = newPlaylists
            playlistMappings = newMappings
        }
    }

    fun createPlaylist(name: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                com.demonlab.lune.data.MusicDatabase.getDatabase(getApplication()).playlistDao().insertPlaylist(
                    com.demonlab.lune.data.Playlist(name = name)
                )
            }
            loadPlaylists()
            notifyPlaylistsChanged()
        }
    }

    private fun notifyPlaylistsChanged() {
        com.demonlab.lune.tools.PlaylistBackupManager(getApplication()).triggerAutoSync()
    }

    private suspend fun awaitLoadPlaylists() {
        val (newPlaylists, newMappings) = withContext(Dispatchers.IO) {
            val db = com.demonlab.lune.data.MusicDatabase.getDatabase(getApplication())
            Pair(db.playlistDao().getAllPlaylists(), db.playlistDao().getAllPlaylistMappings())
        }
        playlists = newPlaylists
        playlistMappings = newMappings
    }

    fun addSongToPlaylist(playlistId: Long, songId: Long, onComplete: (() -> Unit)? = null) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val db = MusicDatabase.getDatabase(getApplication())
                val maxPos = db.playlistDao().getMaxPosition(playlistId) ?: 0
                db.playlistDao().addSongToPlaylist(
                    PlaylistSong(playlistId, songId, position = maxPos + 1)
                )
            }
            awaitLoadPlaylists()
            notifyPlaylistsChanged()
            onComplete?.invoke()
        }
    }

    fun addSongsToPlaylist(playlistId: Long, songIds: List<Long>, onComplete: (() -> Unit)? = null) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val db = MusicDatabase.getDatabase(getApplication())
                val maxPos = db.playlistDao().getMaxPosition(playlistId) ?: 0
                val playlistSongs = songIds.mapIndexed { index, id ->
                    PlaylistSong(playlistId, id, position = maxPos + 1 + index)
                }
                db.playlistDao().addSongsToPlaylist(playlistSongs)
            }
            awaitLoadPlaylists()
            notifyPlaylistsChanged()
            onComplete?.invoke()
        }
    }

    fun reorderPlaylist(playlistId: Long, fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val db = MusicDatabase.getDatabase(getApplication())
                val dao = db.playlistDao()
                val mappings = dao.getPlaylistSongs(playlistId).toMutableList()
                if (fromIndex in mappings.indices && toIndex in mappings.indices) {
                    val moved = mappings.removeAt(fromIndex)
                    mappings.add(toIndex, moved)
                    val updatedMappings = mappings.mapIndexed { index, mapping ->
                        mapping.copy(position = index)
                    }
                    dao.updatePlaylistSongs(updatedMappings)
                }
            }
            awaitLoadPlaylists()
            notifyPlaylistsChanged()
        }
    }

    fun savePlaylistOrder(playlistId: Long, orderedSongIds: List<Long>) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val db = MusicDatabase.getDatabase(getApplication())
                val dao = db.playlistDao()
                val mappings = dao.getPlaylistSongs(playlistId)
                val mappingBySongId = mappings.associateBy { it.songId }
                val updatedMappings = orderedSongIds.mapIndexedNotNull { index, songId ->
                    mappingBySongId[songId]?.copy(position = index)
                }
                if (updatedMappings.isNotEmpty()) {
                    dao.updatePlaylistSongs(updatedMappings)
                }
            }
            awaitLoadPlaylists()
            notifyPlaylistsChanged()
        }
    }

    fun removeSongsFromPlaylist(playlistId: Long, songIds: List<Long>, onComplete: (() -> Unit)? = null) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val db = com.demonlab.lune.data.MusicDatabase.getDatabase(getApplication())
                db.playlistDao().removeSongsFromPlaylist(playlistId, songIds)
            }
            awaitLoadPlaylists()
            notifyPlaylistsChanged()
            onComplete?.invoke()
        }
    }

    fun removeSongFromPlaylist(playlistId: Long, songId: Long, onComplete: (() -> Unit)? = null) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                com.demonlab.lune.data.MusicDatabase.getDatabase(getApplication()).playlistDao().removeSongFromPlaylist(playlistId, songId)
            }
            awaitLoadPlaylists()
            notifyPlaylistsChanged()
            onComplete?.invoke()
        }
    }

    fun getPlaylistsContainingSong(songId: Long, callback: (List<Long>) -> Unit) {
        viewModelScope.launch {
            // This is a bit inefficient but works for now: check all playlists
            val all = withContext(Dispatchers.IO) {
                com.demonlab.lune.data.MusicDatabase.getDatabase(getApplication()).playlistDao().getAllPlaylists()
            }
            val matches = mutableListOf<Long>()
            for (p in all) {
                val sIds = withContext(Dispatchers.IO) {
                    com.demonlab.lune.data.MusicDatabase.getDatabase(getApplication()).playlistDao().getSongIdsForPlaylist(p.id)
                }
                if (sIds.contains(songId)) {
                    matches.add(p.id)
                }
            }
            callback(matches)
        }
    }

    fun getSongsForPlaylist(playlistId: Long, callback: (List<Song>) -> Unit) {
        viewModelScope.launch {
            val ids = withContext(Dispatchers.IO) {
                com.demonlab.lune.data.MusicDatabase.getDatabase(getApplication()).playlistDao().getSongIdsForPlaylist(playlistId)
            }
            val songMap = filteredSongs.associateBy { it.id }
            callback(ids.mapNotNull { songMap[it] })
        }
    }

    fun getSongsForPlaylistSync(playlistId: Long): List<Song> {
        val songIds = playlistMappings.filter { it.playlistId == playlistId }
            .sortedWith(compareBy({ it.position }, { it.addedAt }))
            .map { it.songId }
        val songMap = filteredSongs.associateBy { it.id }
        return songIds.mapNotNull { songMap[it] }
    }

    fun deletePlaylist(playlist: com.demonlab.lune.data.Playlist, onComplete: (() -> Unit)? = null) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                com.demonlab.lune.tools.PlaylistCoverManager.deleteCoversForPlaylist(getApplication(), playlist.id)
                com.demonlab.lune.data.MusicDatabase.getDatabase(getApplication()).playlistDao().deletePlaylist(playlist)
            }
            loadPlaylists()
            notifyPlaylistsChanged()
            onComplete?.invoke()
        }
    }

    fun updatePlaylist(
        playlistId: Long,
        newName: String,
        customCovers: List<String>?,
        onComplete: (() -> Unit)? = null
    ) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val db = com.demonlab.lune.data.MusicDatabase.getDatabase(getApplication())
                val playlist = db.playlistDao().getAllPlaylists().find { it.id == playlistId }
                if (playlist != null) {
                    val finalCovers = if (customCovers != null) {
                        com.demonlab.lune.tools.PlaylistCoverManager.saveCovers(getApplication(), playlistId, customCovers)
                    } else {
                        emptyList()
                    }
                    val coversFormatted = com.demonlab.lune.tools.PlaylistCoverManager.formatCovers(finalCovers)
                    db.playlistDao().updatePlaylist(playlist.copy(name = newName, customCovers = coversFormatted))
                }
            }
            loadPlaylists()
            notifyPlaylistsChanged()
            onComplete?.invoke()
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String, onComplete: (() -> Unit)? = null) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val db = com.demonlab.lune.data.MusicDatabase.getDatabase(getApplication())
                val playlist = db.playlistDao().getAllPlaylists().find { it.id == playlistId }
                if (playlist != null) {
                    db.playlistDao().updatePlaylist(playlist.copy(name = newName))
                }
            }
            loadPlaylists()
            notifyPlaylistsChanged()
            onComplete?.invoke()
        }
    }

    fun getPlaylistPreviewCovers(playlistId: Long, callback: (List<String?>) -> Unit) {
        viewModelScope.launch {
            val pl = playlists.find { it.id == playlistId }
            val custom = com.demonlab.lune.tools.PlaylistCoverManager.parseCovers(pl?.customCovers)
            if (custom.isNotEmpty()) {
                callback(custom.take(4))
                return@launch
            }
            val ids = withContext(Dispatchers.IO) {
                com.demonlab.lune.data.MusicDatabase.getDatabase(getApplication()).playlistDao().getSongIdsForPlaylist(playlistId)
            }
            val covers = allSongs.filter { it.id in ids.take(4) }.map { it.coverUrl ?: it.albumArtUri?.toString() }
            callback(covers)
        }
    }

    fun getPlaylistInfo(playlistId: Long, callback: (Int, Long) -> Unit) {
        viewModelScope.launch {
            val ids = withContext(Dispatchers.IO) {
                com.demonlab.lune.data.MusicDatabase.getDatabase(getApplication()).playlistDao().getSongIdsForPlaylist(playlistId)
            }
            val playlistSongs = allSongs.filter { it.id in ids }
            val count = playlistSongs.size
            val totalDuration = playlistSongs.sumOf { it.duration }
            callback(count, totalDuration)
        }
    }

    private fun observeStats() {
        viewModelScope.launch {
            val db = com.demonlab.lune.data.MusicDatabase.getDatabase(getApplication())
            val dao = db.playbackStatsDao()
            
            launch {
                dao.getTopByCountFlow("SONG", 50).collect { topSongStats = it }
            }
            launch {
                dao.getTopByTimeFlow("PLAYLIST", 10).collect { topPlaylistStats = it }
            }
            launch {
                dao.getTopByCountFlow("ARTIST", 50).collect { topArtistStats = it }
            }
            launch {
                dao.getTopByCountFlow("GENRE", 10).collect { topGenreStats = it }
            }
        }
    }

    fun prepareDeleteSong(song: Song) {
        if (!visuallyDeletedIds.contains(song.id)) {
            visuallyDeletedIds.add(song.id)
        }
    }

    fun undoDeleteSong(song: Song) {
        visuallyDeletedIds.remove(song.id)
    }

    fun deleteSong(
        song: Song,
        onNeedsIntentSender: (IntentSender) -> Unit,
        onDeleted: () -> Unit,
        onError: () -> Unit = {}
    ) {
        val context = getApplication<Application>()
        val settingsManager = SettingsManager.getInstance(context)
        viewModelScope.launch {
            // 1. Try SAF folder if configured
            val folderUriString = settingsManager.musicFolderUri
            if (folderUriString != null) {
                val deletedViaSaf = withContext(Dispatchers.IO) {
                    try {
                        val folderUri = Uri.parse(folderUriString)
                        val tree = DocumentFile.fromTreeUri(context, folderUri)
                        if (tree != null && tree.canWrite()) {
                            val fileName = File(song.path).name
                            val fileInSaf = tree.findFile(fileName)
                            if (fileInSaf?.delete() == true) {
                                try {
                                    context.contentResolver.delete(song.uri, null, null)
                                } catch (_: Exception) {}
                                true
                            } else false
                        } else false
                    } catch (_: Exception) {
                        false
                    }
                }
                if (deletedViaSaf) {
                    onSongSuccessfullyDeleted(song)
                    onDeleted()
                    return@launch
                }
            }

            // 2. Direct file delete (works on API <= 28 or with file write permissions)
            val deletedDirectly = withContext(Dispatchers.IO) {
                try {
                    val file = File(song.path)
                    if (file.exists() && file.delete()) {
                        try {
                            context.contentResolver.delete(song.uri, null, null)
                        } catch (_: Exception) {}
                        true
                    } else false
                } catch (_: Exception) {
                    false
                }
            }
            if (deletedDirectly) {
                onSongSuccessfullyDeleted(song)
                onDeleted()
                return@launch
            }

            // 3. On Android 11+ (API 30+), MediaStore.createDeleteRequest is required
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    val pendingIntent = MediaStore.createDeleteRequest(context.contentResolver, listOf(song.uri))
                    onNeedsIntentSender(pendingIntent.intentSender)
                    return@launch
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            // 4. On Android 10 (API 29) or fallback: try contentResolver.delete and catch RecoverableSecurityException
            var recoverableSender: IntentSender? = null
            val deletedViaResolver = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.delete(song.uri, null, null) > 0
                } catch (e: SecurityException) {
                    if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                        recoverableSender = e.userAction.actionIntent.intentSender
                    }
                    false
                } catch (e: Exception) {
                    false
                }
            }

            val sender = recoverableSender
            if (sender != null) {
                onNeedsIntentSender(sender)
                return@launch
            }

            if (deletedViaResolver) {
                onSongSuccessfullyDeleted(song)
                onDeleted()
            } else {
                undoDeleteSong(song)
                onError()
            }
        }
    }

    fun confirmDeleteAfterPermission(song: Song, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                withContext(Dispatchers.IO) {
                    try {
                        val context = getApplication<Application>()
                        context.contentResolver.delete(song.uri, null, null)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
            onSongSuccessfullyDeleted(song)
            onDeleted()
        }
    }

    fun onSongSuccessfullyDeleted(song: Song) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                try {
                    val db = MusicDatabase.getDatabase(getApplication())
                    val override = db.songOverrideDao().getOverrideForSong(song.id)
                    if (override != null) {
                        db.songOverrideDao().deleteOverride(override)
                    }
                    db.playlistDao().removeSongFromAllPlaylists(song.id)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            allSongs = allSongs.filter { it.id != song.id }
            visuallyDeletedIds.remove(song.id)
            loadSongs()
            loadPlaylists()
        }
    }

    fun deleteSongPermanently(songId: Long, songData: String, songUri: android.net.Uri) {
        val context = getApplication<Application>()
        val settingsManager = SettingsManager.getInstance(context)
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) {
                try {
                    var success = false

                    // 1. Try to delete via SAF if we have a folder URI
                    val folderUriString = settingsManager.musicFolderUri
                    if (folderUriString != null) {
                        val folderUri = android.net.Uri.parse(folderUriString)
                        val tree = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, folderUri)
                        if (tree != null && tree.canWrite()) {
                            val fileName = java.io.File(songData).name
                            val fileInSaf = tree.findFile(fileName)
                            if (fileInSaf?.delete() == true) success = true
                        }
                    }

                    // 2. Delete from MediaStore
                    val rows = context.contentResolver.delete(songUri, null, null)
                    if (rows > 0) success = true
                    
                    // 3. Fallback: direct file delete
                    val file = java.io.File(songData)
                    if (file.exists() && file.delete()) success = true
                    
                    // 4. Delete metadata overrides (only if deletion succeeded)
                    if (success) {
                        val db = com.demonlab.lune.data.MusicDatabase.getDatabase(context)
                        val override = db.songOverrideDao().getOverrideForSong(songId)
                        if (override != null) {
                            db.songOverrideDao().deleteOverride(override)
                        }
                    }
                    
                    success
                } catch (e: Exception) {
                    e.printStackTrace()
                    false
                }
            }
            
            if (deleted) {
                loadSongs()
            }
            visuallyDeletedIds.remove(songId)
        }
    }

    private var mediaStoreObserver: ContentObserver? = null
    private var debounceJob: Job? = null

    private fun registerMediaStoreObserver() {
        val context = getApplication<Application>()
        val handler = Handler(Looper.getMainLooper())
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                onChange(selfChange, null)
            }
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                debounceJob?.cancel()
                debounceJob = viewModelScope.launch {
                    delay(2000)
                    syncSongsInternal()
                }
            }
        }
        context.contentResolver.registerContentObserver(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            true,
            observer
        )
        mediaStoreObserver = observer
    }

    init {
        registerMediaStoreObserver()
        loadSongs()
        loadPlaylists()
        observeStats()
    }

    override fun onCleared() {
        super.onCleared()
        mediaStoreObserver?.let {
            getApplication<Application>().contentResolver.unregisterContentObserver(it)
        }
    }
}


