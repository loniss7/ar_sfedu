package ru.lab.geoar.domain.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.lab.geoar.domain.model.GeoPoint
import ru.lab.geoar.domain.model.NearbyPoi
import ru.lab.geoar.domain.model.Poi

class ZoneTrackerTest {
    private val origin = GeoPoint(0.0, 0.0)
    private val home = poi(1, 0.0)
    private val second = poi(2, 20.0)

    @Test
    fun visiblePoisIncludeTheBoundaryAndExcludeDistantPois() {
        val matches = listOf(NearbyPoi(home, 100.0), NearbyPoi(second, 100.1))
        assertEquals(listOf(1L), visiblePois(matches).map { it.poi.id })
    }

    @Test
    fun distancesAreSortedFromNearestToFarthest() {
        val near = poi(2, 11.0)
        val far = poi(1, 80.0)
        assertEquals(listOf(2L, 1L), distances(origin, listOf(far, near)).map { it.poi.id })
    }

    @Test
    fun nearbyListContainsOnlyTheFiveClosestPois() {
        val saved = (7L downTo 1L).map { poi(it, it * 5.0) }
        assertEquals((1L..5L).toList(), visiblePois(distances(origin, saved)).map { it.poi.id })
    }

    @Test
    fun entryRequiresTwoDistinctMeasurementsAndIncludesTheBoundary() {
        val tracker = ZoneTracker()
        val saved = listOf(home)
        val boundary = listOf(NearbyPoi(home, home.radiusMeters))

        assertTrue(tracker.update(boundary, 1L, saved).isEmpty())
        assertNull(tracker.active)
        assertTrue(tracker.update(boundary, 1L, saved).isEmpty())
        assertEquals(listOf(ZoneEvent.Entered(home.id, home.contentId)), tracker.update(boundary, 2L, saved))
        assertEquals(home, tracker.active)
    }

    @Test
    fun exitRequiresConfirmation() {
        val tracker = ZoneTracker()
        val saved = listOf(home)
        enter(tracker, saved)
        val outside = distances(point(80.0), saved)

        assertTrue(tracker.update(outside, 3L, saved).isEmpty())
        assertEquals(home, tracker.active)
        assertEquals(listOf(ZoneEvent.Exited(home.id)), tracker.update(outside, 4L, saved))
        assertNull(tracker.active)
    }

    @Test
    fun repeatedMeasurementsInTheSameZoneDoNotEmitEntryEvents() {
        val tracker = ZoneTracker()
        val saved = listOf(home)
        enter(tracker, saved)

        assertTrue(tracker.update(distances(point(2.0), saved), 3L, saved).isEmpty())
        assertTrue(tracker.update(distances(point(4.0), saved), 4L, saved).isEmpty())
    }

    @Test
    fun overlappingZonesChooseTheNearestAndEmitExitBeforeEntryWhenItChanges() {
        val tracker = ZoneTracker()
        val saved = listOf(second, home)
        enter(tracker, saved)
        assertEquals(home, tracker.active)
        val closerToSecond = distances(point(17.0), saved)

        assertTrue(tracker.update(closerToSecond, 3L, saved).isEmpty())
        assertEquals(
            listOf(ZoneEvent.Exited(home.id), ZoneEvent.Entered(second.id, second.contentId)),
            tracker.update(closerToSecond, 4L, saved),
        )
        assertEquals(second, tracker.active)
    }

    @Test
    fun activeZoneCanBeBeyondTheFiveDisplayedPois() {
        val tracker = ZoneTracker()
        val smallZones = (1L..5L).map { poi(it, it + 1.0, radius = 1.0) }
        val zone = poi(6, 20.0)
        val saved = smallZones + zone
        val matches = distances(origin, saved)

        assertTrue(visiblePois(matches).none { it.poi.id == zone.id })
        enter(tracker, saved)
        assertEquals(zone, tracker.active)
    }

    @Test
    fun losingTheFixInvalidatesTheActiveZoneImmediately() {
        val tracker = ZoneTracker()
        val saved = listOf(home)
        enter(tracker, saved)

        assertEquals(listOf(ZoneEvent.Exited(home.id)), tracker.update(emptyList(), null, saved))
        assertNull(tracker.active)
        assertTrue(tracker.update(emptyList(), null, saved).isEmpty())
    }

    @Test
    fun deletingTheActivePoiInvalidatesItsZoneWithoutWaitingForAnotherFix() {
        val tracker = ZoneTracker()
        enter(tracker, listOf(home))

        assertEquals(listOf(ZoneEvent.Exited(home.id)), tracker.update(emptyList(), 2L, emptyList()))
        assertNull(tracker.active)
    }

    @Test
    fun aSingleBoundaryOutlierDoesNotCloseTheZone() {
        val tracker = ZoneTracker()
        val saved = listOf(home)
        enter(tracker, saved)

        assertTrue(tracker.update(distances(point(31.0), saved), 3L, saved).isEmpty())
        assertTrue(tracker.update(distances(point(29.0), saved), 4L, saved).isEmpty())
        assertTrue(tracker.update(distances(point(31.0), saved), 5L, saved).isEmpty())
        assertEquals(home, tracker.active)
    }

    private fun enter(tracker: ZoneTracker, saved: List<Poi>) {
        val matches = distances(origin, saved)
        tracker.update(matches, 1L, saved)
        tracker.update(matches, 2L, saved)
    }

    private fun poi(id: Long, metersEast: Double, radius: Double = 30.0) =
        Poi(id, "POI $id", point(metersEast), radius, "cube", 0L)

    private fun point(metersEast: Double) = GeoPoint(0.0, Math.toDegrees(metersEast / 6_371_000.0))
}
