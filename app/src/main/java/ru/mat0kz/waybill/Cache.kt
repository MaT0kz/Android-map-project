package ru.mat0kz.waybill

import android.content.ContentResolver
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.UUID

interface Cache {
    suspend fun all(): List<Waybill>
    suspend fun replace(items: List<Waybill>)
    suspend fun get(id: UUID): Waybill?
    suspend fun put(item: Waybill)
    suspend fun remove(id: UUID)
}

class FileCache(private val storage: LoggedStorage) : Cache {
    private val lock = Mutex()

    private suspend fun <T> io(action: () -> T) = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                action()
            } catch (e: org.json.JSONException) {
                throw IOException("Не удалось прочитать файл рейсов", e)
            }
        }
    }

    override suspend fun all() = io { storage.load() }
    override suspend fun replace(items: List<Waybill>) = io { storage.save(items) }
    override suspend fun get(id: UUID) = io { storage.load().find { it.id == id } }
    override suspend fun put(item: Waybill) = io {
        storage.save(listOf(item) + storage.load().filterNot { it.id == item.id })
    }
    override suspend fun remove(id: UUID) = io { storage.save(storage.load().filterNot { it.id == id }) }
}

class ExportService(private val resolver: ContentResolver) {
    suspend fun write(uri: Uri, bill: Waybill) = withContext(Dispatchers.IO) {
        try {
            val stream = resolver.openOutputStream(uri, "wt") ?: throw IOException("Файл недоступен")
            stream.use { Excel.write(bill, it) }
        } catch (e: SecurityException) {
            throw IOException("Нет доступа к файлу", e)
        }
    }
}
