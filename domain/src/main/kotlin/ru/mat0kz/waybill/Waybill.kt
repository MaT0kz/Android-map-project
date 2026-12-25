package ru.mat0kz.waybill

import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.UUID

enum class Status { DRAFT, ACTIVE, FINISHED }

data class Driver(val name: String = "", val vehicle: String = "", val plate: String = "") {
    val complete get() = listOf(name, vehicle, plate).all { it.isNotBlank() }
}

data class Coordinates(val latitude: Double, val longitude: Double) {
    init {
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0)
    }
}

data class Waypoint(
    val name: String,
    val position: Coordinates,
    val id: UUID = UUID.randomUUID(),
    val address: String = "",
    val arrival: LocalTime? = null,
    val departure: LocalTime? = null,
    val note: String = ""
) {
    val visited get() = arrival != null
    val idleMinutes get() = if (arrival != null && departure != null)
        ChronoUnit.MINUTES.between(arrival, departure) else null
}

data class Totals(val duration: Long, val idle: Long) {
    val driving get() = duration - idle
}

data class Waybill(
    val number: String,
    val title: String,
    val date: LocalDate,
    val driver: Driver,
    val id: UUID = UUID.randomUUID(),
    val status: Status = Status.DRAFT,
    val archived: Boolean = false,
    val color: Int = WHITE,
    val start: LocalTime? = null,
    val end: LocalTime? = null,
    val points: List<Waypoint> = emptyList(),
    val startKm: Int? = null,
    val endKm: Int? = null,
    val fuelLiters: Double? = null,
    val note: String = ""
) {
    companion object { const val WHITE = -1 }

    /** Проверяем по порядку маршрута, не сортируя отметки задним числом. */
    fun timeError(complete: Boolean): String? {
        if (complete && (start == null || end == null)) return "Укажите начало и конец рейса"
        if (start != null && end != null && end <= start) return "Рейс должен завершиться позже начала в тот же день"
        var previous = start ?: LocalTime.MIN
        for ((i, point) in points.withIndex()) {
            val label = "Точка №${i + 1}"
            val arrival = point.arrival
            val departure = point.departure
            if (arrival == null && (departure != null || complete)) return "$label — укажите прибытие"
            if (departure == null && complete) return "$label — укажите убытие"
            if (arrival == null) continue
            if (arrival < previous) return "$label — прибытие раньше начала рейса или предыдущей отметки"
            if (departure != null && departure < arrival) return "$label — убытие раньше прибытия"
            previous = departure ?: arrival
            if (end != null && previous > end) return "$label — время за пределами рейса"
        }
        return null
    }

    fun validationError(): String? {
        val finished = status == Status.FINISHED
        return when {
            number.isBlank() || title.isBlank() -> "Введите номер и название маршрута"
            status != Status.DRAFT && !driver.complete -> "Заполните данные водителя и автомобиля"
            status != Status.DRAFT && start == null -> "Укажите время выезда"
            finished && points.isEmpty() -> "Добавьте хотя бы одну точку"
            points.any { it.name.isBlank() } -> "Укажите название каждой точки"
            points.distinctBy { it.id }.size != points.size -> "Точка добавлена дважды"
            (startKm ?: 0) < 0 || (endKm ?: 0) < 0 -> "Пробег не может быть отрицательным"
            startKm != null && endKm != null && endKm < startKm -> "Конечный пробег меньше начального"
            fuelLiters != null && (!fuelLiters.isFinite() || fuelLiters < 0) -> "Проверьте расход топлива"
            else -> timeError(finished)
        }
    }

    fun totals(): Totals? {
        if (points.isEmpty() || timeError(true) != null) return null
        return Totals(ChronoUnit.MINUTES.between(start, end), points.sumOf { it.idleMinutes ?: 0 })
    }
}
