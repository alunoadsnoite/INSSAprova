package com.inssaprova.app.legislation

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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun LegislationLibrary() {
    val context = LocalContext.current
    val repository = remember(context) {
        LegislationRepository(context)
    }
    val scope = rememberCoroutineScope()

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
        } catch (e: Exception) {
            error = e.message ?: "Erro ao carregar legislação"
        } finally {
            loading = false
        }
    }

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

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (
                    selectedLaw == null &&
                    search.isBlank() &&
                    filter == "Todos"
                ) {
                    items(documents, key = { it.id }) { law ->
                        Card(
                            onClick = { selectedLaw = law.id },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    law.title,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(law.description)
                                Text("${law.articles.size} artigos")
                                Text("Referência: ${law.updatedAt}")
                            }
                        }
                    }
                } else {
                    val articles = documents
                        .filter {
                            selectedLaw == null ||
                            it.id == selectedLaw
                        }
                        .flatMap { law ->
                            law.articles.map { law to it }
                        }
                        .filter { (law, article) ->
                            val matches = search.isBlank() ||
                                article.number.contains(search, true) ||
                                article.text.contains(search, true) ||
                                law.title.contains(search, true)

                            matches && when (filter) {
                                "Favoritos" -> favorites.any {
                                    it.lawId == law.id &&
                                    it.articleId == article.id
                                }
                                "Marcados" -> highlights.any {
                                    it.lawId == law.id &&
                                    it.articleId == article.id
                                }
                                "Anotações" -> notes.any {
                                    it.lawId == law.id &&
                                    it.articleId == article.id
                                }
                                "Recentes" -> history.any {
                                    it.lawId == law.id &&
                                    it.articleId == article.id
                                }
                                else -> true
                            }
                        }

                    if (articles.isEmpty()) {
                        item { Text("Nenhum artigo encontrado.") }
                    }

                    items(
                        articles,
                        key = { "${it.first.id}:${it.second.id}" }
                    ) { (law, article) ->

                        val marks = highlights.filter {
                            it.lawId == law.id &&
                            it.articleId == article.id
                        }

                        val favorite = favorites.firstOrNull {
                            it.lawId == law.id &&
                            it.articleId == article.id
                        }

                        val note = notes.firstOrNull {
                            it.lawId == law.id &&
                            it.articleId == article.id
                        }

                        LegalArticleCard(
                            law = law,
                            article = article,
                            highlight = marks.firstOrNull(),
                            favorite = favorite != null,
                            note = note?.note.orEmpty(),
                            onHighlight = { color ->
                                scope.launch {
                                    marks.forEach {
                                        repository.removeHighlight(it)
                                    }
                                    if (color != null) {
                                        repository.addHighlight(
                                            ArticleHighlight(
                                                lawId = law.id,
                                                articleId = article.id,
                                                color = color
                                            )
                                        )
                                    }
                                    repository.saveReading(
                                        law.id, article.id
                                    )
                                }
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
    highlight: ArticleHighlight?,
    favorite: Boolean,
    note: String,
    onHighlight: (String?) -> Unit,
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

    val background = when (highlight?.color) {
        "YELLOW" -> Color(0xFFFFE082)
        "GREEN" -> Color(0xFFA5D6A7)
        "BLUE" -> Color(0xFF90CAF9)
        "PINK" -> Color(0xFFF48FB1)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }

    val foreground = if (highlight != null)
        Color(0xFF202020)
    else MaterialTheme.colorScheme.onSurfaceVariant

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = background,
            contentColor = foreground
        )
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(law.title)
            Text(
                article.number,
                style = MaterialTheme.typography.titleMedium
            )

            Spacer(Modifier.height(8.dp))

            SelectionContainer {
                Text(article.text)
            }

            Spacer(Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "YELLOW" to Color(0xFFFFC107),
                    "GREEN" to Color(0xFF66BB6A),
                    "BLUE" to Color(0xFF42A5F5),
                    "PINK" to Color(0xFFEC407A)
                ).forEach { (name, color) ->
                    FilledTonalButton(
                        onClick = { onHighlight(name) },
                        modifier = Modifier.size(48.dp),
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = color,
                            contentColor = Color.Black
                        )
                    ) {
                        Text(
                            when (name) {
                                "YELLOW" -> "A"
                                "GREEN" -> "V"
                                "BLUE" -> "Az"
                                else -> "R"
                            }
                        )
                    }
                }

                TextButton(onClick = {
                    onHighlight(null)
                }) {
                    Text("Limpar", color = foreground)
                }
            }

            Row {
                TextButton(onClick = onFavorite) {
                    Text(
                        if (favorite) "★ Favorito"
                        else "☆ Favoritar",
                        color = foreground
                    )
                }

                TextButton(onClick = {
                    draft = note
                    editingNote = true
                }) {
                    Text("Anotar", color = foreground)
                }
            }

            TextButton(onClick = onRead) {
                Text("Registrar leitura", color = foreground)
            }

            if (note.isNotBlank()) {
                HorizontalDivider()
                Text("Minha anotação")
                Text(note)
            }
        }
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
