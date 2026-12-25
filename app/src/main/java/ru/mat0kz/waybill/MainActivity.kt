package ru.mat0kz.waybill

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import timber.log.Timber
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Timber.treeCount == 0) Timber.plant(Timber.DebugTree())
        val storage = LoggedStorage(FileStorage(filesDir.resolve("waybills.json")))
        setContent {
            RoadTheme {
                var bill by remember { mutableStateOf(Waybill("1", "", LocalDate.now(), Driver())) }
                Editor(bill, { bill = it }, {
                    val saved = bill
                    kotlin.concurrent.thread {
                        storage.save(storage.load().filterNot { it.id == saved.id } + saved)
                    }
                    finish()
                }, { finish() }, { index ->
                    if (index == -1) {
                        val point = Waypoint("Екатеринбург", Coordinates(56.838, 60.605))
                        bill = bill.copy(points = bill.points + point)
                    }
                })
            }
        }
    }
}
