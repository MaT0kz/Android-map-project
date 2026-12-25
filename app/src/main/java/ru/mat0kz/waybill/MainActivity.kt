package ru.mat0kz.waybill

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.*
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.compose.material3.*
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

private fun NavHostController.go(path: String) = navigate(path) { launchSingleTop = true }

@Composable
fun Routes(model: SheetsModel = viewModel()) {
    val nav = rememberNavController()
    val state = model.state
    val back: () -> Unit = { nav.popBackStack() }
    if (state.loading && state.items.isEmpty() && state.draft == null) {
        CircularProgressIndicator()
        return
    }
    state.error?.let { message ->
        AlertDialog(onDismissRequest = { model.accept(SheetAction.ClearError) },
            title = { Text("Не удалось выполнить действие") }, text = { Text(message) },
            confirmButton = { TextButton({ model.accept(SheetAction.ClearError) }) { Text("Закрыть") } })
    }
    NavHost(nav, startDestination = "sheets") {
        composable("sheets") {
            SheetList(state.items, state.driver, open = { id ->
                model.open(id)
                nav.go("sheet?id=${id ?: ""}")
            }, profile = { nav.go("profile") }, remove = model::remove)
        }
        composable("profile") {
            Profile(state.driver, { model.profile(it); back() }, back)
        }
        composable("sheet?id={id}") { entry ->
            val item = state.draft
            if (item == null) {
                LaunchedEffect(entry) {
                    val id = entry.arguments?.getString("id")?.takeIf { it.isNotBlank() }
                    model.open(id?.let(UUID::fromString))
                }
            } else Editor(item, { model.accept(SheetAction.Edit(it)) }, {
                model.save(item)
                back()
            }, back, { i ->
                model.accept(SheetAction.Select(item.points.getOrNull(i)?.position))
                nav.go("map/$i")
            })
        }
        composable("map/{index}", enterTransition = { slideInVertically { it } },
            exitTransition = { slideOutVertically { it } }) { entry ->
            val index = entry.arguments?.getString("index")?.toIntOrNull() ?: -1
            val item = state.draft
            if (item == null) {
                LaunchedEffect(Unit) { back() }
            } else MapScreen(item.points, index, state.selected, { model.accept(SheetAction.Select(it)) }, {
                model.applyPoint(index)
                back()
            }, back)
        }
    }
}
