package ru.lab.geoar.domain.location

import org.junit.Assert.assertEquals
import org.junit.Test

class HaversineTest {
    @Test
    fun identicalCoordinatesHaveZeroDistance() {
        assertEquals(0.0, Haversine.distance(55.7558, 37.6176, 55.7558, 37.6176), 0.0)
    }

    @Test
    fun knownArcOnEquatorHasExpectedLengthInMeters() {
        assertEquals(111_194.93, Haversine.distance(0.0, 0.0, 0.0, 1.0), 0.01)
    }

    @Test
    fun distanceIsSymmetric() {
        val outward = Haversine.distance(55.7558, 37.6176, 59.9386, 30.3141)
        val returnTrip = Haversine.distance(59.9386, 30.3141, 55.7558, 37.6176)
        assertEquals(outward, returnTrip, 0.000001)
    }
}
