package ru.lab.geoar.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.lab.geoar.R
import ru.lab.geoar.ar.AnchorGuidance
import ru.lab.geoar.ar.ArContent
import ru.lab.geoar.ar.ArManager
import ru.lab.geoar.ar.ArStatus
import ru.lab.geoar.ar.PlacementNotice
import ru.lab.geoar.ar.PlacementState
import ru.lab.geoar.domain.location.GeoState
import ru.lab.geoar.domain.location.LocationStatus
import ru.lab.geoar.domain.location.ZoneEvent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private lateinit var ar: ArManager
    private lateinit var locationInfo: TextView
    private lateinit var poiInfo: TextView
    private lateinit var nearbyInfo: TextView
    private lateinit var zoneInfo: TextView
    private lateinit var surfaceInfo: TextView
    private lateinit var saveButton: Button
    private lateinit var deleteButton: Button
    private lateinit var locationButton: Button
    private lateinit var cameraButton: Button
    private lateinit var anchorFrame: AnchorGuideView
    private lateinit var anchorMessage: TextView
    private lateinit var objectActions: LinearLayout
    private var arStartup: Job? = null

    // Play Services brings in an older Fragment library, but this screen is a ComponentActivity.
    @SuppressLint("InvalidFragmentVersionForActivityResult")
    private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) startAr() else showMessage(R.string.permission_settings)
    }
    @SuppressLint("InvalidFragmentVersionForActivityResult")
    private val locationPermissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
            if (permissions.values.none { it }) showMessage(R.string.permission_settings)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.state.collect(::showState) }
                launch { viewModel.zoneEvents.collect(::onZoneEvent) }
                launch { ar.status.collect { showArState(); synchronizeAr() } }
                launch { ar.placement.collect { showArState() } }
                launch { ar.guidance.collect { showAnchorGuidance() } }
                launch { viewModel.messages.collect(::showMessage) }
                launch {
                    ar.notices.collect { notice ->
                        showMessage(when (notice) {
                            PlacementNotice.NO_SURFACE_AT_TAP -> R.string.no_surface_at_tap
                            PlacementNotice.ANCHOR_LIMIT -> R.string.anchor_limit
                        })
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.setForeground(true)
        startAr()
    }

    override fun onPause() {
        viewModel.setForeground(false)
        arStartup?.cancel()
        ar.pause()
        super.onPause()
    }

    override fun onDestroy() {
        ar.close()
        super.onDestroy()
    }

    private fun startAr(requestInstall: Boolean = false) {
        arStartup?.cancel()
        arStartup = lifecycleScope.launch {
            if (requestInstall && ar.status.value in setOf(ArStatus.CAMERA_UNAVAILABLE, ArStatus.ERROR)) {
                ar.close()
            }
            ar.resume(hasCameraPermission(), requestInstall)
            while (ar.status.value == ArStatus.CHECKING) {
                delay(500)
                ar.resume(hasCameraPermission())
            }
            synchronizeAr()
        }
    }

    private fun synchronizeAr(state: GeoState = viewModel.state.value) {
        val active = state.activePoi
        val allowed = state.reading.status == LocationStatus.AVAILABLE &&
            ar.status.value == ArStatus.RUNNING && ar.renderingSession != null
        ar.setContent(if (allowed && active != null) ArContent(active.id, active.contentId) else null)
    }

    private fun onZoneEvent(event: ZoneEvent) {
        when (event) {
            is ZoneEvent.Entered -> synchronizeAr()
            is ZoneEvent.Exited -> if (ar.content?.poiId == event.poiId) ar.setContent(null)
        }
    }

    private fun buildScreen() {
        val root = FrameLayout(this)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            windowInsets
        }
        val camera = GLSurfaceView(this)
        root.addView(camera, FrameLayout.LayoutParams(-1, -1))
        ar = ArManager(this, camera)
        camera.setOnTouchListener { view, event ->
            if (event.actionMasked == MotionEvent.ACTION_UP) {
                view.performClick()
                if (viewModel.hasFreshFix()) ar.tap(event.x, event.y)
            }
            true
        }

        val overlay = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        val info = section()
        locationInfo = info.addLabel()
        poiInfo = info.addLabel()
        nearbyInfo = info.addLabel()
        zoneInfo = info.addLabel()
        surfaceInfo = info.addLabel()
        overlay.addView(scrollPanel(info, 0.43f), LinearLayout.LayoutParams(-1, -2))

        overlay.addView(buildAnchorOverlay(), LinearLayout.LayoutParams(-1, 0, 1f))

        val controls = section()
        locationButton = controls.addButton(R.string.allow_location) {
            if (viewModel.state.value.reading.status == LocationStatus.DISABLED) {
                startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            } else {
                locationPermissions.launch(arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ))
            }
        }
        cameraButton = controls.addButton(R.string.allow_camera) {
            if (hasCameraPermission()) startAr(requestInstall = true)
            else cameraPermission.launch(Manifest.permission.CAMERA)
        }
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        saveButton = Button(this).apply {
            setText(R.string.place_poi)
            isEnabled = false
            setOnClickListener {
                val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                viewModel.placePoi(getString(R.string.default_poi_name, time))
            }
        }
        deleteButton = Button(this).apply {
            setText(R.string.delete_poi)
            isEnabled = false
            setOnClickListener { choosePoiToDelete() }
        }
        actions.addView(saveButton, LinearLayout.LayoutParams(0, -2, 1.15f))
        actions.addView(deleteButton, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(actions)
        installSimulation(viewModel, controls)
        overlay.addView(scrollPanel(controls, 0.44f), LinearLayout.LayoutParams(-1, -2))

        setContentView(root)
        showAnchorGuidance()
    }

    private fun buildAnchorOverlay() = FrameLayout(this).apply {
        anchorFrame = AnchorGuideView(this@MainActivity)
        addView(anchorFrame, FrameLayout.LayoutParams(-1, -1))
        anchorMessage = TextView(this@MainActivity).apply {
            val density = resources.displayMetrics.density
            val padding = (6 * density).toInt()
            maxWidth = (180 * density).toInt()
            setPadding(padding, padding, padding, padding)
            gravity = Gravity.CENTER
            setTextColor(android.graphics.Color.WHITE)
            setBackgroundColor(0xDB171C22.toInt())
            textSize = 14f
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        addView(anchorMessage, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        objectActions = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            addButton(R.string.rotate_object) { changeObjectRotation(reset = false) }.visibility = View.VISIBLE
            addButton(R.string.reset_object_rotation) { changeObjectRotation(reset = true) }.visibility = View.VISIBLE
        }
        addView(objectActions, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
    }

    private fun changeObjectRotation(reset: Boolean) {
        val target = ar.guidance.value as? AnchorGuidance.Visible ?: return
        ar.changeRotation(target.objectId, reset)
    }

    private fun showAnchorGuidance() {
        val guidance = ar.guidance.value
        val status = ar.status.value
        val message = when (status) {
            ArStatus.CHECKING -> R.string.searching_anchors
            ArStatus.RUNNING -> when (guidance) {
                AnchorGuidance.Searching -> R.string.searching_anchors
                is AnchorGuidance.Offscreen -> R.string.follow_anchor_arrow
                is AnchorGuidance.Visible -> null
                AnchorGuidance.NoAnchor -> when (ar.placement.value) {
                    PlacementState.DISABLED -> null
                    PlacementState.SEARCHING_SURFACE -> R.string.searching_surface
                    PlacementState.READY_TO_PLACE -> R.string.aim_and_tap
                }
            }
            else -> null
        }
        anchorFrame.direction = (guidance as? AnchorGuidance.Offscreen)?.direction
        anchorFrame.visibility = if (message == null) View.GONE else View.VISIBLE
        anchorMessage.visibility = anchorFrame.visibility
        message?.let {
            val text = getText(it)
            if (anchorMessage.text != text) anchorMessage.text = text
        }
        objectActions.visibility = if (status == ArStatus.RUNNING && guidance is AnchorGuidance.Visible) {
            View.VISIBLE
        } else {
            View.GONE
        }
    }

    private fun showState(state: GeoState) {
        synchronizeAr(state)
        val fix = state.reading.fix
        val locationStatus = state.reading.status
        val status = getString(when (locationStatus) {
            LocationStatus.WAITING -> R.string.location_waiting
            LocationStatus.AVAILABLE -> R.string.location_ok
            LocationStatus.PERMISSION_REQUIRED -> R.string.location_permission_needed
            LocationStatus.DISABLED -> R.string.location_disabled
            LocationStatus.STALE -> R.string.location_stale
            LocationStatus.INACCURATE -> R.string.location_inaccurate
            LocationStatus.UNAVAILABLE -> R.string.location_unavailable
        })
        locationInfo.text = if (fix == null) getString(R.string.location_no_coordinates, status) else {
            val accuracy = if (fix.accuracyMeters.isFinite()) {
                getString(R.string.location_accuracy, fix.accuracyMeters)
            } else {
                getString(R.string.no_value)
            }
            val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(fix.timeMillis))
            getString(R.string.location_details, fix.point.latitude, fix.point.longitude, accuracy, time, status)
        }
        val closest = state.closest?.let { getString(R.string.meters, it.distanceMeters) }
            ?: getString(R.string.no_value)
        poiInfo.text = getString(R.string.poi_summary, state.saved.size, closest)
        nearbyInfo.text = if (state.nearby.isEmpty()) getString(R.string.no_nearby_pois) else {
            state.nearby.joinToString(prefix = getString(R.string.nearby_prefix), separator = "\n") {
                getString(R.string.nearby_poi, it.poi.name, it.distanceMeters)
            }
        }
        zoneInfo.text = when {
            locationStatus != LocationStatus.AVAILABLE -> getString(R.string.zone_unknown)
            state.activePoi == null -> getString(R.string.outside_zone)
            else -> getString(R.string.inside_zone, state.activePoi.name)
        }
        locationButton.visibility = if (locationStatus == LocationStatus.PERMISSION_REQUIRED ||
            locationStatus == LocationStatus.DISABLED
        ) View.VISIBLE else View.GONE
        locationButton.setText(if (locationStatus == LocationStatus.DISABLED) R.string.enable_location else R.string.allow_location)
        saveButton.isEnabled = locationStatus == LocationStatus.AVAILABLE
        deleteButton.isEnabled = state.saved.isNotEmpty()
    }

    private fun showArState() {
        val status = ar.status.value
        surfaceInfo.setText(when (status) {
            ArStatus.CAMERA_PERMISSION -> R.string.camera_permission_needed
            ArStatus.CHECKING -> R.string.ar_checking
            ArStatus.INSTALL_REQUIRED -> R.string.ar_install_needed
            ArStatus.UNSUPPORTED -> R.string.ar_unsupported
            ArStatus.UPDATE_APP -> R.string.ar_update_app
            ArStatus.CAMERA_UNAVAILABLE -> R.string.camera_unavailable
            ArStatus.ERROR -> R.string.ar_error
            ArStatus.RUNNING -> when (ar.placement.value) {
                PlacementState.DISABLED -> R.string.placement_disabled
                PlacementState.SEARCHING_SURFACE -> R.string.searching_surface
                PlacementState.READY_TO_PLACE -> R.string.ready_to_place
            }
        })
        val buttonLabel = when (status) {
            ArStatus.CAMERA_PERMISSION -> R.string.allow_camera
            ArStatus.INSTALL_REQUIRED -> R.string.install_ar
            ArStatus.CAMERA_UNAVAILABLE, ArStatus.ERROR -> R.string.retry_ar
            else -> null
        }
        cameraButton.visibility = if (buttonLabel == null) View.GONE else View.VISIBLE
        buttonLabel?.let(cameraButton::setText)
        showAnchorGuidance()
    }

    private fun choosePoiToDelete() {
        val saved = viewModel.state.value.saved
        if (saved.isEmpty()) return
        val options = saved.map { getString(R.string.delete_option, it.name, it.id) }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.delete_poi)
            .setItems(options) { _, index ->
                val poi = saved[index]
                android.app.AlertDialog.Builder(this)
                    .setMessage(getString(R.string.confirm_delete, poi.name))
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.delete_confirm) { _, _ -> viewModel.deletePoi(poi.id) }
                    .show()
            }.show()
    }

    private fun hasCameraPermission() =
        checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun showMessage(message: Int) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private fun section() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val padding = (resources.displayMetrics.density * 8).toInt()
        setPadding(padding, padding, padding, padding)
        setBackgroundColor(0xDB171C22.toInt())
    }

    private fun scrollPanel(content: LinearLayout, maxFraction: Float) = object : ScrollView(this) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val availableHeight = MeasureSpec.getSize(heightMeasureSpec)
            val fraction = if (MeasureSpec.getSize(widthMeasureSpec) > availableHeight) 0.33f else maxFraction
            val heightLimit = (availableHeight * fraction).toInt()
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(heightLimit, MeasureSpec.AT_MOST))
        }
    }.apply {
        isFillViewport = false
        addView(content)
    }

    private fun LinearLayout.addLabel() = TextView(this@MainActivity).also {
        it.setTextColor(android.graphics.Color.WHITE)
        it.textSize = 14f
        addView(it)
    }

    private fun LinearLayout.addButton(label: Int, action: () -> Unit) = Button(this@MainActivity).also {
        it.setText(label)
        it.visibility = View.GONE
        it.setOnClickListener { action() }
        addView(it)
    }
}
