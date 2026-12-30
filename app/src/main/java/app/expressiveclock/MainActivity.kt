package app.expressiveclock

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.expressiveclock.alarm.AlarmService
import app.expressiveclock.alarm.Notifications
import app.expressiveclock.overlay.OverlayManager
import app.expressiveclock.ui.ClockApp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    /**
     * Which tab to open on.
     *
     * Tapping a timer or stopwatch notification should land on that tab, not on Alarms. The
     * activity is `singleTask`, so a second tap while it is already open arrives at [onNewIntent]
     * rather than through `onCreate`. Writing to state that the composition reads covers both.
     */
    private var startTab by mutableStateOf<String?>(null)
    private var navigationRequestId by mutableLongStateOf(0L)

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        applyClockOrientationPolicy()
    }

    override fun onResume() {
        super.onResume()
        isClockResumed = true
        applyClockOrientationPolicy()
    }

    override fun onPause() {
        isClockResumed = false
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        androidx.core.view.WindowCompat.enableEdgeToEdge(window)
        applyClockOrientationPolicy()
        startTab = intent?.getStringExtra(Notifications.EXTRA_TAB)
        navigationRequestId = savedInstanceState?.getLong("navigationRequestId") ?: 0L
        val coldStart = savedInstanceState == null
        // Android normally backgrounds a launcher-root activity on Back. End this
        // visit so reopening after Back applies the configured startup destination.
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = finish()
        })
        // ClockTheme applies system-bar icon contrast once the effective theme is known.
        setContent { ClockApp(startTab = startTab, startRequestId = navigationRequestId, coldStart = coldStart) }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                AlarmService.ringingAlarm.collect { token ->
                    // A muted alarm notification also removes its route to Snooze and Dismiss.
                    if (token != null && !Notifications.canPostAlarmNotification(this@MainActivity)) {
                        AlarmService.ringingAlarmIntent(this@MainActivity, token)?.let(::startActivity)
                    }
                }
            }
        }
    }

    override fun onPostResume() {
        super.onPostResume()
        OverlayManager.onClockActivityForegrounded()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        setIntent(intent)
        // The launcher can bring the existing task forward without asking it to navigate.
        startTab = intent.getStringExtra(Notifications.EXTRA_TAB) ?: return
        navigationRequestId++
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong("navigationRequestId", navigationRequestId)
    }

    companion object {
        internal var isClockResumed = false
            private set
    }
}
