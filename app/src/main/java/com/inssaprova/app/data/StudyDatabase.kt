package com.inssaprova.app.data
import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow
@Entity(tableName = "questions")
data class Question(@PrimaryKey val id: Int, val subject: String, val prompt: String, val optionsJson: String, val correctIndex: Int, val explanation: String, val source: String = "Autoral")
@Entity(tableName = "attempts", indices = [Index("questionId")])
data class Attempt(@PrimaryKey(autoGenerate = true) val id: Long = 0, val questionId: Int, val selectedIndex: Int, val correct: Boolean, val createdAt: Long = System.currentTimeMillis())
@Dao interface StudyDao {
 @Query("SELECT * FROM questions ORDER BY id") fun questions(): Flow<List<Question>>
 @Query("SELECT * FROM attempts ORDER BY createdAt DESC") fun attempts(): Flow<List<Attempt>>
 @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun seed(questions: List<Question>)
 @Insert suspend fun addAttempt(attempt: Attempt)
}
@Database(entities = [Question::class, Attempt::class], version = 1, exportSchema = false)
abstract class StudyDatabase : RoomDatabase() {
 abstract fun dao(): StudyDao
 companion object {
  @Volatile private var instance: StudyDatabase? = null
  fun get(context: Context): StudyDatabase = instance ?: synchronized(this) {
   instance ?: Room.databaseBuilder(context.applicationContext, StudyDatabase::class.java, "study.db").build().also { instance = it }
  }
 }
}