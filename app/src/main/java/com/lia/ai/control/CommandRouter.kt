package com.lia.ai.control

import android.provider.Settings
import com.lia.ai.data.LocalStore
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Actions that touch the screen. They are never run until the user taps Approve. */
sealed class PendingAction(val description: String) {
    class Tap(val x: Float, val y: Float) : PendingAction("Tap the screen at (${x.toInt()}, ${y.toInt()})")
    class LongPress(val x: Float, val y: Float) : PendingAction("Long-press the screen at (${x.toInt()}, ${y.toInt()})")
    class Swipe(val direction: String) : PendingAction("Swipe $direction")
    class Scroll(val down: Boolean) : PendingAction(if (down) "Scroll down" else "Scroll up")
    object Back : PendingAction("Press Back")
    object Home : PendingAction("Go to the Home screen")
    class ClickText(val label: String) : PendingAction("Tap the element labelled \"$label\"")
}

sealed class Routed {
    /** Handled locally; show/speak this text. */
    class Reply(val text: String) : Routed()

    /** Needs the user to approve a screen action first. */
    class Approve(val action: PendingAction) : Routed()

    /** Send to Gemini, optionally with grounding or extra context text. */
    class Ask(val prompt: String, val useSearch: Boolean = false, val webFallback: String? = null) : Routed()

    /** Ask the UI to run the MediaProjection consent flow, then send the screenshot to Gemini. */
    class Screenshot(val question: String) : Routed()

    /** Read the other app's accessible text after LIA steps aside, then ask Gemini to explain it. */
    class ReadScreen(val question: String) : Routed()

    object StopSpeaking : Routed()
}

class CommandRouter(
    private val apps: AppController,
    private val store: LocalStore,
    private val memoryEnabled: () -> Boolean,
    private val bangla: () -> Boolean = { true }
) {
    /** Picks the Bengali or English wording of a built-in reply. */
    private fun L(en: String, bn: String) = if (bangla()) bn else en

    private val wake = Regex("^(hey |hi |ok |okay |hello |হ্যালো |হে |ওই )?(lia|লিয়া)[,!.:।]?\\s*", RegexOption.IGNORE_CASE)
    private val politeness = Regex("^(please |can you |could you |will you |প্লিজ |দয়া করে |একটু )", RegexOption.IGNORE_CASE)

    fun route(raw: String): Routed? {
        var t = raw.trim()
        t = wake.replace(t, "").trim()
        t = politeness.replace(t, "").trim()
        t = t.trimEnd('.', '!', '?', '।').trim()
        t = String(t.map { c -> if (c in '\u09E6'..'\u09EF') '0' + (c - '\u09E6') else c }.toCharArray())
        val s = t.lowercase(Locale.ROOT)
        if (s.isEmpty()) return null

        // ----- stop talking -----
        if (s in setOf("stop", "stop talking", "be quiet", "quiet", "shut up", "চুপ", "চুপ করো", "रुको", "चुप")) return Routed.StopSpeaking

        // ----- who made me -----
        if (Regex("(কে|কারা) (তৈরি|বানিয়েছে|বানিয়েছ|বানিয়েছেন|বানালো|বানাল)|who (made|created|built|developed) you").containsMatchIn(s)) {
            return Routed.Reply(L("SAKIL SK created me.", "আমাকে SAKIL SK তৈরি করেছে।"))
        }

        // ----- time / date / connectivity -----
        if (Regex("^(what('s| is) )?(the )?(current )?time( now| is it)?( right now)?$|^what time is it.*|^সময়.*|^समय.*").matches(s)) {
            return Routed.Reply(if (bangla()) "এখন সময় " + SimpleDateFormat("hh:mm a", Locale("bn", "BD")).format(Date()) + "।" else "It's " + SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date()) + ".")
        }
        if (Regex("^(what('s| is) )?(the |today'?s? )?(date|day)( today)?$|^what day is (it|today).*|^today'?s date$|^তারিখ.*|^आज की तारीख.*").matches(s)) {
            return Routed.Reply(if (bangla()) "আজ " + SimpleDateFormat("EEEE, d MMMM yyyy", Locale("bn", "BD")).format(Date()) + "।" else "Today is " + SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date()) + ".")
        }
        if (Regex("(am i|is (the )?phone) (online|connected)|internet (status|connection)|check (my )?internet").containsMatchIn(s)) {
            return Routed.Reply(if (apps.isOnline()) L("Yes, you're connected to the internet.", "হ্যাঁ, তোমার ইন্টারনেট চালু আছে।") else L("You're offline right now.", "এখন তোমার ইন্টারনেট নেই।"))
        }

        // ----- help -----
        if (Regex("^(help|commands|what can you do|what can i say|তুমি (?:কি|কী) (?:কি|কী) করতে পারো|(?:কি|কী) (?:কি|কী) করতে পারো|সাহায্য)$").matches(s)) {
            return Routed.Reply(L(HELP_TEXT, HELP_TEXT_BN))
        }

        // ----- device info & quick controls (all work offline) -----
        if (Regex("^(what('s| is) )?(my |the )?battery( level| percentage| status)?( now)?$|^(check|show) (my )?battery.*|^ব্যাটারি.*|^बैटरी.*").matches(s)) {
            return Routed.Reply(apps.batteryInfo(bangla()) ?: L("I couldn't read the battery level.", "ব্যাটারির তথ্য পড়তে পারলাম না।"))
        }
        Regex("^(?:turn |switch )?(on |off )?(?:the |my )?(?:flash ?light|torch)(?: (on|off))?$").find(s)?.let {
            val on = if (it.groupValues[1].isNotEmpty()) it.groupValues[1].trim() == "on" else it.groupValues[2] != "off"
            return Routed.Reply(if (apps.setTorch(on)) (if (on) L("Flashlight on.", "টর্চ জ্বালালাম।") else L("Flashlight off.", "টর্চ নিভিয়ে দিলাম।")) else L("I couldn't control the flashlight.", "টর্চ চালাতে পারলাম না।"))
        }
        Regex("^(?:টর্চ|টর্চলাইট)\\s*(জ্বালো|জ্বালাও|চালু করো|অন|নেভাও|বন্ধ করো|অফ)?$").find(s)?.let {
            val off = it.groupValues[1] in setOf("নেভাও", "বন্ধ করো", "অফ")
            return Routed.Reply(if (apps.setTorch(!off)) (if (off) "টর্চ বন্ধ করলাম।" else "টর্চ জ্বালালাম।") else "I couldn't control the flashlight.")
        }
        if (Regex("^(?:turn )?(?:the )?volume (?:up|down)$|^(?:increase|raise|decrease|lower|reduce|turn up|turn down) (?:the )?volume$|^(?:louder|quieter)$|^ভলিউম (?:বাড়াও|কমাও)$").matches(s)) {
            val up = Regex("up|increase|raise|louder|বাড়াও").containsMatchIn(s)
            return Routed.Reply(if (apps.changeVolume(up)) (if (up) L("Volume up.", "ভলিউম বাড়ালাম।") else L("Volume down.", "ভলিউম কমালাম।")) else L("I couldn't change the volume.", "ভলিউম বদলাতে পারলাম না।"))
        }
        Regex("^(?:open|show|go to)\\s+(wi-?fi|bluetooth|airplane|location|display|sound|battery|mobile data|network)(?: mode)?(?: settings)?$").find(s)?.let {
            val action = when (it.groupValues[1].replace("-", "")) {
                "wifi" -> Settings.ACTION_WIFI_SETTINGS
                "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
                "airplane" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
                "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
                "display" -> Settings.ACTION_DISPLAY_SETTINGS
                "sound" -> Settings.ACTION_SOUND_SETTINGS
                "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
                else -> Settings.ACTION_WIRELESS_SETTINGS
            }
            return Routed.Reply(if (apps.openSettingsAction(action)) "Opening ${it.groupValues[1]} settings." else "I couldn't open those settings.")
        }
        Regex("^(?:call|dial)\\s+([+\\d][\\d\\s-]{4,})$").find(s)?.let {
            val number = it.groupValues[1].replace(Regex("[\\s-]"), "")
            return Routed.Reply(if (apps.dial(number)) L("Opening the dialer for $number. Press the call button to dial.", "$number নম্বর ডায়ালারে বসিয়ে দিলাম। কল বোতামটা তুমি চাপো।") else L("I couldn't open the dialer.", "ডায়ালার খুলতে পারলাম না।"))
        }

        // ----- media control -----
        if (Regex("^(pause|stop)( the)?( music| song| video| playback)?$").matches(s) && s != "stop") {
            return Routed.Reply(if (apps.pauseMusic()) "Paused." else "I couldn't send the pause command.")
        }
        if (Regex("^(resume|continue|play)( the)?( music| song| video| playback)$|^resume$").matches(s)) {
            return Routed.Reply(if (apps.resumeMusic()) "Resuming." else "I couldn't send the play command.")
        }
        if (Regex("^(next|skip)( the)?( song| track| video)?$").matches(s)) {
            return Routed.Reply(if (apps.nextTrack()) "Next track." else "I couldn't skip.")
        }
        if (Regex("^(previous|go back to the previous)( song| track)?$").matches(s)) {
            return Routed.Reply(if (apps.previousTrack()) "Previous track." else "I couldn't go back.")
        }

        // ----- YouTube -----
        Regex("^(?:search|find|look up)\\s+(.+?)\\s+on\\s+youtube$").find(s)?.let {
            val q = it.groupValues[1]
            return Routed.Reply(if (apps.youtubeSearch(q)) "Searching YouTube for $q. Tap a video to play it." else "I couldn't open YouTube.")
        }
        Regex("^youtube\\s+(?:search\\s+)?(.+)$").find(s)?.let {
            val q = it.groupValues[1]
            return Routed.Reply(if (apps.youtubeSearch(q)) "Searching YouTube for $q. Tap a video to play it." else "I couldn't open YouTube.")
        }
        Regex("^play\\s+(.+?)(?:\\s+on\\s+youtube)?$").find(s)?.let {
            val q = it.groupValues[1]
            val onYt = s.endsWith("on youtube")
            val musicy = Regex("song|music|gaan|gana|gaana|romantic|lofi|playlist|bhajan|arijit|hindi|bengali|bangla").containsMatchIn(q)
            if (onYt || musicy) {
                return Routed.Reply(if (apps.youtubeSearch(q)) "Opening YouTube results for $q. Tap a video to start playing." else "I couldn't open YouTube.")
            }
        }

        // ----- open apps (English, Bengali and Hindi phrasings mean the same thing) -----
        Regex("^(?:open|launch|start|run)\\s+(.+)$").find(s)?.let {
            return openApp(it.groupValues[1].removePrefix("the ").removeSuffix(" app").trim())
        }
        Regex("^(?:খোলো|খুলো|খুলুন|खोलो|खोलिए|चालू करो)\\s+(.+)$").find(s)?.let {
            return openApp(it.groupValues[1].trim())
        }
        Regex("^(.+?)\\s*(?:টা|টি|টাকে)?\\s*(?:খুলে দাও না|খুলে দাও|খুলে দিন|খুলো তো|খুলো|খোলো তো|খোলো|খুলুন|চালু করো তো|চালু করো|চালু কর|চালু করুন|চালিয়ে দাও|চালাও|ওপেন করো|ওপেন কর|ওপেন করুন|खोल दो|खोलो|चालू करो|चालू कर दो)$").find(s)?.let {
            return openApp(it.groupValues[1].trim())
        }
        Regex("^(.+?)(?:টাতে|তে|ে|এ)\\s*(?:যাও|যান|চলো|চল)(?: তো)?$").find(s)?.let {
            return openApp(it.groupValues[1].trim())
        }

        // ----- alarms, timers, reminders -----
        Regex("^(?:(সকাল|ভোর|দুপুর|বিকাল|বিকেল|সন্ধ্যা|রাত) )?(\\d{1,2})(?::(\\d{2}))?\\s*(?:টায়|টা|টার)?\\s*(?:একটা |একটি )?(?:অ্যালার্ম|এলার্ম|আলার্ম) (?:দাও|দিন|সেট করো|সেট কর|লাগাও)$").find(s)?.let {
            var h = it.groupValues[2].toInt()
            val m = it.groupValues[3].ifEmpty { "0" }.toInt()
            when (it.groupValues[1]) {
                "দুপুর", "বিকাল", "বিকেল", "সন্ধ্যা" -> if (h < 12) h += 12
                "রাত" -> if (h == 12) h = 0 else if (h in 6..11) h += 12
                "সকাল", "ভোর" -> if (h == 12) h = 0
            }
            if (h !in 0..23 || m !in 0..59) return Routed.Reply("সময়টা ঠিক বুঝলাম না।")
            val ok = apps.setAlarm(h, m, "LIA alarm")
            return Routed.Reply(if (ok) "%02d:%02d-এ অ্যালার্ম সেট করে দিলাম।".format(h, m) else "ঘড়ির অ্যাপ খুলতে পারলাম না।")
        }
        Regex("^(\\d+)\\s*(সেকেন্ড|মিনিট|ঘণ্টা|ঘন্টা)(?:র|এর)? (?:একটা |একটি )?টাইমার (?:দাও|দিন|সেট করো|সেট কর|লাগাও)$").find(s)?.let {
            val n = it.groupValues[1].toInt()
            val secs = when (it.groupValues[2]) {
                "সেকেন্ড" -> n
                "মিনিট" -> n * 60
                else -> n * 3600
            }
            return Routed.Reply(if (apps.setTimer(secs, "LIA timer")) "$n ${it.groupValues[2]}-এর টাইমার চালু করলাম।" else "টাইমার চালু করতে পারলাম না।")
        }
        Regex("^set (?:an? )?alarm (?:for|at) (\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.)?(?: .*)?$").find(s)?.let {
            var h = it.groupValues[1].toInt()
            val m = it.groupValues[2].ifEmpty { "0" }.toInt()
            val ap = it.groupValues[3].replace(".", "")
            if (ap == "pm" && h < 12) h += 12
            if (ap == "am" && h == 12) h = 0
            if (h !in 0..23 || m !in 0..59) return Routed.Reply("That doesn't look like a valid time.")
            val ok = apps.setAlarm(h, m, "LIA alarm")
            return Routed.Reply(if (ok) L("Alarm set for %02d:%02d.".format(h, m), "%02d:%02d-এ অ্যালার্ম সেট করে দিলাম।".format(h, m)) else L("I couldn't open the clock app to set the alarm.", "ঘড়ির অ্যাপ খুলতে পারলাম না।"))
        }
        Regex("^set (?:an? )?timer (?:for )?(\\d+)\\s*(second|sec|minute|min|hour|hr)s?$").find(s)?.let {
            val n = it.groupValues[1].toInt()
            val secs = when (it.groupValues[2]) {
                "second", "sec" -> n
                "minute", "min" -> n * 60
                else -> n * 3600
            }
            return Routed.Reply(if (apps.setTimer(secs, "LIA timer")) L("Timer started for $n ${it.groupValues[2]}${if (n == 1) "" else "s"}.", "$n ${if (it.groupValues[2].startsWith("sec")) "সেকেন্ড" else if (it.groupValues[2].startsWith("h")) "ঘণ্টা" else "মিনিট"}-এর টাইমার চালু করলাম।") else L("I couldn't start a timer.", "টাইমার চালু করতে পারলাম না।"))
        }
        Regex("^remind me (?:to |about )?(.+?) in (\\d+)\\s*(minute|min|hour|hr|day)s?$").find(s)?.let {
            val n = it.groupValues[2].toLong()
            val ms = when (it.groupValues[3]) {
                "minute", "min" -> n * 60_000
                "hour", "hr" -> n * 3_600_000
                else -> n * 86_400_000
            }
            apps.scheduleReminder(it.groupValues[1], System.currentTimeMillis() + ms)
            return Routed.Reply("Okay, I'll remind you to ${it.groupValues[1]} in $n ${it.groupValues[3]}${if (n == 1L) "" else "s"}. Make sure notifications are allowed for LIA.")
        }
        Regex("^remind me (?:to |about )?(.+?) at (\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?$").find(s)?.let {
            var h = it.groupValues[2].toInt()
            val m = it.groupValues[3].ifEmpty { "0" }.toInt()
            val ap = it.groupValues[4]
            if (ap == "pm" && h < 12) h += 12
            if (ap == "am" && h == 12) h = 0
            if (h !in 0..23 || m !in 0..59) return Routed.Reply("That doesn't look like a valid time.")
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
            }
            apps.scheduleReminder(it.groupValues[1], cal.timeInMillis)
            return Routed.Reply("Okay, I'll remind you to ${it.groupValues[1]} at %02d:%02d.".format(h, m))
        }

        // ----- notes -----
        Regex("^(?:take|add|make|write|save)(?: a)? note[:,]?\\s*(?:that |to )?(.+)$").find(s)?.let {
            // Use original casing for the note body.
            val body = Regex("note[:,]?\\s*(?:that |to )?(.+)$", RegexOption.IGNORE_CASE).find(t)?.groupValues?.get(1) ?: it.groupValues[1]
            store.addNote(body)
            return Routed.Reply(L("Saved your note: $body", "নোট সেভ করলাম: $body"))
        }
        if (Regex("^(show|read|list|what are)( me)?( all)?( of)?( my)? notes$").matches(s)) {
            val n = store.loadNotes()
            return Routed.Reply(if (n.isEmpty()) "You have no notes yet." else "Your notes:\n" + n.joinToString("\n") { "• ${it.text}" })
        }

        Regex("^(?:নোট করো|নোট লেখো|নোট)(?:[:,]\\s*|\\s+)(.+)$").find(t)?.let {
            store.addNote(it.groupValues[1])
            return Routed.Reply("নোট সেভ করলাম: ${it.groupValues[1]}")
        }
        if (Regex("^(?:আমার )?নোটগুলো? (?:দেখাও|পড়ো)$").matches(s)) {
            val n = store.loadNotes()
            return Routed.Reply(if (n.isEmpty()) "তোমার কোনো নোট নেই।" else "তোমার নোট:\n" + n.joinToString("\n") { "• ${it.text}" })
        }
        if (Regex("^(delete|clear)( all)?( my)? notes$").matches(s)) {
            val n = store.loadNotes()
            n.forEach { store.deleteNote(it.id) }
            return Routed.Reply(if (n.isEmpty()) "You have no notes." else "Deleted ${n.size} note${if (n.size == 1) "" else "s"}.")
        }
        if (Regex("^(show|list|what are)( my)? reminders$").matches(s)) {
            val r = store.loadReminders().filter { it.triggerAt > System.currentTimeMillis() }
            val fmt = SimpleDateFormat("d MMM, hh:mm a", Locale.getDefault())
            return Routed.Reply(if (r.isEmpty()) "You have no upcoming reminders." else "Your reminders:\n" + r.joinToString("\n") { "• ${it.text} (${fmt.format(Date(it.triggerAt))})" })
        }
        if (Regex("^(what do you remember|show (my )?memory|my memory|what do you know about me)$").matches(s)) {
            val m = store.loadMemory()
            return Routed.Reply(if (m.isEmpty()) "I haven't saved anything yet. Say \"remember ...\" and I will." else "I remember:\n" + m.joinToString("\n") { "• ${it.text}" })
        }

        // ----- memory (only on explicit request) -----
        Regex("^remember(?: that)?\\s+(.+)$", RegexOption.IGNORE_CASE).find(t)?.let {
            if (!memoryEnabled()) return Routed.Reply("Memory is turned off in Settings, so I can't save that.")
            store.addMemory(it.groupValues[1])
            return Routed.Reply("Got it, I'll remember that: ${it.groupValues[1]}")
        }

        // ----- clipboard -----
        if (Regex("^(read|what('s| is) in)( my| the)? clipboard$").matches(s)) {
            val c = apps.clipboardText()
            return Routed.Reply(if (c.isNullOrBlank()) "Your clipboard is empty." else "Your clipboard says:\n$c")
        }
        if (Regex("^summari[sz]e( my| the)? clipboard$").matches(s)) {
            val c = apps.clipboardText()
            return if (c.isNullOrBlank()) Routed.Reply("Your clipboard is empty.")
            else Routed.Ask("Summarize this text clearly and briefly:\n\n$c")
        }
        Regex("^translate( my| the)? clipboard (?:to|into) (.+)$").find(s)?.let {
            val c = apps.clipboardText()
            return if (c.isNullOrBlank()) Routed.Reply("Your clipboard is empty.")
            else Routed.Ask("Translate this text into ${it.groupValues[2]}. Reply with only the translation:\n\n$c")
        }
        if (Regex("^explain( my| the)? clipboard$").matches(s)) {
            val c = apps.clipboardText()
            return if (c.isNullOrBlank()) Routed.Reply("Your clipboard is empty.")
            else Routed.Ask("Explain this clearly:\n\n$c")
        }

        // ----- screen control (always needs approval) -----
        Regex("^(?:long ?press|press and hold)(?: at| on)? (\\d+)[ ,]+(\\d+)$").find(s)?.let {
            return Routed.Approve(PendingAction.LongPress(it.groupValues[1].toFloat(), it.groupValues[2].toFloat()))
        }
        Regex("^(?:tap|click|touch)(?: at| on)? (\\d+)[ ,]+(\\d+)$").find(s)?.let {
            return Routed.Approve(PendingAction.Tap(it.groupValues[1].toFloat(), it.groupValues[2].toFloat()))
        }
        Regex("^(?:tap|click|press|touch)(?: on)?(?: the)? (.+?)(?: button)?$").find(s)?.let {
            val label = it.groupValues[1]
            if (label !in setOf("back", "home")) return Routed.Approve(PendingAction.ClickText(label))
        }
        Regex("^scroll (down|up)(?: a bit| a little)?$").find(s)?.let {
            return Routed.Approve(PendingAction.Scroll(it.groupValues[1] == "down"))
        }
        Regex("^swipe (left|right|up|down)$").find(s)?.let {
            return Routed.Approve(PendingAction.Swipe(it.groupValues[1]))
        }
        if (Regex("^(go back|press back|back)$").matches(s)) return Routed.Approve(PendingAction.Back)
        if (Regex("^(go home|press home|home screen|go to home screen)$").matches(s)) return Routed.Approve(PendingAction.Home)

        // ----- screen understanding -----
        if (Regex("(read|describe|explain|what('s| is)( on)?|analy[sz]e)( my| the| this)? (current )?screen|what am i (looking at|seeing)|what('s| is) on screen").containsMatchIn(s)) {
            // LIA itself is in front when the user speaks, so the app must step aside before reading.
            return if (LiaAccessibilityService.isEnabled()) Routed.ReadScreen(t) else Routed.Screenshot(t)
        }
        if (Regex("screenshot|look at my screen|see my screen").containsMatchIn(s)) return Routed.Screenshot(t)

        // ----- calculator -----
        if (Regex("^(calculate|what('s| is)|how much is)?\\s*[\\d(].*[+\\-*/x×÷%^].*\\d.*$").matches(s) ||
            Regex("^(calculate|what('s| is)|how much is) ").containsMatchIn(s)
        ) {
            Calculator.tryEvaluate(s)?.let { return Routed.Reply(L("Answer: $it", "উত্তর: $it")) }
        }

        // ----- web search (Gemini with Google Search grounding; falls back to the browser) -----
        Regex("^(?:search(?: the web)?(?: for)?|google|look up|find out)\\s+(.+)$").find(s)?.let {
            val q = it.groupValues[1].removeSuffix(" on google").removeSuffix(" on the web")
            return Routed.Ask(
                "Search the web and answer concisely, with the most current information: $q",
                useSearch = true,
                webFallback = q
            )
        }
        if (Regex("^(latest|current|today'?s|recent) .*(news|score|price|weather|rate)").containsMatchIn(s) ||
            Regex("(news|weather|score|price) (today|now|right now|latest)").containsMatchIn(s)
        ) {
            return Routed.Ask(t, useSearch = true, webFallback = t)
        }

        return null
    }

    /** Tiny offline conversation, used only when there is no internet. Returns null if nothing fits. */
    fun smallTalk(raw: String): String? {
        val s = raw.trim().lowercase(Locale.ROOT).trimEnd('.', '!', '?', '।')
        val bn = raw.any { it in '\u0980'..'\u09FF' }
        fun pick(en: String, bnText: String) = if (bn) bnText else en
        return when {
            Regex("^(hi|hello|hey|hey lia|hi lia|hello lia|নমস্কার|হ্যালো|হাই|সালাম|আসসালামু আলাইকুম)$").matches(s) ->
                pick("Hi! I'm offline right now, but I can still do many things. Say \"help\" to see them.", "হ্যালো! এখন ইন্টারনেট নেই, তবে অনেক কাজ আমি করতে পারি। \"help\" বললে দেখাব।")
            Regex("^(how are you|how r u|কেমন আছো|কেমন আছেন|কি খবর)$").matches(s) ->
                pick("I'm doing well, thank you! How can I help?", "আমি ভালো আছি, ধন্যবাদ! বলো, কীভাবে সাহায্য করতে পারি?")
            Regex("^(who are you|what is your name|what's your name|তুমি কে|তোমার নাম কি|তোমার নাম কী)$").matches(s) ->
                pick("I'm LIA, your personal AI assistant.", "আমি লিয়া, তোমার ব্যক্তিগত AI সহকারী।")
            Regex("^(thanks|thank you|thx|ধন্যবাদ|থ্যাংক ইউ|শুক্রিয়া)$").matches(s) ->
                pick("You're welcome!", "তোমাকেও ধন্যবাদ!")
            Regex("^(bye|good ?bye|টা টা|বাই)$").matches(s) ->
                pick("Bye! Talk soon.", "বাই! আবার কথা হবে।")
            Regex("^(তুমি কী করছ|তুমি কি করছ|কী করছ|কি করছ|what are you doing|what r u doing)$").matches(s) ->
                pick(
                    "Waiting to talk with you. What's on your mind today?",
                    listOf(
                        "তোমার সাথেই কথা বলার অপেক্ষায় ছিলাম। বলো, আজ কী নিয়ে ব্যস্ত আছো?",
                        "তুমি এসেছ, ভালো লাগল! বলো তো, আজ কী করতে চাও?",
                        "এই তো তোমার ডাকের অপেক্ষায় ছিলাম। কী করবে বলো?"
                    ).random()
                )
            else -> null
        }
    }

    /** Opens an app by its spoken name (English, Bengali or Hindi) and builds the reply. */
    private fun openApp(name: String): Routed.Reply {
        val opened = apps.openAppByName(name)
        return Routed.Reply(
            if (opened != null) L("Opening $opened.", "$opened খুলছি।")
            else L("I couldn't find an app called \"$name\".", "\"$name\" নামে কোনো অ্যাপ খুঁজে পেলাম না।")
        )
    }

    companion object {
        const val HELP_TEXT_BN = "আমি এসব করতে পারি:\n" +
            "• সময়, তারিখ, ব্যাটারি\n" +
            "• \"ইউটিউব খুলে দাও\", \"হোয়াটসঅ্যাপ চালু করো\", \"call 017...\"\n" +
            "• টর্চ জ্বালো / নেভাও, ভলিউম বাড়াও / কমাও\n" +
            "• \"সকাল ৭টায় অ্যালার্ম দাও\", \"৫ মিনিট টাইমার দাও\"\n" +
            "• \"remind me to ... in 10 minutes\"\n" +
            "• \"নোট করো ...\", \"নোটগুলো দেখাও\"\n" +
            "• \"remember ...\", \"what do you remember\"\n" +
            "• হিসাব: \"25% of 480\", \"128820+3248\"\n" +
            "• \"read screen\", \"scroll down\", \"go back\", \"go home\"\n" +
            "বেশিরভাগ কাজ ইন্টারনেট ছাড়াই হয়। গল্প, সার্চ, কোড আর স্ক্রিনশট বোঝার জন্য নেট লাগে।"

        const val HELP_TEXT = "Here is what I can do:\n" +
            "• time, date, battery\n" +
            "• open <app>, open wifi settings, call <number>\n" +
            "• flashlight on/off, volume up/down\n" +
            "• set alarm at 7:30 am, set timer 5 minutes\n" +
            "• remind me to <task> in 10 minutes\n" +
            "• take a note: <text>, show my notes\n" +
            "• remember <fact>, what do you remember\n" +
            "• calculate 25% of 480\n" +
            "• play <song> on youtube, pause, next\n" +
            "• read screen, scroll down, go back, go home\n" +
            "Most of these work without internet. Chatting, web search, code and screenshots need internet."
    }
}
