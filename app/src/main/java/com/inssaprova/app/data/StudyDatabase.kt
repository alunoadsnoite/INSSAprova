package com.inssaprova.app.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "questions")
data class Question(
    @PrimaryKey val id: Int,
    val subject: String,
    val prompt: String,
    val optionsJson: String,
    val correctIndex: Int,
    val explanation: String,
    val source: String = "Autoral",
)

@Entity(tableName = "attempts", indices = [Index("questionId")])
data class Attempt(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val questionId: Int,
    val selectedIndex: Int,
    val correct: Boolean,
    val createdAt: Long = System.currentTimeMillis(),
)

@Dao
interface StudyDao {
    @Query("SELECT * FROM questions ORDER BY id") fun questions(): Flow<List<Question>>
    @Query("SELECT * FROM questions WHERE id IN (:ids)") suspend fun findQuestions(ids: List<Int>): List<Question>
    @Query("SELECT * FROM attempts ORDER BY createdAt DESC, id DESC") fun attempts(): Flow<List<Attempt>>
    @Query("SELECT * FROM study_session WHERE slot = 1") fun session(): Flow<StudySession?>
    @Query("SELECT * FROM study_session WHERE slot = 1") suspend fun loadSession(): StudySession?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun seed(questions: List<Question>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveSession(session: StudySession)
    @Insert suspend fun addAttempts(attempts: List<Attempt>)
}

@Database(entities = [Question::class, Attempt::class, StudySession::class], version = 2, exportSchema = false)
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

        fun get(context: Context): StudyDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, StudyDatabase::class.java, "study.db")
                .addMigrations(addSession)
                .build()
                .also { instance = it }
        }
    }
}
