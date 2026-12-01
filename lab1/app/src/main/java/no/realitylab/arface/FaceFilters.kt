package no.realitylab.arface

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import com.google.ar.core.AugmentedFace
import com.google.ar.core.TrackingState
import com.google.ar.sceneform.ArSceneView
import com.google.ar.sceneform.Scene
import com.google.ar.sceneform.rendering.ModelRenderable
import com.google.ar.sceneform.rendering.Renderable
import com.google.ar.sceneform.rendering.Texture
import com.google.ar.sceneform.ux.AugmentedFaceNode
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

internal enum class FaceFilter(@IdRes val buttonId: Int, @StringRes val labelId: Int) {
    NONE(R.id.filter_none, R.string.filter_none),
    DARK_GLASSES(R.id.filter_dark_glasses, R.string.filter_dark_glasses),
    YELLOW_GLASSES(R.id.filter_yellow_glasses, R.string.filter_yellow_glasses),
    MASK(R.id.filter_mask, R.string.filter_mask)
}

internal class FaceFilters(
    private val sceneView: ArSceneView,
    initialFilter: FaceFilter,
    private val onResourcesChanged: () -> Unit,
    private val onTrackingChanged: (Boolean) -> Unit
) {
    private val models = mutableMapOf<FaceFilter, ModelRenderable>()
    private val faceNodes = mutableMapOf<AugmentedFace, AugmentedFaceNode>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mainExecutor = Executor { mainHandler.post(it) }
    private val updateListener = Scene.OnUpdateListener { updateFaces() }
    private var mask: Texture? = null
    private var selected = initialFilter
    private var lastTrackingState: Boolean? = null
    private var disposed = false
    var failedFilter: FaceFilter? = null
        private set

    init {
        sceneView.cameraStreamRenderPriority = Renderable.RENDER_PRIORITY_FIRST
        sceneView.scene.addOnUpdateListener(updateListener)
        loadGlasses(FaceFilter.DARK_GLASSES, "sunglasses.sfb")
        loadGlasses(FaceFilter.YELLOW_GLASSES, "yellow_sunglasses.sfb")
        load(FaceFilter.MASK, Texture.builder().setSource(sceneView.context, R.drawable.makeup).build()) {
            mask = it
        }
    }

    fun isAvailable(filter: FaceFilter): Boolean = when (filter) {
        FaceFilter.NONE -> true
        FaceFilter.MASK -> mask != null
        else -> models.containsKey(filter)
    }

    fun select(filter: FaceFilter): Boolean {
        if (!isAvailable(filter)) return false
        if (selected != filter) {
            selected = filter
            faceNodes.forEach { (face, node) -> applyFilter(face, node) }
        }
        return true
    }

    fun clearFaces() {
        faceNodes.values.forEach { it.setParent(null) }
        faceNodes.clear()
        lastTrackingState = null
    }

    fun dispose() {
        disposed = true
        sceneView.scene.removeOnUpdateListener(updateListener)
        clearFaces()
    }

    private fun loadGlasses(filter: FaceFilter, assetPath: String) {
        val model = ModelRenderable.builder().setSource(sceneView.context, Uri.parse(assetPath)).build()
        load(filter, model) {
            it.isShadowCaster = false
            it.isShadowReceiver = false
            models[filter] = it
        }
    }

    private fun <T> load(filter: FaceFilter, future: CompletableFuture<T>, storeResource: (T) -> Unit) {
        future.whenCompleteAsync({ resource, error ->
            if (!disposed) {
                if (error == null) {
                    storeResource(resource)
                    if (selected == filter) faceNodes.forEach { (face, node) -> applyFilter(face, node) }
                } else {
                    failedFilter = filter
                    Log.e("FaceFilters", "Could not load filter ${filter.name}", error)
                }
                onResourcesChanged()
            }
        }, mainExecutor)
    }

    private fun updateFaces() {
        val session = sceneView.session ?: return
        if (sceneView.arFrame == null) return

        var faceTracked = false
        for (face in session.getAllTrackables(AugmentedFace::class.java)) {
            if (face.trackingState != TrackingState.TRACKING) continue
            faceTracked = true
            val existing = faceNodes[face]
            if (existing != null) {
                existing.isEnabled = selected != FaceFilter.NONE && isAvailable(selected)
            } else if (selected != FaceFilter.NONE && isAvailable(selected)) {
                val node = AugmentedFaceNode(face)
                applyFilter(face, node)
                node.setParent(sceneView.scene)
                faceNodes[face] = node
            }
        }
        val nodes = faceNodes.iterator()
        while (nodes.hasNext()) {
            val (face, node) = nodes.next()
            when (face.trackingState) {
                TrackingState.STOPPED -> {
                    node.setParent(null)
                    nodes.remove()
                }
                TrackingState.PAUSED -> node.isEnabled = false
                else -> Unit
            }
        }
        if (lastTrackingState != faceTracked) {
            lastTrackingState = faceTracked
            onTrackingChanged(faceTracked)
        }
    }

    private fun applyFilter(face: AugmentedFace, node: AugmentedFaceNode) {
        node.faceRegionsRenderable = models[selected]
        node.faceMeshTexture = if (selected == FaceFilter.MASK) mask else null
        node.isEnabled = face.trackingState == TrackingState.TRACKING &&
            selected != FaceFilter.NONE && isAvailable(selected)
    }
}
