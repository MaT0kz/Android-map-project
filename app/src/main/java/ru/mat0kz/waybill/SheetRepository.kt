package ru.mat0kz.waybill

import android.content.SharedPreferences
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

data class Snapshot(val items: List<Waybill>, val driver: Driver)
data class SyncStatus(val connected: Boolean = false, val pending: Int = 0, val busy: Boolean = false)

class SheetRepository(
    private val cache: Cache,
    private val legacy: Cache,
    private val preferences: SharedPreferences,
    private val network: SyncApi,
    private val scope: CoroutineScope,
    private val token: () -> String = { "" }
) {
    private val lock = Mutex()
    private val networkLock = Mutex()
    private val data = MutableStateFlow<Snapshot?>(null)
    private val mutableStatus = MutableStateFlow(SyncStatus())
    val status = mutableStatus.asStateFlow()
    val errors = MutableSharedFlow<String>(extraBufferCapacity = 1)
    private var running: Job? = null
    fun observe(): Flow<Snapshot> = data.filterNotNull()

    private fun pending(): List<Change> {
        val array = JSONArray(preferences.getString("changes", "[]"))
        return List(array.length()) { Change.read(array.getJSONObject(it)) }
    }

    private fun remember(changes: List<Change>) {
        val json = JSONArray()
        changes.forEach { json.put(it.json) }
        if (!preferences.edit().putString("changes", json.toString()).commit())
            throw IOException("Не удалось записать изменения")
    }

    private suspend fun publish() {
        val driver = preferences.getString("driver", null)?.let { JSONObject(it).toDriver() } ?: Driver()
        data.value = Snapshot(cache.all(), driver)
        mutableStatus.value = SyncStatus(token().isNotBlank(), pending().size)
    }

    private suspend fun local(block: suspend () -> Unit) = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                block()
            } catch (e: JSONException) {
                throw IOException("Ошибка формата данных", e)
            } catch (e: android.database.sqlite.SQLiteException) {
                throw IOException("Не удалось открыть или изменить локальную базу", e)
            }
        }
    }

    suspend fun profile(driver: Driver) = local {
        if (!preferences.edit().putString("driver", driver.json.toString()).commit())
            throw IOException("Не удалось сохранить профиль")
        publish()
    }

    suspend fun refresh() {
        local {
            if (!preferences.getBoolean("imported", false)) {
                if (cache.all().isEmpty()) {
                    val previous = legacy.all()
                    if (previous.isNotEmpty()) cache.replace(previous)
                }
                if (!preferences.edit().putBoolean("imported", true).commit())
                    throw IOException("Не удалось завершить перенос в базу")
            }
            val list = cache.all()
            if (!preferences.getBoolean("localServerInitialized", false)) {
                // Переносим и те рейсы, которые уже были отправлены на прежний сервер.
                val queued = pending()
                val ids = queued.mapTo(mutableSetOf()) { it.id }
                val now = System.currentTimeMillis() / 1000
                remember(queued + list.filterNot { it.id in ids }.map { Change(it.id, it, now) })
                if (!preferences.edit().remove("token").putBoolean("localServerInitialized", true).commit())
                    throw IOException("Не удалось обновить настройки синхронизации")
            }
            // Восстановление после прерывания между записью очереди и кэша.
            val queue = pending()
            if (queue.isNotEmpty()) {
                val rows = list.associateBy { it.id }.toMutableMap()
                queue.forEach { if (it.item == null) rows.remove(it.id) else rows[it.id] = it.item }
                cache.replace(rows.values.toList())
            }
            publish()
        }
        schedule()
    }

    suspend fun save(bill: Waybill) = change(bill.id, bill)
    suspend fun delete(id: UUID) = change(id, null)

    private suspend fun change(id: UUID, item: Waybill?) {
        local {
            val changes = pending()
            val seconds = maxOf(System.currentTimeMillis() / 1000, preferences.getLong("clock", 0) + 1)
            remember(changes + Change(id, item, seconds))
            preferences.edit().putLong("clock", seconds).apply()
            if (item == null) cache.remove(id) else cache.put(item)
            publish()
        }
        schedule()
    }

    @Synchronized
    private fun schedule() {
        running?.cancel()
        mutableStatus.update { it.copy(busy = false) }
        running = scope.launch(Dispatchers.IO) {
            var wait = 5000L
            while (isActive) {
                try {
                    val (key, changes) = lock.withLock { token() to pending() }
                    if (key.isBlank()) return@launch
                    mutableStatus.update { it.copy(busy = true) }
                    val result = networkLock.withLock { network.synchronize(key, changes) }
                    ensureActive()
                    lock.withLock {
                        // Новые локальные изменения получат свою синхронизацию.
                        if (key != token() || changes != pending()) return@launch
                        cache.replace(result)
                        remember(emptyList())
                        publish()
                    }
                    return@launch
                } catch (_: AccessDenied) {
                    errors.emit("Перезапустите сервер с подключённым телефоном")
                    return@launch
                } catch (_: JSONException) {
                    errors.emit("Неверный ответ сервера. Локальные данные сохранены")
                    return@launch
                } catch (_: android.database.sqlite.SQLiteException) {
                    errors.emit("Ошибка записи. Изменения остались в очереди")
                    return@launch
                } catch (_: IOException) {
                    if (wait == 5000L) errors.emit("Сервер недоступен. Повторим синхронизацию позже")
                } finally {
                    if (isActive) mutableStatus.update { it.copy(busy = false) }
                }
                delay(wait)
                wait = (wait * 2).coerceAtMost(300000L)
            }
        }
    }
}
