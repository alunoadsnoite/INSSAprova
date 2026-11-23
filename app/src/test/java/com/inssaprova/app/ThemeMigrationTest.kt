package com.inssaprova.app

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class ThemeMigrationTest {
    @Test
    fun migratesThemeAndKeepsOtherPreferences() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val legacy = context.appSettingsPreferences()
        legacy.edit()
            .putString(themeModeKey.name, ThemeMode.DARK.name)
            .putString("developer_name", "Nome de teste")
            .putString("pix_key", "chave-de-teste")
            .commit()

        val preferences = context.themePreferences.data.first()
        assertEquals(ThemeMode.DARK, ThemeMode.fromStored(preferences[themeModeKey]))
        assertEquals("Nome de teste", legacy.getString("developer_name", null))
        assertEquals("chave-de-teste", legacy.getString("pix_key", null))
    }
}
