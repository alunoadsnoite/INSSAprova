package com.inssaprova.app.data

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.google.firebase.auth.FirebaseAuth
import com.inssaprova.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal enum class QuestionSyncOutcome {
    SUCCESS,
    UP_TO_DATE,
    DEFERRED,
    BUSY,
    SKIPPED,
    FAILED,
}

internal data class QuestionSyncResult(
    val outcome: QuestionSyncOutcome,
    val transient: Boolean = false,
)

private class SessionActiveException : Exception()

/**
 * Incremental, resumable and atomic question-bank synchronization.
 *
 * The engine never mutates the active bank until every changed pack has been
 * downloaded and validated. Legacy packs remain supported and are upgraded to
 * the manifest format as soon as the publisher starts publishing it.
 */
internal class QuestionBankSyncEngine(
    private val context: Context,
    private val db: StudyDatabase,
    private val remote: QuestionBankRemote,
    private val clock: () -> Long = System::currentTimeMillis,
    private val currentUid: () -> String? = { FirebaseAuth.getInstance().currentUser?.uid },
    private val aliasesProvider: () -> List<QuestionAlias> = { readBundledAliases(context) },
    private val sleeper: suspend (Long) -> Unit = { delay(it) },
    private val minIntervalMillis: Long = DEFAULT_MIN_INTERVAL_MILLIS,
    private val staleClaimMillis: Long = DEFAULT_STALE_CLAIM_MILLIS,
    private val retryDelays: List<Long> = listOf(0L, 1_500L, 5_000L),
    private val appVersionCode: Int = BuildConfig.VERSION_CODE,
) {
    private val dao = db.dao()
    private val mutex = Mutex()

    companion object {
        internal const val DEFAULT_MIN_INTERVAL_MILLIS = 6L * 60 * 60 * 1000
        internal const val DEFAULT_STALE_CLAIM_MILLIS = 15L * 60 * 1000
        internal const val DEFAULT_RETRY_DELAY_MILLIS = 30_000L
        private const val TAG = "QuestionSync"
        private const val BATCH = 200
        private const val QUERY_BATCH = 500
    }

    suspend fun sync(force: Boolean = false, manual: Boolean = false): QuestionSyncResult =
        mutex.withLock {
            val now = clock()
            val persistent = db.withTransaction { loadOrCreateStateLocked() }
            QuestionSyncStatusStore.publish(QuestionSyncStatusStore.fromState(persistent))

            if (!force && !manual && shouldSkip(persistent, now)) {
                return@withLock QuestionSyncResult(QuestionSyncOutcome.SKIPPED)
            }

            val claimed = db.withTransaction {
                dao.claimSync(now, now - staleClaimMillis)
            }
            if (claimed == 0) {
                QuestionSyncStatusStore.publish(
                    QuestionSyncStatusStore.fromState(persistent).copy(
                        phase = QuestionSyncPhase.BUSY,
                        message = "Sincronização já em andamento.",
                    )
                )
                return@withLock QuestionSyncResult(QuestionSyncOutcome.BUSY)
            }

            try {
                syncClaimed(dao.syncState() ?: persistent, now)
            } finally {
                withContext(NonCancellable) { dao.releaseSync() }
            }
        }

    private suspend fun loadOrCreateStateLocked(): QuestionSyncState {
        val existing = dao.syncState()
        if (existing != null) return existing
        return QuestionSyncState(
            remoteVersion = dao.remoteBankVersion(),
            legacy = true,
        ).also { dao.saveSyncState(it) }
    }

    private suspend fun shouldSkip(state: QuestionSyncState, now: Long): Boolean {
        val retryAt = state.nextRetryAt
        // A scheduled retry must run even though the six-hour window has not
        // elapsed, otherwise WorkManager's backoff would be silently ignored.
        if (retryAt != null) return now < retryAt

        val pending = state.lastStatus == QuestionSyncPhase.DEFERRED.name ||
            dao.stagingPacks().any {
                it.manifestVersion == (state.manifestVersion ?: state.remoteVersion)
            }
        if (pending) return false

        return state.lastCheckAt > 0L &&
            now >= state.lastCheckAt &&
            now - state.lastCheckAt < minIntervalMillis
    }

    private suspend fun syncClaimed(initial: QuestionSyncState, now: Long): QuestionSyncResult {
        var state = initial.copy(
            lastCheckAt = now,
            lastStatus = QuestionSyncPhase.CHECKING.name,
            lastError = null,
            progressDone = 0,
            progressTotal = 0,
            nextRetryAt = null,
        )
        saveAndPublish(state)

        val uid = currentUid()
            ?: return fail(
                state,
                QuestionBankSyncException(
                    QuestionBankFailure.NOT_SIGNED_IN,
                    "Entre com uma conta Google para sincronizar o banco.",
                ),
                now,
            )

        return try {
            ensureSameUser(uid)
            when (val lookup = remote.lookup()) {
                is QuestionBankLookup.Manifest ->
                    syncManifest(state, lookup.manifest, uid, now)
                is QuestionBankLookup.Legacy ->
                    syncLegacy(state, lookup.bank, uid, now)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: QuestionBankSyncException) {
            fail(state, error, now)
        } catch (error: Exception) {
            fail(
                state,
                QuestionBankSyncException(
                    QuestionBankFailure.UNKNOWN,
                    error.message ?: "Falha ao sincronizar o banco.",
                    error,
                ),
                now,
            )
        }
    }

    private suspend fun syncManifest(
        initial: QuestionSyncState,
        manifest: QuestionBankManifest,
        uid: String,
        now: Long,
    ): QuestionSyncResult {
        try {
            manifest.validate(appVersionCode)
        } catch (error: IllegalArgumentException) {
            throw QuestionBankSyncException(
                if (error.message?.contains("não suporta") == true) {
                    QuestionBankFailure.INCOMPATIBLE
                } else {
                    QuestionBankFailure.INVALID_MANIFEST
                },
                error.message ?: "Manifesto inválido.",
                error,
            )
        }

        var state = initial
        val localStates = dao.packStates().associateBy { it.packId }
        val currentPacks = manifest.packs.associateBy { it.packId }
        val removedPacks = localStates.keys - currentPacks.keys
        val fullReplace = localStates.isEmpty() || state.legacy
        val changed = if (fullReplace) {
            manifest.packs
        } else {
            manifest.packs.filter { localStates[it.packId]?.hash != it.hash }
        }

        if (!fullReplace && changed.isEmpty() && removedPacks.isEmpty()) {
            val updatedStates = dao.packStates().map {
                it.copy(manifestVersion = manifest.manifestVersion)
            }
            if (updatedStates.isNotEmpty()) dao.savePackStates(updatedStates)
            state = upToDate(state, manifest, now)
            saveAndPublish(state)
            return QuestionSyncResult(QuestionSyncOutcome.UP_TO_DATE)
        }

        dao.deleteStagingForOtherVersions(manifest.manifestVersion)

        state = state.copy(
            legacy = false,
            manifestVersion = manifest.manifestVersion,
            remoteVersion = manifest.contentVersion,
            lastStatus = QuestionSyncPhase.DOWNLOADING.name,
            lastError = null,
            totalQuestions = manifest.total,
            newQuestions = 0,
            revisedQuestions = 0,
            removedQuestions = 0,
            progressDone = 0,
            progressTotal = changed.size,
        )
        saveAndPublish(state)

        val staged = mutableMapOf<String, QuestionPackStaging>()
        var done = 0
        for (pack in changed.sortedBy { it.index }) {
            ensureSameUser(uid)
            val existing = dao.stagingPack(pack.packId)
            val staging = if (
                existing != null &&
                existing.hash == pack.hash &&
                existing.manifestVersion == manifest.manifestVersion &&
                existing.verified
            ) {
                existing
            } else {
                downloadPack(manifest, pack, uid, now)
            }
            try {
                validateStaging(manifest, pack, staging)
            } catch (error: QuestionBankSyncException) {
                dao.deleteStagingPack(pack.packId)
                throw error
            }
            staged[pack.packId] = staging
            done++
            state = state.copy(progressDone = done)
            saveAndPublish(state)
        }

        ensureSameUser(uid)
        if (dao.loadSession()?.finished == false) {
            return defer(state)
        }

        val finalIds = validateFinalSet(
            manifest = manifest,
            changedPacks = changed,
            removedPacks = removedPacks,
            staged = staged,
            fullReplace = fullReplace,
        )
        ensureSameUser(uid)

        try {
            db.withTransaction {
                if (dao.loadSession()?.finished == false) throw SessionActiveException()
                ensureSameUser(uid)
                applyManifestLocked(
                    state = state,
                    manifest = manifest,
                    changedPacks = changed,
                    removedPacks = removedPacks,
                    staged = staged,
                    fullReplace = fullReplace,
                    expectedFinalIds = finalIds,
                    now = now,
                )
            }
        } catch (_: SessionActiveException) {
            return defer(state)
        }

        val applied = dao.syncState() ?: state
        QuestionSyncStatusStore.publish(QuestionSyncStatusStore.fromState(applied))
        return QuestionSyncResult(QuestionSyncOutcome.SUCCESS)
    }

    private suspend fun downloadPack(
        manifest: QuestionBankManifest,
        pack: QuestionBankManifestPack,
        uid: String,
        now: Long,
    ): QuestionPackStaging {
        var lastError: QuestionBankSyncException? = null
        for (attempt in retryDelays.indices) {
            ensureSameUser(uid)
            try {
                val downloaded = remote.downloadManifestPack(manifest, pack)
                ensureSameUser(uid)
                if (downloaded.hash != pack.hash ||
                    downloaded.count != pack.count ||
                    downloaded.index != pack.index
                ) {
                    throw QuestionBankSyncException(
                        QuestionBankFailure.INVALID_PACK,
                        "Pacote inconsistente: ${pack.packId}.",
                    )
                }
                if (sha256Hex(downloaded.questionsJSON) != pack.hash) {
                    throw QuestionBankSyncException(
                        QuestionBankFailure.INVALID_PACK,
                        "Hash inválido no pacote ${pack.packId}.",
                    )
                }
                val questions = parseValidatedQuestions(
                    downloaded.questionsJSON,
                    pack.packId,
                    pack.count,
                )
                requirePackBounds(questions, pack)
                val staging = QuestionPackStaging(
                    packId = pack.packId,
                    manifestVersion = manifest.manifestVersion,
                    hash = pack.hash,
                    count = pack.count,
                    index = pack.index,
                    questionsJSON = downloaded.questionsJSON,
                    verified = true,
                    downloadedAt = now,
                )
                dao.saveStagingPack(staging)
                return staging
            } catch (error: QuestionBankSyncException) {
                lastError = error
                if (!error.transient) {
                    dao.deleteStagingPack(pack.packId)
                    throw error
                }
                if (attempt < retryDelays.lastIndex) {
                    sleeper(retryDelays[attempt + 1])
                }
            }
        }
        throw lastError ?: QuestionBankSyncException(
            QuestionBankFailure.UNKNOWN,
            "Falha ao baixar o pacote ${pack.packId}.",
        )
    }

    private suspend fun validateStaging(
        manifest: QuestionBankManifest,
        pack: QuestionBankManifestPack,
        staging: QuestionPackStaging,
    ) {
        if (!staging.verified ||
            staging.hash != pack.hash ||
            staging.count != pack.count ||
            staging.index != pack.index ||
            staging.manifestVersion != manifest.manifestVersion
        ) {
            throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_PACK,
                "Staging inconsistente: ${pack.packId}.",
            )
        }
        val questions = parseValidatedQuestions(
            staging.questionsJSON,
            pack.packId,
            pack.count,
        )
        requirePackBounds(questions, pack)
    }

    private fun parseValidatedQuestions(
        json: String,
        packId: String,
        expectedCount: Int,
    ): List<Question> = try {
        parseQuestionPack(json, packId, expectedCount)
    } catch (error: IllegalArgumentException) {
        throw QuestionBankSyncException(
            QuestionBankFailure.INVALID_PACK,
            error.message ?: "Pacote inválido: $packId.",
            error,
        )
    }

    private fun requirePackBounds(
        questions: List<Question>,
        pack: QuestionBankManifestPack,
    ) {
        if (questions.isEmpty() ||
            questions.minOf { it.id } != pack.firstId ||
            questions.maxOf { it.id } != pack.lastId
        ) {
            throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_PACK,
                "Faixa de IDs inconsistente no pacote ${pack.packId}.",
            )
        }
    }

    private suspend fun validateFinalSet(
        manifest: QuestionBankManifest,
        changedPacks: List<QuestionBankManifestPack>,
        removedPacks: Set<String>,
        staged: Map<String, QuestionPackStaging>,
        fullReplace: Boolean,
    ): Set<Int> {
        val stagedIds = mutableListOf<Int>()
        for (pack in changedPacks) {
            val staging = staged[pack.packId]
                ?: throw QuestionBankSyncException(
                    QuestionBankFailure.INVALID_PACK,
                    "Pacote não preparado: ${pack.packId}.",
                )
            stagedIds += parseValidatedQuestions(
                staging.questionsJSON,
                pack.packId,
                pack.count,
            ).map { it.id }
        }
        if (stagedIds.toSet().size != stagedIds.size) {
            throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_PACK,
                "Questões duplicadas entre pacotes.",
            )
        }

        val activeIds = dao.activeQuestionIds()
        val replaced: Set<Int> = if (fullReplace) {
            activeIds.toSet()
        } else {
            buildSet {
                changedPacks.forEach { addAll(dao.activeQuestionIdsForPack(it.packId)) }
                removedPacks.forEach { addAll(dao.activeQuestionIdsForPack(it)) }
            }
        }
        val retained = activeIds.filterNot { it in replaced }.toSet()
        if (stagedIds.any { it in retained }) {
            throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_PACK,
                "Questão duplicada entre o banco local e os pacotes novos.",
            )
        }
        val finalIds = retained + stagedIds
        if (finalIds.size != manifest.total) {
            throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_MANIFEST,
                "Manifesto incompleto: total esperado ${manifest.total}, obtido ${finalIds.size}.",
            )
        }
        val aliasTargets = aliasesProvider().map { it.targetId }.distinct()
        if (!finalIds.containsAll(aliasTargets)) {
            // A canonical question can be removed from the active bank while its
            // historical alias is still needed. In that case the archived row
            // remains in Room and continues to anchor the alias; only a target
            // that never existed is treated as incompatible.
            val missing = aliasTargets.filterNot { it in finalIds }
            val existing = findQuestionsChunked(missing).keys
            if (!existing.containsAll(missing)) {
                throw QuestionBankSyncException(
                    QuestionBankFailure.INVALID_PACK,
                    "Banco incompatível com o histórico (aliases ausentes).",
                )
            }
        }
        return finalIds
    }

    private suspend fun applyManifestLocked(
        state: QuestionSyncState,
        manifest: QuestionBankManifest,
        changedPacks: List<QuestionBankManifestPack>,
        removedPacks: Set<String>,
        staged: Map<String, QuestionPackStaging>,
        fullReplace: Boolean,
        expectedFinalIds: Set<Int>,
        now: Long,
    ) {
        val parsed = changedPacks.associate { pack ->
            pack.packId to parseValidatedQuestions(
                staged.getValue(pack.packId).questionsJSON,
                pack.packId,
                pack.count,
            )
        }
        val oldActive = dao.activeQuestionIds().toSet()

        var newCount = 0
        var revisedCount = 0
        var removedCount = 0

        if (fullReplace) {
            val incoming = parsed.values.flatten()
            val incomingIds = incoming.mapTo(hashSetOf()) { it.id }
            val existing = findQuestionsChunked(incomingIds)
            newCount = incoming.count { existing[it.id]?.active != true }
            revisedCount = incoming.count {
                existing[it.id]?.active == true && !it.hasSameContentAs(existing.getValue(it.id))
            }
            removedCount = oldActive.count { it !in incomingIds }
            dao.archiveBank()
        } else {
            for (pack in changedPacks) {
                val incoming = parsed.getValue(pack.packId)
                val oldIds = dao.activeQuestionIdsForPack(pack.packId).toSet()
                val existing = findQuestionsChunked(incoming.map { it.id })
                newCount += incoming.count { existing[it.id]?.active != true }
                revisedCount += incoming.count {
                    existing[it.id]?.active == true &&
                        !it.hasSameContentAs(existing.getValue(it.id))
                }
                val removed = oldIds - incoming.mapTo(hashSetOf()) { it.id }
                removedCount += removed.size
                if (removed.isNotEmpty()) dao.archiveQuestions(removed.toList())
            }
            for (packId in removedPacks) {
                removedCount += dao.activeQuestionIdsForPack(packId).size
                dao.archivePack(packId)
            }
        }

        for (pack in changedPacks) {
            parsed.getValue(pack.packId).chunked(BATCH).forEach { dao.seed(it) }
        }

        val existingStates = dao.packStates().associateBy { it.packId }
        val updatedStates = manifest.packs.map { pack ->
            QuestionPackState(
                packId = pack.packId,
                manifestVersion = manifest.manifestVersion,
                hash = pack.hash,
                count = pack.count,
                index = pack.index,
                firstId = pack.firstId,
                lastId = pack.lastId,
                appliedAt = existingStates[pack.packId]?.appliedAt ?: now,
            )
        }
        dao.savePackStates(updatedStates)
        dao.deletePackStatesExcept(updatedStates.map { it.packId })
        dao.saveBankVersion(
            QuestionBank(
                version = appVersionCode,
                remoteVersion = manifest.contentVersion,
            )
        )

        val after = dao.activeQuestionIds().toSet()
        if (after != expectedFinalIds) {
            throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_MANIFEST,
                "Aplicação atômica resultou em conjunto de questões divergente.",
            )
        }
        seedAliases()

        val finalState = state.copy(
            remoteVersion = manifest.contentVersion,
            manifestVersion = manifest.manifestVersion,
            lastCheckAt = now,
            lastSuccessAt = now,
            lastStatus = QuestionSyncPhase.SUCCESS.name,
            lastError = null,
            totalQuestions = manifest.total,
            newQuestions = newCount,
            revisedQuestions = revisedCount,
            removedQuestions = removedCount,
            progressDone = changedPacks.size,
            progressTotal = changedPacks.size,
            legacy = false,
            runningSince = null,
            nextRetryAt = null,
        )
        dao.saveSyncState(finalState)
        dao.clearStagingPacks()
    }

    private suspend fun syncLegacy(
        initial: QuestionSyncState,
        bank: RemoteQuestionBank,
        uid: String,
        now: Long,
    ): QuestionSyncResult {
        var state = initial
        val existingStaging = dao.stagingPacks()
        // A versão em syncState pode ter sido registrada antes de baixar os pacotes.
        // A versão em question_bank é gravada na transação que aplica as questões.
        if (dao.remoteBankVersion() == bank.version &&
            state.legacy &&
            existingStaging.isEmpty()
        ) {
            state = state.copy(
                lastCheckAt = now,
                lastSuccessAt = now,
                lastStatus = QuestionSyncPhase.UP_TO_DATE.name,
                lastError = null,
                totalQuestions = bank.total,
                manifestVersion = null,
                progressDone = 0,
                progressTotal = 0,
                nextRetryAt = null,
            )
            saveAndPublish(state)
            return QuestionSyncResult(QuestionSyncOutcome.UP_TO_DATE)
        }

        if (state.remoteVersion != bank.version) {
            dao.clearStagingPacks()
            dao.clearPackStates()
        }

        state = state.copy(
            remoteVersion = bank.version,
            manifestVersion = null,
            legacy = true,
            lastStatus = QuestionSyncPhase.DOWNLOADING.name,
            lastError = null,
            totalQuestions = bank.total,
            newQuestions = 0,
            revisedQuestions = 0,
            removedQuestions = 0,
            progressDone = 0,
            progressTotal = bank.packCount,
        )
        saveAndPublish(state)

        val packs = remote.legacyPacks(bank)
        ensureSameUser(uid)
        if (packs.size != bank.packCount ||
            packs.map { it.index }.toSet() != (0 until bank.packCount).toSet()
        ) {
            throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_PACK,
                "Pacotes legados incompletos.",
            )
        }

        val staged = mutableMapOf<String, QuestionPackStaging>()
        var done = 0
        for (pack in packs.sortedBy { it.index }) {
            ensureSameUser(uid)
            val existing = dao.stagingPack(pack.packId)
            val staging = if (existing != null &&
                existing.hash == pack.hash &&
                existing.verified
            ) {
                existing
            } else {
                if (sha256Hex(pack.questionsJSON) != pack.hash) {
                    throw QuestionBankSyncException(
                        QuestionBankFailure.INVALID_PACK,
                        "Hash inválido no pacote ${pack.packId}.",
                    )
                }
                parseValidatedQuestions(pack.questionsJSON, pack.packId, pack.count)
                QuestionPackStaging(
                    packId = pack.packId,
                    manifestVersion = bank.version,
                    hash = pack.hash,
                    count = pack.count,
                    index = pack.index,
                    questionsJSON = pack.questionsJSON,
                    verified = true,
                    downloadedAt = now,
                ).also { dao.saveStagingPack(it) }
            }
            parseValidatedQuestions(staging.questionsJSON, pack.packId, pack.count)
            staged[pack.packId] = staging
            done++
            state = state.copy(progressDone = done)
            saveAndPublish(state)
        }

        ensureSameUser(uid)
        if (dao.loadSession()?.finished == false) return defer(state)

        val allQuestions = staged.values.flatMap {
            parseValidatedQuestions(it.questionsJSON, it.packId, it.count)
        }
        if (allQuestions.size != bank.total) {
            throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_PACK,
                "Banco legado incompleto: esperado ${bank.total}, recebido ${allQuestions.size}.",
            )
        }
        val allIds = allQuestions.mapTo(hashSetOf()) { it.id }
        if (allIds.size != allQuestions.size) {
            throw QuestionBankSyncException(
                QuestionBankFailure.INVALID_PACK,
                "Questões duplicadas no banco legado.",
            )
        }
        val aliasTargets = aliasesProvider().map { it.targetId }.distinct()
        if (!allIds.containsAll(aliasTargets)) {
            val missing = aliasTargets.filterNot { it in allIds }
            val existing = findQuestionsChunked(missing).keys
            if (!existing.containsAll(missing)) {
                throw QuestionBankSyncException(
                    QuestionBankFailure.INVALID_PACK,
                    "Banco incompatível com o histórico (aliases ausentes).",
                )
            }
        }

        try {
            db.withTransaction {
                if (dao.loadSession()?.finished == false) throw SessionActiveException()
                ensureSameUser(uid)
                applyLegacyLocked(
                    state = state,
                    bank = bank,
                    staged = staged,
                    parsed = allQuestions,
                    now = now,
                )
            }
        } catch (_: SessionActiveException) {
            return defer(state)
        }

        val applied = dao.syncState() ?: state
        QuestionSyncStatusStore.publish(QuestionSyncStatusStore.fromState(applied))
        return QuestionSyncResult(QuestionSyncOutcome.SUCCESS)
    }

    private suspend fun applyLegacyLocked(
        state: QuestionSyncState,
        bank: RemoteQuestionBank,
        staged: Map<String, QuestionPackStaging>,
        parsed: List<Question>,
        now: Long,
    ) {
        val oldActive = dao.activeQuestionIds().toSet()
        val existing = findQuestionsChunked(parsed.map { it.id })
        val newCount = parsed.count { existing[it.id]?.active != true }
        val revisedCount = parsed.count {
            existing[it.id]?.active == true && !it.hasSameContentAs(existing.getValue(it.id))
        }
        val parsedIds = parsed.mapTo(hashSetOf()) { it.id }
        val removedCount = oldActive.count { it !in parsedIds }

        val aliasRows = aliasesProvider()
        val aliasTargets = aliasRows.mapTo(hashSetOf()) { it.targetId }
        val targets = mutableMapOf<Int, Question>()

        dao.archiveBank()
        for ((packId, staging) in staged) {
            val questions = parseValidatedQuestions(
                staging.questionsJSON,
                packId,
                staging.count,
            )
            for (batch in questions.chunked(BATCH)) {
                val rows = dao.findQuestions(
                    batch.flatMap { listOf(it.id, it.alternateBankId) }
                ).associateBy { it.id }
                val compatible = batch.map { question ->
                    question.withCompatibleId(rows).copy(packId = packId).also {
                        if (question.id in aliasTargets) targets[question.id] = it
                    }
                }
                dao.seed(compatible)
            }
        }

        for (alias in aliasRows) {
            val target = targets[alias.targetId]
                ?: dao.findQuestions(listOf(alias.targetId)).firstOrNull()
                ?: continue
            dao.seed(listOf(alias.restore(target)))
        }

        dao.clearPackStates()
        dao.saveBankVersion(
            QuestionBank(
                version = appVersionCode,
                remoteVersion = bank.version,
            )
        )
        val finalState = state.copy(
            remoteVersion = bank.version,
            manifestVersion = null,
            lastCheckAt = now,
            lastSuccessAt = now,
            lastStatus = QuestionSyncPhase.SUCCESS.name,
            lastError = null,
            totalQuestions = bank.total,
            newQuestions = newCount,
            revisedQuestions = revisedCount,
            removedQuestions = removedCount,
            progressDone = staged.size,
            progressTotal = staged.size,
            legacy = true,
            runningSince = null,
            nextRetryAt = null,
        )
        dao.saveSyncState(finalState)
        dao.clearStagingPacks()
    }

    private suspend fun seedAliases() {
        val aliases = aliasesProvider()
        if (aliases.isEmpty()) return
        val targets = findQuestionsChunked(aliases.map { it.targetId }.distinct())
        val rows = aliases.mapNotNull { alias ->
            targets[alias.targetId]?.let(alias::restore)
        }
        rows.chunked(BATCH).forEach { dao.seed(it) }
    }

    private suspend fun findQuestionsChunked(ids: Collection<Int>): Map<Int, Question> {
        val result = mutableMapOf<Int, Question>()
        ids.distinct().chunked(QUERY_BATCH).forEach { chunk ->
            result += dao.findQuestions(chunk).associateBy { it.id }
        }
        return result
    }

    private suspend fun upToDate(
        state: QuestionSyncState,
        manifest: QuestionBankManifest,
        now: Long,
    ): QuestionSyncState = state.copy(
        remoteVersion = manifest.contentVersion,
        manifestVersion = manifest.manifestVersion,
        legacy = false,
        lastCheckAt = now,
        lastSuccessAt = now,
        lastStatus = QuestionSyncPhase.UP_TO_DATE.name,
        lastError = null,
        totalQuestions = manifest.total,
        newQuestions = 0,
        revisedQuestions = 0,
        removedQuestions = 0,
        progressDone = 0,
        progressTotal = 0,
        nextRetryAt = null,
    )

    private suspend fun defer(state: QuestionSyncState): QuestionSyncResult {
        val current = dao.syncState() ?: state
        val updated = current.copy(
            lastStatus = QuestionSyncPhase.DEFERRED.name,
            lastError = "Atualização preparada. Será aplicada após finalizar a sessão em andamento.",
            progressDone = current.progressTotal,
            nextRetryAt = null,
        )
        dao.saveSyncState(updated)
        QuestionSyncStatusStore.publish(QuestionSyncStatusStore.fromState(updated))
        return QuestionSyncResult(QuestionSyncOutcome.DEFERRED)
    }

    private suspend fun fail(
        fallback: QuestionSyncState,
        error: QuestionBankSyncException,
        now: Long,
    ): QuestionSyncResult {
        val current = dao.syncState() ?: fallback
        val message = messageFor(error)
        val updated = current.copy(
            lastStatus = QuestionSyncPhase.FAILED.name,
            lastError = message,
            nextRetryAt = if (error.transient) now + DEFAULT_RETRY_DELAY_MILLIS else null,
            runningSince = null,
        )
        // Em troca de conta, descarta staging preparado pela conta anterior para
        // evitar que dados de um usuário sejam reutilizados por outro.
        if (error.failure == QuestionBankFailure.ACCOUNT_CHANGED) {
            dao.clearStagingPacks()
        }
        dao.saveSyncState(updated)
        QuestionSyncStatusStore.publish(QuestionSyncStatusStore.fromState(updated))
        Log.w(TAG, "Falha na sincronização (${error.failure}). Banco local preservado.", error)
        return QuestionSyncResult(QuestionSyncOutcome.FAILED, error.transient)
    }

    private suspend fun saveAndPublish(state: QuestionSyncState) {
        dao.saveSyncState(state)
        QuestionSyncStatusStore.publish(QuestionSyncStatusStore.fromState(state))
    }

    private fun ensureSameUser(uid: String) {
        if (currentUid() != uid) {
            throw QuestionBankSyncException(
                QuestionBankFailure.ACCOUNT_CHANGED,
                "A conta mudou durante a sincronização.",
            )
        }
    }

    private fun messageFor(error: QuestionBankSyncException): String = when (error.failure) {
        QuestionBankFailure.NETWORK ->
            "Sem conexão. O banco local foi preservado."
        QuestionBankFailure.QUOTA ->
            "Limite de uso do Firestore atingido. O banco local foi preservado; tente novamente mais tarde."
        QuestionBankFailure.SERVER ->
            "Servidor temporariamente indisponível. O banco local foi preservado."
        QuestionBankFailure.PERMISSION ->
            QUESTION_BANK_PERMISSION_MESSAGE
        QuestionBankFailure.AUTH,
        QuestionBankFailure.NOT_SIGNED_IN ->
            "Entre com uma conta Google verificada para sincronizar o banco."
        QuestionBankFailure.INVALID_MANIFEST ->
            "Manifesto incompatível ou incompleto. O banco local foi preservado."
        QuestionBankFailure.INCOMPATIBLE ->
            "Atualize o aplicativo para receber o novo banco de questões."
        QuestionBankFailure.INVALID_PACK ->
            error.message ?: "Pacote inválido. O banco local foi preservado."
        QuestionBankFailure.ACCOUNT_CHANGED ->
            "A conta mudou durante a sincronização. O banco local foi preservado."
        QuestionBankFailure.UNKNOWN ->
            "Falha ao sincronizar. O banco local foi preservado."
    }
}

internal fun questionBankSyncEngine(context: Context): QuestionBankSyncEngine =
    QuestionBankSyncEngine(
        context = context.applicationContext,
        db = StudyDatabase.get(context),
        remote = FirestoreQuestionBankRemote(),
    )

private fun readBundledAliases(context: Context): List<QuestionAlias> = runCatching {
    context.assets.open("question-aliases.json").bufferedReader().use {
        readQuestionAliases(it.readText())
    }
}.getOrDefault(emptyList())
