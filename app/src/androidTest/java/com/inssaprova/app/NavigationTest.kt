package com.inssaprova.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class NavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun opensResultsAndStudyHelp() {
        compose.onNodeWithText("Resultados").performClick()
        compose.onNodeWithText("Seu desempenho").assertIsDisplayed()
        compose.onNodeWithText("Configurações").performClick()
        compose.onNodeWithText("Como estudar com o app").performClick()
        compose.onNodeWithText("Fechar").assertIsDisplayed()
    }
}
