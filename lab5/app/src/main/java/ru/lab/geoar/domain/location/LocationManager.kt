package ru.lab.geoar.domain.location

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import ru.lab.geoar.AppConfig
import ru.lab.geoar.domain.model.NearbyPoi
import ru.lab.geoar.domain.model.Poi

data class GeoState(
    val reading: LocationReading = LocationReading(),
    val saved: List<Poi> = emptyList(),
    val nearby: List<NearbyPoi> = emptyList(),
    val closest: NearbyPoi? = null,
    val activePoi: Poi? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class LocationManager(
    scope: CoroutineScope,
    realProvider: LocationProvider,
    pois: Flow<List<Poi>>,
    private val elapsedNow: () -> Long,
) {
    private val provider = MutableStateFlow(realProvider)
    private val foreground = MutableStateFlow(false)
    private val tracker = ZoneTracker()
    private val stateFlow = MutableStateFlow(GeoState())
    private val eventFlow = MutableSharedFlow<ZoneEvent>(extraBufferCapacity = 8)
    val state = stateFlow.asStateFlow()
    val events = eventFlow.asSharedFlow()

    init {
        val readings = combine(provider, foreground) { source, visible -> source.takeIf { visible } }
            .flatMapLatest { source ->
                flow<Pair<LocationProvider?, LocationReading>> {
                    emit(source to LocationReading())
                    if (source != null) emitAll(source.readings().map { source to it })
                }
            }

        scope.launch {
            val clock = flow {
                while (true) {
                    emit(Unit)
                    delay(250)
                }
            }
            val checkedReadings = combine(readings, clock) { (source, reading), _ ->
                source to validate(reading)
            }.distinctUntilChanged()
            combine(pois, checkedReadings) { saved, sample -> saved to sample }.collect { (saved, sample) ->
                val (source, reading) = sample
                if (source !== provider.value.takeIf { foreground.value }) return@collect
                val fix = reading.fix.takeIf { reading.status == LocationStatus.AVAILABLE }
                val matches = fix?.let { distances(it.point, saved) }.orEmpty()
                val changes = tracker.update(matches, fix?.elapsedRealtimeMillis, saved)
                stateFlow.value = GeoState(
                    reading, saved, visiblePois(matches), matches.firstOrNull(), tracker.active,
                )
                changes.forEach { eventFlow.emit(it) }
            }
        }
    }

    fun setForeground(visible: Boolean) {
        foreground.value = visible
    }

    fun setProvider(source: LocationProvider) {
        if (provider.value === source) return
        stateFlow.value = GeoState(saved = state.value.saved)
        provider.value = source
    }

    fun currentFix(): LocationFix? {
        if (!foreground.value) return null
        val reading = validate(state.value.reading)
        return reading.fix.takeIf { reading.status == LocationStatus.AVAILABLE }
    }

    private fun validate(reading: LocationReading): LocationReading {
        if (reading.status != LocationStatus.AVAILABLE) return reading
        val fix = reading.fix ?: return LocationReading()
        val age = elapsedNow() - fix.elapsedRealtimeMillis
        return when {
            age !in 0..AppConfig.MAX_FIX_AGE_MILLIS -> reading.copy(status = LocationStatus.STALE)
            !fix.accuracyMeters.isFinite() || fix.accuracyMeters !in 0f..AppConfig.MAX_FIX_ACCURACY_METERS ->
                reading.copy(status = LocationStatus.INACCURATE)
            else -> reading
        }
    }
}
