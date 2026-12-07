package ru.lab.geoar.domain.location

import kotlinx.coroutines.flow.Flow
import ru.lab.geoar.domain.model.GeoPoint

interface LocationProvider {
    fun readings(): Flow<LocationReading>
}

data class LocationFix(
    val point: GeoPoint,
    val accuracyMeters: Float,
    val timeMillis: Long,
    val elapsedRealtimeMillis: Long,
)

enum class LocationStatus {
    WAITING, AVAILABLE, PERMISSION_REQUIRED, DISABLED, STALE, INACCURATE, UNAVAILABLE,
}

data class LocationReading(
    val status: LocationStatus = LocationStatus.WAITING,
    val fix: LocationFix? = null,
)
