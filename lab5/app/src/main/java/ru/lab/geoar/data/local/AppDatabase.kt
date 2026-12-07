package ru.lab.geoar.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "pois")
data class PoiEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Double,
    val contentId: String,
    val createdAt: Long,
)

@Dao
interface PoiDao {
    @Insert
    suspend fun insert(poi: PoiEntity): Long

    @Query("SELECT * FROM pois ORDER BY id")
    fun observeAll(): Flow<List<PoiEntity>>

    @Query("SELECT * FROM pois WHERE id = :id")
    suspend fun find(id: Long): PoiEntity?

    @Query("DELETE FROM pois WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(entities = [PoiEntity::class], version = 1)
abstract class AppDatabase : RoomDatabase() {
    abstract fun poiDao(): PoiDao
}
