package ru.mat0kz.waybill

import android.app.Application
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.Executors

class WaybillApp : Application() {
    val graph by lazy { Graph(this) }
}

// Контейнер создаёт зависимости один раз на процесс.
class Graph(app: Application) {
    private val cache = LoggedStorage(FileStorage(app.filesDir.resolve("waybills.json")))
    private val preferences = app.getSharedPreferences("profile", 0)
    val service = SheetService(cache, preferences)
}

class SheetService(private val cache: LoggedStorage, private val preferences: SharedPreferences) {
    private val worker = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())

    fun run(request: Long, driver: Driver?, change: ((List<Waybill>) -> List<Waybill>)?,
            result: (SheetAction) -> Unit) {
        worker.execute {
            val action = try {
                val current = cache.load()
                val items = change?.invoke(current) ?: current
                if (change != null) cache.save(items)
                if (driver != null) check(preferences.edit().putString("driver", driver.json.toString()).commit())
                val profile = preferences.getString("driver", null)?.let { JSONObject(it).toDriver() }
                SheetAction.Loaded(request, items, profile ?: Driver())
            } catch (_: Exception) {
                SheetAction.Failure(request, "Проверьте доступность хранилища")
            }
            ui.post { result(action) }
        }
    }
}

// Экран получает состояние и отправляет действия. Сервис возвращает результаты тем же путём.
class SheetsModel(application: Application) : AndroidViewModel(application) {
    private val service = (application as WaybillApp).graph.service
    var state by mutableStateOf(SheetState())
        private set

    init { execute() }

    fun accept(action: SheetAction) { state = reduce(state, action) }

    private fun execute(driver: Driver? = null, change: ((List<Waybill>) -> List<Waybill>)? = null) {
        accept(SheetAction.Loading(state.request + 1))
        service.run(state.request, driver, change, ::accept)
    }

    fun open(id: UUID?) = accept(SheetAction.Open(id, LocalDate.now(), UUID.randomUUID()))
    fun applyPoint(index: Int) = accept(SheetAction.ApplyPoint(index, UUID.randomUUID()))
    fun profile(driver: Driver) = execute(driver)
    fun remove(id: UUID) = execute { list -> list.filterNot { it.id == id } }
    fun save(bill: Waybill) = execute { list -> listOf(bill) + list.filterNot { it.id == bill.id } }
}
