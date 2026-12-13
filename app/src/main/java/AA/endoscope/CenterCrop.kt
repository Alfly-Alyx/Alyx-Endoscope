package AA.endoscope

import kotlin.math.roundToInt

/** Rectangle centré, de ratio [aspectRatio], le plus grand possible dans une source width × height. */
data class CropRect(val left: Int, val top: Int, val width: Int, val height: Int) {
    val right: Int get() = left + width
    val bottom: Int get() = top + height
}

object CenterCrop {
    fun compute(sourceWidth: Int, sourceHeight: Int, aspectRatio: Float): CropRect {
        require(sourceWidth > 0 && sourceHeight > 0) { "Source size must be positive" }
        require(aspectRatio > 0f) { "Aspect ratio must be positive" }
        val sourceAspect = sourceWidth.toFloat() / sourceHeight
        val visibleWidth: Int
        val visibleHeight: Int
        if (sourceAspect > aspectRatio) {
            visibleWidth = (sourceHeight * aspectRatio).roundToInt().coerceAtMost(sourceWidth)
            visibleHeight = sourceHeight
        } else {
            visibleWidth = sourceWidth
            visibleHeight = (sourceWidth / aspectRatio).roundToInt().coerceAtMost(sourceHeight)
        }
        return CropRect(
            (sourceWidth - visibleWidth) / 2,
            (sourceHeight - visibleHeight) / 2,
            visibleWidth,
            visibleHeight
        )
    }
}
