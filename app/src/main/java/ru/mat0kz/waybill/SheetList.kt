package ru.mat0kz.waybill

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import android.app.DatePickerDialog
import java.time.LocalDate
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetList(
    items: List<Waybill>, driver: Driver, open: (UUID?) -> Unit,
    profile: () -> Unit, remove: (UUID) -> Unit
) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var newest by rememberSaveable { mutableStateOf(true) }
    val context = LocalContext.current
    val rows = items.filter {
        val inTab = when (filter) {
            0 -> !it.archived && it.status != Status.FINISHED
            1 -> !it.archived && it.status == Status.FINISHED
            else -> it.archived
        }
        inTab && (date == null || it.date == date) &&
            "${it.number} ${it.title}".contains(query.trim(), ignoreCase = true)
    }.sortedBy { if (newest) -it.date.toEpochDay() else it.date.toEpochDay() }
    Box(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Путевые листы", Modifier.weight(1f), fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    TextButton(onClick = profile) { Text("Профиль") }
                }
            }
            item {
                Surface(color = Color(0xFF104D44), contentColor = Color.White, shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.fillMaxWidth().clickable(onClick = profile).padding(18.dp)) {
                        Text(driver.plate.ifBlank { "МОЙ АВТОМОБИЛЬ" }, fontSize = 13.sp,
                            letterSpacing = 1.sp, color = Color(0xFFD0FE75))
                        Text(driver.vehicle.ifBlank { "Настроить профиль" }, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(driver.name.ifBlank { "Для автозаполнения новых листов" }, fontSize = 14.sp)
                    }
                }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Текущие", "История", "Архив").forEachIndexed { index, text ->
                        FilterChip(index == filter, { filter = index }, label = { Text(text) })
                    }
                }
                Field("Номер или маршрут", query) { query = it }
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = {
                        if (date != null) date = null else {
                            val now = LocalDate.now()
                            DatePickerDialog(context, { _, y, m, d -> date = LocalDate.of(y, m + 1, d) },
                                now.year, now.monthValue - 1, now.dayOfMonth).show()
                        }
                    }) { Text(date?.let { it.format(dateFormat) + "  ×" } ?: "Все даты ▾") }
                    TextButton({ newest = !newest }) { Text(if (newest) "Сначала новые ↓" else "Сначала старые ↑") }
                }
            }
            if (rows.isEmpty()) item {
                Panel {
                    Heading(if (items.isEmpty()) "Первый рейс" else "Нет листов")
                    Text(when {
                        query.isNotEmpty() || date != null -> "Измените поисковый запрос или сбросьте дату."
                        filter == 1 -> "Здесь появятся завершённые рейсы."
                        filter == 2 -> "Здесь появятся листы с отметкой «В архиве»."
                        else -> "Создайте лист, отметьте точки на карте и внесите время остановок."
                    })
                }
            }
            items(rows, key = { it.id.toString() }) { bill ->
                val state = rememberSwipeToDismissBoxState()
                var confirm by remember { mutableStateOf(false) }
                LaunchedEffect(state.currentValue) {
                    if (state.currentValue == SwipeToDismissBoxValue.EndToStart) { confirm = true; state.reset() }
                }
                SwipeToDismissBox(state, enableDismissFromStartToEnd = false, backgroundContent = {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(16.dp))
                        .padding(16.dp), contentAlignment = Alignment.CenterEnd) { Text("Удалить") }
                }) {
                    Surface(Modifier.fillMaxWidth().clickable { open(bill.id) }, shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.padding(16.dp).alpha(if (bill.status == Status.FINISHED) .74f else 1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(14.dp).background(Color(bill.color), CircleShape)
                                    .border(1.dp, Color.Gray, CircleShape))
                                Text("  № ${bill.number} · ${bill.date.format(dateFormat)}", Modifier.weight(1f), fontSize = 13.sp)
                                Text(bill.status.label, color = MaterialTheme.colorScheme.primary)
                            }
                            Heading(bill.title)
                            Text("Точек: ${bill.points.size}   ·   В движении: ${bill.totals()?.driving?.duration() ?: "—"}")
                        }
                    }
                }
                if (confirm) AlertDialog(
                    onDismissRequest = { confirm = false },
                    title = { Text("Удалить лист № ${bill.number}?") },
                    text = { Text(bill.title) },
                    confirmButton = { TextButton({ confirm = false; remove(bill.id) }) { Text("Удалить") } },
                    dismissButton = { TextButton({ confirm = false }) { Text("Отмена") } }
                )
            }
        }
        ExtendedFloatingActionButton(onClick = { open(null) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            containerColor = Color(0xFFD0FE75), contentColor = Color(0xFF103A2C)) {
            Text("＋  Новый лист", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

@Composable
fun Profile(driver: Driver, save: (Driver) -> Unit, back: () -> Unit,
            sync: SyncStatus, setToken: (String) -> Unit, retry: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(driver.name) }
    var vehicle by rememberSaveable { mutableStateOf(driver.vehicle) }
    var plate by rememberSaveable { mutableStateOf(driver.plate) }
    val value = Driver(name, vehicle, plate)
    Column(Modifier.widthIn(max = 600.dp).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TextButton(back) { Text("Назад") }
        Heading("Профиль водителя")
        Panel {
            DriverFields(value) { name = it.name; vehicle = it.vehicle; plate = it.plate }
            Text("Изменения попадут только в новые путевые листы.")
            Button({ save(value) }, Modifier.fillMaxWidth(), enabled = value.complete) { Text("Сохранить профиль") }
        }
        Panel {
            Heading("Синхронизация")
            Text(when {
                !sync.connected -> "Работа на устройстве"
                sync.busy -> "Обмен с сервером…"
                else -> "Ожидает отправки: ${sync.pending}"
            })
            if (!sync.connected) {
                Text("После подключения рейсы и координаты будут отправлены на учебный сервер. Используйте демонстрационные данные.")
                var token by remember { mutableStateOf("") }
                OutlinedTextField(token, { token = it.trim() }, Modifier.fillMaxWidth(),
                    singleLine = true, label = { Text("Токен курса") },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                Button({ setToken(token); token = "" }, enabled = token.matches(Regex("[!-~]+"))) {
                    Text("Подключить")
                }
            } else {
                Button(retry, enabled = !sync.busy) { Text("Синхронизировать") }
                TextButton({ setToken("") }) { Text("Удалить токен с устройства") }
            }
        }
    }
}
