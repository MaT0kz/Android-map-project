package ru.mat0kz.waybill

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.util.UUID

class ReducerTest {
    private val date = LocalDate.of(2026, 12, 25)
    private val driver = Driver("Иванов", "ГАЗ", "А001АА")

    @Test fun ignoresStaleResult() {
        val first = reduce(SheetState(), SheetAction.Loading(1))
        val second = reduce(first, SheetAction.Loading(2))
        val loaded = reduce(second, SheetAction.Loaded(2, emptyList(), driver))
        assertEquals(loaded, reduce(loaded, SheetAction.Loaded(1, emptyList(), Driver())))
        assertEquals(loaded, reduce(loaded, SheetAction.Failure(1, "Ошибка")))
    }

    @Test fun changesOnlyDraftUntilSaved() {
        val state = SheetState(driver = driver)
        val opened = reduce(state, SheetAction.Open(null, date, UUID.randomUUID()))
        val pos = Coordinates(56.82, 60.61)
        val selected = reduce(opened, SheetAction.Select(pos))
        val changed = reduce(selected, SheetAction.ApplyPoint(-1, UUID.randomUUID()))
        assertEquals(driver, changed.draft?.driver)
        assertEquals(pos, changed.draft?.points?.single()?.position)
        assertTrue(opened.draft?.points.orEmpty().isEmpty())
        assertTrue(changed.items.isEmpty())
    }
}
