package dev.terashima.yomitorirss

import android.app.Activity
import android.app.Application
import dev.terashima.yomitorirss.composition.ai.AppAiCoreRuntimeDependencies
import dev.terashima.yomitorirss.composition.audio.AppAudioRuntimeDependencies
import dev.terashima.yomitorirss.composition.background.AppBackgroundRuntime
import dev.terashima.yomitorirss.composition.background.AndroidTrafficUsageRepository
import dev.terashima.yomitorirss.composition.content.AppContentRuntimeDependencies
import dev.terashima.yomitorirss.composition.crossfeature.AppCrossFeatureRuntimeDependencies
import dev.terashima.yomitorirss.composition.entry.SharedContentEntryCapability
import dev.terashima.yomitorirss.composition.health.AppHealthRuntimeDependencies
import dev.terashima.yomitorirss.composition.knowledge.AppKnowledgeRuntimeDependencies
import dev.terashima.yomitorirss.composition.knowledge.AppKnowledgeTaskRuntimeDependencies
import dev.terashima.yomitorirss.composition.library.AppLibraryRuntimeDependencies
import dev.terashima.yomitorirss.composition.podcast.AppPodcastRuntimeDependencies
import dev.terashima.yomitorirss.composition.supporting.AppSupportingRuntimeDependencies
import dev.terashima.yomitorirss.composition.video.AppVideoRuntimeDependencies
import dev.terashima.yomitorirss.composition.web.AppLanWebContentGateway
import dev.terashima.yomitorirss.core.database.DataChangeNotifier
import dev.terashima.yomitorirss.core.database.DatabaseConnection
import dev.terashima.yomitorirss.core.database.PersistenceChangeNotifier
import dev.terashima.yomitorirss.core.database.YomitoriDatabase
import dev.terashima.yomitorirss.core.network.HttpClient
import dev.terashima.yomitorirss.core.network.TrafficTelemetry
import dev.terashima.yomitorirss.feature.settings.TrafficUsageReader
import dev.terashima.yomitorirss.feature.web.LanWebContentGateway

/**
 * Application-scope composition facade.
 *
 * Concrete feature graphs are assembled by focused runtime dependency groups. Keeping this facade
 * preserves the existing application-scope lifetime and caller API without turning route code into
 * a service locator or introducing a DI framework.
 */
class AppContainer(
  private val application: Application,
  private val appVersionName: String,
  private val resumedActivityProvider: () -> Activity? = { null },
) {
  private val trafficUsageRepository = AndroidTrafficUsageRepository(application) {
    // Resolve titles from the RSS owner only when displaying diagnostics; never persist them in counters.
    kotlinx.coroutines.runBlocking {
      feedRepository.listFeeds().associate { it.id to it.title }
    }
  }
  internal val trafficUsageReader: TrafficUsageReader = trafficUsageRepository

  init {
    TrafficTelemetry.recorder = trafficUsageRepository::record
  }

  private val dataChanges = DataChangeNotifier.shared
  private val persistenceChanges = PersistenceChangeNotifier.shared

  internal val httpClient: HttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    HttpClient.create(userAgent = "Mosaic/$appVersionName (Android)")
  }

  val database: YomitoriDatabase by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    YomitoriDatabase.create(application)
  }

  internal val databaseConnection: DatabaseConnection by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    DatabaseConnection(database, persistenceChanges)
  }

  private val aiCoreRuntime: AppAiCoreRuntimeDependencies by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    AppAiCoreRuntimeDependencies(application, database, httpClient)
  }

  private val audioRuntime: AppAudioRuntimeDependencies by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    AppAudioRuntimeDependencies(
      application = application,
      summaryReader = aiCoreRuntime.summaryRepository,
      summaryRequester = aiCoreRuntime.summaryRepository,
    )
  }

  private val contentRuntime: AppContentRuntimeDependencies by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    AppContentRuntimeDependencies(
      application = application,
      database = databaseConnection,
      dataChanges = dataChanges,
      httpClient = httpClient,
      summaryRepository = aiCoreRuntime.summaryRepository,
      localStructuredTextInference = aiCoreRuntime.structuredTextInference,
      cloudStructuredTextInference = aiCoreRuntime.cloudStructuredTextInference,
    )
  }

  private val podcastRuntime: AppPodcastRuntimeDependencies by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    AppPodcastRuntimeDependencies(
      application = application,
      database = databaseConnection,
      httpClient = httpClient,
      localTextInference = aiCoreRuntime.textInference,
      cloudTextInference = aiCoreRuntime.cloudTextInference,
      cloudInferenceClient = aiCoreRuntime.chatGptInferenceClient,
      cloudModelPreferences = aiCoreRuntime.chatGptModelPreferences,
      localStructuredTextInference = aiCoreRuntime.structuredTextInference,
      cloudStructuredTextInference = aiCoreRuntime.cloudStructuredTextInference,
      audioPlaybackController = audioRuntime.playbackController,
    )
  }

  private val supportingRuntime: AppSupportingRuntimeDependencies by lazy(
    LazyThreadSafetyMode.SYNCHRONIZED,
  ) {
    AppSupportingRuntimeDependencies(
      application = application,
      database = database,
      databaseConnection = databaseConnection,
      dataChanges = dataChanges,
      persistenceChanges = persistenceChanges,
      httpClient = httpClient,
      localTextInference = aiCoreRuntime.textInference,
      cloudTextInference = aiCoreRuntime.cloudTextInference,
    )
  }

  private val healthRuntime: AppHealthRuntimeDependencies by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    AppHealthRuntimeDependencies(application)
  }

  private val knowledgeTaskRuntime: AppKnowledgeTaskRuntimeDependencies by lazy(
    LazyThreadSafetyMode.SYNCHRONIZED,
  ) {
    AppKnowledgeTaskRuntimeDependencies(application)
  }

  private val libraryRuntimeDependencies: AppLibraryRuntimeDependencies by lazy(
    LazyThreadSafetyMode.SYNCHRONIZED,
  ) {
    AppLibraryRuntimeDependencies(
      application = application,
      database = databaseConnection,
      httpClient = httpClient,
      textInferenceProvider = { aiCoreRuntime.textInference },
      structuredTextInferenceProvider = { aiCoreRuntime.structuredTextInference },
      resumedActivityProvider = resumedActivityProvider,
    )
  }

  private val videoRuntimeDependencies: AppVideoRuntimeDependencies by lazy(
    LazyThreadSafetyMode.SYNCHRONIZED,
  ) {
    AppVideoRuntimeDependencies(
      application = application,
      database = databaseConnection,
      httpClient = httpClient,
      smbMediaFileAccess = libraryRuntime.smbMediaFileAccess,
      smbConnectionProfileRepository = libraryRuntime.smbConnectionProfileRepository,
      resumedActivityProvider = resumedActivityProvider,
    )
  }

  private val knowledgeRuntime: AppKnowledgeRuntimeDependencies by lazy(
    LazyThreadSafetyMode.SYNCHRONIZED,
  ) {
    AppKnowledgeRuntimeDependencies(
      database = databaseConnection,
      dataChanges = dataChanges,
      bookmarks = contentRuntime.bookmarkRepository,
      summaries = aiCoreRuntime.summaryRepository,
      localTextInference = aiCoreRuntime.textInference,
      cloudTextInference = aiCoreRuntime.knowledgeCloudTextInference,
      executionSettings = knowledgeTaskRuntime.knowledgeExecutionSettings,
    )
  }

  private val crossFeatureRuntime: AppCrossFeatureRuntimeDependencies by lazy(
    LazyThreadSafetyMode.SYNCHRONIZED,
  ) {
    AppCrossFeatureRuntimeDependencies(
      application = application,
      database = database,
      conversationInference = aiCoreRuntime.conversationInference,
      articleRepository = contentRuntime.articleRepository,
      bookmarkContentQuery = contentRuntime.bookmarkContentQuery,
      bookmarkRepository = contentRuntime.bookmarkRepository,
      feedRepository = contentRuntime.feedRepository,
      rssRecommendationTaskReader = contentRuntime.rssRecommendationRepository,
      rssRecommendationTaskScheduler = contentRuntime.rssRecommendationTaskScheduler,
      summaryRepository = aiCoreRuntime.summaryRepository,
      taskRepository = supportingRuntime.taskRepository,
      libraryRuntime = libraryRuntime,
      knowledgeReader = knowledgeRuntime.knowledgeRepository,
      knowledgeBuildTaskController = knowledgeTaskRuntime.knowledgeBuildTaskController,
      knowledgeExecutionSettings = knowledgeTaskRuntime.knowledgeExecutionSettings,
      podcastTaskReader = podcastRuntime.taskReader,
    )
  }

  private val backgroundRuntime: AppBackgroundRuntime by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    AppBackgroundRuntime(application)
  }

  internal val healthRepository get() = healthRuntime.healthRepository
  internal val healthExportService get() = healthRuntime.exportService
  internal val healthExportWorkerFactory get() = healthRuntime.exportWorkerFactory
  internal val libraryRuntime get() = libraryRuntimeDependencies.runtime
  internal val videoRuntime get() = videoRuntimeDependencies.runtime
  internal val libraryWorkerRuntime get() = libraryRuntime.workerRuntime
  internal val knowledgeBuildScheduler get() = knowledgeTaskRuntime.knowledgeBuildScheduler
  internal val knowledgeBuildRunner get() = knowledgeRuntime.knowledgeBuildRunner
  internal val knowledgePageAiRunner get() = knowledgeRuntime.knowledgePageAiRunner
  internal val knowledgePageAiTaskController get() = knowledgeTaskRuntime.knowledgePageAiTaskController
  internal val knowledgeExecutionSettings get() = knowledgeTaskRuntime.knowledgeExecutionSettings
  internal val textInference get() = aiCoreRuntime.textInference
  internal val cloudTextInference get() = aiCoreRuntime.cloudTextInference
  internal val summaryCloudInference get() = aiCoreRuntime.summaryCloudInference
  internal val summaryExecutionSettings get() = aiCoreRuntime.summaryExecutionSettings
  internal val podcastWorkerFactory get() = podcastRuntime.workerFactory
  internal val workoutAiWorkerFactory get() = supportingRuntime.workoutAiWorkerFactory
  internal val workoutAiSettingsRepository get() = supportingRuntime.workoutAiSettingsRepository
  internal val workoutAiReviewRepository get() = supportingRuntime.workoutAiReviewRepository
  internal val workoutAiTaskController get() = supportingRuntime.workoutAiTaskController

  val audioPlaybackController get() = audioRuntime.playbackController
  val podcastViewModelFactory get() = podcastRuntime.viewModelFactory
  val bookmarkContentQuery get() = contentRuntime.bookmarkContentQuery
  val articleRepository get() = contentRuntime.articleRepository
  val assetRepository get() = supportingRuntime.assetRepository
  val bookmarkRepository get() = contentRuntime.bookmarkRepository
  val bookmarkEnrichmentRepository get() = contentRuntime.bookmarkEnrichmentRepository
  val bookmarkImportRepository get() = contentRuntime.bookmarkImportRepository
  val feedRepository get() = contentRuntime.feedRepository
  internal val rssRecommendationService get() = contentRuntime.rssRecommendationService
  internal val rssRecommendationRepository get() = contentRuntime.rssRecommendationRepository
  internal val rssRecommendationTaskScheduler get() = contentRuntime.rssRecommendationTaskScheduler
  val videoProviderRepository get() = videoRuntime.providerRepository
  val feedImportRepository get() = contentRuntime.feedImportRepository
  val refreshFeedsUseCase get() = contentRuntime.refreshFeedsUseCase
  val rssRefreshPreferences get() = contentRuntime.rssRefreshPreferences
  val saveSharedBookmarkUseCase get() = contentRuntime.saveSharedBookmarkUseCase
  val widgetRepository get() = contentRuntime.widgetRepository
  val widgetRefreshScheduler get() = supportingRuntime.widgetRefreshScheduler
  val modelManager get() = aiCoreRuntime.modelManager
  val aiModelRepository get() = aiCoreRuntime.aiModelRepository
  val chatGptDebugRepository get() = aiCoreRuntime.chatGptDebugRepository
  val chatGptProviderRepository get() = aiCoreRuntime.chatGptProviderRepository
  val summaryPromptSettings get() = aiCoreRuntime.summaryPromptSettings
  val chatRepository get() = supportingRuntime.chatRepository
  val taskRepository get() = supportingRuntime.taskRepository
  val workoutRepository get() = supportingRuntime.workoutRepository
  val workoutHistoryExporter get() = supportingRuntime.workoutHistoryExporter
  val calendarRepository get() = supportingRuntime.calendarRepository
  val lanWebServerController get() = supportingRuntime.lanWebServerController
  val mailAuthorization get() = supportingRuntime.mailAuthorization
  val mailRepository get() = supportingRuntime.mailRepository
  val xViewerCssRepository get() = supportingRuntime.xViewerCssRepository
  val chatGenerator get() = crossFeatureRuntime.chatGenerator
  val backupRepository get() = supportingRuntime.backupRepository
  val summaryRepository get() = aiCoreRuntime.summaryRepository
  val backfillBookmarkAutoEnrichmentUseCase get() = crossFeatureRuntime.backfillBookmarkAutoEnrichmentUseCase
  val reprocessBookmarkAutoEnrichmentUseCase get() = crossFeatureRuntime.reprocessBookmarkAutoEnrichmentUseCase
  val summaryTaskQueueRepository get() = crossFeatureRuntime.summaryTaskQueueRepository
  val knowledgeRepository get() = knowledgeRuntime.knowledgeRepository
  val knowledgeBuilder get() = knowledgeRuntime.knowledgeBuilder
  val aiTaskQueueRepository get() = crossFeatureRuntime.aiTaskQueueRepository
  val smbConnectionProfileRepository get() = libraryRuntime.smbConnectionProfileRepository

  val sharedContentEntryCapability: SharedContentEntryCapability by lazy(
    LazyThreadSafetyMode.SYNCHRONIZED,
  ) {
    SharedContentEntryCapability(
      saveSharedBookmark = contentRuntime.saveSharedBookmarkUseCase,
      addSharedWebBook = libraryRuntime.webLibraryMutator::addWebBook,
      addSharedWebVideo = { url ->
        videoRuntime.repository.addWeb(url)
        Unit
      },
    )
  }

  val lanWebContentGateway: LanWebContentGateway by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    AppLanWebContentGateway(
      articleRepository = contentRuntime.articleRepository,
      bookmarkRepository = contentRuntime.bookmarkRepository,
      feedRepository = contentRuntime.feedRepository,
    )
  }

  fun startBackgroundRuntime() {
    backgroundRuntime.start()
    runCatching { healthExportService.reconcileSchedule() }
    podcastRuntime.restoreSchedules()
  }
}
