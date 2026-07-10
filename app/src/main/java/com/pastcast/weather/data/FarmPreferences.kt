package com.pastcast.weather.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

object FarmPreferences {
    private const val PREFS_NAME = "farmercast-farm"
    private const val KEY_CROP_PROFILE = "cropProfile"
    private const val KEY_NOTES = "notes"
    val cropProfiles = listOf("General", "Corn", "Soybeans", "Hay", "Wheat", "Vegetables", "Orchard", "Pasture")

    fun cropProfile(context: Context): String {
        val value = prefs(context).getString(KEY_CROP_PROFILE, cropProfiles.first()) ?: cropProfiles.first()
        return if (value in cropProfiles) value else cropProfiles.first()
    }

    fun setCropProfile(context: Context, profile: String) {
        prefs(context).edit().putString(KEY_CROP_PROFILE, profile.takeIf { it in cropProfiles } ?: cropProfiles.first()).apply()
    }

    fun notes(context: Context): List<FarmNote> {
        val json = prefs(context).getString(KEY_NOTES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(json)
            List(array.length()) {
                val item = array.getJSONObject(it)
                FarmNote(
                    date = item.optString("date", LocalDate.now().toString()),
                    text = item.optString("text")
                )
            }.filter { it.text.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    fun addNote(context: Context, text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return
        val updated = (notes(context) + FarmNote(LocalDate.now().toString(), trimmed)).takeLast(30)
        saveNotes(context, updated)
    }

    fun removeNote(context: Context, note: FarmNote) {
        saveNotes(context, notes(context).filterNot { it == note })
    }

    private fun saveNotes(context: Context, notes: List<FarmNote>) {
        val json = JSONArray(notes.map { JSONObject().put("date", it.date).put("text", it.text) })
        prefs(context).edit().putString(KEY_NOTES, json.toString()).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}

data class FarmNote(
    val date: String,
    val text: String
)
