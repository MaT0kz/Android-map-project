package ru.mat0kz.waybill

import androidx.test.platform.app.InstrumentationRegistry
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Assume.assumeNotNull
import org.junit.Test
import java.time.LocalDate

class UsbSyncTest {
    @Test fun roundTripOnTemporaryServer() {
        val key = InstrumentationRegistry.getArguments().getString("testServerKey")
        assumeNotNull(key)
        val api = SyncApi("http://127.0.0.1:18708/todo/", "test-device", OkHttpClient())
        val sheet = Waybill("USB", "Екатеринбург", LocalDate.of(2026, 12, 25), Driver())
        val edited = sheet.copy(title = "Рейс 2")
        fun sync(vararg changes: Change) = api.synchronize(requireNotNull(key), changes.toList())
        assertTrue(sync().isEmpty())
        assertEquals(listOf(sheet), sync(Change(sheet.id, sheet, 101)))
        assertEquals(listOf(sheet), sync())
        assertEquals(listOf(edited), sync(Change(sheet.id, edited, 102)))
        assertTrue(sync(Change(sheet.id, null, 103)).isEmpty())
        assertTrue(sync().isEmpty())
    }
}
