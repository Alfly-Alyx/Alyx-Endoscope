package aa.endoscope

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MediaRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun deleteFileRemovesOnlyTheRequestedFile() {
        val target = folder.newFile("Endoscope_a.jpg")
        val other = folder.newFile("Endoscope_b.jpg")
        assertTrue(MediaRepository.deleteFile(target))
        assertFalse(target.exists())
        assertTrue(other.exists())
    }

    @Test
    fun missingFileCountsAsDeletedOnlyIfItsFolderIsReachable() {
        assertTrue(MediaRepository.deleteFile(File(folder.root, "absent.jpg")))
        assertFalse(MediaRepository.deleteFile(File(folder.root, "dossier_absent/absent.jpg")))
    }

    @Test
    fun fileNameDateRoundTripsThroughCaptureName() {
        val timestamp = 1_787_000_123_456L
        val name = "Endoscope_${MediaRepository.fileNameDate(timestamp)}.jpg"
        assertEquals(timestamp, MediaRepository.timestampFromName(name))
    }

    @Test
    fun legacyAlyxNamesAreStillRecognised() {
        val timestamp = 1_787_000_123_456L
        assertEquals(timestamp, MediaRepository.timestampFromName("Alyx_${MediaRepository.fileNameDate(timestamp)}.mp4"))
        assertEquals(timestamp, MediaRepository.timestampFromName("Alyx_$timestamp.jpg"))
    }

    @Test
    fun unknownOrInvalidNamesHaveNoTimestamp() {
        assertNull(MediaRepository.timestampFromName("IMG_20260101_120000.jpg"))
        assertNull(MediaRepository.timestampFromName("Endoscope_photo.jpg"))
        assertNull(MediaRepository.timestampFromName("Endoscope_20261399_250000_000.jpg"))
    }

    @Test
    fun mimeTypeIsDeducedFromExtension() {
        assertEquals("image/jpeg", MediaRepository.mimeTypeFromName("a.jpg"))
        assertEquals("image/jpeg", MediaRepository.mimeTypeFromName("a.JPEG"))
        assertEquals("video/mp4", MediaRepository.mimeTypeFromName("a.MP4"))
        assertNull(MediaRepository.mimeTypeFromName("a.png"))
    }

    @Test
    fun mediaRecordDetectsVideos() {
        assertEquals(true, MediaRecord("u", "video/mp4", 0L, "v").isVideo)
        assertEquals(false, MediaRecord("u", "image/jpeg", 0L, "p").isVideo)
    }
}
