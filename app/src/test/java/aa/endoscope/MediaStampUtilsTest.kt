package aa.endoscope

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaStampUtilsTest {
    /** Chaque caractère mesure 10 px. */
    private val measure: (String) -> Float = { it.length * 10f }

    @Test
    fun blankCommentProducesNoLine() {
        assertEquals(emptyList<String>(), MediaStampUtils.wrapComment("   ", measure, 100f))
    }

    @Test
    fun shortCommentStaysOnOneLine() {
        assertEquals(listOf("fissure nord"), MediaStampUtils.wrapComment("  fissure   nord ", measure, 200f))
    }

    @Test
    fun longCommentIsWrappedOnWords() {
        assertEquals(
            listOf("tuyau", "fendu au", "coude"),
            MediaStampUtils.wrapComment("tuyau fendu au coude", measure, 80f)
        )
    }

    @Test
    fun wordLongerThanWidthIsKeptWhole() {
        assertEquals(listOf("canalisation", "ok"), MediaStampUtils.wrapComment("canalisation ok", measure, 50f))
    }

    @Test
    fun explicitLineBreaksArePreserved() {
        assertEquals(listOf("ligne 1", "ligne 2"), MediaStampUtils.wrapComment("ligne 1\nligne 2", measure, 500f))
    }
}
