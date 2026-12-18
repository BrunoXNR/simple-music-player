package brunoxnr.simplemusicplayer.data

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Songs of an imported playlist that don't exist on this device */
data class MissingSongs(val playlistName: String, val fileNames: List<String>)

data class ImportResult(val playlistCount: Int, val missing: List<MissingSongs>)

/** Exports the playlists to a file chosen by the user and imports them back, on any device */
class PlaylistTransfer(private val context: Context, private val repository: LibraryRepository) {

    /** Returns how many playlists were written, or null if the file couldn't be saved */
    suspend fun export(uri: Uri, library: List<Song>): Int? = withContext(Dispatchers.IO) {
        val songsById = library.associateBy { it.id }
        val playlists = repository.playlists.first().map { playlist ->
            ExportedPlaylist(playlist.name, playlist.songIds.mapNotNull { songsById[it]?.toExported() })
        }
        try {
            // "wt" truncates, so replacing a longer file doesn't leave old content at the end
            val output = context.contentResolver.openOutputStream(uri, "wt") ?: return@withContext null
            output.use { it.write(PlaylistFile.encode(playlists).toByteArray()) }
            playlists.size
        } catch (e: Exception) {
            // Any document provider may be behind the uri (Drive, SD card…), each failing its own way
            Log.w(TAG, "Could not export playlists", e)
            null
        }
    }

    /**
     * Adds the file's playlists above the existing ones, which are never changed: a repeated name
     * becomes a copy. Returns null if the file can't be read or isn't a playlists file.
     */
    suspend fun import(uri: Uri, library: List<Song>): ImportResult? = withContext(Dispatchers.IO) {
        val text = try {
            context.contentResolver.openInputStream(uri)?.use { it.readTextUpTo(MAX_FILE_BYTES) }
        } catch (e: Exception) {
            Log.w(TAG, "Could not read the playlists file", e)
            null
        }
        val exported = text?.let(PlaylistFile::decode)
        if (exported.isNullOrEmpty()) return@withContext null

        val matcher = SongMatcher(library)
        val names = repository.playlists.first().map { it.name }.toMutableList()
        val missing = mutableListOf<MissingSongs>()
        val newPlaylists = exported.map { playlist ->
            val name = uniquePlaylistName(playlist.name, names).also { names += it }
            val (found, notFound) = playlist.songs.map { it to matcher.find(it) }.partition { it.second != null }
            if (notFound.isNotEmpty()) missing += MissingSongs(name, notFound.map { it.first.fileName })
            name to found.mapNotNull { it.second?.id }
        }
        repository.addPlaylists(newPlaylists)
        ImportResult(newPlaylists.size, missing)
    }

    /** Null past [limit]: the user can pick any file, even a huge one that isn't ours */
    private fun InputStream.readTextUpTo(limit: Int): String? {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = read(buffer)
            if (count < 0) return output.toString("UTF-8")
            if (output.size() + count > limit) return null
            output.write(buffer, 0, count)
        }
    }

    private companion object {
        const val TAG = "PlaylistTransfer"
        const val MAX_FILE_BYTES = 10 * 1024 * 1024
    }
}
