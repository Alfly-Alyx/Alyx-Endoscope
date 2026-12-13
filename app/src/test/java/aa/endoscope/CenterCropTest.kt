package aa.endoscope

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CenterCropTest {
    @Test
    fun sameAspectKeepsFullFrame() {
        assertEquals(CropRect(0, 0, 1280, 720), CenterCrop.compute(1280, 720, 16f / 9f))
    }

    @Test
    fun narrowerFormatsAreCroppedHorizontallyAndCentered() {
        assertEquals(CropRect(100, 0, 1080, 720), CenterCrop.compute(1280, 720, 3f / 2f))
        assertEquals(CropRect(160, 0, 960, 720), CenterCrop.compute(1280, 720, 4f / 3f))
        assertEquals(CropRect(280, 0, 720, 720), CenterCrop.compute(1280, 720, 1f))
    }

    @Test
    fun widerFormatIsCroppedVerticallyAndCentered() {
        val crop = CenterCrop.compute(720, 1280, 16f / 9f)
        assertEquals(CropRect(0, 437, 720, 405), crop)
        assertEquals(720, crop.right)
        assertEquals(842, crop.bottom)
    }

    @Test
    fun cropNeverExceedsSource() {
        listOf(16f / 9f, 3f / 2f, 4f / 3f, 1f).forEach { ratio ->
            listOf(1280 to 720, 720 to 1280, 1081 to 607, 1 to 1).forEach { (w, h) ->
                val crop = CenterCrop.compute(w, h, ratio)
                assertTrue(crop.left >= 0 && crop.top >= 0)
                assertTrue(crop.right <= w && crop.bottom <= h)
            }
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptySource() {
        CenterCrop.compute(0, 720, 1f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidRatio() {
        CenterCrop.compute(1280, 720, 0f)
    }
}
