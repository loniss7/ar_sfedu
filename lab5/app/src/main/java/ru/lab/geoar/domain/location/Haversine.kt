package ru.lab.geoar.domain.location

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object Haversine {
    private const val EARTH_RADIUS_METERS = 6_371_000.0

    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val deltaLatitude = Math.toRadians(lat2 - lat1)
        val deltaLongitude = Math.toRadians(lon2 - lon1)
        val latitudeHalfSine = sin(deltaLatitude / 2)
        val longitudeHalfSine = sin(deltaLongitude / 2)
        val a = (latitudeHalfSine * latitudeHalfSine +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            longitudeHalfSine * longitudeHalfSine).coerceIn(0.0, 1.0)
        return EARTH_RADIUS_METERS * 2 * atan2(sqrt(a), sqrt(1 - a))
    }
}
