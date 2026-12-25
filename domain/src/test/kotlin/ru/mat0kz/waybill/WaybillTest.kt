package ru.mat0kz.waybill

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

class WaybillTest {
    private fun stop(from: String, to: String) = Waypoint(
        "Склад", Coordinates(56.84, 60.60),
        arrival = LocalTime.parse(from), departure = LocalTime.parse(to)
    )
    private val draft = Waybill("7", "Центр", LocalDate.of(2026, 12, 25), Driver("Иванов", "ГАЗ", "А001АА"))
    private val trip = draft.copy(
        start = LocalTime.of(8, 0), end = LocalTime.NOON, status = Status.FINISHED,
        points = listOf(stop("09:00", "09:25"), stop("10:10", "10:45"))
    )

    @Test fun idleIncludesOnlyStops() {
        assertEquals(Totals(240, 60), trip.totals())
        assertEquals(180L, trip.totals()?.driving)
        val stops = listOf(stop("08:00", "08:00"), stop("08:00", "12:00"))
        assertEquals(0L, trip.copy(points = stops).totals()?.driving)
    }

    @Test fun rejectsImpossibleTrips() {
        listOf(
            trip.copy(end = LocalTime.MIDNIGHT),
            trip.copy(points = listOf(stop("09:00", "10:00"), stop("09:30", "11:00"))),
            trip.copy(points = listOf(stop("09:30", "09:00"))),
            trip.copy(points = listOf(stop("11:30", "12:01"))),
            trip.copy(points = listOf(stop("07:59", "08:10"))),
            trip.copy(points = emptyList())
        ).forEach {
            assertNotNull(it.validationError())
            assertNull(it.totals())
        }
    }

    @Test fun unfinishedStopAllowedInDraft() {
        val item = trip.copy(points = listOf(trip.points.first().copy(departure = null)))
        assertNull(item.totals())
        assertNotNull(item.validationError())
        assertNull(item.copy(status = Status.DRAFT).validationError())
    }

    @Test fun jsonRoundTrip() {
        assertFalse(draft.json.has("status"))
        assertFalse(draft.json.has("color"))
        listOf(draft, trip.copy(color = 77, archived = true, fuelLiters = 5.2, endKm = 136))
            .forEach { assertEquals(it, Waybill.parse(JSONObject(it.json.toString()))) }
        assertNull(Waybill.parse(JSONObject()))
        assertNull(Waybill.parse(trip.json.put("date", "broken")))
        assertNull(Waybill.parse(trip.json.put("title", "")))
    }

    @Test fun storageReplacesByIdAndSkipsBrokenRows() {
        val file = Files.createTempDirectory("sheets").resolve("list.json").toFile()
        val storage = FileStorage(file)
        storage.load()
        assertTrue(storage.items.isEmpty())
        storage.put(draft)
        storage.put(trip)
        storage.remove(UUID.randomUUID())
        storage.save()
        val restored = FileStorage(file)
        restored.load()
        assertEquals(listOf(trip), restored.items)
        file.writeText("[{},${trip.json},null]")
        restored.load()
        assertEquals(listOf(trip), restored.items)
        restored.remove(trip.id)
        assertTrue(restored.items.isEmpty())
        file.delete()
        file.parentFile.delete()
    }
}
