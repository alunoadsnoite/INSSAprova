package com.inssaprova.app

import com.inssaprova.app.data.Question
import org.junit.Assert.*
import org.junit.Test

class QuestionClassifierTest {
    private fun q(subject: String, prompt: String, topic: String?, difficulty: String? = "Não classificada") =
        Question(1, subject, prompt, listOf("Certo", "Errado"), 0, "Explicação.", topic = topic, difficulty = difficulty)

    @Test fun infersTopicForGenericImportedQuestion() {
        val question = q("Direito Previdenciário",
            "A pensão por morte é devida ao conjunto dos dependentes do segurado falecido.",
            "Seguridade Social: origem, evolução e princípios")
        assertEquals("Pensão por morte e auxílio-reclusão", effectiveTopic(question))
    }
    @Test fun keepsSpecificTopic() {
        val question = q("Direito Previdenciário", "Sobre pensão por morte...", "Carência")
        assertEquals("Carência", effectiveTopic(question))
    }
    @Test fun unknownSubjectIsQuarantinedNotPrevidenciario() {
        assertEquals(Discipline.DESCONHECIDA, disciplineFor("Matemática Financeira"))
        assertEquals(Discipline.PREVIDENCIARIO, disciplineFor("Direito Previdenciário"))
        assertEquals(Discipline.PREVIDENCIARIO, disciplineFor("Empregado"))
        assertEquals(mapOf("Geografia" to 2),
            unknownSubjectCounts(listOf("Geografia", "Português", "Geografia")))
        assertFalse(Discipline.DESCONHECIDA in knownDisciplines)
    }
    @Test fun infersDifficultyOnlyWhenUnclassified() {
        val hard = q("Direito Previdenciário",
            "Exceto nas hipóteses previstas na Lei nº 8.213/1991, art. 25, o segurado com 12 contribuições e carência cumprida em 2024 não fará jus ao benefício, salvo disposição expressa em contrário devidamente fundamentada no decreto regulamentador aplicável ao caso concreto analisado.",
            null).copy(options = listOf("A".repeat(100), "B", "C", "D", "E"),
                explanation = "x".repeat(800))
        assertEquals("Difícil", effectiveDifficulty(hard))
        assertEquals("Fácil", effectiveDifficulty(q("Português", "O céu é azul.", null)))
        assertEquals("Médio", effectiveDifficulty(q("Português", "Texto.", null, difficulty = "Médio")))
        assertNull(effectiveDifficulty(q("Português", "Texto.", null, difficulty = "Extrema")))
    }
}
