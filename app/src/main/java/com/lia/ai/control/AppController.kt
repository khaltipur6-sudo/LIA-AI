package com.lia.ai.control

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import com.lia.ai.data.InstalledApp
import com.lia.ai.data.LocalStore
import com.lia.ai.data.Reminder

/** Opens apps, YouTube searches, alarms, reminders and other system features through standard Android intents. */
class AppController(private val context: Context, private val store: LocalStore) {

    private fun start(intent: Intent): Boolean = try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (e: Exception) {
        false
    }

    // ---------- Apps ----------

    fun installedApps(): List<InstalledApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { InstalledApp(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    fun openPackage(pkg: String): Boolean {
        val i = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        return start(i)
    }

    /** Opens an app by spoken name. Returns the app label that was opened, or null. */
    fun openAppByName(spoken: String): String? {
        val raw = spoken.trim().lowercase()
        if (raw.isEmpty()) return null
        val name = spokenAliases[raw] ?: raw
        when (name) {
            "settings", "setting", "সেটিংস", "सेटिंग्स" -> return if (openSettings()) "Settings" else null
            "camera", "ক্যামেরা", "कैमरा" -> return if (openCamera()) "Camera" else null
            "gallery", "photos", "গ্যালারি", "गैलरी" -> return if (openGallery()) "Gallery" else null
            "youtube", "ইউটিউব", "यूट्यूब" -> return if (openYouTube()) "YouTube" else null
            "chrome", "browser", "ক্রোম", "क्रोम" -> return if (openChrome()) "Chrome" else null
            "whatsapp", "হোয়াটসঅ্যাপ", "व्हाट्सऐप", "व्हाट्सएप" ->
                return if (openPackage("com.whatsapp") || openPackage("com.whatsapp.w4b")) "WhatsApp" else null
            "maps", "google maps" ->
                return if (openPackage("com.google.android.apps.maps")) "Maps" else null
            "files", "file manager" ->
                return if (openPackage("com.google.android.apps.nbu.files") || openPackage("com.google.android.documentsui") || openPackage("com.android.documentsui")) "Files" else null
        }
        val apps = installedApps()
        val match = apps.firstOrNull { it.label.equals(name, true) }
            ?: apps.firstOrNull { it.label.lowercase().startsWith(name) }
            ?: apps.firstOrNull { it.label.lowercase().contains(name) }
            ?: return null
        return if (openPackage(match.packageName)) match.label else null
    }

    /** Bengali / Hindi spoken names for common apps, mapped to the names the installed-app search understands. */
    private val spokenAliases = mapOf(
        "ইউটিউব" to "youtube", "ইউটিউবে" to "youtube", "ক্রোম" to "chrome", "ব্রাউজার" to "chrome",
        "হোয়াটসঅ্যাপ" to "whatsapp", "হোয়াটসঅ্যাপে" to "whatsapp", "ক্যামেরা" to "camera", "গ্যালারি" to "gallery",
        "সেটিংস" to "settings", "সেটিং" to "settings", "ম্যাপ" to "maps", "ম্যাপস" to "maps", "গুগল ম্যাপ" to "maps",
        "ফাইল" to "files", "ফাইলস" to "files", "ফাইল ম্যানেজার" to "files",
        "ফেসবুক" to "facebook", "মেসেঞ্জার" to "messenger", "ইনস্টাগ্রাম" to "instagram", "টেলিগ্রাম" to "telegram",
        "টিকটক" to "tiktok", "জিমেইল" to "gmail", "ক্যালকুলেটর" to "calculator", "ঘড়ি" to "clock",
        "ফোন" to "phone", "মেসেজ" to "messages", "প্লে স্টোর" to "play store", "গুগল" to "google",
        "স্পটিফাই" to "spotify", "ইমো" to "imo", "বিকাশ" to "bkash", "নগদ" to "nagad",
        "यूट्यूब" to "youtube", "क्रोम" to "chrome", "कैमरा" to "camera", "गैलरी" to "gallery"
    )

    fun openSettings(): Boolean = start(Intent(Settings.ACTION_SETTINGS))

    fun openCamera(): Boolean =
        start(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) ||
            start(Intent(MediaStore.ACTION_IMAGE_CAPTURE))

    fun openGallery(): Boolean {
        val gallery = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY)
        if (start(gallery)) return true
        return start(Intent(Intent.ACTION_VIEW).setType("image/*"))
    }

    fun openChrome(): Boolean {
        val i = context.packageManager.getLaunchIntentForPackage("com.android.chrome")
        if (i != null && start(i)) return true
        return start(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")))
    }

    fun openUrl(url: String): Boolean = start(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    fun openAppSettingsFor(pkg: String): Boolean =
        start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))

    // ---------- YouTube ----------

    fun openYouTube(): Boolean {
        val i = context.packageManager.getLaunchIntentForPackage("com.google.android.youtube")
        if (i != null && start(i)) return true
        return openUrl("https://www.youtube.com")
    }

    /** Opens YouTube's own search results. The user taps a video, as YouTube requires. */
    fun youtubeSearch(query: String): Boolean {
        val uri = Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query))
        val yt = Intent(Intent.ACTION_VIEW, uri).setPackage("com.google.android.youtube")
        if (start(yt)) return true
        return start(Intent(Intent.ACTION_VIEW, uri))
    }

    /** Sends the standard media pause/play key to whichever app is currently playing. */
    fun mediaKey(keyCode: Int): Boolean = try {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        true
    } catch (e: Exception) {
        false
    }

    fun pauseMusic() = mediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
    fun resumeMusic() = mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
    fun nextTrack() = mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
    fun previousTrack() = mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)

    // ---------- Device helpers (all work without internet) ----------

    fun batteryInfo(bn: Boolean = false): String? = try {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val status = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        if (bn) "ব্যাটারি এখন $level%" + (if (charging) ", চার্জ হচ্ছে।" else "।")
        else "Battery is at $level%" + (if (charging) " and charging." else ".")
    } catch (e: Exception) {
        null
    }

    fun setTorch(on: Boolean): Boolean = try {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        if (id == null) false else {
            cm.setTorchMode(id, on)
            true
        }
    } catch (e: Exception) {
        false
    }

    fun changeVolume(up: Boolean): Boolean = try {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val dir = if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0)
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0)
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI)
        true
    } catch (e: Exception) {
        false
    }

    fun openSettingsAction(action: String): Boolean = start(Intent(action))

    /** Opens the dialer with the number filled in. The user presses call themselves (no permission needed). */
    fun dial(number: String): Boolean = start(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))))

    // ---------- Web ----------

    fun webSearch(query: String): Boolean =
        openUrl("https://www.google.com/search?q=" + Uri.encode(query))

    // ---------- Alarm / timer / reminders ----------

    fun setAlarm(hour: Int, minute: Int, label: String): Boolean = start(
        Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
    ) || start(
        Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label)
    )

    fun setTimer(seconds: Int, label: String): Boolean = start(
        Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
    ) || start(
        Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label)
    ) || try {
        // No clock app accepted the timer: fall back to LIA's own notification.
        scheduleReminder("Timer finished ($label)", System.currentTimeMillis() + seconds * 1000L)
        true
    } catch (e: Exception) {
        false
    }

    /** Schedules an in-app reminder notification (inexact, so no special exact-alarm permission is needed). */
    fun scheduleReminder(text: String, triggerAt: Long): Reminder {
        val r = Reminder(System.currentTimeMillis(), text, triggerAt)
        store.addReminder(r)
        schedule(r)
        return r
    }

    private fun schedule(r: Reminder) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java)
            .putExtra("id", r.id).putExtra("text", r.text)
        val pi = PendingIntent.getBroadcast(
            context, r.id.toInt(), intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.triggerAt, pi)
    }

    fun cancelReminder(id: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(
            context, id.toInt(), Intent(context, ReminderReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        am.cancel(pi)
        store.deleteReminder(id)
    }

    /** Re-registers reminders that are still in the future (alarms are cleared on reboot / app restart). */
    fun rescheduleAll() {
        val now = System.currentTimeMillis()
        store.loadReminders().forEach { if (it.triggerAt > now) schedule(it) else store.deleteReminder(it.id) }
    }

    // ---------- Clipboard & connectivity ----------

    fun clipboardText(): String? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun isOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    // ---------- Permission screens ----------

    fun openAccessibilitySettings(): Boolean = start(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    fun openNotificationSettings(): Boolean = start(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    )

    fun openOwnAppSettings(): Boolean = openAppSettingsFor(context.packageName)
}
