package aa.endoscope.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateVersionTest {
    @Test
    fun parsesTagsWithOrWithoutPrefix() {
        assertEquals(listOf(0, 13, 0), UpdateVersion.parse("v0.13.0"))
        assertEquals(listOf(0, 13), UpdateVersion.parse("0.13"))
        assertEquals(listOf(1, 2, 3), UpdateVersion.parse("1.2.3-beta"))
        assertNull(UpdateVersion.parse("release"))
        assertNull(UpdateVersion.parse(""))
    }

    @Test
    fun comparesNumericallyNotAlphabetically() {
        assertTrue(UpdateVersion.isNewer("v0.13.0", "0.12.0"))
        assertTrue(UpdateVersion.isNewer("v0.12.10", "0.12.9"))
        assertTrue(UpdateVersion.isNewer("v1.0", "0.99.99"))
    }

    @Test
    fun sameOrOlderVersionIsNotAnUpdate() {
        assertFalse(UpdateVersion.isNewer("v0.12.0", "0.12.0"))
        assertFalse(UpdateVersion.isNewer("v0.12", "0.12.0"))
        assertFalse(UpdateVersion.isNewer("v0.11.5", "0.12.0"))
        assertFalse(UpdateVersion.isNewer("nightly", "0.12.0"))
    }

    @Test
    fun picksFirstApkAsset() {
        assertEquals(
            "endoscope-0.13.0.apk",
            UpdateVersion.pickApk(listOf("notes.txt", "endoscope-0.13.0.apk", "other.APK"))
        )
        assertNull(UpdateVersion.pickApk(listOf("source.zip")))
    }

    @Test
    fun ignoresStoreApk() {
        assertEquals(
            "Endoscope-0.15.0.apk",
            UpdateVersion.pickApk(listOf("Endoscope-store-0.15.0.apk", "Endoscope-0.15.0.apk"))
        )
        assertNull(UpdateVersion.pickApk(listOf("Endoscope-store-0.15.0.apk")))
    }
}
