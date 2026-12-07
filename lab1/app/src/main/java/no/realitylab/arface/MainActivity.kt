package no.realitylab.arface

import android.Manifest
import android.app.ActivityManager
import android.content.Intent
import android.content.res.ColorStateList
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.ar.core.ArCoreApk
import com.google.ar.core.exceptions.UnavailableApkTooOldException
import com.google.ar.core.exceptions.UnavailableArcoreNotInstalledException
import com.google.ar.core.exceptions.UnavailableDeviceNotCompatibleException
import com.google.ar.core.exceptions.UnavailableException
import com.google.ar.core.exceptions.UnavailableSdkTooOldException
import com.google.ar.core.exceptions.UnavailableUserDeclinedInstallationException
import com.google.ar.sceneform.ArSceneView

class MainActivity : AppCompatActivity() {
    private lateinit var trackingStatus: TextView
    private lateinit var cameraPermissionButton: Button
    private lateinit var filterButtons: Map<FaceFilter, Button>
    private var faceFilters: FaceFilters? = null
    private var sceneView: ArSceneView? = null
    private var permissionRequested = false
    private var sessionError = false
    private var selectedFilter = FaceFilter.NONE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_main)

        permissionRequested = savedInstanceState?.getBoolean(KEY_PERMISSION_REQUESTED) == true
        selectedFilter = FaceFilter.values().firstOrNull {
            it.name == savedInstanceState?.getString(KEY_FILTER)
        } ?: FaceFilter.NONE

        trackingStatus = findViewById(R.id.tracking_status)
        cameraPermissionButton = findViewById(R.id.camera_permission)

        cameraPermissionButton.setOnClickListener {
            if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
                requestCameraPermission()
            } else {
                val appUri = Uri.fromParts("package", packageName, null)
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appUri))
            }
        }

        filterButtons = FaceFilter.values().associateWith { filter ->
            findViewById<Button>(filter.buttonId).apply {
                setOnClickListener {
                    if (faceFilters?.select(filter) == true) {
                        selectedFilter = filter
                        updateFilterButtons()
                    }
                }
            }
        }
        updateFilterButtons()
    }

    override fun onPostResume() {
        super.onPostResume()
        if (sessionError) return

        val glVersion = getSystemService(ActivityManager::class.java).deviceConfigurationInfo.reqGlEsVersion
        if (glVersion < 0x30000 ||
            ArCoreApk.getInstance().checkAvailability(this) ==
            ArCoreApk.Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE
        ) {
            showSessionError(R.string.ar_unsupported)
            return
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            cameraPermissionButton.visibility = View.GONE
            startCamera()
        } else if (!permissionRequested) {
            requestCameraPermission()
        } else {
            showPermissionRequired()
        }
    }

    @Suppress("DEPRECATION")
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_FULLSCREEN
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != CAMERA_PERMISSION_REQUEST || grantResults.isEmpty() || sessionError) return
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            cameraPermissionButton.visibility = View.GONE
            if (!supportFragmentManager.isStateSaved) startCamera()
        } else {
            showPermissionRequired()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(KEY_PERMISSION_REQUESTED, permissionRequested)
        outState.putString(KEY_FILTER, selectedFilter.name)
        super.onSaveInstanceState(outState)
    }

    override fun onPause() {
        faceFilters?.clearFaces()
        if (sceneView != null && !sessionError) showStatus(R.string.ar_starting)
        super.onPause()
    }

    override fun onDestroy() {
        faceFilters?.dispose()
        super.onDestroy()
    }

    internal fun onArSessionError(exception: UnavailableException) {
        Log.e(TAG, "Could not initialize the ARCore face session", exception)
        val message = when (exception) {
            is UnavailableDeviceNotCompatibleException -> R.string.ar_unsupported
            is UnavailableArcoreNotInstalledException,
            is UnavailableApkTooOldException,
            is UnavailableUserDeclinedInstallationException -> R.string.ar_install_required
            is UnavailableSdkTooOldException -> R.string.ar_app_update_required
            else -> R.string.ar_session_error
        }
        showSessionError(message)
    }

    private fun startCamera() {
        if (sceneView != null) return
        showStatus(R.string.ar_starting)
        val manager = supportFragmentManager
        val fragment = manager.findFragmentById(R.id.face_fragment_container) as? FaceArFragment
            ?: FaceArFragment().also {
                manager.beginTransaction().add(R.id.face_fragment_container, it).commitNow()
            }
        if (sessionError) return
        val view = fragment.arSceneView
        sceneView = view
        faceFilters = FaceFilters(view, selectedFilter, ::updateFilterButtons, ::showTrackingState)
        updateFilterButtons()
    }

    private fun requestCameraPermission() {
        permissionRequested = true
        requestPermissions(arrayOf(Manifest.permission.CAMERA), CAMERA_PERMISSION_REQUEST)
    }

    private fun showPermissionRequired() {
        showStatus(R.string.camera_permission_required, R.color.face_status_warning)
        cameraPermissionButton.visibility = View.VISIBLE
    }

    private fun showSessionError(message: Int) {
        sessionError = true
        showStatus(message, R.color.face_status_warning)
        cameraPermissionButton.visibility = View.GONE
        updateFilterButtons()
    }

    private fun updateFilterButtons() {
        filterButtons.forEach { (filter, button) ->
            button.isEnabled = !sessionError && faceFilters?.isAvailable(filter) == true
            button.isSelected = filter == selectedFilter
        }
        val failed = faceFilters?.failedFilter
        findViewById<TextView>(R.id.filter_error).apply {
            visibility = if (failed == null) View.GONE else View.VISIBLE
            if (failed != null) text = getString(R.string.filter_load_error, getString(failed.labelId))
        }
    }

    private fun showTrackingState(faceTracked: Boolean) {
        if (!sessionError) {
            if (faceTracked) showStatus(R.string.face_tracked, R.color.face_active)
            else showStatus(R.string.face_searching)
        }
    }

    private fun showStatus(message: Int, markerColor: Int = R.color.face_status_idle) {
        trackingStatus.setText(message)
        trackingStatus.compoundDrawableTintList = ColorStateList.valueOf(getColor(markerColor))
    }

    private companion object {
        const val CAMERA_PERMISSION_REQUEST = 100
        const val KEY_PERMISSION_REQUESTED = "permission_requested"
        const val KEY_FILTER = "filter"
        const val TAG = "MainActivity"
    }
}
