package com.inssaprova.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class SessionTest {
    @Test
    fun upgradesAndMaintainsStudyAndExamProgress() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("study.db")
        context.openOrCreateDatabase("study.db", Context.MODE_PRIVATE, null).use { db ->
            db.execSQL("CREATE TABLE questions (id INTEGER NOT NULL PRIMARY KEY, subject TEXT NOT NULL, prompt TEXT NOT NULL, optionsJson TEXT NOT NULL, correctIndex INTEGER NOT NULL, explanation TEXT NOT NULL, source TEXT NOT NULL)")
            db.execSQL("CREATE TABLE attempts (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, questionId INTEGER NOT NULL, selectedIndex INTEGER NOT NULL, correct INTEGER NOT NULL, createdAt INTEGER NOT NULL)")
            db.execSQL("CREATE INDEX index_attempts_questionId ON attempts (questionId)")
            db.execSQL("INSERT INTO attempts (questionId, selectedIndex, correct, createdAt) VALUES (1, 1, 0, 10)")
            db.version = 1
        }
        val storage = StudyDatabase.get(context).dao()
        val first = Question(1, "Português", "Questão 1", listOf("Certo", "Errado"), 0, "Explicação")
        val second = first.copy(id = 2, correctIndex = 1)
        storage.seed(listOf(first, second))
        val repo = StudyRepository(context)
        assertEquals(1, repo.attempts.first().size)
        repo.start("Estudo", listOf(2, 1), null, 1, -1, false)
        val initial = storage.loadSession()!!
        assertEquals(listOf(2, 1), initial.questionIds())
        assertEquals(listOf<Int?>(null, null), initial.answers())
        repo.start("Outra sessão", listOf(1), null, 1, -1, false)
        assertEquals(initial.runId, storage.loadSession()!!.runId)
        repo.choose(initial.runId, 0, second, 1)
        repo.choose(initial.runId, 0, second, 0)
        repo.move(initial.runId, 0, 1)
        val reopened = StudyRepository(context).session.first()!!
        assertEquals(1, reopened.position)
        assertEquals(listOf(1, null), reopened.answers())
        repo.move(initial.runId, 1, 0)
        assertEquals(0, storage.loadSession()!!.position)
        repo.choose(initial.runId, 0, second, 0)
        repo.move(initial.runId, 0, 1)
        assertEquals(listOf(1, null), storage.loadSession()!!.answers())
        assertEquals(2, repo.attempts.first().size)
        repo.complete(initial.runId)
        assertFalse(storage.loadSession()!!.finished)
        repo.choose(initial.runId, 1, first, 0)
        repo.complete(initial.runId)
        assertTrue(storage.loadSession()!!.finished)
        assertEquals(3, repo.attempts.first().size)

        repo.start("Simulado", listOf(1, 2), 15, 2, -1, false)
        val exam = storage.loadSession()!!
        repo.choose(exam.runId, 0, first, 1)
        repo.choose(exam.runId, 0, first, 0)
        repo.move(exam.runId, 0, 1)
        repo.choose(exam.runId, 1, second, 1)
        repo.choose(exam.runId, 1, second, null)
        val saved = storage.loadSession()!!
        assertEquals(listOf(0, null), saved.answers())
        assertEquals(3, repo.attempts.first().size)
        storage.saveSession(saved.copy(deadlineMillis = System.currentTimeMillis() - 1))
        repo.expire(exam.runId)
        repo.expire(exam.runId)
        assertTrue(storage.loadSession()!!.finished)
        assertEquals(4, repo.attempts.first().size)
        assertTrue(repo.attempts.first().first().correct)

        repo.start(RANDOM_QUESTION_TITLE, listOf(1), null, 1, -1, false)
        val random = storage.loadSession()!!
        assertTrue(random.isRandomQuestion)
        assertFalse(random.finished)
        repo.choose(random.runId, 0, first, 0)
        repo.choose(random.runId, 0, first, 1)
        val answered = storage.loadSession()!!
        assertTrue(answered.finished)
        assertEquals(listOf(0), answered.answers())
        assertEquals(5, repo.attempts.first().size)

        repo.start(RANDOM_QUESTION_TITLE, listOf(2), null, 1, -1, false, expectedRunId = random.runId)
        val next = storage.loadSession()!!
        assertEquals(listOf(2), next.questionIds())
        assertFalse(next.finished)
        repo.start(RANDOM_QUESTION_TITLE, listOf(1), null, 1, -1, true, expectedRunId = random.runId)
        assertEquals(next.runId, storage.loadSession()!!.runId)

        val fullIds = (1..FULL_EXAM_ITEMS).toList()
        storage.seed(fullIds.drop(2).map { first.copy(id = it) })
        repo.start("Simulado completo", fullIds, FULL_EXAM_MINUTES, 1, -1, true, fullExam = true)
        val full = storage.loadSession()!!
        assertEquals(BASIC_ITEMS, full.basicItems)
        assertEquals(fullIds, full.questionIds())
        val expectedErrors = (3..47).toList()
        for (id in expectedErrors) {
            val position = id - 1
            repo.move(full.runId, storage.loadSession()!!.position, position)
            repo.choose(full.runId, position, first.copy(id = id), 1)
        }
        repo.setFlag(full.runId, 119, true)
        repo.move(full.runId, storage.loadSession()!!.position, 119)
        val resumed = StudyRepository(context).session.first()!!
        assertEquals(119, resumed.position)
        assertEquals(setOf(119), resumed.flags())
        repo.setFlag(full.runId, 119, false)
        repo.choose(full.runId, 119, first.copy(id = 120), 0)
        repo.complete(full.runId)
        assertTrue(storage.loadSession()!!.finished)
        assertTrue(storage.loadSession()!!.flags().isEmpty())
        val finished = storage.loadSession()!!
        assertTrue(requireNotNull(finished.examElapsedMillis) in 0 until FULL_EXAM_MINUTES * 60_000L)
        assertEquals(6 + expectedErrors.size, repo.attempts.first().size)

        repo.startExamErrorReview(exam.runId)
        assertEquals(full.runId, storage.loadSession()!!.runId)
        repo.startExamErrorReview(full.runId)
        val review = storage.loadSession()!!
        assertFalse(review.isExam)
        assertEquals(expectedErrors, review.questionIds())
        assertTrue(review.answers().all { it == null })
        assertEquals(6 + expectedErrors.size, repo.attempts.first().size)
        repo.startExamErrorReview(full.runId)
        assertEquals(review.runId, storage.loadSession()!!.runId)

        repo.start("Simulado completo", fullIds, FULL_EXAM_MINUTES, 1, -1, true, fullExam = true)
        val expiring = storage.loadSession()!!
        storage.saveSession(expiring.copy(deadlineMillis = System.currentTimeMillis() - 10_000L))
        repo.expire(expiring.runId)
        assertEquals(FULL_EXAM_MINUTES * 60_000L, storage.loadSession()!!.examElapsedMillis)
        repo.startExamErrorReview(expiring.runId)
        assertEquals(expiring.runId, storage.loadSession()!!.runId)

        repo.start("Simulado completo", fullIds, FULL_EXAM_MINUTES, 1, -1, true, fullExam = true)
        val backupExam = storage.loadSession()!!
        repo.setFlag(backupExam.runId, 1, true)
        repo.choose(backupExam.runId, 0, first, 0)
        repo.move(backupExam.runId, 0, 1)
        val expectedSession = storage.loadSession()!!
        val beforeRestore = repo.attempts.first()
        val backup = repo.exportHistory()
        assertEquals(beforeRestore.size, repo.validateHistory(backup))
        assertTrue(runCatching { repo.restoreHistory(backup) }.isFailure)
        assertEquals(expectedSession, storage.loadSession())
        repo.complete(backupExam.runId)

        val invalid = org.json.JSONObject(backup).apply {
            getJSONObject("session").getJSONArray("choices").put(0, 7)
        }.toString()
        val localSession = storage.loadSession()
        val localAttempts = repo.attempts.first()
        assertTrue(runCatching { repo.restoreHistory(invalid) }.isFailure)
        assertEquals(localSession, storage.loadSession())
        assertEquals(localAttempts, repo.attempts.first())

        repo.restoreHistory(backup)
        assertEquals(expectedSession, storage.loadSession())
        assertEquals(beforeRestore, repo.attempts.first())
        repo.complete(backupExam.runId)

        val legacyBackup = org.json.JSONObject(backup).apply {
            put("version", 1)
            remove("session")
        }.toString()
        repo.restoreHistory(legacyBackup)
        assertNull(storage.loadSession())
        val restoredLegacy = repo.attempts.first()
        assertEquals(
            beforeRestore.map { it.copy(syncId = "") },
            restoredLegacy.map { it.copy(syncId = "") }
        )
        assertTrue(restoredLegacy.all { it.syncId.isNotBlank() })
        assertEquals(
            restoredLegacy.size,
            restoredLegacy.map { it.syncId }.toSet().size
        )
    }
}
