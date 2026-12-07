package ru.lab.geoar.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import ru.lab.geoar.AppConfig
import ru.lab.geoar.MainApplication
import ru.lab.geoar.R
import ru.lab.geoar.data.location.FusedLocationProvider
import ru.lab.geoar.domain.location.LocationManager
import ru.lab.geoar.domain.location.LocationProvider
import ru.lab.geoar.domain.model.Poi

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as MainApplication).repository
    private val realProvider = FusedLocationProvider(application)
    private val location = LocationManager(
        viewModelScope, realProvider, repository.pois, SystemClock::elapsedRealtime,
    )

    private val messagesFlow = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val state = location.state
    val zoneEvents = location.events
    val messages = messagesFlow.asSharedFlow()

    fun setForeground(visible: Boolean) = location.setForeground(visible)

    fun useLocationProvider(provider: LocationProvider?) {
        location.setProvider(provider ?: realProvider)
    }

    fun hasFreshFix() = location.currentFix() != null

    fun placePoi(name: String) {
        val fix = location.currentFix()
        if (fix == null) {
            messagesFlow.tryEmit(R.string.fix_required)
            return
        }
        viewModelScope.launch {
            if (saveChange {
                repository.add(Poi(
                    name = name,
                    point = fix.point,
                    radiusMeters = AppConfig.ZONE_RADIUS_METERS,
                    contentId = AppConfig.CUBE_CONTENT_ID,
                    createdAt = System.currentTimeMillis(),
                ))
            }) messagesFlow.emit(R.string.poi_created)
        }
    }

    fun deletePoi(id: Long) {
        viewModelScope.launch {
            saveChange { repository.delete(id) }
        }
    }

    private suspend fun saveChange(change: suspend () -> Unit): Boolean {
        return try {
            change()
            true
        } catch (error: CancellationException) {
            throw error
        } catch (error: android.database.SQLException) {
            android.util.Log.e("GeoAR", "Cannot change saved POIs", error)
            messagesFlow.emit(R.string.storage_error)
            false
        }
    }
}

