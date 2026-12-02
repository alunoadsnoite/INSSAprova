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
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.delay

@Composable
internal fun CommercialAccessGate(
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val auth = remember { FirebaseAuth.getInstance() }
    val service = remember { CommercialAccessService(context.applicationContext) }

    var uid by remember {
        mutableStateOf(auth.currentUser?.uid)
    }
    var access by remember(uid) {
        mutableStateOf<CommercialAccess?>(null)
    }
    var revision by remember { mutableIntStateOf(0) }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener {
            uid = it.currentUser?.uid
        }
        auth.addAuthStateListener(listener)
        onDispose {
            auth.removeAuthStateListener(listener)
        }
    }

    LaunchedEffect(uid, revision) {
        access = null
        while (true) {
            access = service.verify()
            delay(60_000)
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

                    when (access) {
                        null -> {
                            CircularProgressIndicator()
                            Text("Verificando seu acesso...")
                        }

                        CommercialAccess.LOGIN_REQUIRED -> {
                            Text("Entre com sua conta Google.")
                            AccountSettings()
                        }

                        CommercialAccess.PAYMENT_REQUIRED -> {
                            Text(
                                "Libere seu acesso completo",
                                style = MaterialTheme.typography.headlineSmall
                            )
                            Text("Pagamento único de R$ 20.")
                            Text("Acesso ao Android e à versão Web.")

                            Button(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    context.startActivity(
                                        Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse(
                                                "https://inssaprovaweb.web.app"
                                            )
                                        )
                                    )
                                }
                            ) {
                                Text("Acessar pagamento via Pix")
                            }

                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { revision++ }
                            ) {
                                Text("Já paguei — verificar acesso")
                            }

                            TextButton(onClick = { auth.signOut() }) {
                                Text("Sair da conta")
                            }
                        }

                        CommercialAccess.UNAVAILABLE -> {
                            Text("Não foi possível verificar seu acesso.")
                            Text("Confira sua conexão com a internet.")

                            Button(onClick = { revision++ }) {
                                Text("Tentar novamente")
                            }

                            TextButton(onClick = { auth.signOut() }) {
                                Text("Sair da conta")
                            }
                        }

                        else -> Unit
                    }
                }
            }
        }
    }
}
