package ru.lab.geoar.domain.location

import ru.lab.geoar.AppConfig
import ru.lab.geoar.domain.model.GeoPoint
import ru.lab.geoar.domain.model.NearbyPoi
import ru.lab.geoar.domain.model.Poi

sealed interface ZoneEvent {
    data class Entered(val poiId: Long, val contentId: String) : ZoneEvent
    data class Exited(val poiId: Long) : ZoneEvent
}

internal class ZoneTracker(
    private val confirmations: Int = AppConfig.ZONE_CONFIRMATIONS,
) {
    var active: Poi? = null
        private set
    private var candidateId: Long? = null
    private var candidateCount = 0
    private var lastMeasurement: Long? = null

    fun update(matches: List<NearbyPoi>, measurement: Long?, saved: List<Poi>): List<ZoneEvent> {
        val events = mutableListOf<ZoneEvent>()
        if (measurement == null || (active != null && saved.none { it.id == active?.id })) {
            transition(null, events)
            resetCandidate()
        }
        if (measurement == null) {
            lastMeasurement = null
            return events
        }

        val candidate = matches.firstOrNull { it.distanceMeters <= it.poi.radiusMeters }?.poi
        if (candidate?.id == active?.id) {
            resetCandidate()
        } else {
            if (candidate?.id != candidateId) {
                resetCandidate()
                candidateId = candidate?.id
            }
            if (measurement != lastMeasurement && ++candidateCount >= confirmations) {
                transition(candidate, events)
                resetCandidate()
            }
        }
        lastMeasurement = measurement
        return events
    }

    private fun resetCandidate() {
        candidateId = null
        candidateCount = 0
    }

    private fun transition(next: Poi?, events: MutableList<ZoneEvent>) {
        if (active?.id == next?.id) return
        active?.let { events.add(ZoneEvent.Exited(it.id)) }
        active = next
        next?.let { events.add(ZoneEvent.Entered(it.id, it.contentId)) }
    }
}

internal fun distances(point: GeoPoint, pois: List<Poi>): List<NearbyPoi> =
    pois.map { poi ->
        NearbyPoi(poi, Haversine.distance(
            point.latitude, point.longitude, poi.point.latitude, poi.point.longitude,
        ))
    }.sortedWith(compareBy<NearbyPoi> { it.distanceMeters }.thenBy { it.poi.id })

internal fun visiblePois(
    matches: List<NearbyPoi>,
    radiusMeters: Double = AppConfig.VISIBILITY_METERS,
    limit: Int = AppConfig.NEARBY_LIMIT,
): List<NearbyPoi> = matches.asSequence()
    .filter { it.distanceMeters <= radiusMeters }
    .take(limit)
    .toList()
