package ru.lab.geoar.ar

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt

internal sealed interface AnchorGuidance {
    data object Searching : AnchorGuidance
    data object NoAnchor : AnchorGuidance
    data class Visible(val objectId: Long) : AnchorGuidance
    data class Offscreen(val direction: GuideDirection) : AnchorGuidance
}

internal enum class GuideDirection(val x: Int, val y: Int) {
    RIGHT(1, 0), DOWN_RIGHT(1, 1), DOWN(0, 1), DOWN_LEFT(-1, 1),
    LEFT(-1, 0), UP_LEFT(-1, -1), UP(0, -1), UP_RIGHT(1, -1);

    val angleDegrees: Float get() = ordinal * 45f
}

internal fun projectAnchor(
    objectId: Long,
    mvp: FloatArray,
    projection: FloatArray,
    viewportWidth: Int,
    viewportHeight: Int,
): AnchorGuidance {
    val centerY = CubeMesh.HALF_EDGE
    val x = mvp[4] * centerY + mvp[12]
    val y = mvp[5] * centerY + mvp[13]
    val z = mvp[6] * centerY + mvp[14]
    val w = mvp[7] * centerY + mvp[15]
    if (w > 0f && abs(x) <= w && abs(y) <= w) {
        return if (abs(z) <= w) AnchorGuidance.Visible(objectId) else AnchorGuidance.Searching
    }

    // Keep the correct side for points behind the camera by skipping perspective division
    // and removing the projection's principal-point offset in that case.
    val offsetX = if (w > 0f) x else x + projection[8] * w
    val offsetY = if (w > 0f) y else y + projection[9] * w
    val direction = if (w <= 0f && abs(offsetX) <= -w * 0.02f && abs(offsetY) <= -w * 0.02f) {
        GuideDirection.RIGHT
    } else {
        val sector = (atan2(-offsetY * viewportHeight, offsetX * viewportWidth) / (Math.PI / 4)).roundToInt()
        GuideDirection.entries[(sector + GuideDirection.entries.size) % GuideDirection.entries.size]
    }
    return AnchorGuidance.Offscreen(direction)
}
