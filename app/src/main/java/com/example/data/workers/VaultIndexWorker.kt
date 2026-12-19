package com.example.data.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.db.VaultDatabase
import com.example.data.preferences.VaultPreferences
import com.example.data.repository.VaultRepository
import kotlinx.coroutines.CancellationException

/**
 * Background incremental indexing worker via WorkManager.
 * Updates FTS4 rows, encrypted document chunks, explicit [[wikilinks]], and AI-suggested links.
 */
class VaultIndexWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val db = VaultDatabase.getInstance(applicationContext)
            val prefs = VaultPreferences(applicationContext)
            val repo = VaultRepository(db.vaultDao(), prefs)
            repo.runIncrementalIndexing()
            prefs.setLastIndexedAt(System.currentTimeMillis())
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "hustlelab_vault_index"

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<VaultIndexWorker>().build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
