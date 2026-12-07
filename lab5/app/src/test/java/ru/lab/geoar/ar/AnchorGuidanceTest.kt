package ru.lab.geoar.ar

import org.junit.Assert.assertEquals
import org.junit.Test

class AnchorGuidanceTest {
    @Test
    fun targetInsideTheCameraFrustumIsVisible() {
        assertEquals(AnchorGuidance.Visible(7), guide(x = 0.5f, y = -0.5f))
    }

    @Test
    fun targetOutsideTheRightEdgeProducesRightArrow() {
        assertEquals(AnchorGuidance.Offscreen(GuideDirection.RIGHT), guide(x = 1.5f, y = 0f))
    }

    @Test
    fun cameraCoordinatesAboveTheViewportProduceUpArrow() {
        assertEquals(AnchorGuidance.Offscreen(GuideDirection.UP), guide(x = 0f, y = 1.5f))
    }

    @Test
    fun targetBehindTheCameraKeepsItsSide() {
        assertEquals(
            AnchorGuidance.Offscreen(GuideDirection.LEFT),
            guide(x = -0.5f, y = 0f, w = -1f, projectionOffsetX = 0.3f),
        )
    }

    @Test
    fun targetDirectlyBehindTheCameraHasAStableDirection() {
        assertEquals(
            AnchorGuidance.Offscreen(GuideDirection.RIGHT),
            guide(x = 0.3f, y = 0f, w = -1f, projectionOffsetX = 0.3f),
        )
    }

    @Test
    fun targetClippedByDepthIsNotInteractive() {
        assertEquals(AnchorGuidance.Searching, guide(x = 0f, y = 0f, z = -1.5f))
    }

    private fun guide(
        x: Float,
        y: Float,
        z: Float = 0f,
        w: Float = 1f,
        projectionOffsetX: Float = 0f,
    ): AnchorGuidance {
        // The last column supplies the clip-space coordinates for every local point.
        val mvp = FloatArray(16).apply {
            this[12] = x
            this[13] = y
            this[14] = z
            this[15] = w
        }
        val projection = FloatArray(16).apply { this[8] = projectionOffsetX }
        return projectAnchor(7, mvp, projection, viewportWidth = 1080, viewportHeight = 1920)
    }
}
