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
import com.inssaprova.app.data.StudyRepository

@Composable
fun AccountSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val auth = remember { FirebaseAuth.getInstance() }
    val manager = remember { CredentialManager.create(context) }

    var user by remember { mutableStateOf(auth.currentUser) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener {
            user = it.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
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

            Button(
                enabled = !loading &&
                    !StudyAccount.accountMismatch(context),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    loading = true
                    message = "Baixando banco de questões..."

                    scope.launch {
                        try {
                            val total = StudyRepository(
                                context.applicationContext
                            ).synchronizeQuestionBank()

                            message = "Banco atualizado com sucesso. " +
                                "$total questões sincronizadas."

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
                    if (loading) "Aguarde..."
                    else "Sincronizar banco de questões"
                )
            }

            if (loading) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth()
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
