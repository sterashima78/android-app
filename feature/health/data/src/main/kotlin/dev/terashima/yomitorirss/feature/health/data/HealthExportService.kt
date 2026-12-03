package dev.terashima.yomitorirss.feature.health.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import dev.terashima.yomitorirss.feature.health.HealthCsvExport
import dev.terashima.yomitorirss.feature.health.HealthExportController
import dev.terashima.yomitorirss.feature.health.HealthExportStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

class HealthExportService(
  context: Context,
  private val repository: HealthConnectHealthRepository,
) : HealthExportController {
  private val appContext = context.applicationContext
  private val resolver = appContext.contentResolver
  // Device-local configuration only, excluded by existing backup allowlists.
  private val preferences = appContext.getSharedPreferences("health_csv_export", Context.MODE_PRIVATE)
  private val folder = HealthExportFolder(resolver)
  private val mutex = Mutex()
  private val mutableStatus = MutableStateFlow(readStatus())
  override val status = mutableStatus.asStateFlow()

  override fun permissionsSupported(): Boolean = repository.exportPermissionsSupported()

  private fun readStatus(): HealthExportStatus = HealthExportStatus(
    startDate = preferences.getString("start_date", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
    folderName = preferences.getString("folder_name", null),
    message = preferences.getString("status", null),
  )

  fun reconcileSchedule() {
    HealthExportScheduler.reconcile(appContext, readStatus().enabled)
  }

  override suspend fun configure(folderUri: String, startDate: LocalDate) = withContext(Dispatchers.IO) {
    mutex.withLock {
      require(startDate <= LocalDate.now())
      check(repository.hasExportPermissions()) { "Health export permissions required" }
      val uri = Uri.parse(folderUri)
      require(uri.scheme == "content" && android.provider.DocumentsContract.isTreeUri(uri))
      resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
      folder.checkPermission(uri)
      val name = folder.displayName(uri)
      val edit = preferences.edit()
      HealthCsvExport.entries.forEach { edit.remove("document_${it.fileStem}") }
      check(edit.putString("folder_uri", uri.toString())
        .putString("folder_name", name).putString("start_date", startDate.toString())
        .remove("status").commit())
      mutableStatus.value = readStatus()
      reconcileSchedule()
    }
  }

  override suspend fun disable() = withContext(Dispatchers.IO) {
    mutex.withLock {
      check(preferences.edit().clear().commit())
      mutableStatus.value = readStatus()
      reconcileSchedule()
      // The same persisted tree grant may also be used by another feature.
      // Do not release a grant that we cannot establish exclusive ownership of.
    }
  }

  internal suspend fun export() = withContext(Dispatchers.IO) {
    mutex.withLock {
      val config = readStatus()
      val startDate = config.startDate ?: return@withLock
      val uri = preferences.getString("folder_uri", null)?.let(Uri::parse) ?: error("Export folder missing")
      try {
        check(repository.hasExportPermissions())
        folder.checkPermission(uri)
        val zone = ZoneId.systemDefault()
        val start = startDate.atStartOfDay(zone).toInstant()
        val end = Instant.now()
        check(start < end)
        val overview = repository.readOverview(start, end)
        // Prepare all projections before replacing any file; a read error cannot truncate old output.
        val csvs = HealthCsvExport.entries.associateWith { it.encode(overview) }
        for ((type, csv) in csvs) {
          coroutineContext.ensureActive()
          check(repository.hasExportPermissions())
          val key = "document_${type.fileStem}"
          val remembered = preferences.getString(key, null)?.let(Uri::parse)
          folder.write(uri, type, csv, remembered) { document ->
            check(preferences.edit().putString(key, document.toString()).commit())
          }
        }
        recordStatus("最終出力: ${Instant.now()}")
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        recordStatus("出力に失敗しました。権限・保存先を確認してください")
        throw error
      }
    }
  }

  private fun recordStatus(message: String) {
    preferences.edit().putString("status", message).apply()
    mutableStatus.value = readStatus()
  }
}
