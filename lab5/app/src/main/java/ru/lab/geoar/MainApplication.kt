package ru.lab.geoar

import android.app.Application
import androidx.room.Room
import ru.lab.geoar.data.repository.PoiRepository
import ru.lab.geoar.data.local.AppDatabase

class MainApplication : Application() {
    val repository by lazy {
        val database = Room.databaseBuilder(this, AppDatabase::class.java, "geo-ar.db").build()
        PoiRepository(database.poiDao())
    }
}
