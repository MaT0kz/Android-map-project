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

import android.app.DatePickerDialog
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.saveable.rememberSaveable
import java.time.LocalDate

@Composable
fun Editor(
    bill: Waybill, change: (Waybill) -> Unit, save: () -> Unit,
    cancel: () -> Unit, map: (Int) -> Unit, export: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val error = bill.validationError()
    Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = cancel) { Text("Назад") }
            Text("Путевой лист", Modifier.weight(1f), fontWeight = FontWeight.Bold)
            Button(onClick = save, enabled = error == null, modifier = Modifier.padding(end = 8.dp)) {
                Text("Сохранить")
            }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Summary(bill.totals())
            Panel {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Status.entries.forEach { status ->
                        FilterChip(bill.status == status, { change(bill.copy(status = status)) },
                            label = { Text(status.label) })
                    }
                }
                Field("Название маршрута", bill.title) { change(bill.copy(title = it)) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Field("Номер", bill.number, Modifier.weight(1f)) { change(bill.copy(number = it)) }
                    val date = bill.date
                    OutlinedButton(onClick = {
                        DatePickerDialog(context, { _, y, m, d -> change(bill.copy(date = LocalDate.of(y, m + 1, d))) },
                            date.year, date.monthValue - 1, date.dayOfMonth).show()
                    }) { Text(date.format(dateFormat)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClockButton("Выезд", bill.start) { change(bill.copy(start = it)) }
                    ClockButton("Окончание", bill.end) { change(bill.copy(end = it)) }
                }
                Text("Цветовая метка", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    listOf(-1, 0xFFD4F786.toInt(), 0xFF9CD8FF.toInt(), 0xFFFFBE89.toInt(), 0xFFD8C0FF.toInt()).forEach {
                        Box(Modifier.size(48.dp).clickable { change(bill.copy(color = it)) }.padding(6.dp)
                            .background(Color(it), RoundedCornerShape(6.dp))
                            .border(1.dp, Color.Black, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                            if (bill.color == it) Text("✓", color = Color.Black)
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Heading("Точки · ${bill.points.size}")
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { map(-1) }) { Text("+ На карте") }
            }
            bill.points.forEachIndexed { index, point ->
                key(point.id) {
                    fun replace(updated: Waypoint) {
                        change(bill.copy(points = bill.points.toMutableList().apply { set(index, updated) }))
                    }
                    fun move(to: Int) {
                        val points = bill.points.toMutableList()
                        points.removeAt(index)
                        if (to >= 0) points.add(to, point)
                        change(bill.copy(points = points))
                    }
                    Panel {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Heading("№ ${index + 1}")
                            TextButton(onClick = { map(index) }) { Text("На карте") }
                            Spacer(Modifier.weight(1f))
                            IconButton({ move(index - 1) }, enabled = index > 0) { Text("↑", fontSize = 22.sp) }
                            IconButton({ move(index + 1) }, enabled = index < bill.points.lastIndex) { Text("↓", fontSize = 22.sp) }
                        }
                        Field("Название точки", point.name) { replace(point.copy(name = it)) }
                        Field("Адрес", point.address) { replace(point.copy(address = it)) }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ClockButton("Прибытие", point.arrival) { replace(point.copy(arrival = it)) }
                            ClockButton("Убытие", point.departure) { replace(point.copy(departure = it)) }
                        }
                        Field("Комментарий", point.note, multiline = true) { replace(point.copy(note = it)) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(point.idleMinutes?.let { "Простой  " + it.duration() }
                                ?: if (point.visited) "На месте" else "Без отметок", Modifier.weight(1f))
                            TextButton({ move(-1) }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
            Panel {
                Heading("Водитель и автомобиль")
                DriverFields(bill.driver) { change(bill.copy(driver = it)) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Field("Старт, км", bill.startKm?.toString().orEmpty(), Modifier.weight(1f), KeyboardType.Number) {
                        if (it.isEmpty() || it.toIntOrNull() != null) change(bill.copy(startKm = it.toIntOrNull()))
                    }
                    Field("Финиш, км", bill.endKm?.toString().orEmpty(), Modifier.weight(1f), KeyboardType.Number) {
                        if (it.isEmpty() || it.toIntOrNull() != null) change(bill.copy(endKm = it.toIntOrNull()))
                    }
                }
                var fuel by rememberSaveable(bill.id) { mutableStateOf(bill.fuelLiters?.toString().orEmpty()) }
                Field("Расход за рейс, л", fuel, keyboard = KeyboardType.Decimal) {
                    if (it.matches(Regex("[0-9]{0,6}([.,][0-9]{0,2})?"))) {
                        fuel = it
                        change(bill.copy(fuelLiters = it.replace(',', '.').toDoubleOrNull()))
                    }
                }
                Field("Примечание к рейсу", bill.note, multiline = true) { change(bill.copy(note = it)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(bill.archived, { change(bill.copy(archived = it)) })
                    Text("В архиве")
                }
            }
            if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
            Button(onClick = save, enabled = error == null, modifier = Modifier.fillMaxWidth()) { Text("Сохранить лист") }
            if (export != null) OutlinedButton(export, Modifier.fillMaxWidth(), enabled = error == null) {
                Text("Выгрузить в Excel")
            }
        }
    }
}
