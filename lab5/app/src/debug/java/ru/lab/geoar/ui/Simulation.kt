package ru.lab.geoar.ui

import android.os.SystemClock
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import ru.lab.geoar.AppConfig
import ru.lab.geoar.R
import ru.lab.geoar.domain.location.LocationFix
import ru.lab.geoar.domain.location.LocationProvider
import ru.lab.geoar.domain.location.LocationReading
import ru.lab.geoar.domain.location.LocationStatus
import ru.lab.geoar.domain.model.GeoPoint
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private class SimulatedLocationProvider : LocationProvider {
    var center = GeoPoint(55.7558, 37.6176)
    var offsetMeters = 0

    override fun readings() = flow {
        while (true) {
            emit(LocationReading(LocationStatus.AVAILABLE, LocationFix(
                pointAtOffset(), 3f, System.currentTimeMillis(), SystemClock.elapsedRealtime(),
            )))
            delay(AppConfig.UPDATE_INTERVAL_MILLIS)
        }
    }

    private fun pointAtOffset(): GeoPoint {
        val angle = offsetMeters / 6_371_000.0
        val latitude = Math.toRadians(center.latitude)
        val longitude = Math.toRadians(center.longitude)
        val nextLatitude = asin(sin(latitude) * cos(angle))
        val nextLongitude = longitude + atan2(
            sin(angle) * cos(latitude), cos(angle) - sin(latitude) * sin(nextLatitude),
        )
        return GeoPoint(
            Math.toDegrees(nextLatitude), (Math.toDegrees(nextLongitude) + 540) % 360 - 180,
        )
    }
}

@Suppress("UseSwitchCompatOrMaterialCode")
internal fun MainActivity.installSimulation(viewModel: MainViewModel, controls: LinearLayout) {
    val simulator = SimulatedLocationProvider()
    viewModel.useLocationProvider(null)

    val toggle = Switch(this).apply { setText(R.string.simulation_toggle) }
    val panel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
    }
    val offsetText = TextView(this)
    val slider = SeekBar(this).apply {
        max = 150
        contentDescription = getString(R.string.simulation_slider)
    }
    val recenter = Button(this).apply { setText(R.string.simulation_center) }
    val row = LinearLayout(this).apply {
        gravity = android.view.Gravity.CENTER_VERTICAL
        addView(offsetText, LinearLayout.LayoutParams(0, -2, 1f))
        addView(recenter, LinearLayout.LayoutParams(-2, -2))
    }
    panel.addView(row)
    panel.addView(slider)
    controls.addView(toggle)
    controls.addView(panel)
    offsetText.text = getString(R.string.simulation_offset, 0)
    slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(view: SeekBar, progress: Int, fromUser: Boolean) {
            simulator.offsetMeters = progress
            offsetText.text = getString(R.string.simulation_offset, progress)
        }
        override fun onStartTrackingTouch(view: SeekBar) = Unit
        override fun onStopTrackingTouch(view: SeekBar) = Unit
    })

    fun recenterSimulator() {
        val state = viewModel.state.value
        simulator.center = state.closest?.poi?.point ?: state.saved.lastOrNull()?.point
            ?: state.reading.fix?.point ?: simulator.center
        slider.progress = 0
    }

    recenter.setOnClickListener { recenterSimulator() }
    toggle.setOnCheckedChangeListener { _, enabled ->
        toggle.setText(if (enabled) R.string.simulation_on else R.string.simulation_toggle)
        if (enabled) recenterSimulator()
        panel.visibility = if (enabled) View.VISIBLE else View.GONE
        viewModel.useLocationProvider(simulator.takeIf { enabled })
    }
}
