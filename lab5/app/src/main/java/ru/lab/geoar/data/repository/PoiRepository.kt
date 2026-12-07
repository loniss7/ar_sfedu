package ru.lab.geoar.data.repository

import kotlinx.coroutines.flow.map
import ru.lab.geoar.data.local.PoiDao
import ru.lab.geoar.data.local.PoiEntity
import ru.lab.geoar.domain.model.GeoPoint
import ru.lab.geoar.domain.model.Poi

class PoiRepository(private val dao: PoiDao) {
    val pois = dao.observeAll().map { rows -> rows.map(PoiEntity::toPoi) }

    suspend fun find(id: Long): Poi? = dao.find(id)?.toPoi()

    suspend fun add(poi: Poi): Long = dao.insert(PoiEntity(
        poi.id, poi.name, poi.point.latitude, poi.point.longitude,
        poi.radiusMeters, poi.contentId, poi.createdAt,
    ))

    suspend fun delete(id: Long) = dao.delete(id)
}

private fun PoiEntity.toPoi() = Poi(
    id, name, GeoPoint(latitude, longitude), radiusMeters, contentId, createdAt,
)
