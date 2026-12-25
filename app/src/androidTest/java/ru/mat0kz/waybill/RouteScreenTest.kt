package ru.mat0kz.waybill

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.mapsforge.map.android.view.MapView

class RouteScreenTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun findMap(view: View): MapView? {
        if (view is MapView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) findMap(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    @Test fun pickPointFromBundledMap() {
        ui.waitUntil(15000) { ui.onAllNodesWithText("Новый лист", substring = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Новый лист", substring = true).performClick()
        ui.onNodeWithText("Название маршрута").performTextInput("Центр")
        ui.onNodeWithText("+ На карте").performScrollTo().performClick()
        ui.waitUntil(15000) {
            ui.runOnUiThread { (findMap(ui.activity.window.decorView)?.width ?: 0) > 0 }
        }
        // Проверяем, что в центре карты появились детали векторных тайлов.
        ui.waitUntil(20000) {
            ui.runOnUiThread {
                val map = requireNotNull(findMap(ui.activity.window.decorView))
                val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.scale(192f / map.width, 192f / map.height)
                canvas.translate(-map.width / 4f, -map.height / 4f)
                map.draw(canvas)
                val pixels = IntArray(96 * 96)
                bitmap.getPixels(pixels, 0, 96, 0, 0, 96, 96)
                bitmap.recycle()
                pixels.toSet().size > 32
            }
        }
        ui.runOnIdle {
            val view = requireNotNull(findMap(ui.activity.window.decorView))
            val now = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(now, now, action, view.width / 2f, view.height / 2f, 0)
                view.dispatchTouchEvent(event)
                event.recycle()
            }
        }
        ui.waitUntil(10000) {
            ui.onAllNodes(hasText("Добавить точку") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithText("Добавить точку").performClick()
        ui.onNodeWithText("Точка 1").performScrollTo().assertExists()
        ui.onNodeWithText("Центр").assertExists()
    }
}
