package com.agrim.focuslock

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import com.google.firebase.auth.FirebaseAuth

/** Performs personal-stat uploads when the app is not actively open. */
class StatsSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        // A signed-out device has nothing to upload. The next app launch schedules
        // an immediate attempt after the user signs in again.
        if (FirebaseAuth.getInstance().currentUser == null) return@withContext Result.success()

        val personalOk = PersonalStats.syncSelf(applicationContext)
        if (!personalOk) return@withContext Result.retry()

        // Group sync is optional; a group upload failure must not block personal stats.
        if (Groups.configured && Groups.inGroup(applicationContext)) {
            Groups.syncSelf(applicationContext)
        }
        Result.success()
    }
}

object StatsSyncScheduler {
    private const val PERIODIC_NAME = "focuslock-periodic-stats-sync"
    private const val IMMEDIATE_NAME = "focuslock-immediate-stats-sync"

    fun schedule(context: Context) {
        val manager = WorkManager.getInstance(context.applicationContext)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val periodic = PeriodicWorkRequestBuilder<StatsSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
        manager.enqueueUniquePeriodicWork(
            PERIODIC_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            periodic
        )

        // Also sync shortly after an app launch/sign-in, rather than waiting 15 minutes.
        val immediate = OneTimeWorkRequestBuilder<StatsSyncWorker>()
            .setConstraints(constraints)
            .build()
        manager.enqueueUniqueWork(IMMEDIATE_NAME, ExistingWorkPolicy.KEEP, immediate)
    }
}
