package com.inssaprova.app.legislation

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class LegislationRepository(context: Context) {

    private val appContext = context.applicationContext
    private val dao = LegislationDatabase.get(appContext).dao()

    val highlights = dao.highlights()
    val notes = dao.notes()
    val favorites = dao.favorites()
    val history = dao.history()

    suspend fun loadDocuments(): List<LegalDocument> =
        withContext(Dispatchers.IO) {

            val files = appContext.assets
                .list("legislation")
                .orEmpty()
                .filter { it.endsWith(".json") }
                .sorted()

            files.map { file ->

                val content = appContext.assets
                    .open("legislation/$file")
                    .bufferedReader()
                    .use { it.readText() }

                val json = JSONObject(content)
                val articles = json.getJSONArray("articles")

                LegalDocument(
                    id = json.getString("id"),
                    title = json.getString("title"),
                    description = json.getString("description"),
                    sourceUrl = json.getString("sourceUrl"),
                    updatedAt = json.getString("updatedAt"),
                    articles = List(articles.length()) { index ->
                        val article = articles.getJSONObject(index)

                        LegalArticle(
                            id = article.getString("id"),
                            number = article.getString("number"),
                            text = article.getString("text"),
                            chapter = article.optString("chapter")
                        )
                    }
                )
            }
        }

    suspend fun addHighlight(item: ArticleHighlight) {
        dao.addHighlight(item)
    }

    suspend fun removeHighlight(item: ArticleHighlight) {
        dao.removeHighlight(item)
    }

    suspend fun saveNote(item: ArticleNote) {
        dao.saveNote(item)
    }

    suspend fun removeNote(item: ArticleNote) {
        dao.removeNote(item)
    }

    suspend fun addFavorite(item: ArticleFavorite) {
        dao.addFavorite(item)
    }

    suspend fun removeFavorite(item: ArticleFavorite) {
        dao.removeFavorite(item)
    }

    suspend fun saveReading(lawId: String, articleId: String) {
        dao.saveReading(
            ReadingHistory(
                lawId = lawId,
                articleId = articleId
            )
        )
    }
}
