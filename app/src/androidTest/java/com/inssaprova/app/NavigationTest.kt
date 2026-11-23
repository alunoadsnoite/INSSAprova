package com.inssaprova.app

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class NavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun keepsTextSizeAfterActivityRecreation() {
        compose.onNodeWithText("Configurações").performClick()
        compose.onNodeWithText("Máximo (200%)").performScrollTo().performClick()
        compose.onNodeWithText("Máximo (200%)").assertIsSelected()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Máximo (200%)").performScrollTo().assertIsSelected()
        compose.onNodeWithText("Padrão (100%)").performScrollTo().performClick()
        compose.onNodeWithText("Padrão (100%)").assertIsSelected()
    }

    @Test
    fun opensResultsAndStudyHelp() {
        compose.onNodeWithText("Resultados").performClick()
        compose.onNodeWithText("Seu desempenho").assertIsDisplayed()
        compose.onNodeWithText("Configurações").performClick()
        compose.onNodeWithText("Como estudar com o app").performClick()
        compose.onNodeWithText("Fechar").assertIsDisplayed()
    }
    @Test
    fun searchesWithoutAccentsAndOpensOneQuestion() {
        compose.waitUntil(45_000) {
            compose.onAllNodesWithText("11.000 questões offline").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Buscar questões").performScrollTo().performClick()
        compose.onNodeWithText("Palavra-chave, matéria, subtema ou fonte")
            .performTextInput("qual e o nucleo do sujeito")
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText("Os candidatos estudaram bastante", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Os candidatos estudaram bastante", substring = true)
            .performScrollTo().performClick()
        compose.onNodeWithText("Resolver questão").performClick()
        if (compose.onAllNodesWithText("Substituir").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Substituir").performClick()
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Os candidatos estudaram bastante", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Os candidatos estudaram bastante", substring = true).assertIsDisplayed()
    }
}
