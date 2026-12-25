package ru.mat0kz.waybill

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

class DatabaseTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    @get:Rule val helper = MigrationTestHelper(instrumentation, RouteDatabase::class.java)

    @Test fun preservesStopsAndConvertsStatus() {
        val name = "test-migration-${UUID.randomUUID()}"
        val id = UUID.randomUUID()
        val point = UUID.randomUUID()
        helper.createDatabase(name, 1).use { db ->
            db.execSQL("""INSERT INTO sheets
                (id,number,title,date,driver,vehicle,plate,status,archived,color,note)
                VALUES ('$id','7','Склад','2026-12-25','Иван','Газель','А001АА','ACTIVE',0,-1,'')""")
            db.execSQL("""INSERT INTO points (id,sheetId,position,name,lat,lon,address,note)
                VALUES ('$point','$id',0,'Центр',56.83,60.61,'','')""")
        }
        helper.runMigrationsAndValidate(name, 2, true, migrateStatus).use { db ->
            db.query("SELECT status, points.id FROM sheets JOIN points ON sheets.id = points.sheetId").use {
                assertTrue(it.moveToFirst())
                assertEquals(1, it.getInt(0))
                assertEquals(point.toString(), it.getString(1))
            }
        }
        context.deleteDatabase(name)
    }

    @Test fun savesEditsAndDeletesWithPoints() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, RouteDatabase::class.java).build()
        try {
            val cache = RoomCache(db.sheets())
            val sheet = Waybill("5", "Вокзал", LocalDate.of(2026, 12, 25), Driver(),
                points = listOf(Waypoint("Вокзал", Coordinates(56.85, 60.61), arrival = LocalTime.NOON),
                    Waypoint("Парк", Coordinates(56.84, 60.60))))
            cache.put(sheet)
            assertEquals(sheet, cache.get(sheet.id))
            val updated = sheet.copy(points = sheet.points.reversed(), title = "Парк")
            cache.put(updated)
            assertEquals(listOf(updated), cache.all())
            cache.replace(listOf(sheet))
            assertEquals(sheet, cache.get(sheet.id))
            cache.remove(sheet.id)
            assertTrue(cache.all().isEmpty())
            db.openHelper.readableDatabase.query("SELECT count(*) FROM points").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
        } finally {
            db.close()
        }
    }

    @Test fun importsFileAndRestoresOfflineEditsAfterRestart() = runBlocking {
        val key = "test-routes-${UUID.randomUUID()}"
        val file = File(context.cacheDir, "$key.json")
        val profile = context.getSharedPreferences(key, 0)
        val cache = FileCache(LoggedStorage(FileStorage(file)))
        val driver = Driver("Тест", "ГАЗ", "А001АА")
        val sheet = Waybill("8", "Парк", LocalDate.of(2026, 12, 25), driver)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val api = SyncApi("https://example.invalid/", "test", OkHttpClient())
        suspend fun reopen(check: suspend (SheetRepository) -> Unit) {
            val db = Room.databaseBuilder(context, RouteDatabase::class.java, key).build()
            try {
                val repo = SheetRepository(RoomCache(db.sheets()), cache, profile, api, scope)
                repo.refresh()
                check(repo)
            } finally {
                db.close()
            }
        }
        try {
            cache.put(sheet)
            val updated = sheet.copy(title = "Вокзал")
            reopen { repo ->
                assertEquals(listOf(sheet), repo.observe().first().items)
                repo.profile(driver)
                repo.save(updated)
            }
            reopen { repo ->
                assertEquals(Snapshot(listOf(updated), driver), repo.observe().first())
                assertFalse(repo.status.value.connected)
                assertTrue(repo.status.value.pending > 0)
                repo.delete(sheet.id)
            }
            reopen { assertTrue(it.observe().first().items.isEmpty()) }
        } finally {
            scope.cancel()
            context.deleteDatabase(key)
            context.deleteSharedPreferences(key)
            file.delete()
        }
    }
}
