package com.inssaprova.app.legislation

import androidx.compose.ui.text.TextRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArticleHighlightTest {
    private val legacy = ArticleHighlight(lawId = "law", articleId = "art-1")

    @Test fun legacyHighlightStillCoversTheArticle() {
        assertEquals(TextRange(0, 7), legacy.rangeIn("Art. 1º"))
    }

    @Test fun highlightUsesTheSavedOccurrenceAndRelocatesUniqueText() {
        val passage = legacy.copy(startOffset = 6, endOffset = 11, selectedText = "saúde")
        assertEquals(TextRange(6, 11), passage.rangeIn("saúde saúde"))
        assertEquals(TextRange(2, 7), passage.rangeIn("A saúde é um direito."))
        assertNull(passage.rangeIn("A saúde e a saúde."))
    }
}
