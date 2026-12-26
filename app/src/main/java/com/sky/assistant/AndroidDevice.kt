package com.sky.assistant

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.Settings
import com.sky.assistant.core.Action
import com.sky.assistant.core.Device
import com.sky.assistant.core.Outcome
import com.sky.assistant.core.Screen
import com.sky.assistant.core.Session
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal class AndroidDevice(private val context: Context, private val session: Session) : Device {
    private fun locked() = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    // Nothing is read from a locked phone.
    override fun observe(): Screen? = if (!session.live || locked()) null else ScreenService.instance?.snapshot()

    override fun localTime(): String = SimpleDateFormat("EEEE d MMMM yyyy, HH:mm", Locale.US).format(Date())

    override fun appNames(): List<String> {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(launcher, 0).map { it.loadLabel(pm).toString() }.distinct().take(150)
    }

    override fun appLabel(pkg: String): String = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg.substringAfterLast('.')
    }

    // "Accepted" only means Android took the request; the agent checks the screen afterwards.
    private fun start(intent: Intent, app: String = ""): Outcome = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        Outcome(true, "requested, not yet checked", app)
    } catch (e: Exception) {
        Outcome(false, "Android would not open it")
    }

    private fun view(url: String) = Intent(Intent.ACTION_VIEW, Uri.parse(url))

    private fun packageOf(intent: Intent): String =
        (intent.component?.packageName ?: intent.resolveActivity(context.packageManager)?.packageName ?: "")
            .let { if (it == "android") "" else it } // "android" is the chooser, not the app

    fun openApp(name: String): Outcome {
        if (!session.live) return Outcome(false, "stopped")
        if (locked()) return Outcome(false, "Please unlock your phone first")
        val app = AppLauncher.find(context, name)
        val intent = app.intent
        return when {
            intent != null -> start(intent, packageOf(intent))
            app.ambiguous -> Outcome(false, "more than one app matches $name")
            AppMatcher.squash(name) == "youtube" -> start(view("https://www.youtube.com"))
            else -> Outcome(false, "$name is not installed")
        }
    }

    override fun execute(action: Action, screen: Screen?, done: (Outcome) -> Unit) {
        if (!session.live) { done(Outcome(false, "stopped")); return }
        if (locked()) { done(Outcome(false, "the phone is locked")); return }
        when (action.type) {
            "launch_app" -> done(openApp(action.app))
            "web_search" -> done(start(view("https://www.google.com/search?q=" + Uri.encode(action.query))))
            "open_settings" -> done(start(Intent(when (action.page) {
                "wifi" -> Settings.ACTION_WIFI_SETTINGS
                "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
                "display" -> Settings.ACTION_DISPLAY_SETTINGS
                "sound" -> Settings.ACTION_SOUND_SETTINGS
                "apps" -> Settings.ACTION_APPLICATION_SETTINGS
                "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
                "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
                "date" -> Settings.ACTION_DATE_SETTINGS
                "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
                else -> Settings.ACTION_SETTINGS
            })))
            // The agent has already asked. The clock app is also shown, never skipped.
            "set_alarm" -> done(start(Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, action.hour)
                .putExtra(AlarmClock.EXTRA_MINUTES, action.minute)
                .putExtra(AlarmClock.EXTRA_MESSAGE, action.label)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, false)))
            else -> {
                val service = ScreenService.instance
                if (service == null) done(Outcome(false, "the accessibility service is off"))
                else service.perform(action, screen, session, done)
            }
        }
    }
}
