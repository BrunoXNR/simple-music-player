package brunoxnr.simplemusicplayer.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.text.Normalizer
import kotlin.math.abs

/**
 * A song as written to an exported file. MediaStore ids differ between devices (and change when a
 * file is copied again), so songs are identified by their file instead.
 */
data class ExportedSong(
    val fileName: String,
    val folder: String,
    val sizeBytes: Long,
    val durationMs: Long,
)

data class ExportedPlaylist(val name: String, val songs: List<ExportedSong>)

/** Reads and writes the exported playlists file (JSON) */
object PlaylistFile {
    const val MIME_TYPE = "application/json"
    private const val FORMAT = "simple-music-player/playlists"
    private const val VERSION = 1

    fun encode(playlists: List<ExportedPlaylist>): String =
        JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("playlists", JSONArray(playlists.map { playlist ->
                JSONObject()
                    .put("name", playlist.name)
                    .put("songs", JSONArray(playlist.songs.map { song ->
                        JSONObject()
                            .put("file", song.fileName)
                            .put("folder", song.folder)
                            .put("size", song.sizeBytes)
                            .put("duration", song.durationMs)
                    }))
            }))
            .toString(2)

    /** Null when [text] isn't a playlists file this version can read */
    fun decode(text: String): List<ExportedPlaylist>? = try {
        val root = JSONObject(text.removePrefix("\uFEFF"))
        if (root.optString("format") != FORMAT || root.getInt("version") > VERSION) null
        else root.getJSONArray("playlists").objects().map { playlist ->
            ExportedPlaylist(
                name = playlist.getString("name"),
                songs = playlist.getJSONArray("songs").objects().map { song ->
                    ExportedSong(
                        fileName = song.getString("file"),
                        folder = song.optString("folder"),
                        sizeBytes = song.optLong("size"),
                        durationMs = song.optLong("duration"),
                    )
                },
            )
        }
    } catch (_: JSONException) {
        null
    }

    private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }
}

fun Song.toExported() = ExportedSong(fileName, folder, sizeBytes, durationMs)

/**
 * Finds exported songs in this device's library: by file name first, then by exact size and
 * duration, which catches files that were renamed on one of the devices.
 */
class SongMatcher(library: List<Song>) {
    private val byName = library.groupBy { it.fileName.fileKey() }
    private val bySize = library.filter { it.sizeBytes > 0 }.groupBy { it.sizeBytes }

    fun find(song: ExportedSong): Song? {
        val sameName = byName[song.fileName.fileKey()].orEmpty()
        if (sameName.isNotEmpty()) {
            // The same name may exist in several folders; the size tells the copies apart
            return sameName.find { it.folder == song.folder && it.sizeBytes == song.sizeBytes }
                ?: sameName.find { it.sizeBytes == song.sizeBytes }
                ?: sameName.find { it.folder == song.folder }
                ?: sameName.first()
        }
        // Better to report a song as missing than to guess between two candidates
        return bySize[song.sizeBytes].orEmpty()
            .filter { abs(it.durationMs - song.durationMs) <= DURATION_TOLERANCE_MS }
            .singleOrNull()
    }

    /** Accents can be stored composed or decomposed depending on where the file came from */
    private fun String.fileKey() = Normalizer.normalize(this, Normalizer.Form.NFC).lowercase()

    private companion object {
        const val DURATION_TOLERANCE_MS = 1_000L
    }
}

/** [name], or "name (2)", "name (3)"… when it is already in [taken] (ignoring case) */
fun uniquePlaylistName(name: String, taken: Collection<String>): String {
    fun isTaken(candidate: String) = taken.any { it.equals(candidate, ignoreCase = true) }
    if (!isTaken(name)) return name
    return generateSequence(2) { it + 1 }.map { "$name ($it)" }.first { !isTaken(it) }
}
