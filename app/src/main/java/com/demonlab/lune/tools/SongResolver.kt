package com.demonlab.lune.tools

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import com.demonlab.lune.R
import java.io.File
import kotlin.math.abs

object SongResolver {
    private const val TAG = "SongResolver"

    fun resolveSongFromUri(context: Context, uri: Uri, skipCacheLookup: Boolean = false): Song? {
        // 1. Check if it's already a MediaStore URI with ID
        val parsedId = runCatching {
            if (uri.authority == "media" || uri.toString().contains("audio/media")) {
                ContentUris.parseId(uri)
            } else null
        }.getOrNull()

        if (!skipCacheLookup) {
            val provider = MusicProvider(context)
            val cachedSongs = runCatching { provider.getCachedSongs() }.getOrDefault(emptyList())

            if (parsedId != null && parsedId > 0) {
                val cached = cachedSongs.find { it.id == parsedId }
                if (cached != null) return cached
            }

            // 2. Check if cached by matching URI or file path
            val pathStr = uri.path
            val cachedMatch = cachedSongs.find {
                it.uri == uri || (pathStr != null && it.path.isNotBlank() && it.path == pathStr)
            }
            if (cachedMatch != null) return cachedMatch
        }

        // 3. Fallback: Parse directly via MediaMetadataRetriever and ContentResolver
        return parseFromMetadata(context, uri, parsedId)
    }

    private fun parseFromMetadata(context: Context, uri: Uri, existingId: Long?): Song? {
        val retriever = MediaMetadataRetriever()
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var duration = 0L
        var genre: String? = null
        var bitrate: Int? = null
        var trackNumber = 0
        var mimeType: String? = null

        try {
            if (uri.scheme == "file") {
                val path = uri.path
                if (path != null && File(path).exists()) {
                    retriever.setDataSource(path)
                } else {
                    retriever.setDataSource(context, uri)
                }
            } else {
                retriever.setDataSource(context, uri)
            }

            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            genre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
            bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()
            trackNumber = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)?.toIntOrNull() ?: 0
            mimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
        } catch (e: Exception) {
            Log.w(TAG, "Failed extracting metadata with retriever for $uri", e)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
                // Ignore release failures.
            }
        }

        // Determine file name and extension
        var fileName: String? = null
        if (uri.scheme == "content") {
            try {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex != -1) fileName = cursor.getString(nameIndex)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed resolving display name from content resolver", e)
            }
        }
        if (fileName.isNullOrBlank()) {
            fileName = uri.lastPathSegment?.substringAfterLast("/") ?: "audio_track"
        }

        val nameWithoutExt = fileName.substringBeforeLast(".")
        val extension = fileName.substringAfterLast(".", "").lowercase()

        var resolvedPath: String = if (uri.scheme == "file") uri.path ?: "" else ""
        if (resolvedPath.isEmpty() && uri.scheme == "content") {
            try {
                context.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                        if (idx != -1) {
                            val path = cursor.getString(idx)
                            if (!path.isNullOrBlank()) resolvedPath = path
                        }
                    }
                }
            } catch (_: Throwable) {}
            if (resolvedPath.isEmpty()) {
                val seg = uri.lastPathSegment
                if (seg != null && seg.startsWith("primary:")) {
                    resolvedPath = File(android.os.Environment.getExternalStorageDirectory(), seg.removePrefix("primary:")).absolutePath
                }
            }
        }

        var sampleRate: Int? = null
        var bitDepth: Int? = null
        val isWavPack = extension == "wv" || mimeType?.contains("wavpack", ignoreCase = true) == true

        if (isWavPack) {
            val wvMeta = if (resolvedPath.isNotBlank() && File(resolvedPath).let { it.exists() && it.canRead() }) {
                com.demonlab.lune.audio.WavPackDecoder.parseFile(File(resolvedPath))
            } else {
                com.demonlab.lune.audio.WavPackDecoder.parseUri(context, uri)
            }
            if (wvMeta != null) {
                sampleRate = wvMeta.sampleRate
                bitDepth = wvMeta.bitDepth
                if (duration == 0L && wvMeta.durationMs > 0L) duration = wvMeta.durationMs
                if (bitrate == null && wvMeta.bitrate != null) bitrate = wvMeta.bitrate
                if (!wvMeta.title.isNullOrBlank()) title = wvMeta.title
                if (!wvMeta.artist.isNullOrBlank()) artist = wvMeta.artist
                if (!wvMeta.album.isNullOrBlank()) album = wvMeta.album
                if (!wvMeta.genre.isNullOrBlank()) genre = wvMeta.genre
                if (wvMeta.trackNumber > 0) trackNumber = wvMeta.trackNumber
            }
        }

        // Jaudiotagger fallback for formats where MediaMetadataRetriever fails (especially WAV, DSF)
        // or where title/artist/album are missing
        if (extension != "wv" && (title.isNullOrBlank() || artist.isNullOrBlank() || album.isNullOrBlank() || extension == "wav")) {
            try {
                val fileToRead: File? = if (resolvedPath.isNotBlank()) File(resolvedPath) else null
                if (fileToRead != null && fileToRead.exists() && fileToRead.canRead()) {
                    val audioFile = org.jaudiotagger.audio.AudioFileIO.read(fileToRead)
                    val tag = audioFile.tag
                    if (tag != null) {
                        val tTitle = runCatching { tag.getFirst(org.jaudiotagger.tag.FieldKey.TITLE) }.getOrNull()?.trim()
                        val tArtist = runCatching {
                            val a = tag.getFirst(org.jaudiotagger.tag.FieldKey.ARTIST)?.trim()
                            if (!a.isNullOrBlank()) a else tag.getFirst(org.jaudiotagger.tag.FieldKey.ALBUM_ARTIST)?.trim()
                        }.getOrNull()
                        val tAlbum = runCatching { tag.getFirst(org.jaudiotagger.tag.FieldKey.ALBUM) }.getOrNull()?.trim()
                        val tGenre = runCatching { tag.getFirst(org.jaudiotagger.tag.FieldKey.GENRE) }.getOrNull()?.trim()
                        val tTrack = runCatching { tag.getFirst(org.jaudiotagger.tag.FieldKey.TRACK) }.getOrNull()?.trim()

                        if (!tTitle.isNullOrBlank()) title = tTitle
                        if (!tArtist.isNullOrBlank() && (artist.isNullOrBlank() || artist.equals("<unknown>", ignoreCase = true) || extension == "wav")) artist = tArtist
                        if (!tAlbum.isNullOrBlank() && (album.isNullOrBlank() || album.equals("<unknown>", ignoreCase = true) || extension == "wav")) album = tAlbum
                        if (!tGenre.isNullOrBlank() && genre.isNullOrBlank()) genre = tGenre
                        if (!tTrack.isNullOrBlank() && trackNumber == 0) {
                            trackNumber = tTrack.substringBefore("/").toIntOrNull() ?: trackNumber
                        }
                    }
                    val header = audioFile.audioHeader
                    if (duration == 0L) duration = header.trackLength * 1000L
                    if (bitrate == null) bitrate = (header.bitRateAsNumber * 1000).toInt()
                }
            } catch (_: Throwable) {
                // ignore
            }
        }

        val finalTitle = if (!title.isNullOrBlank()) CharsetUtils.sanitizeText(title) else nameWithoutExt
        val finalArtist = if (!artist.isNullOrBlank()) CharsetUtils.sanitizeText(artist) else context.getString(R.string.unknown_artist)
        val finalAlbum = if (!album.isNullOrBlank()) CharsetUtils.sanitizeText(album) else context.getString(R.string.unknown_album)

        val filePath = resolvedPath
        val folderName = if (filePath.isNotBlank()) {
            filePath.substringBeforeLast("/").substringAfterLast("/").ifEmpty { "Downloads" }
        } else {
            val docPath = uri.lastPathSegment?.substringAfterLast(":")
            if (!docPath.isNullOrBlank() && docPath.contains("/")) {
                docPath.substringBeforeLast("/").substringAfterLast("/").ifEmpty { "Downloads" }
            } else {
                "Downloads"
            }
        }

        val format = when (extension) {
            "mp3" -> "MP3"
            "flac" -> "FLAC"
            "wav" -> "WAV"
            "aac", "m4a" -> "AAC"
            "ogg" -> "OGG"
            "opus" -> "OPUS"
            "wma" -> "WMA"
            "alac" -> "ALAC"
            "dsf", "dff" -> "DSD"
            "wv" -> "WV"
            else -> when {
                mimeType?.contains("flac", ignoreCase = true) == true -> "FLAC"
                mimeType?.contains("ogg", ignoreCase = true) == true -> "OGG"
                mimeType?.contains("mp4", ignoreCase = true) == true || mimeType?.contains("m4a", ignoreCase = true) == true -> "AAC"
                mimeType?.contains("wavpack", ignoreCase = true) == true -> "WV"
                mimeType?.contains("wav", ignoreCase = true) == true -> "WAV"
                else -> extension.uppercase().ifEmpty { "AUDIO" }
            }
        }

        val isHiFi = extension in listOf("flac", "wav", "alac", "dsf", "dff", "wv") || (bitrate != null && bitrate > 320000)
        val isHiRes = ((sampleRate ?: 0) >= 48000 && (bitDepth ?: 0) >= 24) || (sampleRate ?: 0) >= 88200 || extension in listOf("dsf", "dff")

        // Stable non-zero synthetic ID for external files
        val id = existingId ?: -abs(uri.toString().hashCode().toLong().let { if (it == 0L) 1L else it })

        return Song(
            id = id,
            albumId = -1L,
            title = finalTitle,
            artist = finalArtist,
            album = finalAlbum,
            duration = duration,
            uri = uri,
            path = filePath,
            dateAdded = System.currentTimeMillis(),
            albumArtUri = uri,
            genre = genre,
            folderName = folderName,
            isHiFi = isHiFi,
            coverUrl = null,
            isFavorite = false,
            lyrics = null,
            format = format,
            bitrate = bitrate,
            trackNumber = trackNumber,
            isHiRes = isHiRes,
            sampleRate = sampleRate,
            bitDepth = bitDepth
        )
    }

    fun resolveSiblingSongs(context: Context, currentSong: Song, cachedSongs: List<Song> = emptyList()): List<Song> {
        if (currentSong.path.isNotBlank()) {
            val file = File(currentSong.path)
            val parent = file.parentFile
            if (parent != null && parent.isDirectory && parent.canRead()) {
                val audioExtensions = setOf("mp3", "flac", "wav", "m4a", "ogg", "opus", "aac", "wma", "alac", "dsf", "dff", "wv")
                val files = parent.listFiles { f ->
                    f.isFile && f.extension.lowercase() in audioExtensions
                }?.sortedBy { it.name } ?: emptyList()

                if (files.size > 1) {
                    val unknownArtist = context.getString(R.string.unknown_artist)
                    val unknownAlbum = context.getString(R.string.unknown_album)
                    return files.map { f ->
                        if (f.absolutePath == file.absolutePath) {
                            currentSong
                        } else {
                            val cached = cachedSongs.find { it.path == f.absolutePath }
                            cached ?: Song(
                                id = -abs(f.absolutePath.hashCode().toLong().let { if (it == 0L) 1L else it }),
                                albumId = -1L,
                                title = f.nameWithoutExtension,
                                artist = unknownArtist,
                                album = unknownAlbum,
                                duration = 0L,
                                uri = Uri.fromFile(f),
                                path = f.absolutePath,
                                albumArtUri = Uri.fromFile(f),
                                folderName = parent.name,
                                format = f.extension.uppercase()
                            )
                        }
                    }
                }
            }
        }
        return listOf(currentSong)
    }

    data class ResolvedPlayback(
        val song: Song,
        val queue: List<Song>,
        val playlistName: String,
        val playlistId: Long
    )

    fun resolvePlaybackQueue(context: Context, currentSong: Song): ResolvedPlayback {
        val provider = MusicProvider(context)
        val cachedSongs = runCatching { provider.getCachedSongs() }.getOrDefault(emptyList())

        val unknownArtist = context.getString(R.string.unknown_artist)
        val inLibrarySong = cachedSongs.find {
            it.id == currentSong.id ||
            it.uri == currentSong.uri ||
            (currentSong.path.isNotBlank() && it.path == currentSong.path) ||
            (currentSong.title.isNotBlank() && !currentSong.title.equals(unknownArtist, ignoreCase = true) &&
             currentSong.artist.isNotBlank() && !currentSong.artist.equals(unknownArtist, ignoreCase = true) &&
             it.title.equals(currentSong.title, ignoreCase = true) && it.artist.equals(currentSong.artist, ignoreCase = true))
        }

        if (inLibrarySong != null && cachedSongs.isNotEmpty()) {
            return ResolvedPlayback(
                song = inLibrarySong,
                queue = cachedSongs,
                playlistName = "ALL",
                playlistId = -100L
            )
        }

        val siblings = resolveSiblingSongs(context, currentSong, cachedSongs)
        return ResolvedPlayback(
            song = currentSong,
            queue = siblings,
            playlistName = currentSong.folderName.ifBlank { "External" },
            playlistId = currentSong.folderName.hashCode().toLong()
        )
    }
}
