package com.inssaprova.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun CommercialAccessGate(
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val auth = remember { FirebaseAuth.getInstance() }
    val service = remember { CommercialAccessService(context.applicationContext) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var uid by remember {
        mutableStateOf(auth.currentUser?.uid)
    }
    var access by remember(uid) {
        mutableStateOf<CommercialAccess?>(null)
    }
    var checking by remember { mutableStateOf(false) }
    var verificationJob by remember { mutableStateOf<Job?>(null) }
    var verificationGeneration by remember { mutableIntStateOf(0) }

    val requestVerification: (Boolean, Boolean) -> Unit = { force, restart ->
        if (!checking || restart) {
            val generation = ++verificationGeneration
            checking = true
            verificationJob?.cancel()
            verificationJob = scope.launch {
                try {
                    val result = service.verify(force)
                    if (generation == verificationGeneration) {
                        access = result
                    }
                } finally {
                    if (generation == verificationGeneration) {
                        checking = false
                    }
                }
            }
        }
    }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener {
            uid = it.currentUser?.uid
        }
        auth.addAuthStateListener(listener)
        onDispose {
            auth.removeAuthStateListener(listener)
        }
    }

    val currentRequest by rememberUpdatedState(requestVerification)
    var previousUid by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(uid) {
        val force = previousUid != null && previousUid != uid
        previousUid = uid
        currentRequest(force, force)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                currentRequest(false, false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    if (access == CommercialAccess.AUTHORIZED) {
        content()
    } else {
        MaterialTheme(
            colorScheme = lightColorScheme(
                primary = androidx.compose.ui.graphics.Color(0xFF006D77)
            )
        ) {
            Surface(Modifier.fillMaxSize()) {
                Column(
                    Modifier.fillMaxSize()
                        .systemBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        "INSSAprova",
                        style = MaterialTheme.typography.headlineLarge
                    )

                    if (checking) {
                        CircularProgressIndicator()
                    }

                    when (access) {
                        null -> {
                            CircularProgressIndicator()
                            Text("Verificando seu acesso...")
                        }

                        CommercialAccess.LOGIN_REQUIRED -> {
                            Text("Entre com sua conta Google.")
                            AccountSettings()
                        }

                        CommercialAccess.SESSION_INVALID -> {
                            Text(
                                "Sua sessão não é válida para o acesso comercial.",
                                style = MaterialTheme.typography.headlineSmall
                            )
                            Text("Entre novamente com uma conta Google verificada.")
                            AccountSettings()
                            TextButton(
                                enabled = !checking,
                                onClick = { auth.signOut() }
                            ) {
                                Text("Sair da conta")
                            }
                        }

                        CommercialAccess.PAYMENT_REQUIRED -> {
                            Text(
                                "Libere seu acesso completo",
                                style = MaterialTheme.typography.headlineSmall
                            )
                            Text("Pagamento único de R$ 20.")
                            Text("Acesso ao Android e à versão Web.")

                            AccessActionButton(
                                checking = checking,
                                text = "Já paguei — verificar acesso",
                                onClick = { requestVerification(true, false) }
                            )
                            PixButton(context)
                            TextButton(
                                enabled = !checking,
                                onClick = { auth.signOut() }
                            ) {
                                Text("Sair da conta")
                            }
                        }

                        CommercialAccess.LICENSE_REVOKED -> {
                            Text(
                                "Seu acesso comercial não está ativo.",
                                style = MaterialTheme.typography.headlineSmall
                            )
                            Text(
                                "A licença foi revogada, expirou ou não foi encontrada. " +
                                    "Se você já pagou, verifique novamente ou fale com o suporte."
                            )
                            AccessActionButton(
                                checking = checking,
                                text = "Já paguei — verificar acesso",
                                onClick = { requestVerification(true, false) }
                            )
                            PixButton(context)
                            TextButton(
                                enabled = !checking,
                                onClick = { auth.signOut() }
                            ) {
                                Text("Sair da conta")
                            }
                        }

                        CommercialAccess.PERMISSION_ERROR -> {
                            Text(
                                "Não foi possível validar seu acesso.",
                                style = MaterialTheme.typography.headlineSmall
                            )
                            Text(
                                "O servidor negou a leitura da licença. Isso não indica " +
                                    "revogação comercial. Tente novamente mais tarde."
                            )
                            AccessActionButton(
                                checking = checking,
                                text = "Tentar novamente",
                                onClick = { requestVerification(true, false) }
                            )
                            TextButton(
                                enabled = !checking,
                                onClick = { auth.signOut() }
                            ) {
                                Text("Sair da conta")
                            }
                        }

                        CommercialAccess.OFFLINE -> {
                            Text(
                                "Sem conexão com o servidor.",
                                style = MaterialTheme.typography.headlineSmall
                            )
                            Text(
                                "Se você já foi autorizado, o acesso local continua " +
                                    "válido por até 7 dias. Tente novamente quando houver internet."
                            )
                            AccessActionButton(
                                checking = checking,
                                text = "Tentar novamente",
                                onClick = { requestVerification(true, false) }
                            )
                            TextButton(
                                enabled = !checking,
                                onClick = { auth.signOut() }
                            ) {
                                Text("Sair da conta")
                            }
                        }

                        CommercialAccess.SERVER_UNAVAILABLE -> {
                            Text(
                                "Serviço temporariamente indisponível.",
                                style = MaterialTheme.typography.headlineSmall
                            )
                            Text(
                                "O limite de uso do Firestore pode ter sido atingido. " +
                                    "Seu acesso local será preservado. Tente novamente mais tarde."
                            )
                            AccessActionButton(
                                checking = checking,
                                text = "Tentar novamente",
                                onClick = { requestVerification(true, false) }
                            )
                            TextButton(
                                enabled = !checking,
                                onClick = { auth.signOut() }
                            ) {
                                Text("Sair da conta")
                            }
                        }

                        CommercialAccess.AUTHORIZED -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun AccessActionButton(
    checking: Boolean,
    text: String,
    onClick: () -> Unit,
) {
    Button(
        enabled = !checking,
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        Text(if (checking) "Verificando..." else text)
    }
}

@Composable
private fun PixButton(context: android.content.Context) {
    OutlinedButton(
        modifier = Modifier.fillMaxWidth(),
        onClick = {
            context.startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://inssaprovaweb.web.app")
                )
            )
        }
    ) {
        Text("Acessar pagamento via Pix")
    }
}
