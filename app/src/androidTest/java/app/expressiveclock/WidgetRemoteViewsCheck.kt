package app.expressiveclock

import android.app.Activity
import android.app.Instrumentation
import android.appwidget.AppWidgetManager
import android.os.Build
import android.os.Bundle
import android.widget.AnalogClock
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextClock
import app.expressiveclock.data.ClockSettings
import app.expressiveclock.data.DateMode
import app.expressiveclock.data.DigitalLayout
import app.expressiveclock.data.WidgetConfig
import app.expressiveclock.data.WidgetFontFamily
import app.expressiveclock.data.WidgetType
import app.expressiveclock.widget.ClockWidgetRenderer
import app.expressiveclock.widget.DigitalClockWidgetRenderer

/** Exercises the platform's RemoteViews action checks without placing a launcher widget. */
internal class WidgetRemoteViewsCheck(private val instrumentation: Instrumentation) {
    suspend fun run() {
        val report = Bundle()
        val result = runCatching {
            val context = instrumentation.targetContext
            val settings = ClockSettings()
            val options = Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 180)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 180)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 115)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180)
            }
            val analogue = ClockWidgetRenderer.build(context, WidgetConfig(date = DateMode.FULL), settings, options)
            verifyViews(analogue) { host ->
                checkNotNull(host.findViewById<AnalogClock>(R.id.hands))
                checkNotNull(host.findViewById<TextClock>(R.id.date).format24Hour)
            }

            val digital = WidgetConfig(type = WidgetType.DIGITAL)
            for (config in listOf(
                digital,
                digital.copy(
                    digitalLayout = DigitalLayout.HORIZONTAL,
                    digitalFont = WidgetFontFamily.GOOGLE_SANS_NORMAL,
                    showDate = false,
                    showDayOfWeek = false,
                ),
            )) {
                val views = DigitalClockWidgetRenderer.build(context, config, settings, options)
                verifyViews(views) { host ->
                    checkNotNull(host.findViewById<TextClock>(R.id.live_hours).format24Hour)
                    checkNotNull(host.findViewById<TextClock>(R.id.live_minutes).format24Hour)
                    checkNotNull(host.findViewById<TextClock>(R.id.live_date).format24Hour)
                }
            }

            val city = digital.copy(worldZone = "Asia/Tokyo", worldCity = "Tokyo")
            val cityViews = DigitalClockWidgetRenderer.build(context, city, settings, options)
            verifyViews(cityViews) { host ->
                check(host.findViewById<TextClock>(R.id.world_live_time).timeZone == city.worldZone)
            }
        }
        report.putString("stream", result.exceptionOrNull()?.stackTraceToString()
            ?: "PASS: analogue, digital, and city RemoteViews apply and reapply on API ${Build.VERSION.SDK_INT}")
        instrumentation.finish(if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED, report)
    }

    private fun verifyViews(views: RemoteViews, checkViews: (android.view.View) -> Unit) {
        var error: Throwable? = null
        instrumentation.runOnMainSync {
            error = runCatching {
                val context = instrumentation.targetContext
                val host = views.apply(context, FrameLayout(context))
                checkViews(host)
                views.reapply(context, host)
                checkViews(host)
            }.exceptionOrNull()
        }
        error?.let { throw it }
    }
}
