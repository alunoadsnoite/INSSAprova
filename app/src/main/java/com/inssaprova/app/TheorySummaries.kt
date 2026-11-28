package com.inssaprova.app

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import java.io.File

@Composable
internal fun TheorySummaries(
    onBack: () -> Unit,
    fullScreen: Boolean = false,
    onFullScreenChange: (Boolean) -> Unit = {}
) {

    val context = LocalContext.current
    val repository = remember(context) {
        TheoryRepository(context)
    }
    val scope = rememberCoroutineScope()

    var subject by rememberSaveable {
        mutableStateOf<String?>(null)
    }
    var documents by remember {
        mutableStateOf<List<File>>(emptyList())
    }
    var search by rememberSaveable {
        mutableStateOf("")
    }
    var message by remember {
        mutableStateOf("")
    }
    var importing by remember {
        mutableStateOf(false)
    }
    var selectedPdf by rememberSaveable {
        mutableStateOf<String?>(null)
    }

    var pendingDelete by remember {
        mutableStateOf<File?>(null)
    }

    LaunchedEffect(subject) {
        documents = emptyList()
        search = ""
        message = ""

        val selected = subject
        if (selected != null) {
            documents = withContext(Dispatchers.IO) {
                repository.documents(selected)
            }
        }
    }

    val importer = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val selected = subject

        if (uri != null && selected != null) {
            scope.launch {
                importing = true
                message = ""

                try {
                    withContext(Dispatchers.IO) {
                        repository.importPdf(selected, uri)
                    }

                    documents = withContext(Dispatchers.IO) {
                        repository.documents(selected)
                    }

                    message = "PDF importado com sucesso."
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    message = "Erro: ${e.localizedMessage}"
                } finally {
                    importing = false
                }
            }
        }
    }

    val handleBack: () -> Unit = {
        if (!importing) {
            if (fullScreen) onFullScreenChange(false)
            else if (selectedPdf != null) {
                onFullScreenChange(false)
                selectedPdf = null
            }
            else if (subject != null) subject = null
            else onBack()
        }
    }

    BackHandler(onBack = handleBack)

    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        TextButton(
            onClick = handleBack,
            enabled = !importing
        ) {
            Text("Voltar")
        }

        if (!fullScreen) Text(
            "Resumos Teóricos",
            style = MaterialTheme.typography.headlineSmall
        )

        if (selectedPdf != null) {
            TheoryPdfViewer(
                file = File(requireNotNull(selectedPdf)),
                fullScreen = fullScreen,
                onFullScreenChange = onFullScreenChange
            )
        } else if (subject == null) {
            Text("Selecione uma disciplina")

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(Discipline.entries) { discipline ->
                    Card(
                        onClick = { subject = discipline.name },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            discipline.label,
                            Modifier.padding(16.dp)
                        )
                    }
                }
            }
        } else {
            Text(
                Discipline.valueOf(requireNotNull(subject)).label,
                style = MaterialTheme.typography.titleMedium
            )

            Button(
                onClick = {
                    importer.launch(arrayOf("application/pdf"))
                },
                enabled = !importing,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Importar PDF")
            }

            if (importing) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth()
                )
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("Buscar material") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (message.isNotBlank()) {
                Text(message)
            }

            Text("${documents.size} materiais disponíveis")

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    documents.filter {
                        it.name.contains(search, ignoreCase = true)
                    },
                    key = { it.absolutePath }
                ) { file ->
                    Card(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(
                                file.nameWithoutExtension,
                                style = MaterialTheme.typography.titleMedium
                            )

                            Text(
                                "${file.length() / 1024} KB · PDF offline",
                                style = MaterialTheme.typography.bodySmall
                            )

                            Button(
                                enabled = !importing,
                                onClick = {
                                    selectedPdf = file.absolutePath
                                }
                            ) {
                                Text("Ler resumo")
                            }

                            TextButton(
                                enabled = !importing,
                                onClick = { pendingDelete = file }
                            ) {
                                Text("Remover")
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { file ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Remover resumo?") },
            text = { Text(file.nameWithoutExtension) },
            confirmButton = {
                TextButton(onClick = {
                    if (repository.delete(file)) {
                        documents = documents.filterNot {
                            it == file
                        }
                        message = "Material removido."
                    } else {
                        message = "Não foi possível remover."
                    }
                    pendingDelete = null
                }) {
                    Text("Remover")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingDelete = null
                }) {
                    Text("Cancelar")
                }
            }
        )
    }
}
