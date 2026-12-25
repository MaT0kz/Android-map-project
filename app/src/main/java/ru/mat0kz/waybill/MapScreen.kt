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

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Paint
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.mapsforge.core.graphics.Canvas
import org.mapsforge.core.model.*
import org.mapsforge.core.util.MercatorProjection
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import org.mapsforge.map.android.util.AndroidUtil
import org.mapsforge.map.android.view.MapView
import org.mapsforge.map.layer.Layer
import org.mapsforge.map.reader.MapFile
import org.mapsforge.map.rendertheme.internal.MapsforgeThemes

private val city = BoundingBox(56.68, 60.33, 56.99, 60.89)
private fun Coordinates.latLong() = LatLong(latitude, longitude)

private class RouteLayer(
    private val scale: Float,
    private val choose: (Coordinates) -> Unit
) : Layer() {
    @Volatile var route = emptyList<Coordinates>()
    @Volatile var current: Coordinates? = null

    override fun onTap(tap: LatLong?, layer: Point?, screen: Point?): Boolean {
        if (tap == null || !city.contains(tap)) return false
        choose(Coordinates(tap.latitude, tap.longitude))
        return true
    }

    override fun draw(bounds: BoundingBox, zoom: Byte, canvas: Canvas, origin: Point, rotation: Rotation) {
        val target = AndroidGraphicFactory.getCanvas(canvas)
        val size = MercatorProjection.getMapSize(zoom, displayModel.tileSize)
        fun pixel(c: Coordinates) = MercatorProjection.getPixelRelative(c.latLong(), size, origin)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = 3.5f * scale
            color = 0xff10614f.toInt()
            textSize = 14f * scale
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val points = route.map(::pixel)
        points.zipWithNext { a, b ->
            target.drawLine(a.x.toFloat(), a.y.toFloat(), b.x.toFloat(), b.y.toFloat(), paint)
        }
        points.forEachIndexed { index, p ->
            val x = p.x.toFloat()
            val y = p.y.toFloat()
            paint.color = 0xffffffff.toInt()
            target.drawCircle(x, y, 16 * scale, paint)
            paint.color = 0xff104d44.toInt()
            target.drawCircle(x, y, 14 * scale, paint)
            paint.color = 0xffd0fe75.toInt()
            target.drawText((index + 1).toString(), x, y + 5 * scale, paint)
        }
        current?.let {
            val p = pixel(it)
            paint.color = 0xffffffff.toInt()
            target.drawCircle(p.x.toFloat(), p.y.toFloat(), 9 * scale, paint)
            paint.color = 0xff196af1.toInt()
            target.drawCircle(p.x.toFloat(), p.y.toFloat(), 7 * scale, paint)
        }
    }
}

private fun createMap(context: Context, file: File, overlay: RouteLayer, center: Coordinates?): MapView {
    val view = MapView(context)
    view.setZoomLevelMin(11)
    view.setZoomLevelMax(19)
    view.setCenter(center?.latLong() ?: LatLong(56.838, 60.605))
    view.setZoomLevel(if (center == null) 12 else 15)
    view.model.mapViewPosition.setMapLimit(city)
    val cache = AndroidUtil.createTileCache(context, "ekb", view.model.displayModel.tileSize,
        1f, view.model.frameBufferModel.overdrawFactor)
    view.layerManager.layers.add(AndroidUtil.createTileRendererLayer(cache,
        view.model.mapViewPosition, MapFile(file), MapsforgeThemes.DEFAULT))
    view.layerManager.layers.add(overlay)
    return view
}

@SuppressLint("MissingPermission")
@Composable
private fun LocationButton(onFix: (Coordinates) -> Unit) {
    val context = LocalContext.current
    val manager = remember { context.getSystemService(Context.LOCATION_SERVICE) as LocationManager }
    val fix by rememberUpdatedState(onFix)
    val listener = remember {
        object : LocationListener {
            override fun onLocationChanged(location: Location) {
                fix(Coordinates(location.latitude, location.longitude))
            }
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
            @Deprecated("До Android 10")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }
    }
    fun locate() {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        if (fine != PackageManager.PERMISSION_GRANTED || !manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            Toast.makeText(context, "Для GPS включите точную геолокацию", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(context, "Поиск сигнала GPS…", Toast.LENGTH_SHORT).show()
        manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 3000L, 3f, listener)
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { locate() }
    DisposableEffect(manager) { onDispose { manager.removeUpdates(listener) } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { manager.removeUpdates(listener) }
    TextButton(onClick = { request.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.ACCESS_FINE_LOCATION)) }) { Text("Где я") }
}

@Composable
fun MapScreen(points: List<Waypoint>, index: Int, initial: Coordinates?,
              select: (Coordinates) -> Unit, confirm: () -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val file = remember { context.filesDir.resolve("ekb-20261224.map") }
    var ready by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(file) {
        try {
            withContext(Dispatchers.IO) {
                if (!file.exists()) {
                    val tmp = File(file.parentFile, "city.tmp")
                    context.assets.open("ekb.map").use { input -> tmp.outputStream().use { input.copyTo(it) } }
                    if (!tmp.renameTo(file)) throw java.io.IOException()
                }
            }
            ready = true
        } catch (_: java.io.IOException) { failed = true }
    }
    val tap by rememberUpdatedState(select)
    val overlay = remember { RouteLayer(context.resources.displayMetrics.density) { tap(it) } }
    var map by remember { mutableStateOf<MapView?>(null) }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(back) { Text("Назад") }
            Text("Екатеринбург", Modifier.weight(1f), fontWeight = FontWeight.Bold)
            LocationButton { coords ->
                if (city.contains(coords.latLong())) {
                    map?.setCenter(coords.latLong())
                    overlay.current = coords
                    overlay.requestRedraw()
                } else Toast.makeText(context, "Вы за границами карты", Toast.LENGTH_SHORT).show()
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (ready) AndroidView(
                factory = { createMap(it, file, overlay, initial ?: points.lastOrNull()?.position).also { m -> map = m } },
                modifier = Modifier.fillMaxSize(),
                onRelease = { it.destroyAll() },
                update = {
                    val route = points.map { p -> p.position }.toMutableList()
                    if (initial != null) {
                        if (index in route.indices) route[index] = initial else route.add(initial)
                    }
                    overlay.route = route
                    overlay.requestRedraw()
                }
            ) else Text(if (failed) "Не удалось открыть карту. Проверьте свободное место" else "Открываем карту…")
            Text("© OpenStreetMap contributors · ODbL\nopenstreetmap.org/copyright", Modifier.align(Alignment.BottomStart)
                .background(Color.White).padding(4.dp), fontSize = 11.sp, color = Color.Black)
        }
        Column(Modifier.padding(12.dp)) {
            Text(initial?.let { "%.5f, %.5f".format(it.latitude, it.longitude) } ?: "Нажмите на карту, чтобы выбрать точку")
            Button(confirm, Modifier.fillMaxWidth(), enabled = initial != null) {
                Text(if (index < 0) "Добавить точку" else "Изменить положение")
            }
        }
    }
}
