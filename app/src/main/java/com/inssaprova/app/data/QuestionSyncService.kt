package com.inssaprova.app.data

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

internal data class RemoteQuestionBank(
    val version: String,
    val total: Int,
    val packCount: Int,
)

internal data class RemoteQuestionPack(
    val packId: String,
    val manifestVersion: String,
    val hash: String,
    val count: Int,
    val index: Int,
    val questionsJSON: String,
)

internal sealed interface QuestionBankLookup {
    data class Manifest(val manifest: QuestionBankManifest) : QuestionBankLookup
    data class Legacy(val bank: RemoteQuestionBank) : QuestionBankLookup
}

internal enum class QuestionBankFailure {
    NETWORK,
    QUOTA,
    SERVER,
    PERMISSION,
    AUTH,
    NOT_SIGNED_IN,
    INVALID_MANIFEST,
    INVALID_PACK,
    ACCOUNT_CHANGED,
    INCOMPATIBLE,
    UNKNOWN,
}

internal class QuestionBankSyncException(
    val failure: QuestionBankFailure,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    val transient: Boolean
        get() = failure == QuestionBankFailure.NETWORK ||
            failure == QuestionBankFailure.QUOTA ||
            failure == QuestionBankFailure.SERVER ||
            failure == QuestionBankFailure.UNKNOWN
}

internal interface QuestionBankRemote {
    suspend fun lookup(): QuestionBankLookup
    suspend fun downloadManifestPack(
        manifest: QuestionBankManifest,
        pack: QuestionBankManifestPack,
    ): RemoteQuestionPack
    suspend fun legacyPacks(bank: RemoteQuestionBank): List<RemoteQuestionPack>
}

/**
 * Firestore implementation. The manifest is additive: while it is not published
 * (or while the production rules do not mention it yet) the client transparently
 * falls back to the legacy config/questionBank + version query format.
 */
internal class FirestoreQuestionBankRemote(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val appVersionCode: Int = com.inssaprova.app.BuildConfig.VERSION_CODE,
) : QuestionBankRemote {

    override suspend fun lookup(): QuestionBankLookup = withContext(Dispatchers.IO) {
        val user = requireUser()
        val manifestDocument = try {
            firestore.collection("config")
                .document("questionBankManifest")
                .get(Source.SERVER)
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val failure = mapException(e, "Falha ao consultar o manifesto do banco.")
            // Regras anteriores podem negar a leitura do manifesto. A leitura
            // legada continua sujeita à autorização do servidor.
            if (failure.failure != QuestionBankFailure.PERMISSION) throw failure
            null
        }
        ensureSameUser(user)
        if (manifestDocument != null && manifestDocument.exists()) {
            return@withContext QuestionBankLookup.Manifest(parseManifest(manifestDocument))
        }

        try {
            legacyLookup(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: QuestionBankSyncException) {
            throw e
        } catch (e: Exception) {
            throw mapException(e, "Falha ao consultar a versão legada do banco.")
        }
    }

    private suspend fun legacyLookup(user: FirebaseUser): QuestionBankLookup {
        val document = firestore
            .collection("config")
            .document("questionBank")
            .get(Source.SERVER)
            .await()
        ensureSameUser(user)
        if (!document.exists()) {
            throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_MANIFEST,
                "Versão remota do banco indisponível.",
            )
        }

        val version = document.getString("version")
            ?: throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_MANIFEST,
                "Versão remota ausente.",
            )
        val total = document.getLong("total")
            ?: throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_MANIFEST,
                "Total remoto ausente.",
            )
        val packCount = document.getLong("packCount")
            ?: throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_MANIFEST,
                "Quantidade de pacotes remota ausente.",
            )

        if (!version.matches(Regex("[a-f0-9]{64}")) ||
            total !in 1L..QUESTION_BANK_MAX_TOTAL.toLong() ||
            packCount !in 1L..total
        ) {
            throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_MANIFEST,
                "Formato legado do banco inválido.",
            )
        }

        return QuestionBankLookup.Legacy(
            RemoteQuestionBank(version, total.toInt(), packCount.toInt())
        )
    }

    private fun parseManifest(document: DocumentSnapshot): QuestionBankManifest {
        val data = document.data
            ?: throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_MANIFEST,
                "Manifesto vazio.",
            )
        val manifest = try {
            QuestionBankManifest.fromMap(data)
        } catch (e: Exception) {
            throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_MANIFEST,
                e.message ?: "Manifesto inválido.",
                e,
            )
        }
        try {
            manifest.validate(appVersionCode)
        } catch (e: IllegalArgumentException) {
            val incompatible = e.message?.contains("não suporta") == true
            throw QuestionBankSyncException(
                if (incompatible) QuestionBankFailure.INCOMPATIBLE
                else QuestionBankFailure.INVALID_MANIFEST,
                e.message ?: "Manifesto inválido.",
                e,
            )
        }
        return manifest
    }

    override suspend fun downloadManifestPack(
        manifest: QuestionBankManifest,
        pack: QuestionBankManifestPack,
    ): RemoteQuestionPack = withContext(Dispatchers.IO) {
        val user = requireUser()
        try {
            val direct = firestore
                .collection("questionPacks")
                .document(pack.documentId)
                .get(Source.SERVER)
                .await()
            ensureSameUser(user)
            val document = if (direct.exists()) {
                direct
            } else {
                // Publisher compatibility: packs may still use an automatic
                // document id. The hash is globally unique for a content version.
                val snapshot = firestore
                    .collection("questionPacks")
                    .whereEqualTo("hash", pack.hash)
                    .limit(1)
                    .get(Source.SERVER)
                    .await()
                ensureSameUser(user)
                snapshot.documents.firstOrNull()
                    ?: throw QuestionBankSyncException(
                        QuestionBankFailure.INVALID_PACK,
                        "Pacote ausente: ${pack.packId}.",
                    )
            }
            remotePack(
                document = document,
                expectedPackId = pack.packId,
                expectedManifestVersion = manifest.manifestVersion,
                expectedHash = pack.hash,
                expectedCount = pack.count,
                expectedIndex = pack.index,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: QuestionBankSyncException) {
            throw e
        } catch (e: Exception) {
            throw mapException(e, "Falha ao baixar o pacote ${pack.packId}.")
        }
    }

    override suspend fun legacyPacks(bank: RemoteQuestionBank): List<RemoteQuestionPack> =
        withContext(Dispatchers.IO) {
            val user = requireUser()
            try {
                val snapshot = firestore
                    .collection("questionPacks")
                    .whereEqualTo("version", bank.version)
                    .get(Source.SERVER)
                    .await()
                ensureSameUser(user)
                if (snapshot.isEmpty) {
                    throw QuestionBankSyncException(
                        QuestionBankFailure.INVALID_PACK,
                        "Banco de questões indisponível.",
                    )
                }
                if (snapshot.size() != bank.packCount) {
                    throw QuestionBankSyncException(
                        QuestionBankFailure.INVALID_PACK,
                        "Quantidade de pacotes incompatível.",
                    )
                }

                val indices = hashSetOf<Long>()
                snapshot.documents.map { document ->
                    val index = document.getLong("index")
                        ?: throw QuestionBankSyncException(
                            QuestionBankFailure.INVALID_PACK,
                            "Pacote sem índice.",
                        )
                    if (index < 0 || !indices.add(index)) {
                        throw QuestionBankSyncException(
                            QuestionBankFailure.INVALID_PACK,
                            "Pacote duplicado ou com índice inválido.",
                        )
                    }
                    val json = document.getString("questionsJSON")
                        ?: throw QuestionBankSyncException(
                            QuestionBankFailure.INVALID_PACK,
                            "Pacote sem conteúdo.",
                        )
                    val count = document.getLong("count")
                        ?: throw QuestionBankSyncException(
                            QuestionBankFailure.INVALID_PACK,
                            "Pacote sem contagem.",
                        )
                    if (count !in 1L..QUESTION_BANK_MAX_PACK_QUESTIONS.toLong()) {
                        throw QuestionBankSyncException(
                            QuestionBankFailure.INVALID_PACK,
                            "Contagem de pacote inválida.",
                        )
                    }
                    RemoteQuestionPack(
                        packId = document.id,
                        manifestVersion = bank.version,
                        hash = document.getString("hash") ?: sha256Hex(json),
                        count = count.toInt(),
                        index = index.toInt(),
                        questionsJSON = json,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: QuestionBankSyncException) {
                throw e
            } catch (e: Exception) {
                throw mapException(e, "Falha ao consultar os pacotes da versão legada do banco.")
            }
        }

    private fun remotePack(
        document: DocumentSnapshot,
        expectedPackId: String,
        expectedManifestVersion: String,
        expectedHash: String,
        expectedCount: Int,
        expectedIndex: Int,
    ): RemoteQuestionPack {
        val json = document.getString("questionsJSON")
            ?: throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_PACK,
                "Pacote sem conteúdo: $expectedPackId.",
            )
        val hash = document.getString("hash")
            ?: throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_PACK,
                "Pacote sem hash: $expectedPackId.",
            )
        val count = document.getLong("count")?.toInt()
            ?: throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_PACK,
                "Pacote sem contagem: $expectedPackId.",
            )
        val index = document.getLong("index")?.toInt()
            ?: throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_PACK,
                "Pacote sem índice: $expectedPackId.",
            )
        val manifestVersion = document.getString("manifestVersion")
            ?: document.getString("version")
        val packId = document.getString("packId") ?: document.getString("id")

        if (hash != expectedHash ||
            count != expectedCount ||
            index != expectedIndex ||
            (manifestVersion != null && manifestVersion != expectedManifestVersion) ||
            (packId != null && packId != expectedPackId)
        ) {
            throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_PACK,
                "Pacote inconsistente com o manifesto: $expectedPackId.",
            )
        }
        val actualHash = sha256Hex(json)
        if (actualHash != expectedHash) {
            throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_PACK,
                "Hash inválido no pacote $expectedPackId.",
            )
        }
        return RemoteQuestionPack(
            packId = expectedPackId,
            manifestVersion = expectedManifestVersion,
            hash = hash,
            count = count,
            index = index,
            questionsJSON = json,
        )
    }

    private fun requireUser(): FirebaseUser {
        val user = auth.currentUser
            ?: throw QuestionBankSyncException(
                QuestionBankFailure.NOT_SIGNED_IN,
                "Entre com uma conta Google para sincronizar o banco.",
            )
        if (!user.isEmailVerified) {
            throw QuestionBankSyncException(
                QuestionBankFailure.AUTH,
                "A conta Google precisa ter e-mail verificado.",
            )
        }
        return user
    }

    private fun ensureSameUser(user: FirebaseUser) {
        if (auth.currentUser?.uid != user.uid) {
            throw QuestionBankSyncException(
                QuestionBankFailure.ACCOUNT_CHANGED,
                "A conta mudou durante a sincronização.",
            )
        }
    }

    private fun mapException(error: Throwable, message: String): QuestionBankSyncException {
        val failure = when (error) {
            is FirebaseNetworkException -> QuestionBankFailure.NETWORK
            is FirebaseFirestoreException -> when (error.code) {
                FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> QuestionBankFailure.QUOTA
                FirebaseFirestoreException.Code.PERMISSION_DENIED -> QuestionBankFailure.PERMISSION
                FirebaseFirestoreException.Code.UNAUTHENTICATED -> QuestionBankFailure.AUTH
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
                FirebaseFirestoreException.Code.ABORTED,
                FirebaseFirestoreException.Code.INTERNAL,
                FirebaseFirestoreException.Code.UNKNOWN -> QuestionBankFailure.SERVER
                else -> QuestionBankFailure.UNKNOWN
            }
            else -> QuestionBankFailure.UNKNOWN
        }
        return QuestionBankSyncException(failure, message, error)
    }
}
