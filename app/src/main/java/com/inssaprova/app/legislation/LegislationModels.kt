package com.inssaprova.app.legislation

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Index

data class LegalDocument(
    val id: String,
    val title: String,
    val description: String,
    val sourceUrl: String,
    val updatedAt: String,
    val articles: List<LegalArticle>
)

data class LegalArticle(
    val id: String,
    val number: String,
    val text: String,
    val chapter: String = ""
)

enum class HighlightColor {
    YELLOW, GREEN, BLUE, PINK
}

@Entity(
    tableName = "article_highlights",
    indices = [Index(value = ["lawId", "articleId"])]
)
data class ArticleHighlight(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val lawId: String,
    val articleId: String,
    val color: String = "YELLOW",
    val startOffset: Int = 0,
    val endOffset: Int = -1,
    val selectedText: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "article_notes",
    primaryKeys = ["lawId", "articleId"]
)
data class ArticleNote(
    val lawId: String,
    val articleId: String,
    val note: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "article_favorites",
    primaryKeys = ["lawId", "articleId"]
)
data class ArticleFavorite(
    val lawId: String,
    val articleId: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "reading_history",
    primaryKeys = ["lawId", "articleId"]
)
data class ReadingHistory(
    val lawId: String,
    val articleId: String,
    val lastReadAt: Long = System.currentTimeMillis()
)
