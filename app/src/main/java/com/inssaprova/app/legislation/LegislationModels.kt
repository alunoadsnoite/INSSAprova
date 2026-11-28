package com.inssaprova.app.legislation

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Index
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange

data class LegalDocument(
    val id: String,
    val title: String,
    val description: String,
    val sourceUrl: String,
    val updatedAt: String,
    val edition: String,
    val group: String,
    val articles: List<LegalArticle>
)

data class LegalArticle(
    val id: String,
    val number: String,
    val text: String,
    val chapter: String = ""
)

enum class HighlightColor(val label: String, val ink: Color) {
    YELLOW("Amarelo", Color(0xFFFFE082)),
    GREEN("Verde", Color(0xFFA5D6A7)),
    BLUE("Azul", Color(0xFF90CAF9)),
    PINK("Rosa", Color(0xFFF48FB1))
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

internal fun ArticleHighlight.rangeIn(text: String): TextRange? {
    if (endOffset == -1) return TextRange(0, text.length).takeUnless { it.collapsed }
    if (startOffset >= 0 && endOffset <= text.length && endOffset > startOffset &&
        text.substring(startOffset, endOffset) == selectedText
    ) return TextRange(startOffset, endOffset)
    val found = selectedText.takeIf { it.isNotBlank() }?.let { text.indexOf(it) } ?: return null
    return if (found >= 0 && text.indexOf(selectedText, found + 1) < 0)
        TextRange(found, found + selectedText.length) else null
}
