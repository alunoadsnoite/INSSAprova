package com.inssaprova.app.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.inssaprova.app.Discipline
import com.inssaprova.app.canonicalQuestionTopic
import com.inssaprova.app.disciplineFor
import com.inssaprova.app.questionTopic
import com.inssaprova.app.unifiedPrevidenciarioTopic
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray

enum class QuestionSource { AUTORAL, CEBRASPE, AVANCADO, COMPLEMENTO, IMPORTADO }

class QuestionOptionsConverter {
    @TypeConverter
    fun decode(value: String): List<String> = JSONArray(value).let { json ->
        List(json.length()) { json.getString(it) }
    }

    @TypeConverter
    fun encode(value: List<String>): String = JSONArray(value).toString()
}

@Entity(tableName = "question_bank")
data class QuestionBank(
    @PrimaryKey val slot: Int = 1,
    val version: Int,
    val remoteVersion: String? = null
)

@Entity(tableName = "questions")
data class Question(
    @PrimaryKey val id: Int,
    val subject: String,
    val prompt: String,
    @ColumnInfo(name = "optionsJson") val options: List<String>,
    val correctIndex: Int,
    val explanation: String,
    val source: String = "Autoral",
    @ColumnInfo(defaultValue = "'IMPORTADO'") val sourceType: QuestionSource = QuestionSource.IMPORTADO,
    val topic: String? = null,
    val discipline: String? = null,
    val subtopic: String? = null,
    val difficulty: String? = null,
    val legalReference: String? = null,
    @ColumnInfo(defaultValue = "0") val active: Boolean = true,
    val canonicalId: Int? = null,
)

@Entity(tableName = "attempts", indices = [Index("questionId"), Index(value = ["syncId"], unique = true)])
data class Attempt(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val questionId: Int,
    val selectedIndex: Int,
    val correct: Boolean,
    val createdAt: Long = System.currentTimeMillis(),
    val durationMillis: Long? = null,
    val confidence: Int? = null,
    @ColumnInfo(defaultValue = "''")
    val syncId: String = java.util.UUID.randomUUID().toString()
)

@Dao
interface StudyDao {
    @Query("SELECT * FROM questions ORDER BY id") fun questions(): Flow<List<Question>>
    @Query("SELECT * FROM questions WHERE id IN (:ids)") suspend fun findQuestions(ids: List<Int>): List<Question>
    @Query("SELECT * FROM attempts ORDER BY createdAt DESC, id DESC") fun attempts(): Flow<List<Attempt>>
    @Query("SELECT * FROM study_session WHERE slot = 1") fun session(): Flow<StudySession?>
    @Query("SELECT * FROM study_session WHERE slot = 1") suspend fun loadSession(): StudySession?
    @Query("SELECT version FROM question_bank WHERE slot = 1") suspend fun bankVersion(): Int?
    @Query("SELECT remoteVersion FROM question_bank WHERE slot = 1")
    suspend fun remoteBankVersion(): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveBankVersion(bank: QuestionBank)
    @Query("UPDATE questions SET active = 0, canonicalId = NULL WHERE active = 1 OR canonicalId IS NOT NULL")
    suspend fun archiveBank()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun seed(questions: List<Question>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveSession(session: StudySession)
    @Insert suspend fun addAttempts(attempts: List<Attempt>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun importSyncedAttempts(attempts: List<Attempt>): List<Long>

    @Query("SELECT * FROM attempts WHERE syncId = :syncId LIMIT 1")
    suspend fun findAttemptBySyncId(syncId: String): Attempt?

    @Query("SELECT * FROM attempts ORDER BY id") suspend fun backupAttempts(): List<Attempt>
    @Query("DELETE FROM attempts") suspend fun clearAttempts()
    @Query("DELETE FROM study_session") suspend fun clearSession()
}

@TypeConverters(QuestionOptionsConverter::class)
@Database(entities = [Question::class, Attempt::class, StudySession::class, QuestionBank::class], version = 13, exportSchema = true)
abstract class StudyDatabase : RoomDatabase() {
    abstract fun dao(): StudyDao

    companion object {
        @Volatile private var instance: StudyDatabase? = null

        private val addSession = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS study_session (
                        slot INTEGER NOT NULL PRIMARY KEY,
                        runId TEXT NOT NULL,
                        title TEXT NOT NULL,
                        questionOrder TEXT NOT NULL,
                        choices TEXT NOT NULL,
                        position INTEGER NOT NULL,
                        deadlineMillis INTEGER,
                        correctPoints INTEGER NOT NULL,
                        wrongPoints INTEGER NOT NULL,
                        finished INTEGER NOT NULL
                    )""".trimIndent()
                )
            }
        }

        private val addBankMetadata = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE questions ADD COLUMN sourceType TEXT NOT NULL DEFAULT 'IMPORTADO'")
                db.execSQL("ALTER TABLE questions ADD COLUMN topic TEXT")
                db.execSQL("CREATE TABLE IF NOT EXISTS question_bank (slot INTEGER NOT NULL PRIMARY KEY, version INTEGER NOT NULL)")
            }
        }

        private val addExamDetails = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE study_session ADD COLUMN basicItems INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE study_session ADD COLUMN flaggedPositions TEXT NOT NULL DEFAULT '[]'")
            }
        }

        private val addAttemptDuration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE attempts ADD COLUMN durationMillis INTEGER")
            }
        }

        private val addQuestionMetadata = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE questions ADD COLUMN discipline TEXT")
                db.execSQL("ALTER TABLE questions ADD COLUMN subtopic TEXT")
                db.execSQL("ALTER TABLE questions ADD COLUMN difficulty TEXT")
                db.execSQL("ALTER TABLE questions ADD COLUMN legalReference TEXT")
            }
        }

        private val addConfidence = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE attempts ADD COLUMN confidence INTEGER")
            }
        }

        internal val unifyPrevidenciarioTopics = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val updates = db.query("SELECT id, subject, source, topic, subtopic FROM questions").use { rows ->
                    buildList {
                        while (rows.moveToNext()) {
                            val subject = rows.getString(1)
                            if (disciplineFor(subject) != Discipline.PREVIDENCIARIO) continue
                            val topic = rows.getString(3)
                            val subtopic = rows.getString(4)
                            val updatedTopic = if (topic.isNullOrBlank()) {
                                unifiedPrevidenciarioTopic(questionTopic(subject, rows.getString(2))) ?: topic
                            } else {
                                canonicalQuestionTopic(subject, topic)
                            }
                            val updatedSubtopic = canonicalQuestionTopic(subject, subtopic)
                            if (updatedTopic != topic || updatedSubtopic != subtopic) {
                                add(arrayOf(updatedTopic, updatedSubtopic, rows.getInt(0)))
                            }
                        }
                    }
                }
                updates.forEach { values ->
                    db.execSQL("UPDATE questions SET topic = ?, subtopic = ? WHERE id = ?", values)
                }
            }
        }

        internal val archiveQuestionVariants = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE questions ADD COLUMN active INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE questions ADD COLUMN canonicalId INTEGER")
            }
        }


        internal val addAttemptSyncId = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE attempts ADD COLUMN syncId TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    "UPDATE attempts SET syncId = lower(hex(randomblob(16))) WHERE syncId = ''"
                )
            }
        }

        internal val addExamElapsedTime = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE study_session ADD COLUMN examElapsedMillis INTEGER")
            }
        }



        internal val addRemoteBankVersion = object : Migration(12, 13) {
            override fun migrate(
                db: androidx.sqlite.db.SupportSQLiteDatabase
            ) {
                db.execSQL(
                    "ALTER TABLE question_bank ADD COLUMN remoteVersion TEXT"
                )
            }
        }

        internal val uniqueAttemptSyncId = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("UPDATE attempts SET syncId = lower(hex(randomblob(16))) WHERE syncId = ''")
                db.execSQL("""
                    UPDATE attempts
                    SET syncId = lower(hex(randomblob(16)))
                    WHERE id NOT IN (
                        SELECT MIN(id) FROM attempts GROUP BY syncId
                    )
                """.trimIndent())
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_attempts_syncId ON attempts(syncId)")
            }
        }

        fun get(context: Context): StudyDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, StudyDatabase::class.java, "study.db")
                .addMigrations(addSession, addBankMetadata, addExamDetails, addAttemptDuration, addQuestionMetadata, addConfidence, unifyPrevidenciarioTopics, archiveQuestionVariants, addExamElapsedTime, addAttemptSyncId, uniqueAttemptSyncId, addRemoteBankVersion)
                .build()
                .also { instance = it }
        }
    }
}
