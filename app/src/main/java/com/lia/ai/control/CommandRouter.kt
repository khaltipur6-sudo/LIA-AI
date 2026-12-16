package com.lia.ai.control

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
    private val memoryEnabled: () -> Boolean
) {
    private val wake = Regex("^(hey |hi |ok |okay )?lia[,!.:]?\\s*", RegexOption.IGNORE_CASE)
    private val politeness = Regex("^(please |can you |could you |will you )", RegexOption.IGNORE_CASE)

    fun route(raw: String): Routed? {
        var t = raw.trim()
        t = wake.replace(t, "").trim()
        t = politeness.replace(t, "").trim()
        t = t.trimEnd('.', '!', '?', '।').trim()
        val s = t.lowercase(Locale.ROOT)
        if (s.isEmpty()) return null

        // ----- stop talking -----
        if (s in setOf("stop", "stop talking", "be quiet", "quiet", "shut up", "চুপ", "চুপ করো", "रुको", "चुप")) return Routed.StopSpeaking

        // ----- time / date / connectivity -----
        if (Regex("^(what('s| is) )?(the )?(current )?time( now| is it)?( right now)?$|^what time is it.*|^সময়.*|^समय.*").matches(s)) {
            return Routed.Reply("It's " + SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date()) + ".")
        }
        if (Regex("^(what('s| is) )?(the |today'?s? )?(date|day)( today)?$|^what day is (it|today).*|^today'?s date$|^তারিখ.*|^आज की तारीख.*").matches(s)) {
            return Routed.Reply("Today is " + SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date()) + ".")
        }
        if (Regex("(am i|is (the )?phone) (online|connected)|internet (status|connection)|check (my )?internet").containsMatchIn(s)) {
            return Routed.Reply(if (apps.isOnline()) "Yes, you're connected to the internet." else "You're offline right now.")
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

        // ----- open apps -----
        Regex("^(?:open|launch|start|খোলো|খুলো|खोलो|खोलिए)\\s+(.+)$").find(s)?.let {
            val name = it.groupValues[1].removePrefix("the ").removeSuffix(" app").trim()
            val opened = apps.openAppByName(name)
            return Routed.Reply(if (opened != null) "Opening $opened." else "I couldn't find an app called \"$name\".")
        }
        Regex("^(.+?)\\s+(?:খোলো|খুলো|खोलो)$").find(s)?.let {
            val name = it.groupValues[1].trim()
            val opened = apps.openAppByName(name)
            return Routed.Reply(if (opened != null) "Opening $opened." else "I couldn't find an app called \"$name\".")
        }

        // ----- alarms, timers, reminders -----
        Regex("^set (?:an? )?alarm (?:for|at) (\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.)?(?: .*)?$").find(s)?.let {
            var h = it.groupValues[1].toInt()
            val m = it.groupValues[2].ifEmpty { "0" }.toInt()
            val ap = it.groupValues[3].replace(".", "")
            if (ap == "pm" && h < 12) h += 12
            if (ap == "am" && h == 12) h = 0
            if (h !in 0..23 || m !in 0..59) return Routed.Reply("That doesn't look like a valid time.")
            val ok = apps.setAlarm(h, m, "LIA alarm")
            return Routed.Reply(if (ok) "Alarm set for %02d:%02d.".format(h, m) else "I couldn't open the clock app to set the alarm.")
        }
        Regex("^set (?:an? )?timer (?:for )?(\\d+)\\s*(second|sec|minute|min|hour|hr)s?$").find(s)?.let {
            val n = it.groupValues[1].toInt()
            val secs = when (it.groupValues[2]) {
                "second", "sec" -> n
                "minute", "min" -> n * 60
                else -> n * 3600
            }
            return Routed.Reply(if (apps.setTimer(secs, "LIA timer")) "Timer started for $n ${it.groupValues[2]}${if (n == 1) "" else "s"}." else "I couldn't start a timer.")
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
            return Routed.Reply("Saved your note: $body")
        }
        if (Regex("^(show|read|list|what are)( me)?( all)?( of)?( my)? notes$").matches(s)) {
            val n = store.loadNotes()
            return Routed.Reply(if (n.isEmpty()) "You have no notes yet." else "Your notes:\n" + n.joinToString("\n") { "• ${it.text}" })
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
            Calculator.tryEvaluate(s)?.let { return Routed.Reply("$t = $it") }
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
}
