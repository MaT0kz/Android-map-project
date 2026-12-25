package ru.mat0kz.waybill

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

data class Change(val id: UUID, val item: Waybill?, val seconds: Long) {
    val json: JSONObject get() = JSONObject().put("id", id.toString()).put("time", seconds)
        .put("item", item?.json)

    companion object {
        fun read(row: JSONObject): Change {
            val item = if (row.isNull("item")) null else Waybill.parse(row.getJSONObject("item"))
                ?: throw IOException("Не удалось прочитать изменение рейса")
            return Change(UUID.fromString(row.getString("id")), item, row.getLong("time"))
        }
    }
}

class AccessDenied : IOException("Проверьте токен в профиле")
private class RevisionConflict : IOException()

/** Вызовы сериализованы репозиторием. При смене ревизии повторяем слияние со свежим списком. */
class SyncApi(
    private val baseUrl: String,
    private val device: String,
    private val http: OkHttpClient
) {
    fun synchronize(token: String, pending: List<Change>): List<Waybill> {
        val client = http.newBuilder().addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("Authorization", "Bearer $token").build())
        }.build()
        repeat(3) {
            val snapshot = call(client, Request.Builder().url(baseUrl + "objects").build())
            val rows = snapshot.getJSONArray("objects")
            if (pending.isEmpty()) return readSheets(rows)
            val all = linkedMapOf<String, JSONObject>()
            for (i in 0 until rows.length()) {
                val entry = rows.getJSONObject(i)
                all[entry.getString("id")] = entry
            }
            // PATCH удаляет отсутствующие объекты. Начинаем с полного ответа GET,
            // включая неизвестные типы объектов, и применяем только явные правки.
            pending.forEach { change ->
                val key = change.id.toString()
                val previous = all[key]
                if (previous != null && !isSheet(previous)) throw IOException("Конфликт идентификаторов")
                if (change.item == null) {
                    all.remove(key)
                } else {
                    val payload = change.item.json.put("kind", "waybill")
                    all[key] = JSONObject().put("id", key).put("payload", payload)
                        .put("created_at", previous?.getLong("created_at") ?: change.seconds)
                        .put("changed_at", change.seconds).put("last_updated_by", device)
                }
            }
            val objects = JSONArray()
            all.values.forEach { objects.put(it) }
            val body = JSONObject().put("objects", objects).toString()
                .toRequestBody("application/json".toMediaType())
            val request = Request.Builder().url(baseUrl + "objects")
                .header("X-Last-Known-Revision", snapshot.getLong("revision").toString())
                .patch(body).build()
            try {
                val results = call(client, request).getJSONArray("results")
                val merged = JSONArray()
                for (i in 0 until results.length()) {
                    val row = results.getJSONObject(i)
                    if (row.getString("action") != "removed" && !row.isNull("object")) {
                        merged.put(row.getJSONObject("object"))
                    }
                }
                return readSheets(merged)
            } catch (_: RevisionConflict) {
                // На следующей итерации получим актуальную ревизию.
            }
        }
        throw IOException("Данные изменились на сервере. Повторите синхронизацию")
    }

    private fun isSheet(row: JSONObject) = row.optJSONObject("payload")?.optString("kind") == "waybill"

    private fun readSheets(rows: JSONArray): List<Waybill> = buildList {
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            if (!isSheet(row)) continue
            val bill = Waybill.parse(row.getJSONObject("payload"))
            if (bill == null || bill.id.toString() != row.getString("id"))
                throw IOException("Некорректный лист на сервере")
            add(bill)
        }
    }

    private fun call(client: OkHttpClient, request: Request): JSONObject {
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (response.code == 401) throw AccessDenied()
            if (response.code == 400 && "unsynchronizedData" in text) throw RevisionConflict()
            if (!response.isSuccessful) throw IOException("Ошибка сервера ${response.code}")
            return JSONObject(text)
        }
    }
}
