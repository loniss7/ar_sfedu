package ru.lab.geoar.ar

import android.app.Activity
import android.opengl.GLSurfaceView
import android.util.Log
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Session
import com.google.ar.core.exceptions.CameraNotAvailableException
import com.google.ar.core.exceptions.UnavailableApkTooOldException
import com.google.ar.core.exceptions.UnavailableArcoreNotInstalledException
import com.google.ar.core.exceptions.UnavailableDeviceNotCompatibleException
import com.google.ar.core.exceptions.UnavailableSdkTooOldException
import com.google.ar.core.exceptions.UnavailableUserDeclinedInstallationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class PlacementState { DISABLED, SEARCHING_SURFACE, READY_TO_PLACE }

internal enum class ArStatus {
    CAMERA_PERMISSION, CHECKING, INSTALL_REQUIRED, UNSUPPORTED, UPDATE_APP,
    CAMERA_UNAVAILABLE, ERROR, RUNNING,
}

internal enum class PlacementNotice { NO_SURFACE_AT_TAP, ANCHOR_LIMIT }

internal data class ArContent(val poiId: Long, val contentId: String)
internal data class ScreenTap(val x: Float, val y: Float, val content: ArContent)

internal class ArManager(private val activity: Activity, private val surface: GLSurfaceView) {
    private val lock = Any()
    private val statusFlow = MutableStateFlow(ArStatus.CHECKING)
    private val placementFlow = MutableStateFlow(PlacementState.DISABLED)
    private val guidanceFlow = MutableStateFlow<AnchorGuidance>(AnchorGuidance.Searching)
    private val noticesFlow = MutableSharedFlow<PlacementNotice>(extraBufferCapacity = 1)
    val status = statusFlow.asStateFlow()
    val placement = placementFlow.asStateFlow()
    val guidance = guidanceFlow.asStateFlow()
    val notices = noticesFlow.asSharedFlow()
    private val renderer = ArRenderer(this) { surface.display?.rotation ?: 0 }

    @Volatile
    var renderingSession: Session? = null
        private set

    @Volatile
    var content: ArContent? = null
        private set

    private var pendingTap: ScreenTap? = null
    private var session: Session? = null
    private var installRequested = false

    init {
        surface.setEGLContextClientVersion(3)
        surface.setEGLConfigChooser(8, 8, 8, 0, 16, 0)
        surface.preserveEGLContextOnPause = true
        surface.setRenderer(renderer)
    }

    fun resume(cameraAllowed: Boolean, requestInstall: Boolean = false) {
        if (renderingSession != null) return
        if (!cameraAllowed) {
            statusFlow.value = ArStatus.CAMERA_PERMISSION
            return
        }

        try {
            if (session == null) {
                val arCore = ArCoreApk.getInstance()
                val availability = arCore.checkAvailability(activity)
                if (availability.isTransient) {
                    statusFlow.value = ArStatus.CHECKING
                    return
                }
                if (availability.isUnsupported) {
                    statusFlow.value = ArStatus.UNSUPPORTED
                    return
                }
                val installStatus = arCore.requestInstall(activity, requestInstall || !installRequested)
                if (installStatus == ArCoreApk.InstallStatus.INSTALL_REQUESTED) {
                    installRequested = true
                    statusFlow.value = ArStatus.INSTALL_REQUIRED
                    return
                }
                val newSession = Session(activity)
                session = newSession
                newSession.configure(newSession.config.apply {
                    planeFindingMode = Config.PlaneFindingMode.DISABLED
                    instantPlacementMode = Config.InstantPlacementMode.DISABLED
                    depthMode = Config.DepthMode.DISABLED
                })
            }
            val current = checkNotNull(session)
            current.resume()
            renderingSession = current
            statusFlow.value = ArStatus.RUNNING
            surface.onResume()
        } catch (_: UnavailableDeviceNotCompatibleException) {
            statusFlow.value = ArStatus.UNSUPPORTED
        } catch (_: UnavailableSdkTooOldException) {
            statusFlow.value = ArStatus.UPDATE_APP
        } catch (_: UnavailableArcoreNotInstalledException) {
            statusFlow.value = ArStatus.INSTALL_REQUIRED
        } catch (_: UnavailableApkTooOldException) {
            statusFlow.value = ArStatus.INSTALL_REQUIRED
        } catch (_: UnavailableUserDeclinedInstallationException) {
            statusFlow.value = ArStatus.INSTALL_REQUIRED
        } catch (error: CameraNotAvailableException) {
            reportFailure(ArStatus.CAMERA_UNAVAILABLE, error)
            close()
        } catch (error: RuntimeException) {
            reportFailure(ArStatus.ERROR, error)
            close()
        }
    }

    fun pause() {
        setContent(null)
        if (renderingSession != null) {
            surface.onPause()
            renderingSession = null
            session?.pause()
        }
        updateGuidance(AnchorGuidance.Searching)
    }

    fun close() {
        pause()
        val previous = session ?: return
        session = null
        Thread({ previous.close() }, "Close-ARCore").start()
    }

    fun setContent(next: ArContent?) = synchronized(lock) {
        if (content == next) return@synchronized
        content = next
        pendingTap = null
        placementFlow.value = if (next == null) {
            PlacementState.DISABLED
        } else {
            PlacementState.SEARCHING_SURFACE
        }
    }

    fun tap(x: Float, y: Float) = synchronized(lock) {
        val selected = content ?: return@synchronized
        if (placementFlow.value == PlacementState.READY_TO_PLACE) {
            pendingTap = ScreenTap(x, y, selected)
        }
    }

    fun updateSurface(selected: ArContent, ready: Boolean): ScreenTap? = synchronized(lock) {
        if (selected !== content || status.value != ArStatus.RUNNING) return@synchronized null
        placementFlow.value = if (ready) PlacementState.READY_TO_PLACE else PlacementState.SEARCHING_SURFACE
        val tap = pendingTap.takeIf { ready }
        pendingTap = null
        tap
    }

    fun place(tap: ScreenTap, create: () -> Unit) = synchronized(lock) {
        if (tap.content === content && placementFlow.value == PlacementState.READY_TO_PLACE) create()
    }

    fun notifyPlacement(notice: PlacementNotice) {
        noticesFlow.tryEmit(notice)
    }

    fun updateGuidance(next: AnchorGuidance) {
        guidanceFlow.value = next
    }

    fun changeRotation(objectId: Long, reset: Boolean) {
        surface.queueEvent { renderer.changeRotation(objectId, reset) }
    }

    fun reportFailure(status: ArStatus, error: Exception) {
        Log.e("GeoAR", "AR session or renderer failed", error)
        setContent(null)
        statusFlow.value = status
        updateGuidance(AnchorGuidance.Searching)
    }
}
