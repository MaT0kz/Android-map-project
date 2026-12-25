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

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalContext
import android.app.TimePickerDialog
import java.time.LocalTime
import java.time.format.DateTimeFormatter

val dateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
val Status.label get() = when (this) {
    Status.DRAFT -> "Черновик"
    Status.ACTIVE -> "В пути"
    Status.FINISHED -> "Завершён"
}

fun Long.duration() = "%d ч %02d мин".format(this / 60, this % 60)

@Composable
fun RoadTheme(content: @Composable () -> Unit) {
    val scheme = if (isSystemInDarkTheme()) darkColorScheme(
        secondaryContainer = Color(0xFF275340), onSecondaryContainer = Color(0xFFD0FE75),
        primary = Color(0xFFA6E4BD), onPrimary = Color(0xFF073929),
        surface = Color(0xFF1E2A26), background = Color(0xFF111A17),
        surfaceVariant = Color(0xFF303F39), onSurfaceVariant = Color(0xFFBECEC6)
    ) else lightColorScheme(
        secondaryContainer = Color(0xFFD0F0D8), onSecondaryContainer = Color(0xFF104D44),
        primary = Color(0xFF10614F), onPrimary = Color.White,
        surface = Color.White, background = Color(0xFFF2F5EF),
        surfaceVariant = Color(0xFFE4ECE7), onSurfaceVariant = Color(0xFF4F605B),
        onSurface = Color(0xFF142D26), outline = Color(0xFF899A91)
    )
    MaterialTheme(colorScheme = scheme) {
        Surface(Modifier.fillMaxSize(), color = scheme.background) {
            Box(Modifier.safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) { content() }
        }
    }
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
fun Heading(text: String) {
    Text(text, fontWeight = FontWeight.SemiBold, fontSize = 19.sp)
}

@Composable
fun Field(label: String, value: String, modifier: Modifier = Modifier,
          keyboard: KeyboardType = KeyboardType.Text, multiline: Boolean = false, change: (String) -> Unit) {
    OutlinedTextField(
        value, change, modifier.fillMaxWidth(), label = { Text(label) },
        shape = RoundedCornerShape(14.dp), singleLine = !multiline,
        minLines = if (multiline) 2 else 1, keyboardOptions = KeyboardOptions(keyboardType = keyboard)
    )
}

@Composable
fun RowScope.ClockButton(label: String, time: LocalTime?, update: (LocalTime?) -> Unit) {
    val context = LocalContext.current
    Column(Modifier.weight(1f)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
            val value = time ?: LocalTime.now()
            TimePickerDialog(context, { _, h, m -> update(LocalTime.of(h, m)) },
                value.hour, value.minute, true).show()
        }) { Text(time?.toString() ?: "Выбрать") }
        if (time != null) TextButton(onClick = { update(null) }) { Text("Сбросить") }
    }
}

@Composable
fun Summary(totals: Totals?) {
    Surface(color = Color(0xFF104D44), contentColor = Color.White, shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text("В ДВИЖЕНИИ", letterSpacing = 1.4.sp, fontSize = 12.sp)
            Text(totals?.driving?.duration() ?: "—", fontSize = 32.sp, fontWeight = FontWeight.Bold,
                color = Color(0xFFD0FE75), lineHeight = 42.sp)
            Text(if (totals == null) "Для расчёта заполните время рейса и остановок"
                else "Рейс  ${totals.duration.duration()}     Простой  ${totals.idle.duration()}")
        }
    }
}

@Composable
fun DriverFields(driver: Driver, change: (Driver) -> Unit) {
    Field("ФИО водителя", driver.name) { change(driver.copy(name = it)) }
    Field("Марка автомобиля", driver.vehicle) { change(driver.copy(vehicle = it)) }
    Field("Госномер", driver.plate) { change(driver.copy(plate = it)) }
}
