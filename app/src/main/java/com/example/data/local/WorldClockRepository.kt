package com.example.data.local

import kotlinx.coroutines.flow.Flow

/**
 * Repository abstracting Room WorldClockDao for offline-first World Clock management.
 * Handles adding time zones from the interactive map, removing zones, custom user labels,
 * and atomic reordering without blocking the main thread.
 */
class WorldClockRepository(
    private val worldClockDao: WorldClockDao
) {
    val pinnedClocksFlow: Flow<List<WorldClockEntity>> = worldClockDao.observePinnedClocks()
    val pinnedClockCountFlow: Flow<Int> = worldClockDao.observePinnedClockCount()

    suspend fun addOrPinTimeZone(
        country: CountryInfo,
        customLabel: String = ""
    ): WorldClockEntity {
        val existing = worldClockDao.getClockByZoneId(country.zoneId)
        val currentCount = worldClockDao.getPinnedClocksSync().size
        val entity = WorldClockEntity(
            zoneId = country.zoneId,
            countryCode = country.code,
            countryName = country.name,
            cityName = country.capitalCity,
            latitude = country.latitude,
            longitude = country.longitude,
            pinned = true,
            displayOrder = existing?.displayOrder ?: currentCount,
            customLabel = customLabel.trim().ifBlank { existing?.customLabel.orEmpty() }.take(32),
            addedAtMillis = existing?.addedAtMillis?.takeIf { it > 0L } ?: System.currentTimeMillis()
        )
        worldClockDao.upsertClock(entity)
        return entity
    }

    suspend fun removeTimeZone(zoneId: String) {
        worldClockDao.deleteClock(zoneId)
        val remaining = worldClockDao.getPinnedClocksSync()
        worldClockDao.reorderClocks(remaining.map { it.zoneId })
    }

    suspend fun updateCustomLabel(zoneId: String, label: String) {
        worldClockDao.updateCustomLabel(zoneId, label.trim().take(32))
    }

    suspend fun moveClock(zoneId: String, moveUp: Boolean) {
        val current = worldClockDao.getPinnedClocksSync().toMutableList()
        val index = current.indexOfFirst { it.zoneId == zoneId }
        if (index == -1) return
        val targetIndex = if (moveUp) index - 1 else index + 1
        if (targetIndex !in current.indices) return
        val item = current.removeAt(index)
        current.add(targetIndex, item)
        worldClockDao.reorderClocks(current.map { it.zoneId })
    }

    suspend fun seedDefaultsIfEmpty(defaultCountryCodes: List<String> = listOf("US", "GB", "JP", "IN", "AU")) {
        if (worldClockDao.getPinnedClocksSync().isNotEmpty()) return
        val now = System.currentTimeMillis()
        val defaults = defaultCountryCodes.mapIndexed { idx, code ->
            val info = CountryCatalog.byCode(code)
            WorldClockEntity(
                zoneId = info.zoneId,
                countryCode = info.code,
                countryName = info.name,
                cityName = info.capitalCity,
                latitude = info.latitude,
                longitude = info.longitude,
                pinned = true,
                displayOrder = idx,
                customLabel = if (idx == 0) "Primary" else "",
                addedAtMillis = now + idx
            )
        }
        worldClockDao.upsertClocks(defaults)
    }
}
