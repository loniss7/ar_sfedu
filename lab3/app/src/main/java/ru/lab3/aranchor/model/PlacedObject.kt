package ru.lab3.aranchor.model


import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.ar.core.Anchor
import com.google.ar.core.Pose
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.math.Position
import io.github.sceneview.node.ModelNode
import kotlin.math.atan2

internal class PlacedObject(val id: Long, val initialAnchor: Anchor) {
    var anchorNode: AnchorNode? = null
    var modelNode: ModelNode? = null
    var size by mutableFloatStateOf(1f)
    var worldYaw by mutableFloatStateOf(0f)
    var anchorYaw by mutableFloatStateOf(initialAnchor.pose.heading())
    var previewPosition by mutableStateOf<Position?>(null)
}

internal fun Pose.heading(): Float {
    val forward = rotateVector(floatArrayOf(0f, 0f, 1f))
    return Math.toDegrees(atan2(forward[0], forward[2]).toDouble()).toFloat()
}
