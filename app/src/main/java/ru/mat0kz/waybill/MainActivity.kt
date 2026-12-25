package ru.mat0kz.waybill

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.*
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import timber.log.Timber
import java.time.LocalDate
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Timber.treeCount == 0) Timber.plant(Timber.DebugTree())
        AndroidGraphicFactory.createInstance(application)
        setContent { RoadTheme { Routes() } }
    }
}

class SheetsModel : ViewModel() {
    var items by mutableStateOf(emptyList<Waybill>())
    var driver by mutableStateOf(Driver())
    var draft by mutableStateOf<Waybill?>(null)
    var selected by mutableStateOf<Coordinates?>(null)
}

private fun NavHostController.go(path: String) = navigate(path) { launchSingleTop = true }

@Composable
fun Routes(model: SheetsModel = viewModel()) {
    val nav = rememberNavController()
    val back: () -> Unit = { nav.popBackStack() }
    NavHost(nav, startDestination = "sheets") {
        composable("sheets") {
            SheetList(model.items, model.driver,
                open = { id -> model.draft = null; nav.go("sheet?id=${id ?: ""}") },
                profile = { nav.go("profile") },
                remove = { id -> model.items = model.items.filterNot { it.id == id } })
        }
        composable("profile") {
            Profile(model.driver, { model.driver = it; back() }, back)
        }
        composable("sheet?id={id}") { entry ->
            val id = entry.arguments?.getString("id")
            LaunchedEffect(entry) {
                if (model.draft == null) model.draft = model.items.find { it.id.toString() == id }
                    ?: Waybill((model.items.size + 1).toString(), "", LocalDate.now(), model.driver)
            }
            val item = model.draft ?: return@composable
            Editor(item, { model.draft = it }, {
                model.items = listOf(item) + model.items.filterNot { it.id == item.id }
                back()
            }, back, { i ->
                model.selected = item.points.getOrNull(i)?.position
                nav.go("map/$i")
            })
        }
        composable("map/{index}", enterTransition = { slideInVertically { it } },
            exitTransition = { slideOutVertically { it } }) { entry ->
            val index = entry.arguments?.getString("index")?.toIntOrNull() ?: -1
            val item = model.draft ?: return@composable
            MapScreen(item.points, index, model.selected, { model.selected = it }, {
                model.selected?.let { pos ->
                    val points = item.points.toMutableList()
                    if (index in points.indices) points[index] = points[index].copy(position = pos)
                    else points.add(Waypoint("Точка ${points.size + 1}", pos))
                    model.draft = item.copy(points = points)
                    back()
                }
            }, back)
        }
    }
}
