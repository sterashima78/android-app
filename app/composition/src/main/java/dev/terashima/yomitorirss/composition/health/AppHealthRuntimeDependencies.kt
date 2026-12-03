package dev.terashima.yomitorirss.composition.health

import android.app.Application
import dev.terashima.yomitorirss.feature.health.data.HealthConnectHealthRepository
import dev.terashima.yomitorirss.feature.health.data.HealthCsvDocumentWriter

/** Application-scope Health Connect repository wiring. */
internal class AppHealthRuntimeDependencies(
  private val application: Application,
) {
  val csvWriter by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { HealthCsvDocumentWriter(application) }

  val healthRepository: HealthConnectHealthRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    HealthConnectHealthRepository(application)
  }
}
