package ru.mat0kz.waybill

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

@Entity(tableName = "sheets")
data class SheetRow(
    @PrimaryKey val id: String,
    val number: String,
    val title: String,
    val date: String,
    val driver: String,
    val vehicle: String,
    val plate: String,
    val status: Int,
    val archived: Boolean,
    val color: Int,
    val start: String?,
    val end: String?,
    val startKm: Int?,
    val endKm: Int?,
    val fuelLiters: Double?,
    val note: String
)

@Entity(tableName = "points", foreignKeys = [
    ForeignKey(entity = SheetRow::class, parentColumns = ["id"], childColumns = ["sheetId"],
        onDelete = ForeignKey.CASCADE)
], indices = [Index("sheetId")])
data class PointRow(
    @PrimaryKey val id: String,
    val sheetId: String,
    val position: Int,
    val name: String,
    val lat: Double,
    val lon: Double,
    val address: String,
    val arrival: String?,
    val departure: String?,
    val note: String
)

data class SheetWithPoints(
    @Embedded val sheet: SheetRow,
    @Relation(parentColumn = "id", entityColumn = "sheetId") val points: List<PointRow>
) {
    fun toDomain() = with(sheet) {
        Waybill(number, title, LocalDate.parse(date), Driver(driver, vehicle, plate),
            UUID.fromString(id), when (status) {
                1 -> Status.ACTIVE
                2 -> Status.FINISHED
                else -> Status.DRAFT
            }, archived, color, start?.let(LocalTime::parse), end?.let(LocalTime::parse),
            points.sortedBy { it.position }.map {
                Waypoint(it.name, Coordinates(it.lat, it.lon), UUID.fromString(it.id), it.address,
                    it.arrival?.let(LocalTime::parse), it.departure?.let(LocalTime::parse), it.note)
            }, startKm, endKm, fuelLiters, note)
    }
}

private fun Waybill.rows(): SheetWithPoints {
    val code = when (status) {
        Status.DRAFT -> 0
        Status.ACTIVE -> 1
        Status.FINISHED -> 2
    }
    val sheet = SheetRow(id.toString(), number, title, date.toString(), driver.name, driver.vehicle,
        driver.plate, code, archived, color, start?.toString(), end?.toString(), startKm, endKm, fuelLiters, note)
    return SheetWithPoints(sheet, points.mapIndexed { index, p ->
        PointRow(p.id.toString(), sheet.id, index, p.name, p.position.latitude, p.position.longitude,
            p.address, p.arrival?.toString(), p.departure?.toString(), p.note)
    })
}

@Dao
interface SheetDao {
    @Transaction
    @Query("SELECT * FROM sheets ORDER BY date DESC, rowid DESC")
    fun observe(): Flow<List<SheetWithPoints>>

    @Transaction
    @Query("SELECT * FROM sheets WHERE id = :id")
    suspend fun find(id: String): SheetWithPoints?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(sheet: SheetRow)

    @Insert
    suspend fun insertPoints(points: List<PointRow>)

    @Query("DELETE FROM sheets WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM sheets")
    suspend fun clear()

    @Transaction
    suspend fun save(row: SheetWithPoints) {
        // REPLACE удаляет старую строку и её точки через ON DELETE CASCADE.
        insert(row.sheet)
        insertPoints(row.points)
    }

    @Transaction
    suspend fun replaceAll(rows: List<SheetWithPoints>) {
        clear()
        rows.forEach { save(it) }
    }
}

@Database(entities = [SheetRow::class, PointRow::class], version = 2, exportSchema = true)
abstract class RouteDatabase : RoomDatabase() {
    abstract fun sheets(): SheetDao
}

val migrateStatus = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Сохраняем точки до пересоздания родительской таблицы с ON DELETE CASCADE.
        db.execSQL("CREATE TEMP TABLE saved_points AS SELECT * FROM points")
        db.execSQL("""CREATE TABLE sheets_new (
            id TEXT NOT NULL PRIMARY KEY, number TEXT NOT NULL, title TEXT NOT NULL,
            date TEXT NOT NULL, driver TEXT NOT NULL, vehicle TEXT NOT NULL, plate TEXT NOT NULL,
            status INTEGER NOT NULL, archived INTEGER NOT NULL, color INTEGER NOT NULL,
            start TEXT, end TEXT, startKm INTEGER, endKm INTEGER, fuelLiters REAL, note TEXT NOT NULL
        )""")
        db.execSQL("""INSERT INTO sheets_new SELECT id, number, title, date, driver, vehicle, plate,
            CASE status WHEN 'ACTIVE' THEN 1 WHEN 'FINISHED' THEN 2 ELSE 0 END,
            archived, color, start, end, startKm, endKm, fuelLiters, note FROM sheets""")
        db.execSQL("DELETE FROM points")
        db.execSQL("DROP TABLE sheets")
        db.execSQL("ALTER TABLE sheets_new RENAME TO sheets")
        db.execSQL("INSERT INTO points SELECT * FROM saved_points")
        db.execSQL("DROP TABLE saved_points")
    }
}

class RoomCache(private val dao: SheetDao) : Cache {
    override suspend fun all() = dao.observe().first().map { it.toDomain() }
    override suspend fun replace(items: List<Waybill>) = dao.replaceAll(items.map { it.rows() })
    override suspend fun get(id: UUID) = dao.find(id.toString())?.toDomain()
    override suspend fun put(item: Waybill) = dao.save(item.rows())
    override suspend fun remove(id: UUID) = dao.delete(id.toString())
}
