package ru.mat0kz.waybill

import android.app.Application
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import androidx.room.Room
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import java.time.LocalDate
import java.util.UUID

class WaybillApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AndroidGraphicFactory.createInstance(this)
    }

    val graph by lazy { Graph(this) }
}

class Graph(app: Application) {
    private val legacy = FileCache(LoggedStorage(FileStorage(app.filesDir.resolve("waybills.json"))))
    private val database = Room.databaseBuilder(app, RouteDatabase::class.java, "routes.db")
        .addMigrations(migrateStatus).build()
    private val cache = RoomCache(database.sheets())
    private val preferences = app.getSharedPreferences("profile", 0)
    private val device = preferences.getString("device", null) ?: UUID.randomUUID().toString().also {
        preferences.edit().putString("device", it).apply()
    }
    private val client = OkHttpClient.Builder().callTimeout(25, TimeUnit.SECONDS).followRedirects(false).build()
    private val api = SyncApi("https://hive.mrdekk.ru/todo/", device, client)
    val repository = SheetRepository(cache, legacy, preferences, api, CoroutineScope(SupervisorJob() + Dispatchers.IO))
    val export = ExportService(app.contentResolver)
}

class SheetsModel(application: Application) : AndroidViewModel(application) {
    private val graph = (application as WaybillApp).graph
    private val repo = graph.repository
    private val mutable = MutableStateFlow(SheetState())
    val state = mutable.asStateFlow()
    private val messages = Channel<String>(Channel.BUFFERED)
    val events = messages.receiveAsFlow()
    private var exportItem: Waybill? = null

    val sync = repo.status
    fun setToken(token: String) = execute { repo.setToken(token) }
    fun syncNow() = execute { repo.refresh() }

    init {
        viewModelScope.launch { repo.errors.collect { messages.send(it) } }
        viewModelScope.launch {
            repo.observe().collect { data ->
                accept(SheetAction.Loaded(state.value.request, data.items, data.driver))
            }
        }
        execute { repo.refresh() }
    }

    fun accept(action: SheetAction) = mutable.update { reduce(it, action) }

    private fun execute(command: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                command()
            } catch (e: java.io.IOException) {
                if (state.value.loading) accept(SheetAction.Failure(state.value.request, "Ошибка загрузки"))
                else messages.send(e.message ?: "Не удалось выполнить операцию")
            }
        }
    }

    fun open(id: UUID?) = accept(SheetAction.Open(id, LocalDate.now(), UUID.randomUUID()))
    fun applyPoint(index: Int) = accept(SheetAction.ApplyPoint(index, UUID.randomUUID()))
    fun profile(driver: Driver) = execute { repo.profile(driver) }
    fun remove(id: UUID) = execute { repo.delete(id) }
    fun save(bill: Waybill) = execute { repo.save(bill) }

    fun prepareExport(bill: Waybill) { exportItem = bill }

    fun export(uri: Uri?) {
        val bill = exportItem ?: return
        exportItem = null
        if (uri != null) execute {
            graph.export.write(uri, bill)
            messages.send("Книга Excel сохранена")
        }
    }
}
