package dev.terashima.yomitorirss.composition.health

import android.app.Application
import dev.terashima.yomitorirss.feature.health.data.HealthConnectHealthRepository
import dev.terashima.yomitorirss.feature.health.data.HealthExportService
import dev.terashima.yomitorirss.feature.health.data.HealthExportWorkerFactory

/** Application-scope Health Connect repository wiring. */
internal class AppHealthRuntimeDependencies(
  private val application: Application,
) {
  val exportService by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { HealthExportService(application, healthRepository) }
  val exportWorkerFactory by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { HealthExportWorkerFactory { exportService } }

  val healthRepository: HealthConnectHealthRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    HealthConnectHealthRepository(application)
  }
}
