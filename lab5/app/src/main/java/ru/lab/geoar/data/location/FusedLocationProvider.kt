package ru.lab.geoar.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import ru.lab.geoar.AppConfig
import ru.lab.geoar.domain.location.LocationFix
import ru.lab.geoar.domain.location.LocationProvider
import ru.lab.geoar.domain.location.LocationReading
import ru.lab.geoar.domain.location.LocationStatus
import ru.lab.geoar.domain.model.GeoPoint
import java.util.concurrent.TimeUnit

class FusedLocationProvider(private val context: Context) : LocationProvider {
    private val fused = LocationServices.getFusedLocationProviderClient(context)
    private val systemLocation = context.getSystemService(LocationManager::class.java)

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun readings() = flow {
        while (true) {
            emit(availability())
            delay(500)
        }
    }.distinctUntilChanged().flatMapLatest { status ->
        if (status == LocationStatus.AVAILABLE) fixes() else flowOf(LocationReading(status))
    }

    private fun availability(): LocationStatus {
        if (!hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) &&
            !hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
        ) return LocationStatus.PERMISSION_REQUIRED

        val isEnabled = if (android.os.Build.VERSION.SDK_INT >= 28) {
            systemLocation.isLocationEnabled
        } else {
            systemLocation.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                systemLocation.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }
        return if (isEnabled) LocationStatus.AVAILABLE else LocationStatus.DISABLED
    }

    private fun hasPermission(permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun fixes() = callbackFlow {
        trySend(LocationReading())
        val request = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY, AppConfig.UPDATE_INTERVAL_MILLIS,
        ).setMaxUpdateAgeMillis(0).build()
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val location = result.lastLocation ?: return
                val status = availability()
                if (status == LocationStatus.AVAILABLE) {
                    trySend(LocationReading(status, location.toFix()))
                } else {
                    trySend(LocationReading(status))
                }
            }
        }
        try {
            fused.requestLocationUpdates(request, callback, Looper.getMainLooper())
                .addOnFailureListener { error ->
                    val status = if (error is SecurityException) {
                        LocationStatus.PERMISSION_REQUIRED
                    } else {
                        LocationStatus.UNAVAILABLE
                    }
                    trySend(LocationReading(status))
                }
        } catch (_: SecurityException) {
            trySend(LocationReading(LocationStatus.PERMISSION_REQUIRED))
        }
        awaitClose { fused.removeLocationUpdates(callback) }
    }
}

private fun Location.toFix() = LocationFix(
    GeoPoint(latitude, longitude),
    if (hasAccuracy()) accuracy else Float.POSITIVE_INFINITY,
    time,
    TimeUnit.NANOSECONDS.toMillis(elapsedRealtimeNanos),
)
