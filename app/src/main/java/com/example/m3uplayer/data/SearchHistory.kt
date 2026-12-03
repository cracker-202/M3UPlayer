package com.example.m3uplayer.data

import android.content.Context
import org.json.JSONArray

class SearchHistory(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(
            "zorrillo_search_history",
            Context.MODE_PRIVATE
        )

    fun recent(): List<String> {
        return try {
            val array = JSONArray(
                prefs.getString("queries", "[]") ?: "[]"
            )

            List(array.length()) {
                array.getString(it)
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun save(query: String) {
        val clean = query.trim().take(150)

        if (clean.isBlank()) return

        val normalized = SmartSearch.normalize(clean)

        val updated = (
            listOf(clean) + recent().filter {
                SmartSearch.normalize(it) != normalized
            }
        ).take(20)

        prefs.edit()
            .putString("queries", JSONArray(updated).toString())
            .apply()
    }

    fun suggestions(query: String): List<String> {
        val clean = query.trim()

        if (clean.isBlank()) {
            return recent().take(5)
        }

        return recent()
            .map { it to SmartSearch.score(clean, it) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(5)
            .map { it.first }
    }

    fun clear() {
        prefs.edit().remove("queries").apply()
    }
}
