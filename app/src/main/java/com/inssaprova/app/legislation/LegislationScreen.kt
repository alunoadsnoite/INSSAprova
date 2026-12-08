package com.inssaprova.app.legislation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun LegislationLibrary() {
    val context = LocalContext.current
    val repository = remember(context) {
        LegislationRepository(context)
    }
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current

    var documents by remember {
        mutableStateOf<List<LegalDocument>>(emptyList())
    }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    var selectedLaw by rememberSaveable {
        mutableStateOf<String?>(null)
    }
    var search by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("Todos") }

    val highlights by repository.highlights.collectAsState(emptyList())
    val favorites by repository.favorites.collectAsState(emptyList())
    val notes by repository.notes.collectAsState(emptyList())
    val history by repository.history.collectAsState(emptyList())

    LaunchedEffect(repository) {
        try {
            documents = repository.loadDocuments()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Erro ao carregar legislação"
        } finally {
            loading = false
        }
    }

    val librarySections = listOf("Prioridade principal", "Normas por benefício e assunto", "Legislação complementar")
    val marksByArticle = remember(highlights) { highlights.groupBy { it.lawId to it.articleId } }
    val favoritesByArticle = remember(favorites) { favorites.associateBy { it.lawId to it.articleId } }
    val notesByArticle = remember(notes) { notes.associateBy { it.lawId to it.articleId } }
    val historyByArticle = remember(history) { history.associateBy { it.lawId to it.articleId } }
    val articles = remember(documents, selectedLaw, search, filter, marksByArticle, favoritesByArticle, notesByArticle, historyByArticle) {
        val query = search.trim()
        documents.asSequence()
            .filter { selectedLaw == null || it.id == selectedLaw }
            .flatMap { law -> law.articles.asSequence().map { law to it } }
            .filter { (law, article) ->
                val key = law.id to article.id
                val matches = query.isBlank() ||
                    article.number.contains(query, true) ||
                    article.text.contains(query, true) ||
                    law.title.contains(query, true) ||
                    law.description.contains(query, true)
                matches && when (filter) {
                    "Favoritos" -> key in favoritesByArticle
                    "Marcados" -> key in marksByArticle
                    "Anotações" -> key in notesByArticle
                    "Recentes" -> key in historyByArticle
                    else -> true
                }
            }.toList().let { matches ->
                if (filter == "Recentes") matches.sortedByDescending { (law, article) ->
                    historyByArticle[law.id to article.id]?.lastReadAt
                } else matches
            }
    }
    BackHandler(enabled = selectedLaw != null) { selectedLaw = null }

    Column(Modifier.fillMaxSize()) {
        Text(
            "Biblioteca de legislação",
            style = MaterialTheme.typography.headlineSmall
        )

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("Pesquisar artigo ou palavra") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        ScrollableTabRow(
            selectedTabIndex = listOf(
                "Todos", "Favoritos", "Marcados",
                "Anotações", "Recentes"
            ).indexOf(filter).coerceAtLeast(0)
        ) {
            listOf(
                "Todos", "Favoritos", "Marcados",
                "Anotações", "Recentes"
            ).forEach { item ->
                Tab(
                    selected = filter == item,
                    onClick = { filter = item },
                    text = { Text(item) }
                )
            }
        }

        if (loading) {
            CircularProgressIndicator()
        } else if (error != null) {
            Text(error.orEmpty())
        } else if (documents.isEmpty()) {
            Text("Nenhuma legislação disponível.")
        } else {
            if (selectedLaw != null) {
                TextButton(onClick = {
                    selectedLaw = null
                }) {
                    Text("Voltar à biblioteca")
                }
            }

            val listState = key(selectedLaw, filter, search) { androidx.compose.foundation.lazy.rememberLazyListState() }
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (
                    selectedLaw == null &&
                    search.isBlank() &&
                    filter == "Todos"
                ) {
                    val unavailableCount = documents.count { it.articles.isEmpty() }
                    if (unavailableCount > 0) {
                        item { Text("Normas com texto indisponível: $unavailableCount") }
                    }
                    librarySections.forEach { section ->
                        val laws = documents.filter { it.group == section && it.articles.isNotEmpty() }
                        if (laws.isNotEmpty()) item { Text(section, style = MaterialTheme.typography.titleMedium) }
                        items(laws, key = { it.id }) { law ->
                            Card(
                                onClick = { selectedLaw = law.id },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(16.dp)) {
                                    Text(law.title, style = MaterialTheme.typography.titleMedium)
                                    Text(law.description)
                                    Text(law.edition)
                                    Text("${law.articles.size} artigos offline")
                                }
                            }
                        }
                    }
                } else {
                    if (selectedLaw != null) {
                        documents.firstOrNull { it.id == selectedLaw }?.let { law ->
                            item {
                                Text(law.title, style = MaterialTheme.typography.titleLarge)
                                Text(law.edition)
                                Text("Data registrada no catálogo: ${law.updatedAt.removePrefix("Consulta em ")}")
                                TextButton(onClick = { uriHandler.openUri(law.sourceUrl) }) {
                                    Text("Abrir texto na fonte oficial")
                                }
                            }
                        }
                    }
                    if (articles.isEmpty()) {
                        item { Text("Nenhum artigo encontrado.") }
                    }

                    items(
                        articles,
                        key = { "${it.first.id}:${it.second.id}" }
                    ) { (law, article) ->

                        val key = law.id to article.id
                        val marks = marksByArticle[key].orEmpty()
                        val favorite = favoritesByArticle[key]
                        val note = notesByArticle[key]

                        LegalArticleCard(
                            law = law,
                            article = article,
                            highlights = marks,
                            favorite = favorite != null,
                            note = note?.note.orEmpty(),
                            onHighlight = { color, range ->
                                scope.launch {
                                    repository.markPassage(law.id, article, color, range.min, range.max)
                                }
                            },
                            onToggleArticle = {
                                scope.launch {
                                    val wholeMarks = marks.filter {
                                        it.startOffset == 0 &&
                                            (it.endOffset == -1 || it.endOffset == article.text.length)
                                    }
                                    if (wholeMarks.isEmpty()) {
                                        repository.markPassage(
                                            law.id, article, HighlightColor.YELLOW,
                                            0, article.text.length
                                        )
                                    } else {
                                        wholeMarks.forEach { repository.removeHighlight(it) }
                                    }
                                }
                            },
                            onRemoveHighlight = { mark ->
                                scope.launch { repository.removeHighlight(mark) }
                            },
                            onFavorite = {
                                scope.launch {
                                    if (favorite == null) {
                                        repository.addFavorite(
                                            ArticleFavorite(
                                                law.id, article.id
                                            )
                                        )
                                    } else {
                                        repository.removeFavorite(favorite)
                                    }
                                }
                            },
                            onNote = { value ->
                                scope.launch {
                                    if (value.isBlank()) {
                                        note?.let {
                                            repository.removeNote(it)
                                        }
                                    } else {
                                        repository.saveNote(
                                            ArticleNote(
                                                law.id,
                                                article.id,
                                                value
                                            )
                                        )
                                    }
                                }
                            },
                            onRead = {
                                scope.launch {
                                    repository.saveReading(
                                        law.id, article.id
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegalArticleCard(
    law: LegalDocument,
    article: LegalArticle,
    highlights: List<ArticleHighlight>,
    favorite: Boolean,
    note: String,
    onHighlight: (HighlightColor, TextRange) -> Unit,
    onToggleArticle: () -> Unit,
    onRemoveHighlight: (ArticleHighlight) -> Unit,
    onFavorite: () -> Unit,
    onNote: (String) -> Unit,
    onRead: () -> Unit
) {
    var editingNote by rememberSaveable {
        mutableStateOf(false)
    }
    var draft by rememberSaveable {
        mutableStateOf("")
    }

    var selecting by rememberSaveable { mutableStateOf(false) }
    var selection by remember(article.text) { mutableStateOf(TextFieldValue(article.text)) }
    var color by rememberSaveable { mutableStateOf(HighlightColor.YELLOW) }
    val markedText = remember(article.text, highlights) {
        buildAnnotatedString {
            append(article.text)
            highlights.asReversed().forEach { mark ->
                val range = mark.rangeIn(article.text)
                val palette = HighlightColor.entries.firstOrNull { it.name == mark.color }
                if (range != null && palette != null) {
                    addStyle(
                        SpanStyle(background = palette.ink, color = Color(0xFF202020)),
                        range.min, range.max
                    )
                }
            }
        }
    }

    val wholeArticleMarked = highlights.any {
        it.startOffset == 0 &&
            (it.endOffset == -1 || it.endOffset == article.text.length)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (wholeArticleMarked)
                MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceContainerHighest
        )
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(law.title)
            if (article.chapter.isNotBlank()) {
                Text(article.chapter, style = MaterialTheme.typography.labelSmall)
            }
            Text(
                if (article.id.startsWith("reg-")) "${article.number} · Regulamento" else article.number,
                style = MaterialTheme.typography.titleMedium
            )
            if (wholeArticleMarked) {
                Text("Artigo marcado", style = MaterialTheme.typography.labelMedium)
            }
            TextButton(
                onClick = onToggleArticle,
                enabled = article.text.isNotBlank()
            ) {
                Text(if (wholeArticleMarked) "Desmarcar artigo" else "Marcar artigo")
            }
            Spacer(Modifier.height(8.dp))
            SelectionContainer { Text(markedText) }

            Row {
                TextButton(onClick = {
                    selection = TextFieldValue(article.text)
                    selecting = true
                }) { Text("Destacar trecho") }
                TextButton(onClick = onFavorite) {
                    Text(if (favorite) "★ Favorito" else "☆ Favoritar")
                }
            }
            Row {
                TextButton(onClick = { draft = note; editingNote = true }) { Text("Anotar") }
                TextButton(onClick = onRead) { Text("Registrar leitura") }
            }

            highlights.forEach { mark ->
                val palette = HighlightColor.entries.firstOrNull { it.name == mark.color }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(
                        text = "${palette?.label.orEmpty()} · ${mark.selectedText.ifBlank { "Artigo inteiro" }}",
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    TextButton(onClick = { onRemoveHighlight(mark) }) { Text("Remover") }
                }
            }

            if (note.isNotBlank()) {
                HorizontalDivider()
                Text("Minha anotação")
                Text(note)
            }
        }
    }

    if (selecting) {
        AlertDialog(
            onDismissRequest = { selecting = false },
            title = { Text("Destacar trecho") },
            text = {
                Column {
                    Text("Toque e segure no texto para selecionar o trecho.")
                    OutlinedTextField(
                        value = selection,
                        onValueChange = { selection = it },
                        readOnly = true,
                        maxLines = 7,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = { selection = selection.copy(selection = TextRange(0, article.text.length)) }) {
                        Text("Selecionar artigo inteiro")
                    }
                    HighlightColor.entries.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { value ->
                                FilterChip(
                                    selected = value == color,
                                    onClick = { color = value },
                                    label = { Text(value.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = value.ink,
                                        selectedLabelColor = Color.Black
                                    )
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !selection.selection.collapsed, onClick = {
                    onHighlight(color, selection.selection)
                    selecting = false
                }) { Text("Salvar destaque") }
            },
            dismissButton = { TextButton(onClick = { selecting = false }) { Text("Cancelar") } }
        )
    }

    if (editingNote) {
        AlertDialog(
            onDismissRequest = { editingNote = false },
            title = { Text("Anotação pessoal") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onNote(draft)
                    editingNote = false
                }) {
                    Text("Salvar")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    editingNote = false
                }) {
                    Text("Cancelar")
                }
            }
        )
    }
}
