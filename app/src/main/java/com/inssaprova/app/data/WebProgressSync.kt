package com.inssaprova.app.data

import android.content.Context
import androidx.room.withTransaction
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.inssaprova.app.StudyAccount
import com.inssaprova.app.disciplineFor
import com.inssaprova.app.Discipline
import java.time.Instant
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/**
 * Ponte de progresso com o site INSS Aprova Web.
 *
 * O site guarda o progresso em `users/{uid}/progress/state` como
 * `{json, updatedAtMs, updatedAt}`, onde `json` é o StudyState serializado:
 * `{attempts:[{id,question:{...},selected,correct,confidence,date,cause?,gain?}],
 *   favorites:[ids], reviewLater:[ids], goal, examDate, startDate, progressive}`.
 *
 * O app já sincronizava tentativas para `users/{uid}/attempts/{syncId}`, que o
 * site não lê. Este serviço lê/mescla/escreve o documento do site com a mesma
 * semântica de merge do site (união de tentativas por id, união de
 * favoritos/revisar-depois, escalares do lado mais novo), sem apagar nada:
 * tentativas remotas cuja questão não existe no banco local são preservadas
 * verbatim no JSON regravado.
 *
 * XP/streak/missões são derivados das tentativas nos dois lados; não há campo
 * próprio para sincronizar.
 */
internal data class WebAttempt(
    val id: String,
    val questionId: Int,
    val selected: Int,
    val correct: Boolean,
    val confidence: Int?,
    val createdAtMillis: Long,
    val raw: JSONObject,
)

internal data class WebProgressState(
    val attempts: List<WebAttempt>,
    val favorites: List<Int>,
    val reviewLater: List<Int>,
    val goal: Int?,
    val examDate: String?,
    val startDate: String?,
    val progressive: Boolean?,
)

internal object WebProgressMerge {
    const val MAX_JSON_LENGTH = 850_000

    private val siteSubjects = setOf(
        "Direito Previdenciário", "Português", "Direito Administrativo",
        "Direito Constitucional", "Ética", "Raciocínio Lógico", "Informática",
    )

    fun confidenceToInt(label: String?): Int? = when (label) {
        "Certeza" -> 3
        "Dúvida" -> 2
        "Chute" -> 1
        else -> null
    }

    fun confidenceLabel(value: Int?): String = when (value) {
        3 -> "Certeza"
        2 -> "Dúvida"
        1 -> "Chute"
        else -> "Não informada"
    }

    fun parse(json: String): WebProgressState? {
        return try {
            val root = JSONObject(json)
            val attempts = mutableListOf<WebAttempt>()
            val rawAttempts = root.optJSONArray("attempts") ?: JSONArray()
            for (i in 0 until rawAttempts.length()) {
                val item = rawAttempts.optJSONObject(i) ?: continue
                val id = item.optString("id")
                val question = item.optJSONObject("question") ?: continue
                val questionId = question.optInt("id", 0)
                if (id.isBlank() || questionId <= 0) continue
                val createdAt = runCatching {
                    Instant.parse(item.optString("date")).toEpochMilli()
                }.getOrDefault(0L)
                attempts += WebAttempt(
                    id = id,
                    questionId = questionId,
                    selected = item.optInt("selected", -1),
                    correct = item.optBoolean("correct", false),
                    confidence = confidenceToInt(item.optString("confidence")),
                    createdAtMillis = createdAt,
                    raw = item,
                )
            }
            fun intList(name: String): List<Int> {
                val array = root.optJSONArray(name) ?: return emptyList()
                return (0 until array.length()).mapNotNull { index ->
                    array.optInt(index, 0).takeIf { it > 0 }
                }
            }
            WebProgressState(
                attempts = attempts,
                favorites = intList("favorites"),
                reviewLater = intList("reviewLater"),
                goal = root.optInt("goal", 0).takeIf { it > 0 },
                examDate = root.optString("examDate").takeIf { it.isNotBlank() },
                startDate = root.optString("startDate").takeIf { it.isNotBlank() },
                progressive = if (root.has("progressive")) root.optBoolean("progressive") else null,
            )
        } catch (_: Exception) {
            null
        }
    }

    /** Tentativas remotas ainda não presentes localmente (por syncId). */
    fun missingLocally(localSyncIds: Set<String>, remote: List<WebAttempt>): List<WebAttempt> =
        remote.filter { it.id !in localSyncIds }

    fun siteSubject(question: Question): String {
        if (question.subject in siteSubjects) return question.subject
        return when (disciplineFor(question.subject)) {
            Discipline.PREVIDENCIARIO -> "Direito Previdenciário"
            Discipline.PORTUGUES -> "Português"
            Discipline.CONSTITUCIONAL -> "Direito Constitucional"
            Discipline.ADMINISTRATIVO -> "Direito Administrativo"
            Discipline.ETICA -> "Ética"
            Discipline.INFORMATICA -> "Informática"
            Discipline.RACIOCINIO_LOGICO -> "Raciocínio Lógico"
            Discipline.DESCONHECIDA -> question.subject
        }
    }

    fun localAttemptToJson(attempt: Attempt, question: Question): JSONObject {
        val options = JSONArray()
        question.options.forEach { options.put(it) }
        val questionJson = JSONObject()
            .put("id", question.id)
            .put("subject", siteSubject(question))
            .put("topic", question.topic ?: "")
            .put("prompt", question.prompt)
            .put("options", options)
            .put("correctIndex", question.correctIndex)
            .put("explanation", question.explanation)
            .put("source", question.source)
            .put("difficulty", question.difficulty ?: "")
        if (question.legalReference != null) {
            questionJson.put("legalReference", question.legalReference)
        }
        return JSONObject()
            .put("id", attempt.syncId)
            .put("question", questionJson)
            .put("selected", attempt.selectedIndex)
            .put("correct", attempt.correct)
            .put("confidence", confidenceLabel(attempt.confidence))
            .put("date", Instant.ofEpochMilli(attempt.createdAt.coerceAtLeast(1L)).toString())
    }

    /**
     * Monta o JSON do site a partir da união: tentativas remotas preservadas
     * verbatim + tentativas locais que o remoto ainda não tem. Compacta como o
     * site (descarta as mais antigas acima de ~850 mil caracteres).
     */
    fun buildJson(
        remote: WebProgressState?,
        localOnlyAttempts: List<JSONObject>,
        favorites: Collection<Int>,
        reviewLater: Collection<Int>,
        goal: Int,
        examDate: String,
        startDate: String,
        progressive: Boolean,
    ): String {
        val entries = mutableListOf<Pair<Long, JSONObject>>()
        remote?.attempts?.forEach { entries += it.createdAtMillis to it.raw }
        localOnlyAttempts.forEach { item ->
            val createdAt = runCatching {
                Instant.parse(item.optString("date")).toEpochMilli()
            }.getOrDefault(0L)
            entries += createdAt to item
        }
        entries.sortBy { it.first }

        fun build(list: List<Pair<Long, JSONObject>>): String {
            val attempts = JSONArray()
            list.forEach { attempts.put(it.second) }
            val favoritesJson = JSONArray()
            favorites.distinct().sorted().forEach { favoritesJson.put(it) }
            val reviewJson = JSONArray()
            reviewLater.distinct().sorted().forEach { reviewJson.put(it) }
            return JSONObject()
                .put("attempts", attempts)
                .put("favorites", favoritesJson)
                .put("reviewLater", reviewJson)
                .put("goal", goal)
                .put("examDate", examDate)
                .put("startDate", startDate)
                .put("progressive", progressive)
                .toString()
        }

        var current: List<Pair<Long, JSONObject>> = entries
        var json = build(current)
        while (json.length > MAX_JSON_LENGTH && current.size > 50) {
            current = current.drop((current.size * 0.1).toInt().coerceAtLeast(1))
            json = build(current)
        }
        return json
    }
}

internal data class WebSyncResult(
    val downloaded: Int,
    val uploaded: Int,
    val pending: Int,
    val wroteRemote: Boolean,
)

internal class WebProgressSyncService(private val context: Context) {
    private val db = StudyDatabase.get(context)
    private val dao = db.dao()
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val firestore by lazy { FirebaseFirestore.getInstance() }

    companion object {
        private val mutex = Mutex()
        private const val PREFS = "web_progress_sync"
    }

    private fun prefs() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun verifyAccount(uid: String) {
        check(StudyAccount.canSynchronize(context) && auth.currentUser?.uid == uid) {
            "Conta não autorizada para sincronização."
        }
    }

    /**
     * Uma rodada completa: baixa o estado do site, importa o que falta,
     * mescla favoritos/meta e regrava a união se algo mudou.
     * Offline: a leitura do servidor falha e nada é perdido — a próxima
     * rodada (manual, abertura do app ou nova tentativa com debounce)
     * refaz o merge a partir do estado local íntegro.
     */
    suspend fun synchronize(): WebSyncResult = mutex.withLock {
        val uid = requireNotNull(auth.currentUser?.uid)
        verifyAccount(uid)
        val document = firestore.collection("users").document(uid)
            .collection("progress").document("state")

        val snapshot = document.get(Source.SERVER).await()
        verifyAccount(uid)
        val remoteJson = if (snapshot.exists()) snapshot.getString("json") else null
        val remoteUpdatedAtMs = if (snapshot.exists()) {
            snapshot.getLong("updatedAtMs") ?: 0L
        } else 0L
        val remote = remoteJson?.let { WebProgressMerge.parse(it) }

        val localAttempts = dao.backupAttempts()
        val localSyncIds = localAttempts.mapTo(hashSetOf()) { it.syncId }

        // --- Download: importar tentativas do site que faltam no app ---
        var downloaded = 0
        var pending = 0
        if (remote != null) {
            val missing = WebProgressMerge.missingLocally(localSyncIds, remote.attempts)
            val questionsById = missing.map { it.questionId }.distinct()
                .chunked(500)
                .flatMap { dao.findQuestions(it) }
                .associateBy { it.id }
            val importable = missing.filter { web ->
                val question = questionsById[web.questionId]
                question != null && web.selected in question.options.indices &&
                    web.createdAtMillis > 0
            }
            pending = missing.size - importable.size
            if (importable.isNotEmpty()) {
                val rows = importable.map { web ->
                    Attempt(
                        id = 0,
                        questionId = web.questionId,
                        selectedIndex = web.selected,
                        correct = web.correct,
                        createdAt = web.createdAtMillis,
                        confidence = web.confidence,
                        syncId = web.id,
                    )
                }
                downloaded = db.withTransaction {
                    rows.chunked(500).sumOf { chunk ->
                        dao.importSyncedAttempts(chunk).count { it != -1L }
                    }
                }
            }
        }

        // --- Favoritos: união, nunca desmarca ---
        val notebook = context.getSharedPreferences("error_notebook_personal", Context.MODE_PRIVATE)
        val localFavorites = notebook.all.entries
            .filter { (key, value) -> key.startsWith("favorite_") && value == true }
            .mapNotNull { (key, _) -> key.removePrefix("favorite_").toIntOrNull() }
            .toSet()
        val mergedFavorites = localFavorites + (remote?.favorites ?: emptyList())
        if (mergedFavorites.size > localFavorites.size) {
            val editor = notebook.edit()
            (mergedFavorites - localFavorites).forEach { editor.putBoolean("favorite_$it", true) }
            editor.apply()
        }
        // reviewLater não tem equivalente no app: preservado no JSON regravado.
        val mergedReviewLater = (remote?.reviewLater ?: emptyList()).toSet()

        // --- Escalares: lado mais novo vence (mesma regra do site) ---
        val missions = context.getSharedPreferences("study_missions", Context.MODE_PRIVATE)
        val planning = context.getSharedPreferences("study_planning", Context.MODE_PRIVATE)
        val lastLocalChangeMs = prefs().getLong("last_local_change_ms", 0L)
        val remoteNewer = remote != null && remoteUpdatedAtMs > lastLocalChangeMs
        var goal = missions.getInt("daily_goal", 10)
        var examDateMillis = planning.getLong("exam_date", 0L)
        if (remoteNewer) {
            remote.goal?.let {
                goal = it
                missions.edit().putInt("daily_goal", it).apply()
            }
            remote.examDate?.let { date ->
                runCatching { java.time.LocalDate.parse(date) }.getOrNull()?.let { parsed ->
                    examDateMillis = parsed.atStartOfDay(java.time.ZoneId.systemDefault())
                        .toInstant().toEpochMilli()
                    planning.edit().putLong("exam_date", examDateMillis).apply()
                }
            }
        }
        val examDate = if (examDateMillis > 0) {
            Instant.ofEpochMilli(examDateMillis).atZone(java.time.ZoneId.systemDefault())
                .toLocalDate().toString()
        } else {
            remote?.examDate ?: java.time.LocalDate.now().plusDays(210).toString()
        }
        val startDate = remote?.startDate ?: java.time.LocalDate.now().toString()
        val progressive = remote?.progressive ?: false

        // --- Upload: união regravada só se mudou ---
        val remoteIds = remote?.attempts?.mapTo(hashSetOf()) { it.id } ?: hashSetOf()
        val localOnly = localAttempts.filter { it.syncId !in remoteIds }
        val questionsById = localOnly.map { it.questionId }.distinct()
            .chunked(500)
            .flatMap { dao.findQuestions(it) }
            .associateBy { it.id }
        val localOnlyJson = localOnly.mapNotNull { attempt ->
            questionsById[attempt.questionId]?.let { question ->
                WebProgressMerge.localAttemptToJson(attempt, question)
            }
        }
        val mergedJson = WebProgressMerge.buildJson(
            remote = remote,
            localOnlyAttempts = localOnlyJson,
            favorites = mergedFavorites,
            reviewLater = mergedReviewLater,
            goal = goal,
            examDate = examDate,
            startDate = startDate,
            progressive = progressive,
        )
        var wroteRemote = false
        if (mergedJson != remoteJson) {
            verifyAccount(uid)
            document.set(
                mapOf(
                    "json" to mergedJson,
                    "updatedAtMs" to System.currentTimeMillis(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            wroteRemote = true
        }
        prefs().edit()
            .putLong("last_web_sync_ms", System.currentTimeMillis())
            .putString("last_web_sync_uid", uid)
            .apply()

        WebSyncResult(
            downloaded = downloaded,
            uploaded = localOnlyJson.size,
            pending = pending,
            wroteRemote = wroteRemote,
        )
    }

    /** Marca mudança local para a regra "escalar do lado mais novo". */
    fun noteLocalChange() {
        prefs().edit().putLong("last_local_change_ms", System.currentTimeMillis()).apply()
    }
}
