package com.inssaprova.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

// ============================================================
// Etapa 6 - Melhorias Pedagógicas e Estratégias de Aprovação
// ============================================================

// --- Parte B: Questão do Dia ---
@Entity(tableName = "daily_question")
data class DailyQuestionEntity(
    @PrimaryKey val date: String,
    val questionId: Int,
    val subject: String,
    val topic: String,
    val prompt: String,
    val optionsJson: String,
    val correctIndex: Int,
    val explanation: String,
    val source: String,
    val selectedAt: Long,
)

@Entity(tableName = "daily_question_answer")
data class DailyQuestionAnswerEntity(
    @PrimaryKey val date: String,
    val questionId: Int,
    val selectedIndex: Int,
    val correct: Boolean,
    val answeredAt: Long,
    val timeSpentMillis: Long? = null,
)

// --- Parte C: Questão Aleatória ---
@Entity(tableName = "random_question_history")
data class RandomQuestionHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val questionId: Int,
    val subject: String,
    val topic: String,
    val difficulty: String?,
    val answeredAt: Long,
    val correct: Boolean,
)

// --- Parte D: Modo Cebraspe ---
@Entity(tableName = "cebraspe_session")
data class CebraspeSessionEntity(
    @PrimaryKey val sessionId: String,
    val uid: String,
    val title: String,
    val totalQuestions: Int,
    val correctAnswers: Int = 0,
    val wrongAnswers: Int = 0,
    val blankAnswers: Int = 0,
    val netScore: Int = 0,
    val percentCorrect: Double = 0.0,
    val avgTimePerQuestionMillis: Long = 0,
    val startedAt: Long,
    val finishedAt: Long? = null,
    val isFinished: Boolean = false,
    val rulesJson: String,
)

@Entity(tableName = "cebraspe_answer")
data class CebraspeAnswerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val questionId: Int,
    val selectedIndex: Int,
    val correctIndex: Int,
    val isCorrect: Boolean,
    val isBlank: Boolean = false,
    val timeSpentMillis: Long = 0,
    val confidence: Int? = null,
    val answeredAt: Long,
)

// --- Parte E: Simulados Personalizados ---
@Entity(tableName = "custom_simulado")
data class CustomSimuladoEntity(
    @PrimaryKey val simuladoId: String,
    val uid: String,
    val title: String,
    val totalQuestions: Int,
    val disciplines: String, // JSON array
    val subjects: String, // JSON array
    val difficulties: String, // JSON array
    val timeLimitMinutes: Int? = null,
    val isCebraspeModel: Boolean = false,
    val createdAt: Long,
    val startedAt: Long? = null,
    val finishedAt: Long? = null,
    val isFinished: Boolean = false,
    val score: Int = 0,
    val correctAnswers: Int = 0,
    val wrongAnswers: Int = 0,
    val blankAnswers: Int = 0,
    val netScore: Int = 0,
)

@Entity(tableName = "custom_simulado_answer")
data class CustomSimuladoAnswerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val simuladoId: String,
    val questionId: Int,
    val selectedIndex: Int,
    val correctIndex: Int,
    val isCorrect: Boolean,
    val isBlank: Boolean = false,
    val timeSpentMillis: Long = 0,
    val answeredAt: Long,
)

// --- Parte F: Circuitos de Estudo (tabela legada study_trail) ---
@Entity(tableName = "study_trail")
data class StudyTrailEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val subject: String,
    val topic: String,
    val title: String,
    val description: String? = null,
    val theoryText: String? = null,
    val legislationRefs: String? = null, // JSON array
    val flashcardsJson: String? = null, // JSON array
    val easyQuestionsJson: String? = null, // JSON array
    val mediumQuestionsJson: String? = null, // JSON array
    val hardQuestionsJson: String? = null, // JSON array
    val reviewQuestionsJson: String? = null, // JSON array
    val masteryLevel: Int = 0,
    val createdAt: Long,
    val updatedAt: Long,
)

// --- Parte G: Revisão Inteligente / Flashcards ---
@Entity(tableName = "smart_review")
data class SmartReviewEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val questionId: Int,
    val subject: String,
    val topic: String,
    val difficulty: String?,
    val nextReviewAt: Long,
    val intervalDays: Int = 1,
    val repetitionCount: Int = 0,
    val easeFactor: Double = 2.5,
    val lastResult: Int = 0, // 0=wrong, 1=right
    val lastReviewedAt: Long? = null,
    val createdAt: Long,
)

// --- Parte H: Painel de Desempenho ---
@Entity(tableName = "performance_record")
data class PerformanceRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val date: String,
    val questionsAnswered: Int = 0,
    val correctAnswers: Int = 0,
    val wrongAnswers: Int = 0,
    val blankAnswers: Int = 0,
    val netScore: Int = 0,
    val percentCorrect: Double = 0.0,
    val avgTimePerQuestionMillis: Long = 0,
    val subjectsJson: String? = null, // JSON array
    val createdAt: Long,
)

// --- Parte I: Plano de Estudos ---
@Entity(tableName = "study_plan")
data class StudyPlanEntity(
    @PrimaryKey val uid: String,
    val startDate: Long,
    val examDate: Long? = null,
    val daysAvailable: String? = null, // JSON array of available days
    val hoursPerDay: Int = 2,
    val blockMinutes: Int = 30,
    val restDays: String? = null, // JSON array
    val distributionJson: String? = null, // JSON array {subject: percentage}
    val goalsJson: String? = null, // JSON array {subject: dailyGoal}
    val reviewsJson: String? = null, // JSON array of scheduled reviews
    val createdAt: Long,
    val updatedAt: Long,
)
