package com.inssaprova.app.ui

import android.content.Context
import com.inssaprova.app.EncouragementType
import com.inssaprova.app.encouragementMode
import com.inssaprova.app.readEncouragementTypes
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class BackupPreferencesTest {
    @Test
    fun restoresNotebookAndEncouragementAndAcceptsLegacyBackups() {
        val context = RuntimeEnvironment.getApplication()
        val notebook = context.getSharedPreferences("error_notebook_personal", Context.MODE_PRIVATE)
        val encouragement = context.getSharedPreferences("study_encouragement", Context.MODE_PRIVATE)
        notebook.edit().putBoolean("merged_favorite_27", true).putString("note_27", "Rever depois").commit()
        encouragement.edit().putString("mode", "reformed").putBoolean("before", false).commit()
        val backup = JSONObject()
        BackupPreferences.addTo(backup, context)

        notebook.edit().clear().putBoolean("favorite_12", true).commit()
        encouragement.edit().clear().commit()
        BackupPreferences.from(JSONObject()).restore(context)
        assertTrue(notebook.getBoolean("favorite_12", false))

        BackupPreferences.from(backup).restore(context)
        assertTrue(notebook.getBoolean("merged_favorite_27", false))
        assertEquals("Rever depois", notebook.getString("note_27", null))
        assertFalse(notebook.contains("favorite_12"))
        assertEquals("reformed", encouragement.getString("mode", null))
        assertFalse(encouragement.getBoolean("before", true))

        backup.getJSONObject("notebook").put("merged_favorite_27", "true")
        assertTrue(runCatching { BackupPreferences.from(backup) }.isFailure)
    }
    @Test
    fun roundTripsEveryEncouragementCombination() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("study_encouragement", Context.MODE_PRIVATE)
        val types = EncouragementType.entries.toSet()
        val combinations = types.map { setOf(it) } + types.map { types - it } + listOf(types, emptySet())
        combinations.forEach { selection ->
            prefs.edit().putString("mode", selection.encouragementMode()).apply()
            val backup = JSONObject()
            BackupPreferences.addTo(backup, context)
            prefs.edit().clear().apply()
            BackupPreferences.from(backup).restore(context)
            assertEquals(selection, readEncouragementTypes(prefs.getString("mode", null)))
        }

        assertEquals(setOf(EncouragementType.BIBLE, EncouragementType.MOTIVATIONAL), readEncouragementTypes("both"))
        assertNull(readEncouragementTypes("bible+bible"))
        assertNull(readEncouragementTypes("bible+unknown"))
    }
}
