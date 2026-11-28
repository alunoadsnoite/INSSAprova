package com.inssaprova.app.legislation

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface LegislationDao {

    @Query("SELECT * FROM article_highlights ORDER BY createdAt DESC")
    fun highlights(): Flow<List<ArticleHighlight>>

    @Insert
    suspend fun addHighlight(item: ArticleHighlight)

    @Query("DELETE FROM article_highlights WHERE lawId = :lawId AND articleId = :articleId AND startOffset = :start AND endOffset = :end")
    suspend fun deleteRange(lawId: String, articleId: String, start: Int, end: Int)

    @Delete
    suspend fun removeHighlight(item: ArticleHighlight)

    @Query("SELECT * FROM article_notes ORDER BY updatedAt DESC")
    fun notes(): Flow<List<ArticleNote>>

    @Upsert
    suspend fun saveNote(item: ArticleNote)

    @Delete
    suspend fun removeNote(item: ArticleNote)

    @Query("SELECT * FROM article_favorites ORDER BY createdAt DESC")
    fun favorites(): Flow<List<ArticleFavorite>>

    @Upsert
    suspend fun addFavorite(item: ArticleFavorite)

    @Delete
    suspend fun removeFavorite(item: ArticleFavorite)

    @Query("SELECT * FROM reading_history ORDER BY lastReadAt DESC")
    fun history(): Flow<List<ReadingHistory>>

    @Upsert
    suspend fun saveReading(item: ReadingHistory)
}

@Database(
    entities = [
        ArticleHighlight::class,
        ArticleNote::class,
        ArticleFavorite::class,
        ReadingHistory::class
    ],
    version = 1,
    exportSchema = true
)
abstract class LegislationDatabase : RoomDatabase() {

    abstract fun dao(): LegislationDao

    companion object {

        @Volatile
        private var instance: LegislationDatabase? = null

        fun get(context: Context): LegislationDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    LegislationDatabase::class.java,
                    "legislation.db"
                ).build().also {
                    instance = it
                }
            }
    }
}
