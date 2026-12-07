package ru.lab3.aranchor.ar.plane

import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.TrackingState

internal val Plane.isPlacementSurface: Boolean
    get() = type == Plane.Type.HORIZONTAL_UPWARD_FACING &&
        trackingState == TrackingState.TRACKING && subsumedBy == null

internal fun Frame.placementHit(x: Float, y: Float): HitResult? {
    if (camera.trackingState != TrackingState.TRACKING) return null
    return hitTest(x, y).firstOrNull { hit ->
        val plane = hit.trackable as? Plane
        plane != null && plane.isPlacementSurface && plane.isPoseInPolygon(hit.hitPose)
    }
}
