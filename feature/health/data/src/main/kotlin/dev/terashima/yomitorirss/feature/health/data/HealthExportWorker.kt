package dev.terashima.yomitorirss.feature.health.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

internal object HealthExportScheduler {
  private const val WORK_NAME = "health-csv-periodic-export"

  fun reconcile(context: Context, enabled: Boolean) {
    val manager = WorkManager.getInstance(context.applicationContext)
    if (!enabled) {
      manager.cancelUniqueWork(WORK_NAME)
      return
    }
    val request = PeriodicWorkRequestBuilder<HealthExportWorker>(24, TimeUnit.HOURS)
      .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
      .build()
    manager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
  }
}

class HealthExportWorker(
  context: Context,
  parameters: WorkerParameters,
  private val service: HealthExportService,
) : CoroutineWorker(context, parameters) {
  override suspend fun doWork(): Result = try {
    service.export()
    Result.success()
  } catch (cancelled: CancellationException) {
    throw cancelled
  } catch (_: SecurityException) {
    Result.failure()
  } catch (_: Exception) {
    if (runAttemptCount < 2) Result.retry() else Result.failure()
  }
}

class HealthExportWorkerFactory(private val serviceProvider: () -> HealthExportService) : WorkerFactory() {
  override fun createWorker(
    appContext: Context,
    workerClassName: String,
    workerParameters: WorkerParameters,
  ): ListenableWorker? = if (workerClassName == HealthExportWorker::class.java.name) {
    HealthExportWorker(appContext, workerParameters, serviceProvider())
  } else null
}
