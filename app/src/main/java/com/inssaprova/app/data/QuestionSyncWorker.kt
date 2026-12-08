package com.inssaprova.app.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking

internal const val QUESTION_SYNC_WORK_FORCE = "force"

class QuestionSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : Worker(appContext, params) {

    override fun doWork(): Result {
        val force = inputData.getBoolean(QUESTION_SYNC_WORK_FORCE, false)
        return runBlocking {
            try {
                val result = questionBankSyncEngine(applicationContext).sync(
                    force = force,
                    manual = false,
                )
                when {
                    result.outcome == QuestionSyncOutcome.FAILED && result.transient ->
                        Result.retry()
                    // A permanent failure must not cancel the daily periodic
                    // work. It is reported in the settings status instead.
                    result.outcome == QuestionSyncOutcome.FAILED ->
                        Result.success()
                    else -> Result.success()
                }
            } catch (_: Exception) {
                Result.retry()
            }
        }
    }
}

internal object QuestionBankSyncScheduler {
    private const val PERIODIC_WORK = "question-bank-periodic"
    private const val RETRY_WORK = "question-bank-retry"

    fun ensurePeriodic(context: Context) {
        val request = PeriodicWorkRequest.Builder(
            QuestionSyncWorker::class.java,
            1,
            TimeUnit.DAYS,
        )
            .setConstraints(networkConstraints())
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    /**
     * A transient failure (network/quota/server) is retried by WorkManager with
     * exponential backoff. Permanent failures are not retried.
     */
    fun enqueueRetry(context: Context) {
        val request = OneTimeWorkRequest.Builder(QuestionSyncWorker::class.java)
            .setConstraints(networkConstraints())
            .setInputData(
                Data.Builder()
                    .putBoolean(QUESTION_SYNC_WORK_FORCE, true)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            RETRY_WORK,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    private fun networkConstraints(): Constraints =
        Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
}
