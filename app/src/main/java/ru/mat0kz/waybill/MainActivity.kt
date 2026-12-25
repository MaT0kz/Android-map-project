package ru.mat0kz.waybill

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.*
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    val state by model.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val export = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { model.export(it) }
    LaunchedEffect(model) {
        model.events.collect { snackbar.showSnackbar(it) }
    }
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
            val sync by model.sync.collectAsStateWithLifecycle()
            Profile(state.driver, { model.profile(it); back() }, back, sync, model::setToken, model::syncNow)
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
            }, export = {
                model.prepareExport(item)
                export.launch("Рейс-${item.date}-${item.number}.xlsx")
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
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) { SnackbarHost(snackbar) }
}
