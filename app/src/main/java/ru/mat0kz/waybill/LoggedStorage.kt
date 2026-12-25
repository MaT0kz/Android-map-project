package ru.mat0kz.waybill

import timber.log.Timber

class LoggedStorage(private val storage: FileStorage) {
    fun load(): List<Waybill> {
        Timber.d("Reading waybills")
        storage.load()
        Timber.i("Loaded %d waybills", storage.items.size)
        return storage.items
    }

    fun save(items: List<Waybill> = storage.items) {
        Timber.d("Saving %d waybills", items.size)
        storage.items.forEach { storage.remove(it.id) }
        items.forEach(storage::put)
        storage.save()
        Timber.i("Saved %d waybills", items.size)
    }
}
