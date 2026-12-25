package ru.mat0kz.waybill

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

val Driver.json: JSONObject get() = JSONObject()
    .put("name", name).put("vehicle", vehicle).put("plate", plate)

fun JSONObject.toDriver() = Driver(getString("name"), getString("vehicle"), getString("plate"))

private val Waypoint.json: JSONObject get() = JSONObject()
    .put("id", id.toString()).put("name", name).put("address", address)
    .put("lat", position.latitude).put("lon", position.longitude)
    .put("arrival", arrival?.toString()).put("departure", departure?.toString())
    .put("note", note)

val Waybill.json: JSONObject get() = JSONObject().apply {
    put("id", id.toString())
    put("number", number)
    put("title", title)
    put("date", date.toString())
    put("driver", driver.json)
    if (status != Status.DRAFT) put("status", status.name)
    if (color != Waybill.WHITE) put("color", color)
    put("archived", archived)
    put("start", start?.toString())
    put("end", end?.toString())
    put("startKm", startKm)
    put("endKm", endKm)
    put("fuelLiters", fuelLiters)
    put("note", note)
    put("points", JSONArray().apply { points.forEach { put(it.json) } })
}

private fun JSONObject.time(key: String) = if (isNull(key)) null else LocalTime.parse(getString(key))

private fun JSONObject.toPoint() = Waypoint(
    id = UUID.fromString(getString("id")),
    name = getString("name"),
    position = Coordinates(getDouble("lat"), getDouble("lon")),
    address = optString("address"),
    arrival = time("arrival"),
    departure = time("departure"),
    note = optString("note")
)

fun Waybill.Companion.parse(json: JSONObject): Waybill? = runCatching {
    with(json) {
        val array = getJSONArray("points")
        Waybill(
            id = UUID.fromString(getString("id")),
            number = getString("number"),
            title = getString("title"),
            date = LocalDate.parse(getString("date")),
            driver = getJSONObject("driver").toDriver(),
            status = Status.valueOf(optString("status", Status.DRAFT.name)),
            archived = optBoolean("archived"),
            color = optInt("color", WHITE),
            start = time("start"),
            end = time("end"),
            points = List(array.length()) { array.getJSONObject(it).toPoint() },
            startKm = if (isNull("startKm")) null else getInt("startKm"),
            endKm = if (isNull("endKm")) null else getInt("endKm"),
            fuelLiters = if (isNull("fuelLiters")) null else getDouble("fuelLiters"),
            note = optString("note")
        ).takeIf { it.validationError() == null }
    }
}.getOrNull()
