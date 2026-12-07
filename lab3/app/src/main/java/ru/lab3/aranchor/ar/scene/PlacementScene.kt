package ru.lab3.aranchor.ar.scene

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.TrackingState
import io.github.sceneview.math.Position

import io.github.sceneview.node.Node
import ru.lab3.aranchor.ar.plane.placementHit
import ru.lab3.aranchor.model.PlacedObject
import ru.lab3.aranchor.model.heading

internal class PlacementScene {
    private val objects = mutableStateListOf<PlacedObject>()
    val items: List<PlacedObject> get() = objects

    var selected by mutableStateOf<PlacedObject?>(null)
        private set
    var isAdding by mutableStateOf(false)
        private set
    var feedback by mutableStateOf<String?>(null)
        private set

    private var nextId = 0L
    private var pending: SurfaceAction? = null
    private var preview: PlacedObject? = null

    fun toggleAdding() {
        cancelMotion()
        isAdding = !isAdding
        if (isAdding) selected = null
        feedback = null
    }

    fun objectAt(node: Node?): PlacedObject? {
        var current = node
        while (current != null) {
            val candidate = current
            objects.firstOrNull { it.modelNode === candidate && candidate.isVisible }?.let {
                return it
            }
            current = candidate.parent
        }
        return null
    }

    fun select(item: PlacedObject) {
        cancelMotion()
        selected = item
        feedback = null
    }

    fun place(x: Float, y: Float) {
        pending = SurfaceAction(x, y)
    }

    fun move(item: PlacedObject, x: Float, y: Float, commit: Boolean) {
        pending = SurfaceAction(x, y, item, commit)
    }

    fun onFrame(frame: Frame) {
        if (frame.camera.trackingState != TrackingState.TRACKING) {
            cancelMotion()
            feedback = null
            return
        }
        val action = pending ?: return
        pending = null

        val hit = frame.placementHit(action.x, action.y)
        val item = action.item
        if (item == null) {
            if (hit == null) {
                feedback = "Коснитесь точки внутри сетки"
            } else {
                applyHit {
                    objects += PlacedObject(nextId++, hit.createAnchor())
                }
            }
        } else if (item in objects) {
            if (action.commit) {
                resetPreview()
                if (hit != null) {
                    applyHit { reanchor(item, hit) }
                } else {
                    feedback = "Положение сохранено · точка вне обнаруженной поверхности"
                }
            } else if (hit != null) {
                val anchorPose = item.anchorNode?.anchor?.pose ?: return
                val local = anchorPose.inverse().transformPoint(hit.hitPose.translation)
                item.previewPosition = Position(local[0], local[1], local[2])
                preview = item
            } else {
                resetPreview()
            }
        }
    }

    private fun reanchor(item: PlacedObject, hit: HitResult) {
        val node = item.anchorNode ?: return
        val anchor = hit.createAnchor()
        // SceneView owns this anchor and detaches the previous one in the setter.
        node.anchor = anchor
        item.anchorYaw = anchor.pose.heading()
    }

    private inline fun applyHit(change: () -> Unit) {
        try {
            change()
            feedback = null
        } catch (error: RuntimeException) {
            Log.w("PlacementScene", "Could not create an AR anchor", error)
            feedback = "Не удалось закрепить объект · повторите попытку"
        }
    }

    fun resize(factor: Float) {
        selected?.let { it.size = (it.size * factor).coerceIn(0.5f, 3f) }
    }

    fun rotate(degrees: Float) {
        selected?.let { it.worldYaw = (it.worldYaw + degrees) % 360f }
    }

    fun modelUnavailable(item: PlacedObject) {
        if (objects.remove(item)) item.initialAnchor.detach()
        feedback = "Не удалось загрузить 3D-модель"
    }

    fun deleteSelected() {
        val item = selected ?: return
        cancelMotion()
        releaseUnattachedAnchor(item)
        objects.remove(item)
        selected = null
        feedback = null
    }

    fun clear() {
        cancelMotion()
        objects.forEach(::releaseUnattachedAnchor)
        objects.clear()
        selected = null
        feedback = null
    }

    private fun releaseUnattachedAnchor(item: PlacedObject) {
        if (item.anchorNode == null) item.initialAnchor.detach()
    }

    fun cancelMotion() {
        pending = null
        resetPreview()
    }

    private fun resetPreview() {
        preview?.previewPosition = null
        preview = null
    }

    private data class SurfaceAction(
        val x: Float,
        val y: Float,
        val item: PlacedObject? = null,
        val commit: Boolean = false,
    )
}
