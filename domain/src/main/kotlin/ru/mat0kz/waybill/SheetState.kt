package ru.mat0kz.waybill

import java.time.LocalDate
import java.util.UUID

// Экран отправляет действия. Сервис возвращает снимки списка и профиля.
// Обработчик не читает диск и не зависит от Android.
data class SheetState(
    val items: List<Waybill> = emptyList(),
    val driver: Driver = Driver(),
    val draft: Waybill? = null,
    val selected: Coordinates? = null,
    val request: Long = 0,
    val loading: Boolean = true,
    val error: String? = null
)

sealed interface SheetAction {
    data class Loading(val request: Long) : SheetAction
    data class Loaded(val request: Long, val items: List<Waybill>, val driver: Driver) : SheetAction
    data class Failure(val request: Long, val message: String) : SheetAction
    data class Open(val id: UUID?, val today: LocalDate, val newId: UUID) : SheetAction
    data class Edit(val draft: Waybill) : SheetAction
    data class Select(val position: Coordinates?) : SheetAction
    data class ApplyPoint(val index: Int, val newId: UUID) : SheetAction
    data object ClearError : SheetAction
}

fun reduce(state: SheetState, action: SheetAction): SheetState = when (action) {
    is SheetAction.Loading -> state.copy(request = action.request, loading = true)
    is SheetAction.Loaded -> if (state.request != action.request) state else state.copy(
        items = action.items, driver = action.driver, loading = false, error = null
    )
    is SheetAction.Failure -> if (state.request != action.request) state else state.copy(
        error = action.message, loading = false
    )
    is SheetAction.Open -> {
        val next = (state.items.mapNotNull { it.number.toLongOrNull() }.maxOrNull() ?: 0L) + 1
        val draft = if (action.id == null) Waybill(next.toString(), "", action.today, state.driver, action.newId)
            else state.items.find { it.id == action.id }
        state.copy(draft = draft, selected = null)
    }
    is SheetAction.Edit -> state.copy(draft = action.draft)
    is SheetAction.Select -> state.copy(selected = action.position)
    is SheetAction.ApplyPoint -> {
        val item = state.draft
        val pos = state.selected
        if (item == null || pos == null) state else {
            val points = item.points.toMutableList()
            val index = action.index
            if (index in points.indices) points[index] = points[index].copy(position = pos)
            else if (index == -1) points.add(Waypoint("Точка ${points.size + 1}", pos, action.newId))
            state.copy(draft = item.copy(points = points))
        }
    }
    SheetAction.ClearError -> state.copy(error = null)
}
