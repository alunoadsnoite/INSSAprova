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
import com.inssaprova.app.ui.InssLightColorScheme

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
        MaterialTheme(colorScheme = InssLightColorScheme) {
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
                            Text(
                                "Estude para o INSS pelo método reverso",
                                style = MaterialTheme.typography.headlineSmall
                            )
                            AccessBenefits(AprovinhoPose.ACENANDO)
                            Text("Entre com sua conta Google para continuar.")
                            AccountSettings()
                        }

                        CommercialAccess.SESSION_INVALID -> {
                            Text(
                                "Sua sessão não foi reconhecida.",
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
                            AccessBenefits(AprovinhoPose.TROFEU)
                            Text(
                                "Pagamento único de ${accessPriceLabel()} — sem mensalidade.",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text("Vale para o Android e para a versão Web, na mesma conta Google.")
                            Text(
                                "Como funciona: 1) toque no botão do Pix abaixo; " +
                                    "2) no site, solicite o acesso e copie o código Pix; " +
                                    "3) pague e informe o pagamento; " +
                                    "4) volte aqui e toque em “Já paguei — verificar acesso”."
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

                        CommercialAccess.LICENSE_REVOKED -> {
                            AprovinhoImage(AprovinhoPose.DESCANSANDO, size = 72.dp)
                            Text(
                                "Seu acesso ainda não está ativo.",
                                style = MaterialTheme.typography.headlineSmall
                            )
                            Text(
                                "Não encontramos um pagamento ativo nesta conta. " +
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
                                "Não conseguimos conferir seu acesso agora. " +
                                    "Isso não quer dizer que ele foi cancelado. Tente novamente mais tarde."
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
                                "Sem conexão com a internet.",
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
                                "Estamos com instabilidade no momento. " +
                                    "Seu acesso neste aparelho continua guardado. Tente novamente mais tarde."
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
private fun AccessBenefits(pose: AprovinhoPose) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        AprovinhoImage(pose, size = 72.dp)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("✓ 30.000 questões comentadas, estilo Cebraspe")
            Text("✓ Funciona offline depois da primeira sincronização")
            Text("✓ Simulado estilo Cebraspe, com nota líquida")
            Text("✓ Circuitos de Estudo guiados, questão e frase do dia")
            Text("✓ Teoria gratuita no site: blog com 26 temas em 7 matérias")
            Text("✓ Revisão espaçada dos seus erros, no ritmo certo")
        }
    }
}

// Preço atual do site (dez/2026): R$ 24,90, pagamento único/vitalício.
// Sem config remota de preço acessível no gate; ao reajustar no site/Kiwify
// (escada: jan/2027 R$ 29,90, fev/2027 R$ 34,90, edital R$ 49,90), atualizar aqui.
internal fun accessPriceLabel(): String = "R$ 24,90"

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
