package ru.mat0kz.waybill

import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.util.UUID

class FileStorage(private val file: File) {
    private val records = linkedMapOf<UUID, Waybill>()
    val items: List<Waybill> get() = records.values.toList()

    fun put(item: Waybill) {
        records[item.id] = item.copy(points = item.points.toList())
    }

    fun remove(id: UUID) = records.remove(id)

    fun save() {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(JSONArray().apply { items.forEach { put(it.json) } }.toString())
        if (!tmp.renameTo(file)) throw IOException("Не удалось сохранить список рейсов")
    }

    fun load() {
        val array = if (file.exists()) JSONArray(file.readText()) else JSONArray()
        records.clear()
        for (index in 0 until array.length()) {
            array.optJSONObject(index)?.let { Waybill.parse(it) }?.let(::put)
        }
    }
}
