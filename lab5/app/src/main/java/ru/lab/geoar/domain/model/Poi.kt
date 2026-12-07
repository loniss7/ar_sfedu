package ru.lab.geoar.domain.model

data class GeoPoint(val latitude: Double, val longitude: Double)

data class Poi(
    val id: Long = 0,
    val name: String,
    val point: GeoPoint,
    val radiusMeters: Double,
    val contentId: String,
    val createdAt: Long,
)

data class NearbyPoi(val poi: Poi, val distanceMeters: Double)
