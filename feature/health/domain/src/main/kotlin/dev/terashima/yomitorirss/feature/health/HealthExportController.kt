package dev.terashima.yomitorirss.feature.health

import java.time.LocalDate
import kotlinx.coroutines.flow.StateFlow

data class HealthExportStatus(
  val startDate: LocalDate? = null,
  val folderName: String? = null,
  val message: String? = null,
) {
  val enabled: Boolean get() = startDate != null
}

interface HealthExportController {
  val status: StateFlow<HealthExportStatus>
  fun permissionsSupported(): Boolean
  suspend fun configure(folderUri: String, startDate: LocalDate)
  suspend fun disable()
}
