package aa.endoscope

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsBackupTest {
    private val preferences = mapOf<String, Map<String, Any>>(
        "appearance" to mapOf("selected_appearance" to 2),
        "user_settings" to mapOf(
            "capture_mode" to 1,
            "radial_coefficient" to -0.25f,
            // Un coefficient entier doit rester un Float : getFloat échouerait sur un Int.
            "radial_coefficient_1234_5678" to 0f,
            "image_format" to 3
        ),
        "capture_comments" to mapOf("current_comment" to "Moteur « n° 2 »\nà revoir")
    )

    @Test
    fun settingsAndCommentsSurviveARoundTrip() {
        val record = MediaRecord(
            "content://ancien/dossier/1", "video/mp4", 1_787_000_123_456L, "Endoscope_a.mp4",
            comment = "Joint", hasEmbeddedStamp = true, embeddedComment = "Avant"
        )
        val decoded = SettingsBackup.decode(
            SettingsBackup.encode(SettingsBackup.Content(preferences, listOf(record)))
        )!!
        assertEquals(preferences, decoded.preferences)
        // L'URI dépend de l'installation : elle est retrouvée d'après le nom du fichier.
        assertEquals(listOf(record.copy(uri = "")), decoded.media)
    }

    @Test
    fun unknownKeysAndWrongTypesAreIgnored() {
        val decoded = SettingsBackup.decode(
            """{"version":1,"preferences":{
                "user_settings":{"image_format":"carré","capture_mode":1,"inconnu":5},
                "autre":{"cle":1}}}"""
        )!!
        assertEquals(mapOf<String, Any>("capture_mode" to 1), decoded.preferences["user_settings"])
        assertNull(decoded.preferences["autre"])
        assertEquals(emptyList<MediaRecord>(), decoded.media)
    }

    @Test
    fun unreadableFilesAreRejected() {
        assertNull(SettingsBackup.decode(""))
        assertNull(SettingsBackup.decode("{\"version\":1,"))
        assertNull(SettingsBackup.decode("{\"version\":99,\"preferences\":{}}"))
    }
}
