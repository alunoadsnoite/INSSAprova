package com.inssaprova.app.ui

import android.content.Context
import org.json.JSONObject

private val notebookKey = Regex("(?:merged_)?(favorite|note|reason)_([1-9][0-9]{0,9})")
private val encouragementLocations = listOf("home", "before", "after", "goal")
private val encouragementModes = setOf("bible", "motivational", "both", "reformed", "off")

internal data class BackupPreferences(
    val notebook: Map<String, Any>?,
    val encouragementMode: String?,
    val encouragement: Map<String, Boolean>,
) {
    fun restore(context: Context) {
        notebook?.let { values ->
            val prefs = context.getSharedPreferences("error_notebook_personal", Context.MODE_PRIVATE)
            val editor = prefs.edit()
            prefs.all.keys.filter { notebookKey.matches(it) }.forEach { editor.remove(it) }
            values.forEach { (key, value) ->
                when (value) {
                    is Boolean -> editor.putBoolean(key, value)
                    is String -> editor.putString(key, value)
                }
            }
            editor.apply()
        }
        encouragementMode?.let { mode ->
            val editor = context.getSharedPreferences("study_encouragement", Context.MODE_PRIVATE)
                .edit().putString("mode", mode)
            encouragement.forEach { (key, value) -> editor.putBoolean(key, value) }
            editor.apply()
        }
    }

    companion object {
        fun addTo(root: JSONObject, context: Context) {
            val notebook = JSONObject()
            context.getSharedPreferences("error_notebook_personal", Context.MODE_PRIVATE)
                .all.forEach { (key, value) ->
                    if (notebookKey.matches(key) && (value is Boolean || value is String)) notebook.put(key, value)
                }
            root.put("notebook", notebook)

            val prefs = context.getSharedPreferences("study_encouragement", Context.MODE_PRIVATE)
            val mode = prefs.getString("mode", "both").takeIf { it in encouragementModes } ?: "both"
            val encouragement = JSONObject().put("mode", mode)
            encouragementLocations.forEach { encouragement.put(it, prefs.getBoolean(it, true)) }
            root.put("encouragement", encouragement)
        }

        fun from(root: JSONObject): BackupPreferences {
            val notebook = if (root.has("notebook")) {
                val json = root.getJSONObject("notebook")
                require(json.length() <= 200_000)
                json.keys().asSequence().associateWith { key ->
                    val match = requireNotNull(notebookKey.matchEntire(key))
                    require(match.groupValues[2].toIntOrNull() != null)
                    json.get(key).also { value ->
                        require(if (match.groupValues[1] == "favorite") value is Boolean else value is String)
                    }
                }
            } else null
            val prefs = if (root.has("encouragement")) root.getJSONObject("encouragement") else null
            val mode = prefs?.getString("mode")?.also { require(it in encouragementModes) }
            val locations = if (prefs == null) emptyMap() else encouragementLocations.associateWith { key ->
                prefs.get(key) as? Boolean ?: throw IllegalArgumentException("Preferência de exibição inválida")
            }
            return BackupPreferences(notebook, mode, locations)
        }
    }
}
