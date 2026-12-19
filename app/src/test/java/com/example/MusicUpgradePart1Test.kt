package com.example

import com.example.data.model.CustomLabelEntity
import com.example.data.model.MediaItem
import com.example.data.repository.AuraRepository
import com.example.ui.music.filterAndSortMusicTracks
import com.example.ui.music.musicSortChipLabel
import com.example.ui.music.nextMusicSortOrder
import com.example.util.AudioArtworkLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicUpgradePart1Test {

    private fun sampleTrack(
        id: String = "audio_1",
        name: String = "Midnight Drive",
        artist: String? = "Synth Wave",
        album: String? = "Neon Nights",
        folder: String = "Downloads",
        duration: Long = 210L,
        size: Long = 5_242_880L,
        format: String = "MP3",
        addedAt: Long = 1000L,
        uri: String = "content://media/external/audio/media/1",
        isFavorite: Boolean = false,
        lastPlayedPosition: Float = 0f
    ) = MediaItem(
        id = id,
        name = name,
        type = "audio",
        size = size,
        duration = duration,
        uri = uri,
        folder = folder,
        format = format,
        artist = artist,
        album = album,
        bitrate = "320 kbps",
        addedAt = addedAt,
        isFavorite = isFavorite,
        lastPlayedPosition = lastPlayedPosition
    )

    @Test
    fun audioFingerprintNormalizesFormatCase() {
        val fpLower = AuraRepository.audioFingerprint(5_000_000L, 185L, "mp3")
        val fpUpper = AuraRepository.audioFingerprint(5_000_000L, 185L, "MP3")
        val fpFlac = AuraRepository.audioFingerprint(5_000_000L, 185L, "flac")

        assertEquals(fpLower, fpUpper)
        assertNotEquals(fpLower, fpFlac)
    }

    @Test
    fun hasMediaChangedSkipsIdenticalAndDetectsEdits() {
        val original = sampleTrack()
        val identical = sampleTrack()
        assertFalse(AuraRepository.hasMediaChanged(original, identical))

        assertTrue(AuraRepository.hasMediaChanged(original, original.copy(isFavorite = true)))
        assertTrue(AuraRepository.hasMediaChanged(original, original.copy(name = "Renamed")))
        assertTrue(AuraRepository.hasMediaChanged(original, original.copy(folder = "Music")))
        assertTrue(AuraRepository.hasMediaChanged(original, original.copy(lastPlayedPosition = 42.5f)))
    }

    @Test
    fun artworkBucketSizeMapsToCompactStandardBuckets() {
        assertEquals(144, AudioArtworkLoader.bucketSizeFor(96))
        assertEquals(144, AudioArtworkLoader.bucketSizeFor(144))
        assertEquals(256, AudioArtworkLoader.bucketSizeFor(200))
        assertEquals(256, AudioArtworkLoader.bucketSizeFor(256))
        assertEquals(512, AudioArtworkLoader.bucketSizeFor(320))
        assertEquals(512, AudioArtworkLoader.bucketSizeFor(512))
    }

    @Test
    fun filterAndSortMusicTracksSupportsAllSortOrdersAndCustomTitles() {
        val t1 = sampleTrack(id = "1", name = "Bravo", folder = "Pop", addedAt = 100L, artist = "Arijit")
        val t2 = sampleTrack(id = "2", name = "Alpha", folder = "Rock", addedAt = 300L, album = "Echoes")
        val t3 = sampleTrack(id = "3", name = "Charlie", folder = "Ambient", addedAt = 200L)
        val labels = mapOf(
            "media:3" to CustomLabelEntity(
                targetKey = "media:3",
                customTitle = "Aaron Custom",
                note = ""
            )
        )

        val az = filterAndSortMusicTracks(listOf(t1, t2, t3), "", "name", labels)
        assertEquals(listOf("3", "2", "1"), az.map { it.id })

        val za = filterAndSortMusicTracks(listOf(t1, t2, t3), "", "name_desc", labels)
        assertEquals(listOf("1", "2", "3"), za.map { it.id })

        val newest = filterAndSortMusicTracks(listOf(t1, t2, t3), "", "date", labels)
        assertEquals(listOf("2", "3", "1"), newest.map { it.id })

        val byFolder = filterAndSortMusicTracks(listOf(t1, t2, t3), "", "folder", labels)
        assertEquals(listOf("3", "1", "2"), byFolder.map { it.id })

        assertEquals(listOf("3"), filterAndSortMusicTracks(listOf(t1, t2, t3), "aaron", "name", labels).map { it.id })
        assertEquals(listOf("1"), filterAndSortMusicTracks(listOf(t1, t2, t3), "arijit", "name", labels).map { it.id })
        assertEquals(listOf("2"), filterAndSortMusicTracks(listOf(t1, t2, t3), "echoes", "name", labels).map { it.id })
        assertEquals(listOf("1"), filterAndSortMusicTracks(listOf(t1, t2, t3), "pop", "name", labels).map { it.id })
    }

    @Test
    fun sortOrderCyclesDeterministicallyWithMatchingLabels() {
        assertEquals("name_desc", nextMusicSortOrder("name"))
        assertEquals("date", nextMusicSortOrder("name_desc"))
        assertEquals("folder", nextMusicSortOrder("date"))
        assertEquals("name", nextMusicSortOrder("folder"))

        assertEquals("A-Z", musicSortChipLabel("name"))
        assertEquals("Z-A", musicSortChipLabel("name_desc"))
        assertEquals("New", musicSortChipLabel("date"))
        assertEquals("Folder", musicSortChipLabel("folder"))
    }
}
