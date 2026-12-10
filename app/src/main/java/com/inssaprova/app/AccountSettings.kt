package com.inssaprova.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.ClearCredentialStateRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import com.inssaprova.app.data.ProgressSyncService
import com.inssaprova.app.data.ProgressSyncStatus
import com.inssaprova.app.data.ProgressSyncStatusStore
import com.inssaprova.app.data.QuestionSyncOutcome
import com.inssaprova.app.data.QuestionSyncPhase
import com.inssaprova.app.data.QuestionSyncStatusStore
import com.inssaprova.app.data.StudyRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AccountSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val auth = remember { FirebaseAuth.getInstance() }
    val manager = remember { CredentialManager.create(context) }

    var user by remember { mutableStateOf(auth.currentUser) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val syncStatus by QuestionSyncStatusStore.status.collectAsState()
    val bankBusy = loading || syncStatus.running
    val progressStatus by ProgressSyncStatusStore.status.collectAsState()
    val progressBusy = progressStatus.lastStatus == "PENDING" || progressStatus.lastStatus == "SYNCING"

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener {
            user = it.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    // Carrega o estado inicial de sincronização de progresso quando o usuário muda.
    var userId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(user) {
        val currentUid = user?.uid
        userId = currentUid
        if (currentUid != null) {
            scope.launch {
                try {
                    val status = StudyRepository(context.applicationContext)
                        .getProgressSyncStatus(currentUid)
                    ProgressSyncStatusStore.publish(status)
                } catch (_: Exception) {
                    // Ignora erros na carga inicial; o status permanece IDLE.
                }
            }
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (user == null) {
            Text("Conecte sua conta Google para preparar a sincronização com o INSSAprovaWeb.")

            Button(
                enabled = !loading,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    scope.launch {
                        loading = true
                        message = ""
                        try {
                            val option = GetGoogleIdOption.Builder()
                                .setFilterByAuthorizedAccounts(false)
                                .setServerClientId(
                                    context.getString(R.string.default_web_client_id)
                                )
                                .build()

                            val request = GetCredentialRequest.Builder()
                                .addCredentialOption(option)
                                .build()

                            val result = manager.getCredential(
                                context = context,
                                request = request
                            )

                            val token = GoogleIdTokenCredential
                                .createFrom(result.credential.data)
                                .idToken

                            auth.signInWithCredential(
                                GoogleAuthProvider.getCredential(token, null)
                            ).addOnCompleteListener { task ->
                                loading = false
                                message = when {
                                    !task.isSuccessful ->
                                        "Falha na autenticação."

                                    StudyAccount.accountMismatch(context) -> {
                                        auth.signOut()
                                        "Utilize a conta Google vinculada ao histórico."
                                    }

                                    else ->
                                        "Conta conectada com sucesso."
                                }
                            }
                        } catch (e: Exception) {
                            loading = false
                            message = "Não foi possível conectar a conta."
                        }
                    }
                }
            ) {
                Text(if (loading) "Conectando..." else "Entrar com Google")
            }
        } else {
            Text("Conta conectada")
            Text(user?.email.orEmpty())
            
            val linkedUid = StudyAccount.linkedUid(context)

            when {
                StudyAccount.accountMismatch(context) -> {
                    Text(
                        "Este histórico está vinculado a outra conta.",
                        color = MaterialTheme.colorScheme.error
                    )
                    Text("Conta vinculada: " +
                        StudyAccount.linkedEmail(context).orEmpty())
                    Text("Sincronização bloqueada.")
                }

                linkedUid == null -> {
                    var confirmLink by remember { mutableStateOf(false) }

                    Text("Seu histórico ainda não está vinculado.")

                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { confirmLink = true }
                    ) {
                        Text("Vincular histórico à conta")
                    }

                    if (confirmLink) {
                        AlertDialog(
                            onDismissRequest = { confirmLink = false },
                            title = { Text("Vincular histórico?") },
                            text = {
                                Text(
                                    "Você autoriza vincular seu progresso local à conta " +
                                    user?.email.orEmpty() + "?"
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    confirmLink = false
                                    message = if (
                                        StudyAccount.linkCurrentAccount(context)
                                    ) {
                                        "Histórico vinculado com sucesso."
                                    } else {
                                        "Não foi possível vincular o histórico."
                                    }
                                }) {
                                    Text("Autorizar")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = {
                                    confirmLink = false
                                }) {
                                    Text("Cancelar")
                                }
                            }
                        )
                    }
                }

                else -> {
                    Text("Histórico vinculado à conta Google.")
                    
                    Button(
                        enabled = !loading,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            scope.launch {
                                loading = true
                                message = "Sincronizando histórico..."

                                try {
                                    val result = ProgressSyncService(
                                        context.applicationContext
                                    ).synchronize()

                                    message = "Sincronização concluída. " +
                                        "Enviadas: ${result.uploaded}. " +
                                        "Recebidas: ${result.downloaded}. " +
                                        "Pendentes: ${result.pending}."
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    message = "Não foi possível sincronizar. " +
                                        "Seu histórico local foi preservado."
                                } finally {
                                    loading = false
                                }
                            }
                        }
                    ) {
                        Text(
                            if (loading) "Sincronizando..."
                            else "Sincronizar agora"
                        )
                    }

                }
            }



            HorizontalDivider()

            Text(
                "Banco de questões",
                style = MaterialTheme.typography.titleMedium
            )

            Text("Atualize as questões pelo banco centralizado.")

            Text(
                "Questões disponíveis: " +
                    if (syncStatus.totalQuestions > 0) syncStatus.totalQuestions.toString()
                    else "—"
            )
            Text(
                "Versão do banco: " +
                    (syncStatus.bankVersion?.take(12)?.plus("…") ?: "não informada")
            )
            Text("Última verificação: ${syncTime(syncStatus.lastCheckAt)}")
            Text("Última sincronização: ${syncTime(syncStatus.lastSuccessAt)}")
            Text("Estado da sincronização: ${syncPhaseLabel(syncStatus.phase)}")
            if (syncStatus.newQuestions > 0 ||
                syncStatus.revisedQuestions > 0 ||
                syncStatus.removedQuestions > 0
            ) {
                Text(
                    "Novas: ${syncStatus.newQuestions} · " +
                        "Revisadas: ${syncStatus.revisedQuestions} · " +
                        "Removidas: ${syncStatus.removedQuestions}"
                )
            }
            syncStatus.message?.let {
                Text(
                    it,
                    color = if (syncStatus.phase == QuestionSyncPhase.FAILED)
                        MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Button(
                enabled = !bankBusy &&
                    !StudyAccount.accountMismatch(context),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    loading = true
                    message = "Verificando o banco de questões..."

                    scope.launch {
                        try {
                            val result = StudyRepository(
                                context.applicationContext
                            ).checkQuestionBank(force = true, manual = true)

                            message = when (result.outcome) {
                                QuestionSyncOutcome.SUCCESS ->
                                    "Banco atualizado com sucesso."
                                QuestionSyncOutcome.UP_TO_DATE ->
                                    "O banco já está atualizado."
                                QuestionSyncOutcome.DEFERRED ->
                                    "Atualização preparada. Será aplicada após finalizar a sessão em andamento."
                                QuestionSyncOutcome.BUSY ->
                                    "Sincronização já em andamento."
                                QuestionSyncOutcome.SKIPPED ->
                                    "Verificação recente; banco local mantido."
                                QuestionSyncOutcome.FAILED ->
                                    QuestionSyncStatusStore.status.value.message
                                        ?: "Falha ao atualizar o banco. Seus dados locais foram preservados."
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            android.util.Log.e(
                                "QuestionSync",
                                "Falha na sincronização", e
                            )
                            message = "Falha ao atualizar o banco. " +
                                "Seus dados locais foram preservados."
                        } finally {
                            loading = false
                        }
                    }
                }
            ) {
                Text(
                    if (bankBusy) "Aguarde..."
                    else "Sincronizar banco de questões"
                )
            }

            if (syncStatus.running && syncStatus.progressTotal > 0) {
                LinearProgressIndicator(
                    progress = {
                        safeProgressFraction(
                            syncStatus.progressDone,
                            syncStatus.progressTotal,
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Baixando pacotes: ${syncStatus.progressDone}/" +
                        syncStatus.progressTotal
                )
            } else if (loading) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth()
                )
            }

            HorizontalDivider()

            Text(
                "Sincronização de progresso",
                style = MaterialTheme.typography.titleMedium
            )

            Text(
                "Última sincronização: ${syncTime(progressStatus.lastSyncAt)}"
            )
            Text(
                "Último registro sincronizado: ${syncTime(progressStatus.lastSyncedAt)}"
            )
            Text("Registros pendentes: ${progressStatus.pendingCount}")
            Text("Estado da sincronização: ${progressStatusPhaseLabel(progressStatus.lastStatus)}")
            progressStatus.lastError?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Button(
                enabled = !progressBusy && !loading,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    loading = true
                    message = "Sincronizando progresso..."

                    scope.launch {
                        try {
                            val result = StudyRepository(
                                context.applicationContext
                            ).syncProgress(manual = true)

                            message = "Sincronização de progresso concluída. " +
                                "Enviadas: ${result.uploaded}. " +
                                "Recebidas: ${result.downloaded}. " +
                                "Pendentes: ${result.pending}."
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            android.util.Log.e(
                                "ProgressSync",
                                "Falha na sincronização de progresso", e
                            )
                            message = "Não foi possível sincronizar o progresso. " +
                                "Seus dados locais foram preservados."
                        } finally {
                            loading = false
                        }
                    }
                }
            ) {
                Text(
                    if (progressBusy || loading) "Sincronizando..."
                    else "Sincronizar progresso agora"
                )
            }

            OutlinedButton(
                enabled = !loading,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    auth.signOut()
                    scope.launch {
                        runCatching {
                            manager.clearCredentialState(
                                ClearCredentialStateRequest()
                            )
                        }
                    }
                    message = "Conta desconectada."
                }
            ) {
                Text("Sair da conta")
            }
        }

        if (message.isNotBlank()) {
            Text(message)
        }
    }
}

private fun syncTime(millis: Long): String =
    if (millis <= 0L) "—"
    else SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(millis))

private fun syncPhaseLabel(phase: QuestionSyncPhase): String = when (phase) {
    QuestionSyncPhase.IDLE -> "Aguardando verificação"
    QuestionSyncPhase.CHECKING -> "Verificando versão"
    QuestionSyncPhase.DOWNLOADING -> "Baixando pacotes"
    QuestionSyncPhase.APPLYING -> "Aplicando atualização"
    QuestionSyncPhase.SUCCESS -> "Atualizado"
    QuestionSyncPhase.UP_TO_DATE -> "Já atualizado"
    QuestionSyncPhase.DEFERRED -> "Aguardando fim da sessão"
    QuestionSyncPhase.FAILED -> "Falha"
    QuestionSyncPhase.BUSY -> "Em andamento"
}

private fun progressStatusPhaseLabel(status: String): String = when (status) {
    "IDLE" -> "Aguardando sincronização"
    "PENDING" -> "Com registros pendentes"
    "SUCCESS" -> "Sincronizado"
    "FAILED" -> "Falha"
    else -> status
}
