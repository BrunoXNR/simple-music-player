package brunoxnr.simplemusicplayer

import brunoxnr.simplemusicplayer.data.ExportedPlaylist
import brunoxnr.simplemusicplayer.data.ExportedSong
import brunoxnr.simplemusicplayer.data.PlaylistFile
import brunoxnr.simplemusicplayer.data.Song
import brunoxnr.simplemusicplayer.data.SongMatcher
import brunoxnr.simplemusicplayer.data.uniquePlaylistName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistFileTest {

    private fun song(id: Long, fileName: String, size: Long, durationMs: Long = 200_000, folder: String = "Download") =
        Song(
            id = id,
            title = fileName,
            artist = "Artista",
            album = "Álbum",
            albumId = 0,
            durationMs = durationMs,
            folder = folder,
            fileName = fileName,
            dateAddedSec = 0,
            track = 0,
            sizeBytes = size,
        )

    private fun exported(fileName: String, size: Long, durationMs: Long = 200_000, folder: String = "Download") =
        ExportedSong(fileName, folder, size, durationMs)

    @Test
    fun decodesWhatItEncodesInTheSameOrder() {
        val playlists = listOf(
            ExportedPlaylist("Chill n' Sleep", listOf(exported("b.mp3", 2), exported("Fixação.mp3", 1), exported("a.mp3", 3))),
            ExportedPlaylist("\"Aspas\" / barra", emptyList()),
        )
        assertEquals(playlists, PlaylistFile.decode(PlaylistFile.encode(playlists)))
    }

    @Test
    fun rejectsOtherFiles() {
        assertNull(PlaylistFile.decode(""))
        assertNull(PlaylistFile.decode("ID3 not json"))
        assertNull(PlaylistFile.decode("""{"name": "another app"}"""))
        assertNull(PlaylistFile.decode("""{"format": "simple-music-player/playlists", "version": 1}"""))
        assertNull(PlaylistFile.decode("""{"format": "simple-music-player/playlists", "version": 2, "playlists": []}"""))
    }

    @Test
    fun matchesByFileNameIgnoringCaseAndAccentEncoding() {
        val matcher = SongMatcher(listOf(song(1, "Grand Hotel.MP3", 10), song(2, "Fixac\u0327a\u0303o.mp3", 20)))
        assertEquals(1L, matcher.find(exported("grand hotel.mp3", 10))?.id)
        assertEquals(2L, matcher.find(exported("Fixa\u00e7\u00e3o.mp3", 20))?.id)
        // Same name with another size (e.g. other bitrate) is still the same song
        assertEquals(1L, matcher.find(exported("Grand Hotel.MP3", 99))?.id)
    }

    @Test
    fun picksTheRightCopyWhenTheNameRepeats() {
        val matcher = SongMatcher(
            listOf(song(1, "01.mp3", 10, folder = "A"), song(2, "01.mp3", 20, folder = "B"), song(3, "01.mp3", 30, folder = "C"))
        )
        assertEquals(2L, matcher.find(exported("01.mp3", 20, folder = "Outra"))?.id)
        assertEquals(3L, matcher.find(exported("01.mp3", 99, folder = "C"))?.id)
    }

    @Test
    fun matchesRenamedFilesBySizeAndDuration() {
        val matcher = SongMatcher(
            listOf(
                song(1, "Tim McGraw - The Cowboy In Me.m4a", 500, durationMs = 240_100),
                song(2, "x.mp3", 700), song(3, "y.mp3", 700),
            )
        )
        assertEquals(1L, matcher.find(exported("The Cowboy In Me.m4a", 500, durationMs = 240_000))?.id)
        assertNull("other duration", matcher.find(exported("Other.m4a", 500, durationMs = 100_000)))
        assertNull("ambiguous", matcher.find(exported("z.mp3", 700)))
        assertNull("unknown size", matcher.find(exported("w.mp3", 0)))
    }

    @Test
    fun numbersRepeatedPlaylistNames() {
        assertEquals("Viagem", uniquePlaylistName("Viagem", listOf("Treino")))
        assertEquals("Viagem (2)", uniquePlaylistName("Viagem", listOf("viagem")))
        assertEquals("Viagem (3)", uniquePlaylistName("Viagem", listOf("Viagem", "Viagem (2)")))
    }
}
