package com.lia.ai.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Simple private-file JSON storage for chat history, memory, notes and reminders. */
class LocalStore(context: Context) {

    private val dir: File = context.filesDir
    private val lock = Any()

    private fun read(name: String): JSONArray = synchronized(lock) {
        val f = File(dir, name)
        if (!f.exists()) JSONArray() else try {
            JSONArray(f.readText())
        } catch (e: Exception) {
            JSONArray()
        }
    }

    private fun write(name: String, arr: JSONArray) = synchronized(lock) {
        File(dir, name).writeText(arr.toString())
    }

    // ---- Chat history ----
    fun loadChat(): List<ChatMessage> {
        val a = read("chat.json")
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            ChatMessage(o.getLong("id"), o.getString("role"), o.getString("text"), o.getLong("time"))
        }
    }

    fun saveChat(list: List<ChatMessage>) {
        val a = JSONArray()
        // Keep the most recent 300 messages on disk.
        list.takeLast(300).forEach {
            a.put(JSONObject().put("id", it.id).put("role", it.role).put("text", it.text).put("time", it.time))
        }
        write("chat.json", a)
    }

    fun clearChat() = write("chat.json", JSONArray())

    // ---- Memory ----
    fun loadMemory(): List<MemoryItem> {
        val a = read("memory.json")
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            MemoryItem(o.getLong("id"), o.getString("text"), o.getLong("time"))
        }
    }

    fun addMemory(text: String): List<MemoryItem> {
        val list = loadMemory().toMutableList()
        if (list.none { it.text.equals(text, true) }) {
            list += MemoryItem(System.nanoTime(), text, System.currentTimeMillis())
        }
        saveMemory(list)
        return list
    }

    fun deleteMemory(id: Long): List<MemoryItem> {
        val list = loadMemory().filterNot { it.id == id }
        saveMemory(list)
        return list
    }

    fun clearMemory() = write("memory.json", JSONArray())

    private fun saveMemory(list: List<MemoryItem>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("text", it.text).put("time", it.time)) }
        write("memory.json", a)
    }

    // ---- Notes ----
    fun loadNotes(): List<Note> {
        val a = read("notes.json")
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Note(o.getLong("id"), o.getString("text"), o.getLong("time"))
        }
    }

    fun addNote(text: String): List<Note> {
        val list = loadNotes() + Note(System.nanoTime(), text, System.currentTimeMillis())
        saveNotes(list)
        return list
    }

    fun deleteNote(id: Long): List<Note> {
        val list = loadNotes().filterNot { it.id == id }
        saveNotes(list)
        return list
    }

    private fun saveNotes(list: List<Note>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("text", it.text).put("time", it.time)) }
        write("notes.json", a)
    }

    // ---- Reminders ----
    fun loadReminders(): List<Reminder> {
        val a = read("reminders.json")
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Reminder(o.getLong("id"), o.getString("text"), o.getLong("triggerAt"))
        }
    }

    fun addReminder(r: Reminder): List<Reminder> {
        val list = loadReminders() + r
        saveReminders(list)
        return list
    }

    fun deleteReminder(id: Long): List<Reminder> {
        val list = loadReminders().filterNot { it.id == id }
        saveReminders(list)
        return list
    }

    private fun saveReminders(list: List<Reminder>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("text", it.text).put("triggerAt", it.triggerAt)) }
        write("reminders.json", a)
    }
}
