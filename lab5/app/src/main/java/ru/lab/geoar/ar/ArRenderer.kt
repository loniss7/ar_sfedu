package ru.lab.geoar.ar

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.CameraNotAvailableException
import com.google.ar.core.exceptions.NotTrackingException
import com.google.ar.core.exceptions.ResourceExhaustedException
import ru.lab.geoar.AppConfig
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

internal class ArRenderer(
    private val manager: ArManager,
    private val rotation: () -> Int,
) : GLSurfaceView.Renderer {
    private class PlacedObject(val id: Long, val anchor: Anchor) {
        var rotation = 0f
    }

    private val placedObjects = mutableListOf<PlacedObject>()
    private var nextObjectId = 0L
    private var session: Session? = null
    private var textureBound = false
    private var planeMode: Config.PlaneFindingMode? = null
    private var width = 0
    private var height = 0
    private var displayRotation = -1
    private var geometryChanged = true
    private var graphicsError: RuntimeException? = null
    private var cameraBackground: CameraBackground? = null
    private var cube: CubeMesh? = null
    private val projection = FloatArray(16)
    private val view = FloatArray(16)
    private val viewProjection = FloatArray(16)
    private val model = FloatArray(16)
    private val mvp = FloatArray(16)

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        textureBound = false
        graphicsError = null
        try {
            cameraBackground = CameraBackground()
            cube = CubeMesh()
        } catch (error: RuntimeException) {
            cameraBackground = null
            cube = null
            graphicsError = error
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES30.glViewport(0, 0, width, height)
        this.width = width
        this.height = height
        geometryChanged = true
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        val current = manager.renderingSession ?: return
        if (manager.status.value != ArStatus.RUNNING || width == 0 || height == 0) return
        graphicsError?.let {
            manager.reportFailure(ArStatus.ERROR, it)
            return
        }
        val background = cameraBackground ?: return
        val mesh = cube ?: return

        try {
            if (session !== current) {
                session = current
                placedObjects.clear()
                textureBound = false
                planeMode = null
                geometryChanged = true
            }
            if (!textureBound) {
                current.setCameraTextureName(background.texture)
                textureBound = true
            }
            val rotationNow = rotation()
            if (geometryChanged || rotationNow != displayRotation) {
                current.setDisplayGeometry(rotationNow, width, height)
                displayRotation = rotationNow
                geometryChanged = false
            }

            val selected = manager.content
            val wanted = if (selected == null) {
                Config.PlaneFindingMode.DISABLED
            } else {
                Config.PlaneFindingMode.HORIZONTAL
            }
            if (planeMode != wanted) {
                current.configure(current.config.apply { planeFindingMode = wanted })
                planeMode = wanted
            }

            val frame = current.update()
            background.draw(frame)
            val cameraTracking = frame.camera.trackingState == TrackingState.TRACKING
            if (selected != null) {
                val ready = cameraTracking && current.getAllTrackables(Plane::class.java).any(::isPlaceable)
                val tap = manager.updateSurface(selected, ready)
                if (tap != null) placeObject(current, frame, tap)
            }
            manager.updateGuidance(if (cameraTracking) drawObjects(frame, mesh) else AnchorGuidance.Searching)
        } catch (error: CameraNotAvailableException) {
            manager.reportFailure(ArStatus.CAMERA_UNAVAILABLE, error)
        } catch (error: RuntimeException) {
            manager.reportFailure(ArStatus.ERROR, error)
        }
    }

    private fun isPlaceable(plane: Plane): Boolean =
        plane.trackingState == TrackingState.TRACKING && plane.subsumedBy == null &&
            plane.type == Plane.Type.HORIZONTAL_UPWARD_FACING

    private fun placeObject(session: Session, frame: Frame, tap: ScreenTap) {
        if (tap.content.contentId != AppConfig.CUBE_CONTENT_ID) return
        val hit = frame.hitTest(tap.x, tap.y).firstOrNull { result ->
            val plane = result.trackable as? Plane
            plane != null && isPlaceable(plane) && plane.isPoseInPolygon(result.hitPose)
        }
        if (hit == null) {
            manager.notifyPlacement(PlacementNotice.NO_SURFACE_AT_TAP)
            return
        }

        manager.place(tap) {
            try {
                // A local session anchor remains independent of plane detection.
                val anchor = session.createAnchor(hit.hitPose)
                placedObjects.add(PlacedObject(nextObjectId++, anchor))
            } catch (_: NotTrackingException) {
                manager.notifyPlacement(PlacementNotice.NO_SURFACE_AT_TAP)
            } catch (_: ResourceExhaustedException) {
                manager.notifyPlacement(PlacementNotice.ANCHOR_LIMIT)
            }
        }
    }

    fun changeRotation(objectId: Long, reset: Boolean) {
        if (session !== manager.renderingSession ||
            manager.guidance.value != AnchorGuidance.Visible(objectId)
        ) return
        val target = placedObjects.lastOrNull { it.id == objectId } ?: return
        target.rotation = if (reset) 0f else (target.rotation + 45f) % 360f
    }

    private fun drawObjects(frame: Frame, mesh: CubeMesh): AnchorGuidance {
        val target = placedObjects.lastOrNull { it.anchor.trackingState != TrackingState.STOPPED }
            ?: return AnchorGuidance.NoAnchor
        var guidance: AnchorGuidance = AnchorGuidance.Searching
        frame.camera.getViewMatrix(view, 0)
        frame.camera.getProjectionMatrix(projection, 0, 0.05f, 100f)
        Matrix.multiplyMM(viewProjection, 0, projection, 0, view, 0)
        for (placed in placedObjects) {
            if (placed.anchor.trackingState != TrackingState.TRACKING) continue
            placed.anchor.pose.toMatrix(model, 0)
            Matrix.rotateM(model, 0, placed.rotation, 0f, 1f, 0f)
            Matrix.multiplyMM(mvp, 0, viewProjection, 0, model, 0)
            mesh.draw(mvp)
            if (placed === target) guidance = projectAnchor(placed.id, mvp, projection, width, height)
        }
        return guidance
    }
}
