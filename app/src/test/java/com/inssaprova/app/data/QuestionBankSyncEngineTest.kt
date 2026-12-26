package com.inssaprova.app.data

import android.content.Context
import androidx.room.Room
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class QuestionBankSyncEngineTest {
    private lateinit var context: Context
    private lateinit var db: StudyDatabase
    private var now = 1_000_000L
    private var uid = "uid-a"

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, StudyDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun firstInstallAppliesEverythingAndUpToDateDoesNotDownload() = runBlocking {
        val specs = listOf(PackSpec("p1", listOf(questionJson(1), questionJson(2))))
        val built = specs.map { buildPack(it, V1) }
        val remote = remoteFor(manifest(V1, C1, built.map { it.first }), built)
        val engine = engine(remote)

        assertEquals(QuestionSyncOutcome.SUCCESS, engine.sync(force = true).outcome)
        assertEquals(setOf(1, 2), db.dao().activeQuestionIds().toSet())
        assertEquals(listOf("p1"), remote.manifestDownloads)
        assertEquals(C1, db.dao().remoteBankVersion())
        assertEquals(1, db.dao().packStates().size)
        assertFalse(db.dao().syncState()!!.legacy)

        val automatic = engine.sync(force = false)
        assertEquals(QuestionSyncOutcome.SKIPPED, automatic.outcome)
        assertEquals(1, remote.lookupCount)

        val forced = engine.sync(force = true)
        assertEquals(QuestionSyncOutcome.UP_TO_DATE, forced.outcome)
        assertEquals(listOf("p1"), remote.manifestDownloads)
    }

    @Test
    fun incrementalSyncDownloadsOnlyChangedPacksAndKeepsHistory() = runBlocking {
        val p1 = PackSpec("p1", listOf(questionJson(1), questionJson(2)))
        val first = listOf(p1).map { buildPack(it, V1) }
        val remote = remoteFor(manifest(V1, C1, first.map { it.first }), first)
        val engine = engine(remote)
        assertEquals(QuestionSyncOutcome.SUCCESS, engine.sync(force = true).outcome)

        val attempt = Attempt(
            questionId = 1,
            selectedIndex = 2,
            correct = true,
            createdAt = 123L,
            durationMillis = 456L,
            confidence = 3,
            syncId = "sync-1",
            questionCorrectIndex = 2,
        )
        db.dao().addAttempts(listOf(attempt))

        val p2 = PackSpec("p2", listOf(questionJson(3), questionJson(4)), index = 1)
        val second = listOf(p1, p2).map { buildPack(it, V2) }
        remote.lookupValue = QuestionBankLookup.Manifest(
            manifest(V2, C2, second.map { it.first })
        )
        second.forEach { remote.packs[it.first.packId] = it.second }

        assertEquals(QuestionSyncOutcome.SUCCESS, engine.sync(force = true).outcome)
        assertEquals(listOf("p1", "p2"), remote.manifestDownloads)
        assertEquals(setOf(1, 2, 3, 4), db.dao().activeQuestionIds().toSet())

        val preserved = db.dao().attempts().first()
        assertEquals(1, preserved.size)
        assertEquals(attempt.copy(id = preserved.single().id), preserved.single())
        assertEquals(C2, db.dao().remoteBankVersion())
    }

    @Test
    fun revisedAnswerKeyDoesNotRewriteFrozenAttempts() = runBlocking {
        val original = PackSpec("p1", listOf(questionJson(1, correctIndex = 0)))
        val first = listOf(original).map { buildPack(it, V1) }
        val remote = remoteFor(manifest(V1, C1, first.map { it.first }), first)
        val engine = engine(remote)
        assertEquals(QuestionSyncOutcome.SUCCESS, engine.sync(force = true).outcome)

        db.dao().addAttempts(
            listOf(
                Attempt(
                    questionId = 1,
                    selectedIndex = 0,
                    correct = true,
                    syncId = "frozen",
                    questionCorrectIndex = 0,
                )
            )
        )

        val revised = PackSpec("p1", listOf(questionJson(1, "Q1 revisada", correctIndex = 1)))
        val second = listOf(revised).map { buildPack(it, V2) }
        remote.lookupValue = QuestionBankLookup.Manifest(manifest(V2, C2, second.map { it.first }))
        second.forEach { remote.packs[it.first.packId] = it.second }

        assertEquals(QuestionSyncOutcome.SUCCESS, engine.sync(force = true).outcome)
        val question = db.dao().findQuestions(listOf(1)).single()
        assertEquals(1, question.correctIndex)
        val attempt = db.dao().attempts().first().single()
        assertTrue(attempt.correct)
        assertEquals(0, attempt.questionCorrectIndex)
        assertEquals(0, attempt.selectedIndex)
    }

    @Test
    fun removedQuestionIsArchivedAndItsHistoryIsPreserved() = runBlocking {
        val original = PackSpec("p1", listOf(questionJson(1), questionJson(2)))
        val first = listOf(original).map { buildPack(it, V1) }
        val remote = remoteFor(manifest(V1, C1, first.map { it.first }), first)
        val engine = engine(remote)
        assertEquals(QuestionSyncOutcome.SUCCESS, engine.sync(force = true).outcome)
        db.dao().addAttempts(
            listOf(Attempt(questionId = 2, selectedIndex = 1, correct = true, syncId = "removed"))
        )

        val withoutTwo = PackSpec("p1", listOf(questionJson(1)))
        val second = listOf(withoutTwo).map { buildPack(it, V2) }
        remote.lookupValue = QuestionBankLookup.Manifest(manifest(V2, C2, second.map { it.first }))
        second.forEach { remote.packs[it.first.packId] = it.second }

        assertEquals(QuestionSyncOutcome.SUCCESS, engine.sync(force = true).outcome)
        assertEquals(setOf(1), db.dao().activeQuestionIds().toSet())
        val archived = db.dao().findQuestions(listOf(2)).single()
        assertFalse(archived.active)
        assertEquals(1, db.dao().attempts().first().size)

        // XP is derived from attempts plus the question's discipline. Archived
        // rows stay in byId, so removing a question never lowers past XP/levels.
        val catalog = com.inssaprova.app.ui.QuestionCatalog(db.dao().questions().first())
        assertEquals("Direito Previdenciário", catalog.byId.getValue(2).subject)
        assertFalse(catalog.questions.any { it.id == 2 })
    }

    @Test
    fun corruptPackIsRejectedAndLocalBankIsPreserved() = runBlocking {
        val original = PackSpec("p1", listOf(questionJson(1), questionJson(2)))
        val first = listOf(original).map { buildPack(it, V1) }
        val remote = remoteFor(manifest(V1, C1, first.map { it.first }), first)
        val engine = engine(remote)
        assertEquals(QuestionSyncOutcome.SUCCESS, engine.sync(force = true).outcome)

        val corruptSpec = PackSpec("p1", listOf(questionJson(1, "corrompida"), questionJson(2)))
        val corrupt = buildPack(corruptSpec, V2)
        remote.lookupValue = QuestionBankLookup.Manifest(
            manifest(V2, C2, listOf(corrupt.first))
        )
        remote.packs["p1"] = corrupt.second.copy(questionsJSON = "[{\"id\":1}]")

        val result = engine.sync(force = true)
        assertEquals(QuestionSyncOutcome.FAILED, result.outcome)
        assertEquals(setOf(1, 2), db.dao().activeQuestionIds().toSet())
        assertEquals("Q1", db.dao().findQuestions(listOf(1)).single().prompt)
        assertTrue(db.dao().syncState()!!.lastError!!.contains("hash", ignoreCase = true))
    }

    @Test
    fun networkInterruptionResumesFromPersistentStaging() = runBlocking {
        val p1 = PackSpec("p1", listOf(questionJson(1), questionJson(2)))
        val first = listOf(p1).map { buildPack(it, V1) }
        val remote = remoteFor(manifest(V1, C1, first.map { it.first }), first)
        val engine = engine(remote)
        assertEquals(QuestionSyncOutcome.SUCCESS, engine.sync(force = true).outcome)

        val p2 = PackSpec("p2", listOf(questionJson(3), questionJson(4)), index = 1)
        val p3 = PackSpec("p3", listOf(questionJson(5), questionJson(6)), index = 2)
        val second = listOf(p1, p2, p3).map { buildPack(it, V2) }
        remote.lookupValue = QuestionBankLookup.Manifest(manifest(V2, C2, second.map { it.first }))
        second.forEach { remote.packs[it.first.packId] = it.second }
        val failures = AtomicInteger(1)
        remote.beforeDownload = { packId ->
            if (packId == "p3" && failures.getAndDecrement() > 0) {
                throw QuestionBankSyncException(QuestionBankFailure.NETWORK, "sem rede")
            }
        }

        val interrupted = engine.sync(force = true)
        assertEquals(QuestionSyncOutcome.FAILED, interrupted.outcome)
        assertTrue(interrupted.transient)
        assertEquals(setOf(1, 2), db.dao().activeQuestionIds().toSet())
        assertEquals(listOf("p2"), db.dao().stagingPacks().map { it.packId })
        assertNotNull(db.dao().syncState()!!.nextRetryAt)

        remote.beforeDownload = {}
        val resumed = engine.sync(force = true)
        assertEquals(QuestionSyncOutcome.SUCCESS, resumed.outcome)
        assertEquals(setOf(1, 2, 3, 4, 5, 6), db.dao().activeQuestionIds().toSet())
        assertEquals(1, remote.manifestDownloads.count { it == "p2" })
        assertEquals(2, remote.manifestDownloads.count { it == "p3" })
        assertTrue(db.dao().stagingPacks().isEmpty())
    }

    @Test
    fun quotaFailureIsTransientAndKeepsBank() = runBlocking {
        val original = PackSpec("p1", listOf(questionJson(1)))
        val first = listOf(original).map { buildPack(it, V1) }
        val remote = remoteFor(manifest(V1, C1, first.map { it.first }), first)
        val engine = engine(remote)
        assertEquals(QuestionSyncOutcome.SUCCESS, engine.sync(force = true).outcome)

        val next = PackSpec("p1", listOf(questionJson(1, "nova")))
        val second = listOf(next).map { buildPack(it, V2) }
        remote.lookupValue = QuestionBankLookup.Manifest(manifest(V2, C2, second.map { it.first }))
        remote.beforeLookup = {
            throw QuestionBankSyncException(QuestionBankFailure.QUOTA, "cota")
        }

        val result = engine.sync(force = true)
        assertEquals(QuestionSyncOutcome.FAILED, result.outcome)
        assertTrue(result.transient)
        assertEquals(setOf(1), db.dao().activeQuestionIds().toSet())
        assertTrue(db.dao().syncState()!!.lastError!!.contains("Firestore"))
    }

    @Test
    fun accountSwitchAbortsWithoutTouchingBank() = runBlocking {
        val spec = PackSpec("p1", listOf(questionJson(1)))
        val built = listOf(spec).map { buildPack(it, V1) }
        val remote = remoteFor(manifest(V1, C1, built.map { it.first }), built)
        remote.beforeDownload = { uid = "uid-b" }

        val result = engine(remote).sync(force = true)
        assertEquals(QuestionSyncOutcome.FAILED, result.outcome)
        assertTrue(db.dao().activeQuestionIds().isEmpty())
        assertTrue(db.dao().syncState()!!.lastError!!.contains("conta mudou", ignoreCase = true))
    }

    @Test
    fun concurrentSyncReturnsBusyAndDoesNotDuplicateWork() = runBlocking {
        val spec = PackSpec("p1", listOf(questionJson(1)))
        val built = listOf(spec).map { buildPack(it, V1) }
        val remote = remoteFor(manifest(V1, C1, built.map { it.first }), built)

        // Another process/worker already holds the persistent claim.
        db.dao().saveSyncState(QuestionSyncState())
        assertEquals(1, db.dao().claimSync(now, now - 1_000L))

        val result = engine(remote).sync(force = true)
        assertEquals(QuestionSyncOutcome.BUSY, result.outcome)
        assertEquals(0, remote.lookupCount)
        assertTrue(db.dao().activeQuestionIds().isEmpty())

        db.dao().releaseSync()
        assertEquals(QuestionSyncOutcome.SUCCESS, engine(remote).sync(force = true).outcome)
        assertEquals(setOf(1), db.dao().activeQuestionIds().toSet())
        assertEquals(listOf("p1"), remote.manifestDownloads)
    }

    @Test
    fun activeSessionDefersApplyUntilItFinishes() = runBlocking {
        db.dao().saveSession(
            StudySession(
                runId = "run-1",
                title = "Sessão",
                questionOrder = "[1]",
                choices = "[null]",
                finished = false,
            )
        )
        val spec = PackSpec("p1", listOf(questionJson(1), questionJson(2)))
        val built = listOf(spec).map { buildPack(it, V1) }
        val remote = remoteFor(manifest(V1, C1, built.map { it.first }), built)
        val engine = engine(remote)

        assertEquals(QuestionSyncOutcome.DEFERRED, engine.sync(force = true).outcome)
        assertTrue(db.dao().activeQuestionIds().isEmpty())
        assertEquals(QuestionSyncPhase.DEFERRED.name, db.dao().syncState()!!.lastStatus)

        assertEquals(QuestionSyncOutcome.DEFERRED, engine.sync(force = true).outcome)
        assertEquals(1, remote.manifestDownloads.size)

        db.dao().saveSession(
            db.dao().loadSession()!!.copy(finished = true)
        )
        assertEquals(QuestionSyncOutcome.SUCCESS, engine.sync(force = true).outcome)
        assertEquals(setOf(1, 2), db.dao().activeQuestionIds().toSet())
    }

    @Test
    fun legacyPublisherFormatIsStillSupportedAndUpgraded() = runBlocking {
        val spec = PackSpec("legacy-doc", listOf(questionJson(1), questionJson(2)))
        val built = buildPack(spec, L1)
        val remote = FakeRemote(
            QuestionBankLookup.Legacy(RemoteQuestionBank(L1, 2, 1))
        )
        remote.legacy = listOf(built.second)

        val engine = engine(remote)
        assertEquals(QuestionSyncOutcome.SUCCESS, engine.sync(force = true).outcome)
        assertEquals(setOf(1, 2), db.dao().activeQuestionIds().toSet())
        assertTrue(db.dao().syncState()!!.legacy)

        val manifestSpec = PackSpec("p1", listOf(questionJson(1), questionJson(2)))
        val manifestPack = buildPack(manifestSpec, V1)
        remote.lookupValue = QuestionBankLookup.Manifest(
            manifest(V1, C1, listOf(manifestPack.first))
        )
        remote.packs["p1"] = manifestPack.second

        assertEquals(QuestionSyncOutcome.SUCCESS, engine.sync(force = true).outcome)
        assertFalse(db.dao().syncState()!!.legacy)
        assertEquals(setOf(1, 2), db.dao().activeQuestionIds().toSet())
        assertEquals(1, db.dao().packStates().size)
    }

    @Test
    fun savedPermissionErrorsDoNotAskForACommercialLicense() {
        val bankStatus = QuestionSyncStatusStore.fromState(
            QuestionSyncState(
                lastStatus = QuestionSyncPhase.FAILED.name,
                lastError = "Sem permissão para acessar o banco. Verifique sua licença comercial.",
            )
        )
        val progressStatus = ProgressSyncStatusStore.fromState(
            ProgressSyncState(
                uid = uid,
                lastStatus = "FAILED",
                lastError = "Sem permissão para acessar o histórico. Verifique sua licença comercial.",
            )
        )

        assertEquals(QUESTION_BANK_PERMISSION_MESSAGE, bankStatus.message)
        assertEquals(PROGRESS_PERMISSION_MESSAGE, progressStatus.lastError)
    }

    @Test
    fun deniedLegacyDownloadRetriesTheSameVersionUntilApplied() = runBlocking {
        val built = buildPack(PackSpec("legacy-doc", listOf(questionJson(1))), L1)
        val remote = FakeRemote(QuestionBankLookup.Legacy(RemoteQuestionBank(L1, 1, 1)))
        remote.legacy = listOf(built.second)
        remote.beforeDownload = {
            throw QuestionBankSyncException(QuestionBankFailure.PERMISSION, "Leitura negada.")
        }
        val engine = engine(remote)

        val denied = engine.sync(force = true)
        assertEquals(QuestionSyncOutcome.FAILED, denied.outcome)
        assertFalse(denied.transient)
        assertEquals(L1, db.dao().syncState()!!.remoteVersion)
        assertNull(db.dao().remoteBankVersion())
        assertTrue(db.dao().activeQuestionIds().isEmpty())

        remote.beforeDownload = {}
        assertEquals(QuestionSyncOutcome.SUCCESS, engine.sync(force = true).outcome)
        assertEquals(L1, db.dao().remoteBankVersion())
        assertEquals(listOf(1), db.dao().activeQuestionIds())

        assertEquals(QuestionSyncOutcome.UP_TO_DATE, engine.sync(force = true).outcome)
    }

    @Test
    fun aliasesSurviveRemovedTargetsButMissingTargetOnFirstInstallRejects() = runBlocking {
        val spec = PackSpec("p1", listOf(questionJson(1), questionJson(2)))
        val built = listOf(spec).map { buildPack(it, V1) }
        val alias = QuestionAlias(9000, 1, "Enunciado antigo", listOf(0, 1, 2))
        val remote = remoteFor(manifest(V1, C1, built.map { it.first }), built)
        val engine = engine(remote, aliases = listOf(alias))
        assertEquals(QuestionSyncOutcome.SUCCESS, engine.sync(force = true).outcome)

        val aliasRow = db.dao().findQuestions(listOf(9000)).single()
        assertFalse(aliasRow.active)
        assertEquals(1, aliasRow.canonicalId)

        val removed = PackSpec("p1", listOf(questionJson(2)))
        val removedBuilt = listOf(removed).map { buildPack(it, V2) }
        remote.lookupValue = QuestionBankLookup.Manifest(
            manifest(V2, C2, removedBuilt.map { it.first }, total = 1)
        )
        remote.packs["p1"] = removedBuilt.single().second
        assertEquals(QuestionSyncOutcome.SUCCESS, engine.sync(force = true).outcome)
        assertEquals(setOf(2), db.dao().activeQuestionIds().toSet())
        val archivedTarget = db.dao().findQuestions(listOf(1)).single()
        assertFalse(archivedTarget.active)
        assertEquals(1, db.dao().findQuestions(listOf(9000)).single().canonicalId)

        db.close()
        db = Room.inMemoryDatabaseBuilder(context, StudyDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val freshRemote = remoteFor(
            manifest(V2, C2, removedBuilt.map { it.first }, total = 1),
            removedBuilt,
        )
        val fresh = engine(freshRemote, aliases = listOf(alias)).sync(force = true)
        assertEquals(QuestionSyncOutcome.FAILED, fresh.outcome)
        assertTrue(db.dao().activeQuestionIds().isEmpty())
    }

    @Test
    fun incompleteAndIncompatibleManifestsAreRejected() = runBlocking {
        val spec = PackSpec("p1", listOf(questionJson(1)))
        val built = listOf(spec).map { buildPack(it, V1) }
        val good = manifest(V1, C1, built.map { it.first })

        try {
            good.copy(packCount = 2).validate(APP_VERSION)
            fail("manifesto incompleto aceito")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.isNotBlank())
        }
        try {
            good.copy(minAppVersionCode = APP_VERSION + 1).validate(APP_VERSION)
            fail("manifesto incompatível aceito")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("não suporta"))
        }

        val incomplete = good.copy(packCount = 2)
        val remote = FakeRemote(QuestionBankLookup.Manifest(incomplete))
        val result = engine(remote).sync(force = true)
        assertEquals(QuestionSyncOutcome.FAILED, result.outcome)
        assertTrue(db.dao().syncState()!!.lastError!!.contains("incompleto", ignoreCase = true))
        assertTrue(db.dao().activeQuestionIds().isEmpty())
    }

    @Test
    fun statusIsPersistedForSettingsUi() = runBlocking {
        val spec = PackSpec("p1", listOf(questionJson(1)))
        val built = listOf(spec).map { buildPack(it, V1) }
        val remote = remoteFor(manifest(V1, C1, built.map { it.first }), built)
        val engine = engine(remote)

        assertEquals(QuestionSyncOutcome.SUCCESS, engine.sync(force = true).outcome)
        val status = QuestionSyncStatusStore.fromState(db.dao().syncState())
        assertEquals(QuestionSyncPhase.SUCCESS, status.phase)
        assertEquals(1, status.totalQuestions)
        assertEquals(1, status.newQuestions)
        assertEquals(C1, status.bankVersion)
        assertTrue(status.lastSuccessAt > 0)
        assertNull(status.message)
    }

    private fun engine(
        remote: QuestionBankRemote,
        aliases: List<QuestionAlias> = emptyList(),
    ) = QuestionBankSyncEngine(
        context = context,
        db = db,
        remote = remote,
        clock = { now },
        currentUid = { uid },
        aliasesProvider = { aliases },
        sleeper = {},
        minIntervalMillis = QuestionBankSyncEngine.DEFAULT_MIN_INTERVAL_MILLIS,
        retryDelays = listOf(0L),
        appVersionCode = APP_VERSION,
    )

    private fun remoteFor(
        manifest: QuestionBankManifest,
        built: List<Pair<QuestionBankManifestPack, RemoteQuestionPack>>,
    ) = FakeRemote(QuestionBankLookup.Manifest(manifest)).also { remote ->
        built.forEach { remote.packs[it.first.packId] = it.second }
    }

    private fun manifest(
        manifestVersion: String,
        contentVersion: String,
        packs: List<QuestionBankManifestPack>,
        total: Int = packs.sumOf { it.count },
    ) = QuestionBankManifest(
        manifestVersion = manifestVersion,
        schemaVersion = QUESTION_BANK_MANIFEST_SCHEMA,
        contentVersion = contentVersion,
        total = total,
        packCount = packs.size,
        generatedAt = now,
        minAppVersionCode = 0,
        packs = packs,
    )

    private fun buildPack(
        spec: PackSpec,
        manifestVersion: String,
    ): Pair<QuestionBankManifestPack, RemoteQuestionPack> {
        val json = JSONArray(spec.questions).toString()
        val hash = sha256Hex(json)
        val ids = spec.questions.map { it.getInt("id") }
        val pack = QuestionBankManifestPack(
            packId = spec.id,
            hash = hash,
            count = ids.size,
            index = spec.index,
            firstId = ids.min(),
            lastId = ids.max(),
            bytes = json.toByteArray().size.toLong(),
        )
        val remote = RemoteQuestionPack(
            packId = spec.id,
            manifestVersion = manifestVersion,
            hash = hash,
            count = ids.size,
            index = spec.index,
            questionsJSON = json,
        )
        return pack to remote
    }

    private data class PackSpec(
        val id: String,
        val questions: List<JSONObject>,
        val index: Int = 0,
    )

    private class FakeRemote(
        var lookupValue: QuestionBankLookup,
    ) : QuestionBankRemote {
        val packs = mutableMapOf<String, RemoteQuestionPack>()
        var legacy: List<RemoteQuestionPack> = emptyList()
        val manifestDownloads = mutableListOf<String>()
        var lookupCount = 0
        var beforeLookup: suspend () -> Unit = {}
        var beforeDownload: suspend (String) -> Unit = {}

        override suspend fun lookup(): QuestionBankLookup {
            lookupCount++
            beforeLookup()
            return lookupValue
        }

        override suspend fun downloadManifestPack(
            manifest: QuestionBankManifest,
            pack: QuestionBankManifestPack,
        ): RemoteQuestionPack {
            manifestDownloads += pack.packId
            beforeDownload(pack.packId)
            return packs[pack.packId]
                ?: throw QuestionBankSyncException(
                    QuestionBankFailure.INVALID_PACK,
                    "pacote ausente",
                )
        }

        override suspend fun legacyPacks(bank: RemoteQuestionBank): List<RemoteQuestionPack> {
            beforeDownload(bank.version)
            return legacy
        }
    }

    private fun questionJson(
        id: Int,
        prompt: String = "Q$id",
        correctIndex: Int = 0,
    ) = JSONObject()
        .put("id", id)
        .put("subject", "Direito Previdenciário")
        .put("prompt", prompt)
        .put("options", JSONArray(listOf("A", "B", "C")))
        .put("correctIndex", correctIndex)
        .put("explanation", "Explicação $id")
        .put("source", "Autoral")

    companion object {
        private const val APP_VERSION = 275
        private val V1 = "a".repeat(64)
        private val V2 = "b".repeat(64)
        private val C1 = "c".repeat(64)
        private val C2 = "d".repeat(64)
        private val L1 = "e".repeat(64)
    }
}
