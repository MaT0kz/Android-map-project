package ru.mat0kz.waybill

import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber
import java.io.IOException
import java.util.UUID

data class Snapshot(val items: List<Waybill>, val driver: Driver)

class DemoNetwork {
    private var saves = 0

    suspend fun load() {
        Timber.d("GET objects")
        delay(150)
    }

    suspend fun send(bill: Waybill) {
        Timber.d("Save object %s", bill.id)
        delay(150)
        if (++saves % 3 == 0) throw IOException("Сбой сети. Изменения сохранены на устройстве")
    }

    suspend fun delete(id: UUID) {
        Timber.d("Delete object %s", id)
        delay(150)
    }
}

class SheetRepository(
    private val cache: Cache,
    private val preferences: SharedPreferences,
    private val network: DemoNetwork
) {
    private val lock = Mutex()
    private val data = MutableStateFlow<Snapshot?>(null)
    fun observe(): Flow<Snapshot> = data.filterNotNull()

    private suspend fun publish() {
        val driver = withContext(Dispatchers.IO) {
            preferences.getString("driver", null)?.let { JSONObject(it).toDriver() } ?: Driver()
        }
        data.value = Snapshot(cache.all(), driver)
    }

    suspend fun profile(driver: Driver) = lock.withLock {
        withContext(Dispatchers.IO) {
            if (!preferences.edit().putString("driver", driver.json.toString()).commit())
                throw IOException("Не удалось сохранить профиль")
        }
        publish()
    }

    suspend fun refresh() = lock.withLock {
        publish()
        network.load()
    }

    suspend fun save(bill: Waybill) = lock.withLock {
        cache.put(bill)
        publish()
        network.send(bill)
    }

    suspend fun delete(id: UUID) = lock.withLock {
        cache.remove(id)
        publish()
        network.delete(id)
    }
}
