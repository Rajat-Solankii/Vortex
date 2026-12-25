package com.rajatsolankii.vortex.features.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.rajatsolankii.vortex.core.ui.nuvio
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import com.rajatsolankii.vortex.features.home.components.HomeModeSwitcher
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import com.rajatsolankii.vortex.features.manga.mangaHomeItems
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rajatsolankii.vortex.core.auth.AuthRepository
import com.rajatsolankii.vortex.core.auth.AuthState
import com.rajatsolankii.vortex.core.network.NetworkCondition
import com.rajatsolankii.vortex.core.network.NetworkStatusRepository
import com.rajatsolankii.vortex.core.ui.LocalNuvioBottomNavigationOverlayPadding
import com.rajatsolankii.vortex.core.ui.LocalVerticalBarPadding
import com.rajatsolankii.vortex.core.ui.nuvioHorizontalScrollBleed
import com.rajatsolankii.vortex.core.ui.ScreenActivityEffect
import com.rajatsolankii.vortex.core.ui.NuvioScreen
import com.rajatsolankii.vortex.core.ui.NuvioNetworkOfflineCard
import com.rajatsolankii.vortex.core.ui.nuvioSafeBottomPadding
import com.rajatsolankii.vortex.core.ui.rememberHeroStretchState
import com.rajatsolankii.vortex.core.ui.rememberPosterCardStyleUiState
import com.rajatsolankii.vortex.core.ui.withDuplicateSafeLazyKeys
import com.rajatsolankii.vortex.core.ui.collectMappedAsState
import com.rajatsolankii.vortex.features.addons.AddonRepository
import com.rajatsolankii.vortex.features.addons.ManagedAddon
import com.rajatsolankii.vortex.features.addons.enabledAddons
import com.rajatsolankii.vortex.features.servers.ServerRepository
import com.rajatsolankii.vortex.features.addons.firstEnabledManifestError
import com.rajatsolankii.vortex.features.cloud.CloudLibraryContentType
import com.rajatsolankii.vortex.features.cloud.CloudLibraryRepository
import com.rajatsolankii.vortex.features.cloud.CloudLibraryUiState
import com.rajatsolankii.vortex.features.cloud.findPlaybackTargetForProgress
import com.rajatsolankii.vortex.features.details.MetaDetails
import com.rajatsolankii.vortex.features.details.MetaDetailsRepository
import com.rajatsolankii.vortex.features.details.MetaVideo
import com.rajatsolankii.vortex.features.details.SeriesPrimaryAction
import com.rajatsolankii.vortex.features.details.seriesPrimaryAction
import com.rajatsolankii.vortex.features.home.components.HomeCatalogRowSection
import com.rajatsolankii.vortex.features.home.components.HomeContinueWatchingSection
import com.rajatsolankii.vortex.features.home.components.HomeEmptyStateCard
import com.rajatsolankii.vortex.features.home.components.HomeHeroReservedSpace
import com.rajatsolankii.vortex.features.home.components.HomeHeroSection
import com.rajatsolankii.vortex.features.home.components.HomeSkeletonHero
import com.rajatsolankii.vortex.features.home.components.HomeSkeletonRow
import com.rajatsolankii.vortex.features.home.components.HomeContinueWatchingSectionBottomPadding
import com.rajatsolankii.vortex.features.home.components.ContinueWatchingLayout
import com.rajatsolankii.vortex.features.tracking.TrackingSettingsRepository
import com.rajatsolankii.vortex.features.tracking.WatchProgressSource
import com.rajatsolankii.vortex.features.watched.WatchedItem
import com.rajatsolankii.vortex.features.watched.WatchedRepository
import com.rajatsolankii.vortex.features.watched.WatchedUiState
import com.rajatsolankii.vortex.features.watched.episodePlaybackId
import com.rajatsolankii.vortex.features.watched.resolveWatchedBadgesBulk
import com.rajatsolankii.vortex.features.watched.watchedItemKey
import com.rajatsolankii.vortex.features.watchprogress.CachedInProgressItem
import com.rajatsolankii.vortex.features.watchprogress.CachedNextUpItem
import com.rajatsolankii.vortex.features.watchprogress.ContinueWatchingClickAction
import com.rajatsolankii.vortex.features.watchprogress.ContinueWatchingEnrichmentCache
import com.rajatsolankii.vortex.features.watchprogress.CurrentDateProvider
import com.rajatsolankii.vortex.features.watchprogress.ContinueWatchingPreferencesRepository
import com.rajatsolankii.vortex.features.watchprogress.ContinueWatchingPreferencesUiState
import com.rajatsolankii.vortex.features.watchprogress.ContinueWatchingItem
import com.rajatsolankii.vortex.features.watchprogress.ContinueWatchingSortMode
import com.rajatsolankii.vortex.features.watchprogress.isMalformedNextUpSeedContentId
import com.rajatsolankii.vortex.features.watchprogress.isSeriesTypeForContinueWatching
import com.rajatsolankii.vortex.features.watchprogress.nextUpDismissKey
import com.rajatsolankii.vortex.features.watchprogress.parseReleaseDateToEpochMs
import com.rajatsolankii.vortex.features.watchprogress.resolvedProgressKey
import com.rajatsolankii.vortex.features.watchprogress.shouldTreatAsInProgressForContinueWatching
import com.rajatsolankii.vortex.features.watchprogress.shouldUseAsCompletedSeedForContinueWatching
import com.rajatsolankii.vortex.features.watchprogress.WatchProgressClock
import com.rajatsolankii.vortex.features.watchprogress.WatchProgressEntry
import com.rajatsolankii.vortex.features.watchprogress.WatchProgressRepository
import com.rajatsolankii.vortex.features.watchprogress.WatchProgressSourceCoordinator
import com.rajatsolankii.vortex.features.watchprogress.buildContinueWatchingEpisodeSubtitle
import com.rajatsolankii.vortex.features.watchprogress.continueWatchingEntries
import com.rajatsolankii.vortex.features.watchprogress.toContinueWatchingItem
import com.rajatsolankii.vortex.features.watchprogress.toUpNextContinueWatchingItem
import com.rajatsolankii.vortex.core.ui.DisintegrationRequest
import com.rajatsolankii.vortex.core.poster.withCustomPosterUrls
import com.rajatsolankii.vortex.features.watching.application.WatchingState
import com.rajatsolankii.vortex.features.watching.domain.WatchingContentRef
import com.rajatsolankii.vortex.features.watching.domain.isReleasedBy
import com.rajatsolankii.vortex.features.collection.CollectionRepository
import com.rajatsolankii.vortex.features.profiles.ProfileRepository
import com.rajatsolankii.vortex.features.home.components.HomeCollectionRowSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import com.rajatsolankii.vortex.features.home.components.continueWatchingHeroViewportReserveHeight
import com.rajatsolankii.vortex.features.home.components.homeSectionHorizontalPaddingForWidth
import com.rajatsolankii.vortex.features.home.components.rememberContinueWatchingLayout
import kotlinx.coroutines.CancellationException
import com.rajatsolankii.vortex.generated.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    animateCollectionGifs: Boolean = true,
    scrollToTopRequests: Flow<Unit> = emptyFlow(),
    onCatalogClick: ((HomeCatalogSection) -> Unit)? = null,
    onPosterClick: ((MetaPreview) -> Unit)? = null,
    onPosterLongClick: ((MetaPreview) -> Unit)? = null,
    onContinueWatchingClick: ((ContinueWatchingItem) -> Unit)? = null,
    onContinueWatchingLongPress: ((ContinueWatchingItem) -> Unit)? = null,
    continueWatchingDisintegrationRequest: DisintegrationRequest<String>? = null,
    onFolderClick: ((collectionId: String, folderId: String) -> Unit)? = null,
    onXperienceHubClick: ((com.rajatsolankii.vortex.features.xperience.XperienceHubCard) -> Unit)? = null,
    onOpenSourcesSettings: (() -> Unit)? = null,
    onFirstCatalogRendered: (() -> Unit)? = null,
    onResumeManga: ((com.rajatsolankii.vortex.features.manga.MangaSavedEntry) -> Unit)? = null,
) {
    LaunchedEffect(Unit) {
        AddonRepository.initialize()
        CollectionRepository.initialize()
        ContinueWatchingPreferencesRepository.ensureLoaded()
        WatchedRepository.ensureLoaded()
        WatchProgressRepository.ensureLoaded()
        val authState = AuthRepository.state.value
        if (authState !is AuthState.Authenticated || authState.isAnonymous) {
            WatchProgressSourceCoordinator.ensureStarted()
        }
    }

    val addonSignals by AddonRepository.uiState.collectMappedAsState { state ->
        state.addons.enabledAddons().toHomeAddonSignals()
    }
    val homeUiState by HomeRepository.uiState.collectAsStateWithLifecycle()
    val xperienceSettings by remember {
        com.rajatsolankii.vortex.features.xperience.XperienceSettings.ensureLoaded()
        com.rajatsolankii.vortex.features.xperience.XperienceSettings.state
    }.collectAsStateWithLifecycle()
    val tmdbSettingsUiState by remember {
        com.rajatsolankii.vortex.features.tmdb.TmdbSettingsRepository.uiState
    }.collectAsStateWithLifecycle()
    val hasPersonalTmdbKey = tmdbSettingsUiState.apiKey.isNotBlank()
    val homeSettingsUiState by remember {
        HomeCatalogSettingsRepository.snapshot()
        HomeCatalogSettingsRepository.uiState
    }.collectAsStateWithLifecycle()
    val homeMode by remember {
        HomeContentModeRepository.ensureLoaded()
        HomeContentModeRepository.mode
    }.collectAsStateWithLifecycle()
    var mangaKind by rememberSaveable { mutableStateOf(com.rajatsolankii.vortex.features.manga.MangaKind.ALL) }
    var mangaGenre by rememberSaveable { mutableStateOf<String?>(null) }
    var mangaRetryNonce by remember { mutableStateOf(0) }
    val mangaEntries by remember {
        com.rajatsolankii.vortex.features.manga.MangaReadingStore.ensureLoaded()
        com.rajatsolankii.vortex.features.manga.MangaReadingStore.entries
    }.collectAsStateWithLifecycle()
    val mangaContinueReading = remember(mangaEntries) {
        mangaEntries.values
            .filter { it.hasProgress && !it.hiddenFromContinue }
            .sortedByDescending { it.updatedAtMs }
    }
    val mangaHomeState = if (homeMode.isManga) {
        androidx.compose.runtime.key(mangaRetryNonce) {
            com.rajatsolankii.vortex.features.manga.rememberMangaHomeState(
                kind = mangaKind,
                selectedGenre = mangaGenre,
            )
        }
    } else {
        null
    }
    val tasteProfile by remember {
        com.rajatsolankii.vortex.features.taste.TasteRepository.ensureLoaded()
        com.rajatsolankii.vortex.features.taste.TasteRepository.taste
    }.collectAsStateWithLifecycle()
    // Pre-warm multi-recommendation shelves off the main thread so rows exist before the user scrolls to them.
    var recommendationShelves by remember(homeMode, tasteProfile.picksSignature) {
        mutableStateOf(
            if (homeMode.isManga) emptyList()
            else HomeRecommendationCache.peek(homeMode, tasteProfile).orEmpty(),
        )
    }
    LaunchedEffect(homeMode, tasteProfile.picksSignature) {
        if (homeMode.isManga) return@LaunchedEffect
        val cached = HomeRecommendationCache.peek(homeMode, tasteProfile)
        if (cached != null) {
            recommendationShelves = cached
            return@LaunchedEffect
        }
        recommendationShelves = runCatching {
            HomeRecommendationCache.shelves(homeMode, tasteProfile)
        }.getOrDefault(emptyList())
    }
    val homeModeScope = rememberCoroutineScope()
    val homeListState = rememberLazyListState()
    val continueWatchingListState = rememberLazyListState()
    val upcomingListState = rememberLazyListState()
    ScreenActivityEffect(homeListState, continueWatchingListState, upcomingListState) { active ->
        if (!active) {
            homeListState.stopScroll(MutatePriority.PreventUserInput)
            continueWatchingListState.stopScroll(MutatePriority.PreventUserInput)
            upcomingListState.stopScroll(MutatePriority.PreventUserInput)
        }
    }
    val collections by CollectionRepository.collections.collectAsStateWithLifecycle()
    val continueWatchingPreferences by ContinueWatchingPreferencesRepository.uiState.collectAsStateWithLifecycle()
    val watchedUiState by WatchedRepository.uiState.collectAsStateWithLifecycle()
    val fullyWatchedSeriesKeys by WatchedRepository.fullyWatchedSeriesKeys.collectAsStateWithLifecycle()
    val watchProgressUiState by WatchProgressRepository.uiState.collectAsStateWithLifecycle()
    val effectiveWatchProgressSource = watchProgressUiState.source
    val cloudLibraryUiState by CloudLibraryRepository.uiState.collectAsStateWithLifecycle()
    val networkStatusUiState by NetworkStatusRepository.uiState.collectAsStateWithLifecycle()
    val trackingSettingsUiState by remember {
        TrackingSettingsRepository.uiState
    }.collectAsStateWithLifecycle()
    var observedOfflineState by remember { mutableStateOf(false) }

    ScreenActivityEffect(scrollToTopRequests) { active ->
        if (!active) return@ScreenActivityEffect
        scrollToTopRequests.collect {
            homeListState.animateScrollToItem(0)
        }
    }

    ScreenActivityEffect(networkStatusUiState.condition) { active ->
        if (!active) return@ScreenActivityEffect
        when (networkStatusUiState.condition) {
            NetworkCondition.NoInternet,
            NetworkCondition.ServersUnreachable,
            -> {
                observedOfflineState = true
            }

            NetworkCondition.Online -> {
                if (observedOfflineState) {
                    observedOfflineState = false
                    HomeRepository.refresh(AddonRepository.uiState.value.addons.enabledAddons(), force = false)
                }
            }

            NetworkCondition.Unknown,
            NetworkCondition.Checking,
            -> Unit
        }
    }

    val progressProviderOwnsCompletedHistory = remember(effectiveWatchProgressSource) {
        WatchProgressRepository.activeProviderOwnsCompletedHistoryProjection()
    }
    val continueWatchingCutoffEpochMs = remember(effectiveWatchProgressSource) {
        WatchProgressRepository.activeProviderContinueWatchingCutoffEpochMs(
            daysCap = 0,
            nowEpochMs = WatchProgressClock.nowEpochMs(),
        )
    }

    val nextUpWatchedItems = remember(watchedUiState.items, progressProviderOwnsCompletedHistory) {
        if (progressProviderOwnsCompletedHistory) emptyList() else watchedUiState.items
    }

    val effectiveWatchProgressEntries = remember(
        watchProgressUiState.entries,
        watchProgressUiState.hiddenContentIds,
        continueWatchingCutoffEpochMs,
    ) {
        val droppedShows = HashMap<String, Boolean>()
        val visibleProviderEntries = watchProgressUiState.entries.filterNot { entry ->
            entry.parentMetaId in watchProgressUiState.hiddenContentIds ||
                droppedShows.getOrPut(entry.parentMetaId) {
                    WatchProgressRepository.isDroppedShow(entry.parentMetaId)
                }
        }
        filterEntriesForContinueWatchingWindow(
            entries = visibleProviderEntries,
            cutoffEpochMs = continueWatchingCutoffEpochMs,
        )
    }

    val allNextUpSeedCandidates = remember(
        watchProgressUiState.entries,
        watchProgressUiState.hiddenContentIds,
        nextUpWatchedItems,
        progressProviderOwnsCompletedHistory,
        continueWatchingPreferences.upNextFromFurthestEpisode,
    ) {
        buildHomeNextUpSeedCandidates(
            progressEntries = watchProgressUiState.entries,
            watchedItems = nextUpWatchedItems,
            providerOwnsCompletedHistory = progressProviderOwnsCompletedHistory,
            preferFurthestEpisode = continueWatchingPreferences.upNextFromFurthestEpisode,
            nowEpochMs = WatchProgressClock.nowEpochMs(),
            shouldUseProgressSeed = WatchProgressRepository::shouldUseAsNextUpSeed,
            isContentHidden = { contentId ->
                contentId in watchProgressUiState.hiddenContentIds ||
                    WatchProgressRepository.isDroppedShow(contentId)
            },
        )
    }

    val recentNextUpSeedCandidates = remember(
        allNextUpSeedCandidates,
        continueWatchingCutoffEpochMs,
    ) {
        filterHomeNextUpCandidatesForContinueWatchingWindow(
            candidates = allNextUpSeedCandidates,
            cutoffEpochMs = continueWatchingCutoffEpochMs,
        )
    }

    val activeNextUpSeedContentIds = remember(allNextUpSeedCandidates) {
        allNextUpSeedCandidates.mapTo(mutableSetOf()) { candidate -> candidate.content.id }
    }

    val currentNextUpSeedByContentId = remember(allNextUpSeedCandidates) {
        allNextUpSeedCandidates.associate { candidate ->
            candidate.content.id to (candidate.seasonNumber to candidate.episodeNumber)
        }.toMap()
    }

    val visibleContinueWatchingEntries = remember(effectiveWatchProgressEntries) {
        effectiveWatchProgressEntries.continueWatchingEntries(limit = HomeContinueWatchingMaxRecentProgressItems)
    }

    val watchProgressSeedKey = remember(watchProgressUiState.entries) {
        watchProgressUiState.entries.map { entry ->
            Triple(entry.parentMetaId, entry.seasonNumber, entry.episodeNumber)
        }
    }

    ScreenActivityEffect(visibleContinueWatchingEntries) { active ->
        if (!active) return@ScreenActivityEffect
        if (visibleContinueWatchingEntries.any(WatchProgressEntry::isCloudLibraryProgressEntry)) {
            CloudLibraryRepository.ensureLoaded()
        }
    }

    val latestCompletedAtBySeries = remember(allNextUpSeedCandidates) {
        allNextUpSeedCandidates
            .groupBy { candidate -> candidate.content.id }
            .mapValues { (_, candidates) -> candidates.maxOfOrNull { candidate -> candidate.markedAtEpochMs } ?: Long.MIN_VALUE }
    }

    val nextUpSuppressedSeriesIds = remember(visibleContinueWatchingEntries, latestCompletedAtBySeries) {
        visibleContinueWatchingEntries
            .asSequence()
            .filter { entry -> entry.parentMetaType.isSeriesTypeForContinueWatching() }
            .filter { entry ->
                shouldTreatAsActiveInProgressForNextUpSuppression(
                    progress = entry,
                    latestCompletedAt = latestCompletedAtBySeries[entry.parentMetaId],
                )
            }
            .map { entry -> entry.parentMetaId }
            .filter(String::isNotBlank)
            .toSet()
    }

    val completedSeriesCandidates = remember(recentNextUpSeedCandidates, nextUpSuppressedSeriesIds) {
        recentNextUpSeedCandidates.filter { candidate ->
            candidate.content.id !in nextUpSuppressedSeriesIds
        }
    }
    val profileState by ProfileRepository.state.collectAsStateWithLifecycle()
    val activeProfileId = profileState.activeProfile?.profileIndex ?: 1
    LaunchedEffect(activeProfileId) {
        com.rajatsolankii.vortex.features.xperience.XperienceSettings.ensureLoaded()
    }
    val cwCacheGeneration by ContinueWatchingEnrichmentCache.generation.collectAsStateWithLifecycle()
    var hasUserScrolledContinueWatching by remember(activeProfileId) { mutableStateOf(false) }
    var hasUserScrolledUpcoming by remember(activeProfileId) { mutableStateOf(false) }

    LaunchedEffect(activeProfileId, continueWatchingListState) {
        snapshotFlow { continueWatchingListState.isScrollInProgress }.collect { isScrolling ->
            if (isScrolling) hasUserScrolledContinueWatching = true
        }
    }

    LaunchedEffect(activeProfileId, upcomingListState) {
        snapshotFlow { upcomingListState.isScrollInProgress }.collect { isScrolling ->
            if (isScrolling) hasUserScrolledUpcoming = true
        }
    }

    var nextUpItemsBySeries by remember(activeProfileId, effectiveWatchProgressSource) {
        mutableStateOf<Map<String, Pair<Long, ContinueWatchingItem>>>(emptyMap())
    }
    var processedNextUpContentIds by remember(activeProfileId, effectiveWatchProgressSource) {
        mutableStateOf<Set<String>>(emptySet())
    }

    LaunchedEffect(activeProfileId, effectiveWatchProgressSource, cwCacheGeneration) {
        nextUpItemsBySeries = emptyMap()
        processedNextUpContentIds = emptySet()
    }

    var cachedSnapshots by remember(activeProfileId, effectiveWatchProgressSource, cwCacheGeneration) {
        mutableStateOf(
            ContinueWatchingEnrichmentCache.getSnapshots(
                profileId = activeProfileId,
                source = effectiveWatchProgressSource,
            ),
        )
    }
    var cachedProjectionGeneration by remember(activeProfileId, effectiveWatchProgressSource, cwCacheGeneration) {
        mutableStateOf(0)
    }
    ScreenActivityEffect(activeProfileId, effectiveWatchProgressSource, cwCacheGeneration) { active ->
        if (!active) return@ScreenActivityEffect
        cachedSnapshots = ContinueWatchingEnrichmentCache.getSnapshots(
            profileId = activeProfileId,
            source = effectiveWatchProgressSource,
        )
        cachedProjectionGeneration += 1
    }
    val cachedNextUpReleases = remember(cachedSnapshots.first) {
        cachedSnapshots.first.map(::CachedNextUpRelease)
    }
    val shouldValidateMissingNextUpSeeds = remember(
        watchProgressUiState.hasLoadedRemoteProgress,
        watchedUiState.isLoaded,
        watchedUiState.hasLoadedRemoteItems,
        progressProviderOwnsCompletedHistory,
    ) {
        isHomeNextUpSeedSourceLoaded(
            providerOwnsCompletedHistory = progressProviderOwnsCompletedHistory,
            hasLoadedRemoteProgress = watchProgressUiState.hasLoadedRemoteProgress,
            hasLoadedWatchedItems = watchedUiState.isLoaded,
            hasLoadedRemoteWatchedItems = watchedUiState.hasLoadedRemoteItems,
        )
    }
    val cachedNextUpItems = remember(
        cachedNextUpReleases,
        cachedProjectionGeneration,
        continueWatchingPreferences.dismissedNextUpKeys,
        activeNextUpSeedContentIds,
        currentNextUpSeedByContentId,
        progressProviderOwnsCompletedHistory,
        watchProgressUiState.hasLoadedRemoteProgress,
        shouldValidateMissingNextUpSeeds,
        processedNextUpContentIds,
        nextUpItemsBySeries,
        continueWatchingPreferences.showUnairedNextUp,
        watchedUiState.isLoaded,
        watchProgressUiState.hiddenContentIds,
    ) {
        val nowEpochMs = WatchProgressClock.nowEpochMs()
        cachedNextUpReleases.mapNotNull { cachedRelease ->
            val cached = cachedRelease.item
            if (
                shouldValidateMissingNextUpSeeds &&
                cached.contentId !in activeNextUpSeedContentIds
            ) {
                return@mapNotNull null
            }
            val currentSeed = currentNextUpSeedByContentId[cached.contentId]
            if (currentSeed != null) {
                val (currentSeason, currentEpisode) = currentSeed
                if (
                    hasHomeNextUpSeedChangedFromCache(
                        currentSeason = currentSeason,
                        currentEpisode = currentEpisode,
                        cachedSeason = cached.seedSeason,
                        cachedEpisode = cached.seedEpisode,
                    )
                ) {
                    return@mapNotNull null
                }
            }
            if (
                progressProviderOwnsCompletedHistory &&
                watchProgressUiState.hasLoadedRemoteProgress &&
                cached.contentId in processedNextUpContentIds &&
                cached.contentId !in nextUpItemsBySeries.keys
            ) {
                return@mapNotNull null
            }
            if (nextUpDismissKey(cached.contentId, cached.seedSeason, cached.seedEpisode) in continueWatchingPreferences.dismissedNextUpKeys) {
                return@mapNotNull null
            }
            val releaseEpochMs = cachedRelease.epochMs()
            if (
                !cachedNextUpHasAired(cached, nowEpochMs, releaseEpochMs) &&
                !continueWatchingPreferences.showUnairedNextUp
            ) {
                return@mapNotNull null
            }
            if (
                cached.contentId in watchProgressUiState.hiddenContentIds ||
                WatchProgressRepository.isDroppedShow(cached.contentId)
            ) {
                return@mapNotNull null
            }
            val item = cached.toContinueWatchingItem(releaseEpochMs, nowEpochMs)
            val sortTimestamp = if (item.isReleaseAlert) {
                releaseEpochMs ?: cached.lastWatched
            } else {
                cached.lastWatched
            }
            cached.contentId to (sortTimestamp to item)
        }.toMap()
    }
    val cachedInProgressItems = remember(
        cachedSnapshots.second,
        effectiveWatchProgressSource,
        watchProgressUiState.hiddenContentIds,
    ) {
        cachedSnapshots.second.mapNotNull { cached ->
            if (
                cached.contentId in watchProgressUiState.hiddenContentIds ||
                WatchProgressRepository.isDroppedShow(cached.contentId)
            ) {
                return@mapNotNull null
            }
            cached.resolvedProgressKey() to cached.toContinueWatchingItem()
        }.toMap()
    }

    val effectivNextUpItems = remember(
        nextUpItemsBySeries,
        cachedNextUpItems,
        continueWatchingPreferences.dismissedNextUpKeys,
        activeNextUpSeedContentIds,
        currentNextUpSeedByContentId,
        shouldValidateMissingNextUpSeeds,
        processedNextUpContentIds,
    ) {
        val liveNextUpItems = filterNextUpItemsByCurrentSeeds(
            nextUpItemsBySeries = nextUpItemsBySeries,
            activeSeedContentIds = activeNextUpSeedContentIds,
            currentSeedByContentId = currentNextUpSeedByContentId,
            shouldDropItemsWithoutActiveSeed = shouldValidateMissingNextUpSeeds,
        ).filterValues { (_, item) ->
            nextUpDismissKey(
                item.parentMetaId,
                item.nextUpSeedSeasonNumber,
                item.nextUpSeedEpisodeNumber,
            ) !in continueWatchingPreferences.dismissedNextUpKeys
        }
        mergeHomeNextUpItemsWithCache(
            resolvedItems = liveNextUpItems,
            cachedItems = cachedNextUpItems,
            conclusivelyProcessedContentIds = processedNextUpContentIds,
        )
    }

    val cwPosterPattern by remember {
        val repo = com.rajatsolankii.vortex.core.poster.CustomPosterUrlRepository
        repo.ensureLoaded()
        kotlinx.coroutines.flow.combine(repo.pattern, repo.enabledScreens) { pattern, screens ->
            if (com.rajatsolankii.vortex.core.poster.CustomPosterScreen.CONTINUE_WATCHING in screens) pattern else ""
        }
    }.collectAsStateWithLifecycle(initialValue = com.rajatsolankii.vortex.core.poster.CustomPosterUrlRepository.patternForScreen(com.rajatsolankii.vortex.core.poster.CustomPosterScreen.CONTINUE_WATCHING))

    val allContinueWatchingItems = remember(
        visibleContinueWatchingEntries,
        cachedInProgressItems,
        effectivNextUpItems,
        nextUpSuppressedSeriesIds,
        continueWatchingPreferences.sortMode,
        cloudLibraryUiState,
        cwPosterPattern,
    ) {
        buildHomeContinueWatchingItems(
            visibleEntries = visibleContinueWatchingEntries,
            cachedInProgressByProgressKey = cachedInProgressItems,
            nextUpItemsBySeries = effectivNextUpItems,
            nextUpSuppressedSeriesIds = nextUpSuppressedSeriesIds,
            sortMode = continueWatchingPreferences.sortMode,
            todayIsoDate = CurrentDateProvider.todayIsoDate(),
            cloudLibraryUiState = cloudLibraryUiState,
        ).let { items ->
            items.withCustomPosterUrls(cwPosterPattern)
        }
    }
    val shuffleCandidates = remember(completedSeriesCandidates, continueWatchingPreferences.dismissedNextUpKeys) {
        completedSeriesCandidates.filter { candidate ->
            nextUpDismissKey(candidate.content.id, candidate.seasonNumber, candidate.episodeNumber) !in
                continueWatchingPreferences.dismissedNextUpKeys
        }
    }
    val rawShuffledContinueWatchingItems = rememberShuffleHomeItems(
        activeProfileId, allContinueWatchingItems, shuffleCandidates,
        watchProgressUiState.entries, watchedUiState.watchedKeys, visibleContinueWatchingEntries,
    )
    val shuffledContinueWatchingItems = remember(rawShuffledContinueWatchingItems, cwPosterPattern) {
        rawShuffledContinueWatchingItems.withCustomPosterUrls(cwPosterPattern)
    }
    val (continueWatchingItems, upcomingItems) = remember(
        shuffledContinueWatchingItems,
        continueWatchingPreferences.sortMode,
        homeMode,
    ) {
        // Continue Watching follows the Movies / Series / Anime switch like the rest of Home.
        val modeItems = shuffledContinueWatchingItems.filter { item ->
            val isAnime = com.rajatsolankii.vortex.features.vortex.VortexAnimeBackend.isAnilistId(item.parentMetaId)
            val isSeries = item.parentMetaType.equals("series", true) || item.parentMetaType.equals("tv", true)
            when (homeMode) {
                HomeContentMode.Anime -> isAnime
                HomeContentMode.Series -> !isAnime && isSeries
                HomeContentMode.Movies -> !isAnime && !isSeries
                HomeContentMode.Manga -> false
            }
        }
        splitUpcomingItems(
            items = modeItems,
            mode = continueWatchingPreferences.sortMode,
        )
    }
    val hasContinueWatchingRows = continueWatchingItems.isNotEmpty() || upcomingItems.isNotEmpty()

    ScreenActivityEffect(activeProfileId, continueWatchingItems.isNotEmpty(), hasUserScrolledContinueWatching) { active ->
        if (!active) return@ScreenActivityEffect
        if (!hasUserScrolledContinueWatching && continueWatchingItems.isNotEmpty()) {
            snapshotFlow {
                continueWatchingListState.firstVisibleItemIndex to
                    continueWatchingListState.firstVisibleItemScrollOffset
            }.collect { (index, offset) ->
                if (
                    !hasUserScrolledContinueWatching &&
                    !continueWatchingListState.isScrollInProgress &&
                    (index != 0 || offset != 0)
                ) {
                    continueWatchingListState.scrollToItem(0)
                }
            }
        }
    }
    ScreenActivityEffect(activeProfileId, upcomingItems.isNotEmpty(), hasUserScrolledUpcoming) { active ->
        if (!active) return@ScreenActivityEffect
        if (!hasUserScrolledUpcoming && upcomingItems.isNotEmpty()) {
            snapshotFlow {
                upcomingListState.firstVisibleItemIndex to
                    upcomingListState.firstVisibleItemScrollOffset
            }.collect { (index, offset) ->
                if (
                    !hasUserScrolledUpcoming &&
                    !upcomingListState.isScrollInProgress &&
                    (index != 0 || offset != 0)
                ) {
                    upcomingListState.scrollToItem(0)
                }
            }
        }
    }
    val metaProviderKey = addonSignals.metaProviderKey
    val metaProviderReadinessKey = addonSignals.metaProviderReadinessKey
    var nextUpResolutionRetryAttempt by remember(
        activeProfileId,
        effectiveWatchProgressSource,
        completedSeriesCandidates,
        metaProviderKey,
        metaProviderReadinessKey,
        networkStatusUiState.condition,
        continueWatchingPreferences.showUnairedNextUp,
        continueWatchingPreferences.upNextFromFurthestEpisode,
        continueWatchingPreferences.dismissedNextUpKeys,
        cwCacheGeneration,
    ) {
        mutableStateOf(0)
    }

    ScreenActivityEffect(activeProfileId, collections) { active ->
        if (!active) return@ScreenActivityEffect
        HomeCatalogSettingsRepository.syncCollections(collections)
    }

    val preparedProjectionGeneration = cachedProjectionGeneration
    ScreenActivityEffect(
        preparedProjectionGeneration,
        completedSeriesCandidates,
        metaProviderKey,
        metaProviderReadinessKey,
        networkStatusUiState.condition,
        nextUpResolutionRetryAttempt,
        continueWatchingPreferences.showUnairedNextUp,
        continueWatchingPreferences.upNextFromFurthestEpisode,
        continueWatchingPreferences.dismissedNextUpKeys,
        watchProgressSeedKey,
        visibleContinueWatchingEntries,
        nextUpWatchedItems,
        watchedUiState.isLoaded,
        watchedUiState.hasLoadedRemoteItems,
        watchProgressUiState.hasLoadedRemoteProgress,
        activeProfileId,
        effectiveWatchProgressSource,
        cwCacheGeneration,
    ) { active ->
        if (!active || preparedProjectionGeneration != cachedProjectionGeneration) return@ScreenActivityEffect
        if (
            !isHomeNextUpSeedSourceLoaded(
                providerOwnsCompletedHistory = progressProviderOwnsCompletedHistory,
                hasLoadedRemoteProgress = watchProgressUiState.hasLoadedRemoteProgress,
                hasLoadedWatchedItems = watchedUiState.isLoaded,
                hasLoadedRemoteWatchedItems = watchedUiState.hasLoadedRemoteItems,
            )
        ) {
            return@ScreenActivityEffect
        }

        if (completedSeriesCandidates.isEmpty()) {
            nextUpItemsBySeries = emptyMap()
            processedNextUpContentIds = emptySet()
            saveContinueWatchingSnapshots(
                profileId = activeProfileId,
                source = effectiveWatchProgressSource,
                cacheGeneration = cwCacheGeneration,
                nextUpItemsBySeries = emptyMap(),
                visibleContinueWatchingEntries = visibleContinueWatchingEntries,
                todayIsoDate = CurrentDateProvider.todayIsoDate(),
                seedLastWatchedMap = emptyMap(),
            )
            return@ScreenActivityEffect
        }

        withContext(Dispatchers.Default) {
            val cachedResolvedNextUpItems = completedSeriesCandidates.mapNotNull { candidate ->
                val cached = cachedNextUpItems[candidate.content.id] ?: return@mapNotNull null
                val item = cached.second
                if (
                    item.nextUpSeedSeasonNumber != candidate.seasonNumber ||
                    item.nextUpSeedEpisodeNumber != candidate.episodeNumber
                ) {
                    return@mapNotNull null
                }
                if (!hasUsableHomeNextUpMetadata(item)) {
                    return@mapNotNull null
                }
                candidate.content.id to cached
            }.toMap()
            val candidatesToResolve = completedSeriesCandidates.filter { candidate ->
                candidate.content.id !in cachedResolvedNextUpItems
            }
            val resolutionPlan = planHomeNextUpResolutionCandidates(candidatesToResolve)
            val resolutionCandidates = resolutionPlan.initialCandidates
            val deferredResolutionCandidates = resolutionPlan.deferredCandidates
            val seedLastWatchedMap = completedSeriesCandidates.associate { it.content.id to it.markedAtEpochMs }
            if (candidatesToResolve.isEmpty()) {
                val cachedResults = mergeHomeNextUpItemsWithCache(
                    resolvedItems = cachedResolvedNextUpItems,
                    cachedItems = cachedNextUpItems,
                    conclusivelyProcessedContentIds = cachedResolvedNextUpItems.keys,
                )
                withContext(Dispatchers.Main) {
                    nextUpItemsBySeries = cachedResults
                    processedNextUpContentIds = cachedResolvedNextUpItems.keys
                }
                saveContinueWatchingSnapshots(
                    profileId = activeProfileId,
                    source = effectiveWatchProgressSource,
                    cacheGeneration = cwCacheGeneration,
                    nextUpItemsBySeries = cachedResults,
                    visibleContinueWatchingEntries = visibleContinueWatchingEntries,
                    todayIsoDate = CurrentDateProvider.todayIsoDate(),
                    seedLastWatchedMap = seedLastWatchedMap,
                )
                return@withContext
            }

            val todayIsoDate = CurrentDateProvider.todayIsoDate()
            val semaphore = Semaphore(NEXT_UP_RESOLUTION_CONCURRENCY)
            val freshResults = mutableMapOf<String, Pair<Long, ContinueWatchingItem>>()
            val processedFreshContentIds = mutableSetOf<String>()

            suspend fun resolveCandidatesStreaming(
                candidates: List<CompletedSeriesCandidate>,
            ) {
                if (candidates.isEmpty()) return

                val results = Channel<HomeNextUpCandidateResolution>(Channel.UNLIMITED)
                candidates.forEach { completedEntry ->
                    launch {
                        val attempt = try {
                            semaphore.withPermit {
                                resolveHomeNextUpCandidate(
                                    completedEntry = completedEntry,
                                    watchProgressEntries = watchProgressUiState.entries,
                                    watchedItems = nextUpWatchedItems,
                                    cachedFallbackItem = cachedNextUpItems[completedEntry.content.id]?.second,
                                    todayIsoDate = todayIsoDate,
                                    preferFurthestEpisode = continueWatchingPreferences.upNextFromFurthestEpisode,
                                    showUnairedNextUp = continueWatchingPreferences.showUnairedNextUp,
                                    dismissedNextUpKeys = continueWatchingPreferences.dismissedNextUpKeys,
                                    providerOwnsCompletedHistory = progressProviderOwnsCompletedHistory,
                                )
                            }
                        } catch (error: Throwable) {
                            if (error is CancellationException) throw error
                            HomeNextUpResolutionAttempt.transientFailure()
                        }
                        results.send(
                            HomeNextUpCandidateResolution(
                                candidate = completedEntry,
                                attempt = attempt,
                            ),
                        )
                    }
                }

                var remaining = candidates.size
                var lastPublish = TimeSource.Monotonic.markNow()
                while (remaining > 0) {
                    var shouldPublish = false
                    var resolution: HomeNextUpCandidateResolution? = results.receive()
                    while (resolution != null) {
                        remaining -= 1
                        if (resolution.attempt.isConclusive) {
                            processedFreshContentIds += resolution.candidate.content.id
                            shouldPublish = true
                        }
                        resolution.attempt.resolved?.let { (contentId, item) ->
                            if (cachedResolvedNextUpItems.size + freshResults.size < HomeContinueWatchingMaxRecentProgressItems) {
                                val previous = freshResults.put(contentId, item)
                                if (previous != item) shouldPublish = true
                            }
                        }
                        resolution = if (remaining == 0) {
                            null
                        } else {
                            results.tryReceive().getOrNull()
                                ?: withTimeoutOrNull(NEXT_UP_PUBLISH_INTERVAL - lastPublish.elapsedNow()) {
                                    results.receive()
                                }
                        }
                    }

                    if (shouldPublish) {
                        lastPublish = TimeSource.Monotonic.markNow()
                        val resolvedResults = cachedResolvedNextUpItems + freshResults
                        val conclusiveContentIds = cachedResolvedNextUpItems.keys + processedFreshContentIds
                        val progressiveResults = mergeHomeNextUpItemsWithCache(
                            resolvedItems = resolvedResults,
                            cachedItems = cachedNextUpItems,
                            conclusivelyProcessedContentIds = conclusiveContentIds,
                        )
                        withContext(Dispatchers.Main) {
                            nextUpItemsBySeries = progressiveResults
                            processedNextUpContentIds = conclusiveContentIds
                        }
                        saveContinueWatchingSnapshots(
                            profileId = activeProfileId,
                            source = effectiveWatchProgressSource,
                            cacheGeneration = cwCacheGeneration,
                            nextUpItemsBySeries = progressiveResults,
                            visibleContinueWatchingEntries = visibleContinueWatchingEntries,
                            todayIsoDate = todayIsoDate,
                            seedLastWatchedMap = seedLastWatchedMap,
                        )
                    }
                    yield()
                }
                results.close()
            }

            resolveCandidatesStreaming(candidates = resolutionCandidates)

            val resolvedResults = cachedResolvedNextUpItems + freshResults
            val conclusiveContentIds = cachedResolvedNextUpItems.keys + processedFreshContentIds
            val results = mergeHomeNextUpItemsWithCache(
                resolvedItems = resolvedResults,
                cachedItems = cachedNextUpItems,
                conclusivelyProcessedContentIds = conclusiveContentIds,
            )
            withContext(Dispatchers.Main) {
                nextUpItemsBySeries = results
                processedNextUpContentIds = conclusiveContentIds
            }

            saveContinueWatchingSnapshots(
                profileId = activeProfileId,
                source = effectiveWatchProgressSource,
                cacheGeneration = cwCacheGeneration,
                nextUpItemsBySeries = results,
                visibleContinueWatchingEntries = visibleContinueWatchingEntries,
                todayIsoDate = todayIsoDate,
                seedLastWatchedMap = seedLastWatchedMap,
            )

            if (deferredResolutionCandidates.isNotEmpty()) {
                resolveCandidatesStreaming(
                    candidates = deferredResolutionCandidates,
                )

                val deferredResolvedResults = cachedResolvedNextUpItems + freshResults
                val deferredConclusiveContentIds = cachedResolvedNextUpItems.keys + processedFreshContentIds
                val deferredResults = mergeHomeNextUpItemsWithCache(
                    resolvedItems = deferredResolvedResults,
                    cachedItems = cachedNextUpItems,
                    conclusivelyProcessedContentIds = deferredConclusiveContentIds,
                )
                withContext(Dispatchers.Main) {
                    nextUpItemsBySeries = deferredResults
                    processedNextUpContentIds = deferredConclusiveContentIds
                }
                saveContinueWatchingSnapshots(
                    profileId = activeProfileId,
                    source = effectiveWatchProgressSource,
                    cacheGeneration = cwCacheGeneration,
                    nextUpItemsBySeries = deferredResults,
                    visibleContinueWatchingEntries = visibleContinueWatchingEntries,
                    todayIsoDate = todayIsoDate,
                    seedLastWatchedMap = seedLastWatchedMap,
                )
            }

            val transientContentIds = candidatesToResolve
                .asSequence()
                .map { candidate -> candidate.content.id }
                .filterNot { contentId -> contentId in processedFreshContentIds }
                .toList()
            if (
                transientContentIds.isNotEmpty() &&
                nextUpResolutionRetryAttempt < MAX_NEXT_UP_RESOLUTION_RETRIES &&
                networkStatusUiState.condition == NetworkCondition.Online
            ) {
                val retryDelayMs = NEXT_UP_RESOLUTION_RETRY_BASE_DELAY_MS *
                    (1L shl nextUpResolutionRetryAttempt)
                delay(retryDelayMs)
                withContext(Dispatchers.Main) {
                    nextUpResolutionRetryAttempt += 1
                }
            }
        }
    }

    val hasActiveAddons = addonSignals.hasActiveAddons
    val serversUiState by remember {
        ServerRepository.ensureLoaded()
        ServerRepository.uiState
    }.collectAsStateWithLifecycle()
    val hasServerLibraries = serversUiState.enabledConnections.any { it.selectedLibraries.isNotEmpty() }
    val addonManifestsLoading = addonSignals.manifestsLoading
    val addonManifestErrorMessage = addonSignals.manifestErrorMessage
    val isResolvingHeroSources = addonManifestsLoading || homeUiState.isLoading
    var firstCatalogReported by remember { mutableStateOf(false) }

    LaunchedEffect(homeUiState.sections.firstOrNull()?.key, homeUiState.heroItems.isNotEmpty(), onFirstCatalogRendered) {
        if (firstCatalogReported || (homeUiState.sections.isEmpty() && homeUiState.heroItems.isEmpty())) {
            return@LaunchedEffect
        }
        firstCatalogReported = true
        onFirstCatalogRendered?.invoke()
    }

    val visibleCollections = remember(collections) {
        collections.filter { it.folders.isNotEmpty() }
    }
    val collectionsMap = remember(visibleCollections) {
        visibleCollections.associateBy { "collection_${it.id}" }
    }
    val sectionsMap = remember(homeUiState.sections) {
        homeUiState.sections.associateBy(HomeCatalogSection::key)
    }
    val enabledHomeItems = remember(homeSettingsUiState.items, homeMode) {
        homeSettingsUiState.items.filter { item ->
            if (!item.enabled) return@filter false
            val itemMode = if (item.isCollection) null else homeModeForCatalogKey(item.key)
            if (itemMode == null) !homeMode.isAnime else itemMode == homeMode
        }
    }
    val modeHasTastePicks = remember(tasteProfile, homeMode) {
        tasteProfile.picksOf(homeMode.catalogType).isNotEmpty()
    }
    val tasteAnimeGenres = remember(tasteProfile) {
        com.rajatsolankii.vortex.features.taste.TasteAnime.topGenresFromPicks(
            tasteProfile.picksOf("anime"),
            limit = 3,
        )
    }
    val liveCurrentHeroItems by androidx.compose.runtime.produceState<List<MetaPreview>>(
        initialValue = emptyList(),
        homeMode,
        tmdbSettingsUiState.apiKey,
    ) {
        if (homeMode.isAnime || homeMode.isManga || !com.rajatsolankii.vortex.features.tmdb.DirectTmdbApi.hasPersonalKey()) {
            value = emptyList()
            return@produceState
        }
        value = runCatching {
            if (homeMode == HomeContentMode.Series) {
                com.rajatsolankii.vortex.features.tmdb.DirectTmdbApi.onTheAirSeries()
            } else {
                com.rajatsolankii.vortex.features.tmdb.DirectTmdbApi.nowPlayingMovies()
            }
        }.getOrDefault(emptyList())
    }
    val modeHeroItems = remember(
        liveCurrentHeroItems,
        homeUiState.heroItems,
        homeUiState.sections,
        homeMode,
        modeHasTastePicks,
    ) {
        val currentRowIds = if (homeMode.isAnime) {
            listOf("vortex.anime_airing", "vortex.anime_season")
        } else {
            listOf(
                com.rajatsolankii.vortex.features.vortex.VortexBuiltinAddon.NEW_THIS_YEAR_CATALOG_ID,
                "vortex.now_playing",
            )
        }
        val preferredRows = currentRowIds + if (modeHasTastePicks) {
            listOf(
                com.rajatsolankii.vortex.features.vortex.VortexBuiltinAddon.TOP10_CATALOG_ID,
                "vortex.trending",
                "vortex.anime",
                com.rajatsolankii.vortex.features.vortex.VortexBuiltinAddon.FOR_YOU_CATALOG_ID,
            )
        } else {
            listOf(
                com.rajatsolankii.vortex.features.vortex.VortexBuiltinAddon.TOP10_CATALOG_ID,
                "vortex.trending",
                "vortex.anime",
            )
        }
        val currentSectionItems = homeUiState.sections
            .filter { section ->
                section.items.isNotEmpty() &&
                    section.catalogIdOrNull() in currentRowIds &&
                    homeModeFor(section.target.contentType, section.catalogIdOrNull().orEmpty()) == homeMode
            }
            .sortedBy { section -> currentRowIds.indexOf(section.catalogIdOrNull()).let { if (it < 0) 99 else it } }
            .flatMap { it.items }
        val fromHero = homeUiState.heroItems.filter { it.homeMode() == homeMode }
        val fallbackItems = homeUiState.sections
            .filter { section ->
                section.items.isNotEmpty() &&
                    homeModeFor(section.target.contentType, section.catalogIdOrNull().orEmpty()) == homeMode
            }
            .sortedBy { section -> preferredRows.indexOf(section.catalogIdOrNull()).let { if (it < 0) 99 else it } }
            .flatMap { it.items }
        // Prioritize live current releases (TMDB Now Playing / On The Air, or Cinemeta current-year / airing anime)
        val combined = (liveCurrentHeroItems + currentSectionItems + fromHero + fallbackItems)
            .filter { it.poster != null }
            .distinctBy { it.stableKey() }
            .take(10)
        combined
    }
    HomeHeroMetaLoadEffect(modeHeroItems)
    // If a mode has no loaded rows (for example its requests failed while the phone was offline),
    // reload once when the viewer switches to it instead of leaving the page empty.
    val modeHasRows = remember(homeUiState.sections, homeMode) {
        homeUiState.sections.any { section ->
            section.items.isNotEmpty() &&
                homeModeFor(section.target.contentType, section.catalogIdOrNull().orEmpty()) == homeMode
        }
    }
    val latestModeHasRows by androidx.compose.runtime.rememberUpdatedState(modeHasRows)
    val latestHomeLoading by androidx.compose.runtime.rememberUpdatedState(homeUiState.isLoading)
    LaunchedEffect(homeMode) {
        kotlinx.coroutines.delay(1_500)
        if (!latestModeHasRows && !latestHomeLoading) {
            HomeRepository.refresh(AddonRepository.uiState.value.addons.enabledAddons(), force = false)
        }
    }
    val keyedEnabledHomeItems = remember(enabledHomeItems) {
        enabledHomeItems.withDuplicateSafeLazyKeys(HomeCatalogSettingsItem::key)
    }
    val resolvedBadgeInputs = remember(activeProfileId, effectiveWatchProgressSource) {
        mutableStateOf<Triple<WatchedUiState, List<WatchProgressEntry>, String>?>(null)
    }
    ScreenActivityEffect(
        activeProfileId,
        effectiveWatchProgressSource,
        watchedUiState,
        watchProgressUiState.entries,
    ) { active ->
        if (!active) return@ScreenActivityEffect
        val inputs = Triple(watchedUiState, watchProgressUiState.entries, CurrentDateProvider.todayIsoDate())
        if (resolvedBadgeInputs.value == inputs) return@ScreenActivityEffect
        if (
            resolveWatchedBadgesBulk(
                watchedItems = watchedUiState.items,
                progressEntries = watchProgressUiState.entries,
                todayIsoDate = inputs.third,
            )
        ) {
            resolvedBadgeInputs.value = inputs
        }
    }
    val hasRenderableCollectionRows = remember(enabledHomeItems, collectionsMap) {
        enabledHomeItems.any { item ->
            item.isCollection && collectionsMap[item.key] != null
        }
    }
    val hasRenderableHomeRows = homeUiState.sections.isNotEmpty() || hasRenderableCollectionRows
    val showHeroSlot = shouldShowHomeHeroSlot(
        heroEnabled = homeSettingsUiState.heroEnabled,
        hasHeroItems = homeUiState.heroItems.isNotEmpty() || modeHeroItems.isNotEmpty(),
        isResolvingHeroSources = isResolvingHeroSources,
        hasRenderableHomeRows = hasRenderableHomeRows,
    )
    MaintainHomeScrollPosition(
        listState = homeListState,
        profileId = activeProfileId,
        showHeroSlot = showHeroSlot,
    )
    val showHeroSkeleton = showHeroSlot &&
        modeHeroItems.isEmpty() &&
        isResolvingHeroSources
    val isInitialHomeContentLoading = shouldShowInitialHomeLoading(
        hasRenderableHomeRows = hasRenderableHomeRows,
        addonManifestsLoading = addonManifestsLoading,
        homeCatalogLoading = homeUiState.isLoading,
    )

    val filteredSectionsMap = remember(
        sectionsMap,
        xperienceSettings,
        watchedUiState.watchedKeys,
        fullyWatchedSeriesKeys,
        homeMode,
    ) {
        sectionsMap.mapValues { (_, section) ->
            val filteredItems = com.rajatsolankii.vortex.features.xperience.XperienceFilterEngine.applyFilters(
                items = section.items,
                settings = xperienceSettings,
                watchedKeys = watchedUiState.watchedKeys,
                fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
                rowKey = "${homeMode.key}:${section.key}",
            )
            section.copy(
                title = section.modeTitle(),
                items = filteredItems,
            )
        }
    }
    val filteredRecommendationShelves = remember(
        recommendationShelves,
        xperienceSettings,
        watchedUiState.watchedKeys,
        fullyWatchedSeriesKeys,
        homeMode,
    ) {
        recommendationShelves.mapNotNull { shelf ->
            val items = com.rajatsolankii.vortex.features.xperience.XperienceFilterEngine.applyFilters(
                items = shelf.items,
                settings = xperienceSettings,
                watchedKeys = watchedUiState.watchedKeys,
                fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
                rowKey = "rec:${homeMode.key}:${shelf.id}",
            )
            if (items.isEmpty()) null else shelf.copy(items = items)
        }
    }

    CompositionLocalProvider(
        com.rajatsolankii.vortex.features.home.components.LocalXperienceSettings provides xperienceSettings,
    ) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val useDeckHero = maxWidth < 600.dp
        val modeSwitcherInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 64.dp
        val homeSectionPadding = homeSectionHorizontalPaddingForWidth(maxWidth.value)
        val posterCardStyle = rememberPosterCardStyleUiState()
        val continueWatchingLayout = rememberContinueWatchingLayout(maxWidth.value, posterCardStyle)
        val nativeBottomNavigationOverlayHeight =
            if (LocalNuvioBottomNavigationOverlayPadding.current > 0.dp) {
                nuvioSafeBottomPadding()
            } else {
                0.dp
            }
        val mobileHeroBelowSectionHeightHint = remember(
            maxWidth.value,
            continueWatchingPreferences.isVisible,
            continueWatchingPreferences.style,
            hasContinueWatchingRows,
            continueWatchingLayout,
            posterCardStyle.widthDp,
            nativeBottomNavigationOverlayHeight,
        ) {
            if (
                maxWidth.value < 600f &&
                continueWatchingPreferences.isVisible &&
                hasContinueWatchingRows
            ) {
                continueWatchingHeroViewportReserveHeight(
                    style = continueWatchingPreferences.style,
                    layout = continueWatchingLayout,
                    basePosterWidthDp = posterCardStyle.widthDp,
                ) + nativeBottomNavigationOverlayHeight
            } else {
                null
            }
        }

        val heroStretchState = rememberHeroStretchState(homeListState)
        val heroStretchModifier = if (showHeroSlot) {
            Modifier.nestedScroll(heroStretchState.nestedScrollConnection)
        } else {
            Modifier
        }

        NuvioScreen(
            modifier = Modifier.fillMaxSize().then(heroStretchModifier),
            horizontalPadding = 0.dp,
            topPadding = if (showHeroSlot || homeMode.isManga) 0.dp else null,
            listState = homeListState,
        ) {
            if (homeMode.isManga && mangaHomeState != null) {
                mangaHomeItems(
                    state = mangaHomeState,
                    savedEntries = mangaContinueReading,
                    sectionPadding = homeSectionPadding,
                    topInset = modeSwitcherInset,
                    isCompactLandscape = maxWidth > maxHeight && maxHeight < 600.dp,
                    onSelectKind = { mangaKind = it },
                    onSelectGenre = { mangaGenre = it },
                    onOpenManga = { title -> onPosterClick?.invoke(title.toMetaPreview()) },
                    onResumeReading = { entry ->
                        if (onResumeManga != null) {
                            onResumeManga(entry)
                        } else {
                            onPosterClick?.invoke(
                                MetaPreview(
                                    id = entry.mangaId,
                                    type = "manga",
                                    name = entry.title,
                                    poster = entry.coverUrl,
                                ),
                            )
                        }
                    },
                    onRetry = { mangaRetryNonce++ },
                )
                return@NuvioScreen
            }
            if (showHeroSlot) {
                item(key = "home_hero", contentType = "hero") {
                    val homeHeroState = rememberHomeHeroState(modeHeroItems)
                    Crossfade(
                        targetState = showHeroSkeleton,
                        modifier = Modifier.nuvioHorizontalScrollBleed(LocalVerticalBarPadding.current),
                        animationSpec = tween(320),
                        label = "HomeHeroLoading",
                    ) { isLoading ->
                        when {
                            isLoading -> HomeSkeletonHero(
                                modifier = Modifier,
                                viewportHeight = maxHeight,
                                mobileBelowSectionHeightHint = mobileHeroBelowSectionHeightHint,
                            )

                            modeHeroItems.isNotEmpty() -> HomeHeroSection(
                                items = homeHeroState.items,
                                modifier = Modifier,
                                viewportHeight = maxHeight,
                                mobileBelowSectionHeightHint = mobileHeroBelowSectionHeightHint,
                                listState = homeListState,
                                stretchPx = { heroStretchState.stretchPx },
                                showImdbRating = homeHeroState.showImdbRating,
                                onItemClick = onPosterClick,
                            )

                            else -> HomeHeroReservedSpace(
                                modifier = Modifier,
                                viewportHeight = maxHeight,
                                mobileBelowSectionHeightHint = mobileHeroBelowSectionHeightHint,
                            )
                        }
                    }
                }
            }

            if (!showHeroSlot) {
                item(key = "home_mode_switcher_space", contentType = "spacer") {
                    Spacer(Modifier.height(modeSwitcherInset))
                }
            }

            when {
                isInitialHomeContentLoading -> {
                    homeContinueWatchingSections(
                        preferences = continueWatchingPreferences,
                        continueWatchingItems = continueWatchingItems,
                        upcomingItems = upcomingItems,
                        dataSourceKey = effectiveWatchProgressSource,
                        sectionPadding = homeSectionPadding,
                        layout = continueWatchingLayout,
                        continueWatchingListState = continueWatchingListState,
                        upcomingListState = upcomingListState,
                        onItemClick = onContinueWatchingClick,
                        onItemLongPress = onContinueWatchingLongPress,
                        disintegrationRequest = continueWatchingDisintegrationRequest,
                    )
                    items(
                        count = 3,
                        key = { "home_skeleton_$it" },
                        contentType = { "skeleton" },
                    ) {
                        HomeSkeletonRow(
                            horizontalPadding = homeSectionPadding,
                        )
                    }
                }

                !hasActiveAddons && !hasServerLibraries && !hasRenderableCollectionRows -> {
                    homeContinueWatchingSections(
                        preferences = continueWatchingPreferences,
                        continueWatchingItems = continueWatchingItems,
                        upcomingItems = upcomingItems,
                        dataSourceKey = effectiveWatchProgressSource,
                        sectionPadding = homeSectionPadding,
                        layout = continueWatchingLayout,
                        continueWatchingListState = continueWatchingListState,
                        upcomingListState = upcomingListState,
                        onItemClick = onContinueWatchingClick,
                        onItemLongPress = onContinueWatchingLongPress,
                        disintegrationRequest = continueWatchingDisintegrationRequest,
                    )
                    item(key = "home_empty", contentType = "empty") {
                        when {
                            networkStatusUiState.isOfflineLike && addonManifestErrorMessage != null -> {
                                NuvioNetworkOfflineCard(
                                    condition = networkStatusUiState.condition,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    onRetry = {
                                        NetworkStatusRepository.requestRefresh(force = true)
                                        AddonRepository.refreshAll()
                                    },
                                )
                            }

                            addonManifestErrorMessage != null -> {
                                HomeEmptyStateCard(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    title = stringResource(Res.string.home_load_failed_title),
                                    message = addonManifestErrorMessage,
                                    actionLabel = stringResource(Res.string.action_retry),
                                    onActionClick = {
                                        NetworkStatusRepository.requestRefresh(force = true)
                                        AddonRepository.refreshAll()
                                    },
                                )
                            }

                            else -> {
                                HomeEmptyStateCard(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    title = stringResource(Res.string.home_empty_no_sources_title),
                                    message = stringResource(Res.string.home_empty_no_sources_message),
                                )
                            }
                        }
                    }
                }

                homeUiState.sections.isEmpty() && homeUiState.heroItems.isEmpty() &&
                    (!continueWatchingPreferences.isVisible || !hasContinueWatchingRows) &&
                    !hasRenderableCollectionRows -> {
                    item(key = "home_empty", contentType = "empty") {
                        val loadFailed = !homeUiState.errorMessage.isNullOrBlank()
                        if (networkStatusUiState.isOfflineLike && loadFailed) {
                            NuvioNetworkOfflineCard(
                                condition = networkStatusUiState.condition,
                                modifier = Modifier.padding(horizontal = 16.dp),
                                onRetry = {
                                    NetworkStatusRepository.requestRefresh(force = true)
                                    HomeRepository.refresh(AddonRepository.uiState.value.addons.enabledAddons(), force = true)
                                },
                            )
                        } else {
                            HomeEmptyStateCard(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                title = stringResource(
                                    if (loadFailed) {
                                        Res.string.home_load_failed_title
                                    } else {
                                        Res.string.home_empty_no_rows_title
                                    },
                                ),
                                message = homeUiState.errorMessage
                                    ?: stringResource(Res.string.home_empty_no_rows_message),
                                actionLabel = if (loadFailed) stringResource(Res.string.action_retry) else null,
                                onActionClick = if (loadFailed) {
                                    {
                                        NetworkStatusRepository.requestRefresh(force = true)
                                        HomeRepository.refresh(AddonRepository.uiState.value.addons.enabledAddons(), force = true)
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }

                else -> {
                    homeContinueWatchingSections(
                        preferences = continueWatchingPreferences,
                        continueWatchingItems = continueWatchingItems,
                        upcomingItems = upcomingItems,
                        dataSourceKey = effectiveWatchProgressSource,
                        sectionPadding = homeSectionPadding,
                        layout = continueWatchingLayout,
                        continueWatchingListState = continueWatchingListState,
                        upcomingListState = upcomingListState,
                        onItemClick = onContinueWatchingClick,
                        onItemLongPress = onContinueWatchingLongPress,
                        disintegrationRequest = continueWatchingDisintegrationRequest,
                    )

                    homeGenreTilesItem(
                        mode = homeMode,
                        sectionPadding = homeSectionPadding,
                        onCatalogClick = onCatalogClick,
                    )

                    if (xperienceSettings.streamingHubsEnabled && !homeMode.isManga && onXperienceHubClick != null) {
                        item(key = "xperience_streaming_hubs_${homeMode.key}", contentType = "xperience_hubs") {
                            val baseCards = remember(homeMode) {
                                if (homeMode.isAnime) {
                                    com.rajatsolankii.vortex.features.xperience.XperienceHubRepository.animeStreamingProviderHubCards()
                                } else {
                                    com.rajatsolankii.vortex.features.xperience.XperienceHubRepository.streamingProviderHubCards()
                                }
                            }
                            val cards by androidx.compose.runtime.produceState(
                                initialValue = baseCards,
                                homeMode,
                                tmdbSettingsUiState.apiKey,
                            ) {
                                value = if (homeMode.isAnime) {
                                    baseCards
                                } else {
                                    com.rajatsolankii.vortex.features.xperience.XperienceHubRepository.loadStreamingProviderHubCards()
                                }
                            }
                            com.rajatsolankii.vortex.features.xperience.XperienceHubRowSection(
                                title = "Streaming platforms",
                                cards = cards,
                                sectionPadding = homeSectionPadding,
                                animationsEnabled = xperienceSettings.hubAnimationsEnabled && xperienceSettings.canvasProvidersEnabled,
                                helperNote = if (!hasPersonalTmdbKey) {
                                    if (homeMode.isAnime) {
                                        "Add TMDB API key in Sources for exact anime-by-platform filtering ›"
                                    } else {
                                        "Add TMDB API key in Sources for all live TMDB providers ›"
                                    }
                                } else {
                                    null
                                },
                                onHelperClick = onOpenSourcesSettings,
                                onHubClick = onXperienceHubClick,
                            )
                        }
                    }

                    if (xperienceSettings.franchiseHubsEnabled && !homeMode.isAnime && !homeMode.isManga && onXperienceHubClick != null) {
                        item(key = "xperience_franchise_hubs", contentType = "xperience_hubs") {
                            val cards = remember { com.rajatsolankii.vortex.features.xperience.XperienceHubRepository.franchiseHubCards() }
                            com.rajatsolankii.vortex.features.xperience.XperienceHubRowSection(
                                title = "Cinematic universes",
                                cards = cards,
                                sectionPadding = homeSectionPadding,
                                animationsEnabled = xperienceSettings.hubAnimationsEnabled && xperienceSettings.canvasUniversesEnabled,
                                onHubClick = onXperienceHubClick,
                            )
                        }
                    }

                    if (xperienceSettings.categoryHubsEnabled && !homeMode.isManga && onXperienceHubClick != null) {
                        item(key = "xperience_category_hubs_${homeMode.key}", contentType = "xperience_hubs") {
                            val cards = remember(homeMode) {
                                com.rajatsolankii.vortex.features.xperience.XperienceHubRepository.categoryHubCards(homeMode)
                            }
                            com.rajatsolankii.vortex.features.xperience.XperienceHubRowSection(
                                title = if (homeMode.isAnime) "Anime hubs" else "Discover hubs",
                                cards = cards,
                                sectionPadding = homeSectionPadding,
                                animationsEnabled = xperienceSettings.hubAnimationsEnabled && xperienceSettings.canvasCategoriesEnabled,
                                onHubClick = onXperienceHubClick,
                            )
                        }
                    }

                    keyedEnabledHomeItems.forEach { keyedSettingsItem ->
                        val settingsItem = keyedSettingsItem.value
                        if (settingsItem.isCollection) {
                            val collection = collectionsMap[settingsItem.key]
                            if (collection != null) {
                                item(key = keyedSettingsItem.lazyKey, contentType = "collection") {
                                    HomeCollectionRowSection(
                                        collection = collection,
                                        modifier = Modifier.padding(bottom = 12.dp),
                                        sectionPadding = homeSectionPadding,
                                        animateGifs = animateCollectionGifs,
                                        onFolderClick = onFolderClick,
                                    )
                                }
                            }
                        } else {
                            val filteredSection = filteredSectionsMap[settingsItem.key]
                            if (filteredSection != null && filteredSection.items.isNotEmpty()) {
                                val filteredItems = filteredSection.items
                                item(key = keyedSettingsItem.lazyKey, contentType = "catalog") {
                                    if (
                                        useDeckHero &&
                                        HomeShowcaseRow(
                                            section = filteredSection,
                                            sectionPadding = homeSectionPadding,
                                            onPosterClick = onPosterClick,
                                            onCatalogClick = onCatalogClick,
                                        )
                                    ) {
                                        return@item
                                    }
                                    HomeCatalogRowSection(
                                        section = filteredSection,
                                        entries = filteredItems.take(HOME_CATALOG_PREVIEW_LIMIT),
                                        modifier = Modifier.padding(bottom = 12.dp),
                                        sectionPadding = homeSectionPadding,
                                        onViewAllClick = if (filteredSection.canOpenCatalog(HOME_CATALOG_PREVIEW_LIMIT)) {
                                            onCatalogClick?.let { { it(filteredSection) } }
                                        } else {
                                            null
                                        },
                                        watchedKeys = watchedUiState.watchedKeys,
                                        fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
                                        onPosterClick = onPosterClick,
                                        onPosterLongClick = onPosterLongClick,
                                    )
                                }
                            }
                        }
                    }

                    homeMultiRecommendationItems(
                        mode = homeMode,
                        shelves = filteredRecommendationShelves,
                        sectionPadding = homeSectionPadding,
                        onPosterClick = onPosterClick,
                        onCatalogClick = onCatalogClick,
                    )

                    homeBrowseByGenreItem(
                        mode = homeMode,
                        preferredGenres = when (homeMode) {
                            HomeContentMode.Series -> tasteProfile.seriesGenreRows
                            HomeContentMode.Anime -> tasteAnimeGenres
                            HomeContentMode.Movies -> tasteProfile.movieGenreRows
                            HomeContentMode.Manga -> com.rajatsolankii.vortex.features.manga.MangaDiscoveryBackend.GENRES.take(5)
                        },
                        sectionPadding = homeSectionPadding,
                        onPosterClick = onPosterClick,
                        listState = homeListState,
                    )
                    homeGenreRowItems(
                        mode = homeMode,
                        genres = when (homeMode) {
                            HomeContentMode.Movies -> tasteProfile.movieGenreRows
                            HomeContentMode.Series -> tasteProfile.seriesGenreRows
                            HomeContentMode.Anime -> tasteAnimeGenres
                            HomeContentMode.Manga -> com.rajatsolankii.vortex.features.manga.MangaDiscoveryBackend.GENRES.take(4)
                        },
                        sectionPadding = homeSectionPadding,
                        onPosterClick = onPosterClick,
                        onCatalogClick = onCatalogClick,
                        listState = homeListState,
                    )
                    item(key = "home_bottom_space", contentType = "spacer") {
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }

        val switcherScrimVisible by remember {
            derivedStateOf { homeListState.firstVisibleItemIndex > 0 || homeListState.firstVisibleItemScrollOffset > 120 }
        }
        val switcherScrimAlpha by animateFloatAsState(if (switcherScrimVisible) 1f else 0f, label = "mode_scrim")
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(modeSwitcherInset + 12.dp)
                .graphicsLayer { alpha = switcherScrimAlpha }
                .background(
                    Brush.verticalGradient(
                        0f to MaterialTheme.nuvio.colors.background,
                        0.7f to MaterialTheme.nuvio.colors.background.copy(alpha = 0.92f),
                        1f to Color.Transparent,
                    ),
                ),
        )
        HomeModeSwitcher(
            mode = homeMode,
            onModeSelected = { selectedMode ->
                if (selectedMode != homeMode) {
                    HomeContentModeRepository.setMode(selectedMode)
                    homeModeScope.launch { homeListState.scrollToItem(0) }
                }
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 10.dp),
        )
    }
    }
}

private fun LazyListScope.homeContinueWatchingSections(
    preferences: ContinueWatchingPreferencesUiState,
    continueWatchingItems: List<ContinueWatchingItem>,
    upcomingItems: List<ContinueWatchingItem>,
    dataSourceKey: WatchProgressSource,
    sectionPadding: Dp,
    layout: ContinueWatchingLayout,
    continueWatchingListState: LazyListState,
    upcomingListState: LazyListState,
    onItemClick: ((ContinueWatchingItem) -> Unit)?,
    onItemLongPress: ((ContinueWatchingItem) -> Unit)?,
    disintegrationRequest: DisintegrationRequest<String>?,
) {
    if (!preferences.isVisible) return

    if (continueWatchingItems.isNotEmpty()) {
        item(key = HOME_CONTINUE_WATCHING_SECTION_KEY, contentType = "continue_watching") {
            HomeContinueWatchingSection(
                items = continueWatchingItems,
                dataSourceKey = dataSourceKey,
                style = preferences.style,
                useEpisodeThumbnails = preferences.useEpisodeThumbnails,
                blurNextUp = preferences.blurNextUp,
                modifier = Modifier.padding(bottom = HomeContinueWatchingSectionBottomPadding),
                sectionPadding = sectionPadding,
                layout = layout,
                listState = continueWatchingListState,
                onItemClick = onItemClick,
                onItemLongPress = onItemLongPress,
                disintegrationRequest = disintegrationRequest,
            )
        }
    }

    if (upcomingItems.isNotEmpty()) {
        item(key = HOME_UPCOMING_SECTION_KEY, contentType = "continue_watching") {
            HomeContinueWatchingSection(
                items = upcomingItems,
                dataSourceKey = dataSourceKey,
                style = preferences.style,
                useEpisodeThumbnails = preferences.useEpisodeThumbnails,
                blurNextUp = preferences.blurNextUp,
                modifier = Modifier.padding(bottom = HomeContinueWatchingSectionBottomPadding),
                title = stringResource(Res.string.upcoming_section_title),
                sectionPadding = sectionPadding,
                layout = layout,
                listState = upcomingListState,
                onItemClick = onItemClick,
                onItemLongPress = onItemLongPress,
                disintegrationRequest = disintegrationRequest,
            )
        }
    }
}

private const val HOME_CATALOG_PREVIEW_LIMIT = 18
private const val HOME_CONTINUE_WATCHING_SECTION_KEY = "home_continue_watching"
private const val HOME_UPCOMING_SECTION_KEY = "home_upcoming"
internal const val HomeContinueWatchingMaxRecentProgressItems = 300
internal const val HomeNextUpInitialResolutionLimit = 32
private const val NEXT_UP_RESOLUTION_CONCURRENCY = 4
private val NEXT_UP_PUBLISH_INTERVAL = 400.milliseconds
private const val MAX_NEXT_UP_RESOLUTION_RETRIES = 3
private const val NEXT_UP_RESOLUTION_RETRY_BASE_DELAY_MS = 1_500L

private fun String.isHomeSeriesLikeType(): Boolean =
    trim().lowercase() in setOf("series", "show", "tv", "tvshow")

internal data class HomeNextUpResolutionPlan(
    val initialCandidates: List<CompletedSeriesCandidate>,
    val deferredCandidates: List<CompletedSeriesCandidate>,
)

internal fun planHomeNextUpResolutionCandidates(
    candidates: List<CompletedSeriesCandidate>,
): HomeNextUpResolutionPlan =
    HomeNextUpResolutionPlan(
        initialCandidates = candidates.take(HomeNextUpInitialResolutionLimit),
        deferredCandidates = candidates.drop(HomeNextUpInitialResolutionLimit),
    )

internal fun filterEntriesForContinueWatchingWindow(
    entries: List<WatchProgressEntry>,
    cutoffEpochMs: Long?,
): List<WatchProgressEntry> = cutoffEpochMs
    ?.let { cutoff -> entries.filter { entry -> entry.lastUpdatedEpochMs >= cutoff } }
    ?: entries

internal fun filterHomeNextUpCandidatesForContinueWatchingWindow(
    candidates: List<CompletedSeriesCandidate>,
    cutoffEpochMs: Long?,
): List<CompletedSeriesCandidate> = cutoffEpochMs
    ?.let { cutoff -> candidates.filter { candidate -> candidate.markedAtEpochMs >= cutoff } }
    ?: candidates

internal fun buildHomeNextUpSeedCandidates(
    progressEntries: List<WatchProgressEntry>,
    watchedItems: List<WatchedItem>,
    providerOwnsCompletedHistory: Boolean,
    preferFurthestEpisode: Boolean,
    nowEpochMs: Long,
    shouldUseProgressSeed: (WatchProgressEntry, Long) -> Boolean = { entry, _ ->
        entry.shouldUseAsCompletedSeedForContinueWatching()
    },
    isContentHidden: (String) -> Boolean = { false },
): List<CompletedSeriesCandidate> {
    val hiddenByContentId = HashMap<String, Boolean>()
    val isHidden = { contentId: String -> hiddenByContentId.getOrPut(contentId) { isContentHidden(contentId) } }
    val progressSeeds = progressEntries
        .asSequence()
        .filterNot { entry -> isHidden(entry.parentMetaId) }
        .filter { entry -> entry.parentMetaType.isSeriesTypeForContinueWatching() }
        .filter { entry -> entry.seasonNumber != null && entry.episodeNumber != null && entry.seasonNumber != 0 }
        .filter { entry -> !isMalformedNextUpSeedContentId(entry.parentMetaId) }
        .filter { entry -> shouldUseProgressSeed(entry, nowEpochMs) }
        .toList()
    val watchedSeeds = if (providerOwnsCompletedHistory) {
        emptyList()
    } else {
        watchedItems.filter { item ->
            !isHidden(item.id) &&
                item.type.isSeriesTypeForContinueWatching() &&
                item.season != null &&
                item.episode != null &&
                item.season != 0 &&
                !isMalformedNextUpSeedContentId(item.id)
        }
    }

    return WatchingState.latestCompletedBySeries(
        progressEntries = progressSeeds,
        watchedItems = watchedSeeds,
        preferFurthestEpisode = preferFurthestEpisode,
    ).mapNotNull { (content, completed) ->
        if (!content.type.isSeriesTypeForContinueWatching()) return@mapNotNull null
        if (completed.seasonNumber == 0) return@mapNotNull null
        if (isMalformedNextUpSeedContentId(content.id)) return@mapNotNull null
        CompletedSeriesCandidate(
            content = content,
            seasonNumber = completed.seasonNumber,
            episodeNumber = completed.episodeNumber,
            markedAtEpochMs = completed.markedAtEpochMs,
        )
    }.sortedWith(
        compareByDescending<CompletedSeriesCandidate> { candidate -> candidate.markedAtEpochMs }
            .thenByDescending { candidate -> candidate.seasonNumber }
            .thenByDescending { candidate -> candidate.episodeNumber },
    )
}

internal fun filterNextUpItemsByCurrentSeeds(
    nextUpItemsBySeries: Map<String, Pair<Long, ContinueWatchingItem>>,
    activeSeedContentIds: Set<String>,
    currentSeedByContentId: Map<String, Pair<Int, Int>>,
    shouldDropItemsWithoutActiveSeed: Boolean,
): Map<String, Pair<Long, ContinueWatchingItem>> =
    nextUpItemsBySeries.filter { (contentId, pair) ->
        if (shouldDropItemsWithoutActiveSeed && contentId !in activeSeedContentIds) {
            return@filter false
        }
        val item = pair.second
        val currentSeed = currentSeedByContentId[contentId] ?: return@filter true
        item.nextUpSeedSeasonNumber == currentSeed.first &&
            item.nextUpSeedEpisodeNumber == currentSeed.second
    }

internal fun isHomeNextUpSeedSourceLoaded(
    providerOwnsCompletedHistory: Boolean,
    hasLoadedRemoteProgress: Boolean,
    hasLoadedWatchedItems: Boolean,
    hasLoadedRemoteWatchedItems: Boolean,
): Boolean = hasLoadedRemoteProgress && (
    providerOwnsCompletedHistory || (hasLoadedWatchedItems && hasLoadedRemoteWatchedItems)
)

internal fun cachedNextUpHasAired(
    cached: CachedNextUpItem,
    nowEpochMs: Long = WatchProgressClock.nowEpochMs(),
    releaseEpochMs: Long? = com.rajatsolankii.vortex.features.watchprogress.parseReleaseDateToEpochMs(cached.released),
): Boolean =
    releaseEpochMs?.let { nowEpochMs >= it }
        ?: cached.hasAired

internal fun hasHomeNextUpSeedChangedFromCache(
    currentSeason: Int,
    currentEpisode: Int,
    cachedSeason: Int?,
    cachedEpisode: Int?,
): Boolean {
    if (cachedSeason == null || cachedEpisode == null) return false
    return currentSeason != cachedSeason || currentEpisode != cachedEpisode
}

internal fun hasUsableHomeNextUpMetadata(item: ContinueWatchingItem): Boolean {
    val hasResolvedTitle = item.title.isNotBlank() &&
        !item.title.equals(item.parentMetaId, ignoreCase = true)
    val hasArtwork = listOf(
        item.imageUrl,
        item.poster,
        item.background,
        item.episodeThumbnail,
    ).any { value -> !value.isNullOrBlank() }
    return hasResolvedTitle && hasArtwork
}

internal fun mergeHomeNextUpItemsWithCache(
    resolvedItems: Map<String, Pair<Long, ContinueWatchingItem>>,
    cachedItems: Map<String, Pair<Long, ContinueWatchingItem>>,
    conclusivelyProcessedContentIds: Set<String>,
): Map<String, Pair<Long, ContinueWatchingItem>> {
    val retainedCachedItems = cachedItems.filterKeys { contentId ->
        contentId !in conclusivelyProcessedContentIds || contentId in resolvedItems
    }
    val resolvedItemsWithCacheFallback = resolvedItems.mapValues { (contentId, pair) ->
        pair.first to pair.second.withFallbackMetadata(cachedItems[contentId]?.second)
    }
    return retainedCachedItems + resolvedItemsWithCacheFallback
}

internal enum class HomeNextUpCandidateMetadataOutcome {
    Ready,
    Dismissed,
    Transient,
}

internal data class HomeNextUpCandidateMetadataDecision(
    val item: ContinueWatchingItem,
    val outcome: HomeNextUpCandidateMetadataOutcome,
)

internal fun classifyHomeNextUpCandidateMetadata(
    freshItem: ContinueWatchingItem,
    cachedFallbackItem: ContinueWatchingItem?,
    dismissedNextUpKeys: Set<String>,
): HomeNextUpCandidateMetadataDecision {
    val mergedItem = freshItem.withFallbackMetadata(cachedFallbackItem)
    val dismissKey = nextUpDismissKey(
        mergedItem.parentMetaId,
        mergedItem.nextUpSeedSeasonNumber,
        mergedItem.nextUpSeedEpisodeNumber,
    )
    val outcome = when {
        dismissKey in dismissedNextUpKeys -> HomeNextUpCandidateMetadataOutcome.Dismissed
        hasUsableHomeNextUpMetadata(mergedItem) -> HomeNextUpCandidateMetadataOutcome.Ready
        else -> HomeNextUpCandidateMetadataOutcome.Transient
    }
    return HomeNextUpCandidateMetadataDecision(
        item = mergedItem,
        outcome = outcome,
    )
}

private suspend fun resolveHomeNextUpCandidate(
    completedEntry: CompletedSeriesCandidate,
    watchProgressEntries: List<WatchProgressEntry>,
    watchedItems: List<WatchedItem>,
    cachedFallbackItem: ContinueWatchingItem?,
    todayIsoDate: String,
    preferFurthestEpisode: Boolean,
    showUnairedNextUp: Boolean,
    dismissedNextUpKeys: Set<String>,
    providerOwnsCompletedHistory: Boolean,
): HomeNextUpResolutionAttempt {
    val contentId = completedEntry.content.id
    val meta = try {
        MetaDetailsRepository.fetch(
            type = completedEntry.content.type,
            id = contentId,
        )
    } catch (error: Throwable) {
        if (error is CancellationException) throw error
        null
    }
    if (meta == null) {
        return HomeNextUpResolutionAttempt.transientFailure()
    }

    val resolvedProgressEntries = WatchProgressRepository.prepareNextUpProgressEntries(
        entries = watchProgressEntries,
        contentId = contentId,
    )
    val resolvedWatchedItems = watchedItems
    val resolvedWatchedKeys = resolvedWatchedItems.mapTo(linkedSetOf()) { item ->
        watchedItemKey(item.type, item.id, item.season, item.episode)
    }

    if (!providerOwnsCompletedHistory) {
        WatchedRepository.reconcileFullyWatchedSeriesState(
            meta = meta,
            todayIsoDate = todayIsoDate,
            isEpisodeWatched = { episode ->
                watchedItemKey(meta.type, meta.id, episode.season, episode.episode) in resolvedWatchedKeys
            },
            isEpisodeCompleted = { episode ->
                val playbackId = meta.episodePlaybackId(episode)
                resolvedProgressEntries.any { entry ->
                    entry.videoId == playbackId && entry.isEffectivelyCompleted
                }
            },
        )
    }

    val action = meta.seriesPrimaryAction(
        content = completedEntry.content,
        entries = resolvedProgressEntries,
        watchedItems = resolvedWatchedItems,
        todayIsoDate = todayIsoDate,
        preferFurthestEpisode = preferFurthestEpisode,
        showUnairedNextUp = showUnairedNextUp,
    )
    if (action == null) {
        return HomeNextUpResolutionAttempt.conclusiveNone()
    }
    if (action.resumePositionMs != null) {
        return HomeNextUpResolutionAttempt.conclusiveNone()
    }

    val nextEpisode = meta.videoForSeriesAction(action)
    if (nextEpisode == null) {
        return HomeNextUpResolutionAttempt.conclusiveNone()
    }
    val metadataDecision = classifyHomeNextUpCandidateMetadata(
        freshItem = completedEntry.toContinueWatchingSeed(meta)
            .toUpNextContinueWatchingItem(nextEpisode),
        cachedFallbackItem = cachedFallbackItem,
        dismissedNextUpKeys = dismissedNextUpKeys,
    )
    val item = metadataDecision.item
    if (metadataDecision.outcome == HomeNextUpCandidateMetadataOutcome.Dismissed) {
        return HomeNextUpResolutionAttempt.conclusiveNone()
    }
    if (metadataDecision.outcome == HomeNextUpCandidateMetadataOutcome.Transient) {
        return HomeNextUpResolutionAttempt.transientFailure()
    }

    val sortTimestamp = if (item.isReleaseAlert) {
        com.rajatsolankii.vortex.features.watchprogress.parseReleaseDateToEpochMs(item.released) ?: completedEntry.markedAtEpochMs
    } else {
        completedEntry.markedAtEpochMs
    }
    return HomeNextUpResolutionAttempt.success(
        contentId to (sortTimestamp to item),
    )
}

private fun MetaDetails.videoForSeriesAction(action: SeriesPrimaryAction): MetaVideo? {
    if (action.seasonNumber != null && action.episodeNumber != null) {
        videos.firstOrNull { video ->
            video.season == action.seasonNumber &&
                video.episode == action.episodeNumber
        }?.let { return it }
    }
    return videos.firstOrNull { video ->
        com.rajatsolankii.vortex.features.watchprogress.buildPlaybackVideoId(
            parentMetaId = id,
            seasonNumber = video.season,
            episodeNumber = video.episode,
            fallbackVideoId = video.id,
        ) == action.videoId || video.id == action.videoId
    }
}

private fun shouldTreatAsActiveInProgressForNextUpSuppression(
    progress: WatchProgressEntry,
    latestCompletedAt: Long?,
): Boolean {
    if (!progress.shouldTreatAsInProgressForContinueWatching()) return false
    if (latestCompletedAt == null || latestCompletedAt == Long.MIN_VALUE) return true
    return progress.lastUpdatedEpochMs >= latestCompletedAt
}

internal fun buildHomeContinueWatchingItems(
    visibleEntries: List<WatchProgressEntry>,
    cachedInProgressByProgressKey: Map<String, ContinueWatchingItem> = emptyMap(),
    nextUpItemsBySeries: Map<String, Pair<Long, ContinueWatchingItem>>,
    nextUpSuppressedSeriesIds: Set<String>? = null,
    sortMode: ContinueWatchingSortMode = ContinueWatchingSortMode.DEFAULT,
    todayIsoDate: String = "",
    cloudLibraryUiState: CloudLibraryUiState? = null,
): List<ContinueWatchingItem> {
    val suppressedSeriesIds = nextUpSuppressedSeriesIds
        ?: visibleEntries
            .asSequence()
            .filter { entry -> entry.parentMetaType.isSeriesTypeForContinueWatching() }
            .map { entry -> entry.parentMetaId }
            .filter(String::isNotBlank)
            .toSet()

    val candidates = buildList {
        addAll(
            visibleEntries.map { entry ->
                val liveItem = entry.toContinueWatchingItem()
                HomeContinueWatchingCandidate(
                    lastUpdatedEpochMs = entry.lastUpdatedEpochMs,
                    item = liveItem
                        .withFallbackMetadata(
                            fallback = cachedInProgressByProgressKey[entry.resolvedProgressKey()],
                            preserveFallbackPlaybackIdentity = true,
                        )
                        .withCloudLibraryMetadata(cloudLibraryUiState),
                    isProgressEntry = true,
                )
            },
        )
        addAll(
            nextUpItemsBySeries.values.mapNotNull { (lastUpdatedEpochMs, item) ->
                if (item.parentMetaId in suppressedSeriesIds) return@mapNotNull null
                HomeContinueWatchingCandidate(
                    lastUpdatedEpochMs = lastUpdatedEpochMs,
                    item = item,
                    isProgressEntry = false,
                )
            },
        )
    }

    // Deduplicate by series/content id first (order-stable)
    val seen = mutableSetOf<String>()
    val deduplicated = candidates
        .sortedWith(
            compareByDescending<HomeContinueWatchingCandidate> { it.lastUpdatedEpochMs }
                .thenByDescending { it.isProgressEntry },
        )
        .filter { candidate -> candidate.item.shouldDisplayInContinueWatching() }
        .filter { candidate ->
            val key = candidate.item.parentMetaId.ifBlank { candidate.item.videoId }
            seen.add(key)
        }

    return when (sortMode) {
        ContinueWatchingSortMode.DEFAULT,
        ContinueWatchingSortMode.SPLIT_UPCOMING,
        -> deduplicated.map(HomeContinueWatchingCandidate::item)
        ContinueWatchingSortMode.STREAMING_STYLE -> applyStreamingStyleSort(deduplicated, todayIsoDate)
    }
}

/**
 * Splits unaired next-up episodes into a dedicated row when [ContinueWatchingSortMode.SPLIT_UPCOMING]
 * is active. The main row keeps its recency ordering, while Upcoming is ordered by the nearest
 * release instant with unknown dates last.
 */
internal fun splitUpcomingItems(
    items: List<ContinueWatchingItem>,
    mode: ContinueWatchingSortMode,
    nowEpochMs: Long = WatchProgressClock.nowEpochMs(),
): Pair<List<ContinueWatchingItem>, List<ContinueWatchingItem>> {
    if (mode != ContinueWatchingSortMode.SPLIT_UPCOMING) {
        return items to emptyList()
    }

    val (upcoming, main) = items.partition { item -> item.isUpcoming(nowEpochMs) }
    val sortedUpcoming = upcoming.sortedWith { first, second ->
        val firstRelease = parseReleaseDateToEpochMs(first.released)
        val secondRelease = parseReleaseDateToEpochMs(second.released)
        when {
            firstRelease == null && secondRelease == null -> 0
            firstRelease == null -> 1
            secondRelease == null -> -1
            else -> firstRelease.compareTo(secondRelease)
        }
    }
    return main to sortedUpcoming
}

internal fun ContinueWatchingItem.isUpcoming(nowEpochMs: Long = WatchProgressClock.nowEpochMs()): Boolean =
    isNextUp && parseReleaseDateToEpochMs(released)
        ?.let { releaseEpochMs -> releaseEpochMs > nowEpochMs } == true

internal fun ContinueWatchingClickAction.opensDetails(
    item: ContinueWatchingItem,
    nowEpochMs: Long = WatchProgressClock.nowEpochMs(),
): Boolean = when (this) {
    ContinueWatchingClickAction.STREAM -> false
    ContinueWatchingClickAction.DETAILS -> true
    ContinueWatchingClickAction.DETAILS_FOR_UPCOMING -> item.isUpcoming(nowEpochMs)
}

private fun applyStreamingStyleSort(
    candidates: List<HomeContinueWatchingCandidate>,
    todayIsoDate: String,
): List<ContinueWatchingItem> {
    val (released, unreleased) = candidates.partition { candidate ->
        val item = candidate.item
        if (!item.isNextUp) {
            true // in-progress items are always "released"
        } else {
            val itemReleased = item.released
            if (itemReleased.isNullOrBlank() || todayIsoDate.isBlank()) {
                true // no date info → treat as released
            } else {
                isReleasedBy(todayIsoDate = todayIsoDate, releasedDate = itemReleased)
            }
        }
    }

    // Released: most recently watched first (already sorted by dedup pass)
    val sortedReleased = released.map(HomeContinueWatchingCandidate::item)

    // Unaired: soonest air date first; unknown dates go to the end
    val sortedUnreleased = unreleased
        .sortedWith { a, b ->
            val dateA = a.item.released?.takeIf { it.isNotBlank() }
            val dateB = b.item.released?.takeIf { it.isNotBlank() }
            when {
                dateA == null && dateB == null -> 0
                dateA == null -> 1
                dateB == null -> -1
                else -> dateA.compareTo(dateB)
            }
        }
        .map(HomeContinueWatchingCandidate::item)

    return sortedReleased + sortedUnreleased
}

internal data class CompletedSeriesCandidate(
    val content: WatchingContentRef,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val markedAtEpochMs: Long,
)

private data class HomeContinueWatchingCandidate(
    val lastUpdatedEpochMs: Long,
    val item: ContinueWatchingItem,
    val isProgressEntry: Boolean,
)

private data class HomeNextUpCandidateResolution(
    val candidate: CompletedSeriesCandidate,
    val attempt: HomeNextUpResolutionAttempt,
)

private data class HomeNextUpResolutionAttempt(
    val resolved: Pair<String, Pair<Long, ContinueWatchingItem>>?,
    val isConclusive: Boolean,
) {
    companion object {
        fun success(
            resolved: Pair<String, Pair<Long, ContinueWatchingItem>>,
        ): HomeNextUpResolutionAttempt =
            HomeNextUpResolutionAttempt(
                resolved = resolved,
                isConclusive = true,
            )

        fun conclusiveNone(): HomeNextUpResolutionAttempt =
            HomeNextUpResolutionAttempt(
                resolved = null,
                isConclusive = true,
            )

        fun transientFailure(): HomeNextUpResolutionAttempt =
            HomeNextUpResolutionAttempt(
                resolved = null,
                isConclusive = false,
            )
    }
}

private fun saveContinueWatchingSnapshots(
    profileId: Int,
    source: WatchProgressSource,
    cacheGeneration: Int,
    nextUpItemsBySeries: Map<String, Pair<Long, ContinueWatchingItem>>,
    visibleContinueWatchingEntries: List<WatchProgressEntry>,
    todayIsoDate: String,
    seedLastWatchedMap: Map<String, Long>,
) {
    val nextUpCache = nextUpItemsBySeries.mapNotNull { (contentId, pair) ->
        val item = pair.second
        CachedNextUpItem(
            contentId = contentId,
            contentType = item.parentMetaType,
            name = item.title,
            poster = item.poster,
            backdrop = item.background,
            logo = item.logo,
            videoId = item.videoId,
            season = item.seasonNumber,
            episode = item.episodeNumber,
            episodeTitle = item.episodeTitle,
            episodeThumbnail = item.episodeThumbnail,
            pauseDescription = item.pauseDescription,
            released = item.released,
            hasAired = item.released?.let { released ->
                isReleasedBy(todayIsoDate = todayIsoDate, releasedDate = released)
            } ?: true,
            lastWatched = seedLastWatchedMap[contentId] ?: pair.first,
            sortTimestamp = pair.first,
            seedSeason = item.nextUpSeedSeasonNumber,
            seedEpisode = item.nextUpSeedEpisodeNumber,
            isReleaseAlert = item.isReleaseAlert,
            isNewSeasonRelease = item.isNewSeasonRelease,
        )
    }
    val inProgressCache = buildHomeInProgressCacheSnapshot(
        visibleEntries = visibleContinueWatchingEntries,
        cachedEntries = ContinueWatchingEnrichmentCache.getInProgressSnapshot(
            profileId = profileId,
            source = source,
        ),
    )
    ContinueWatchingEnrichmentCache.saveSnapshots(
        profileId = profileId,
        source = source,
        generation = cacheGeneration,
        nextUp = nextUpCache,
        inProgress = inProgressCache,
    )
}

internal fun buildHomeInProgressCacheSnapshot(
    visibleEntries: List<WatchProgressEntry>,
    cachedEntries: List<CachedInProgressItem>,
): List<CachedInProgressItem> {
    val cachedByProgressKey = cachedEntries.associateBy(CachedInProgressItem::resolvedProgressKey)
    return visibleEntries.map { entry ->
        val item = entry
            .toContinueWatchingItem()
            .withFallbackMetadata(
                fallback = cachedByProgressKey[entry.resolvedProgressKey()]?.toContinueWatchingItem(),
                preserveFallbackPlaybackIdentity = true,
            )
        CachedInProgressItem(
            contentId = entry.parentMetaId,
            contentType = entry.contentType,
            name = item.title,
            poster = item.poster,
            backdrop = item.background,
            logo = item.logo,
            videoId = entry.videoId,
            season = entry.seasonNumber,
            episode = entry.episodeNumber,
            episodeTitle = item.episodeTitle,
            episodeThumbnail = item.episodeThumbnail,
            pauseDescription = item.pauseDescription,
            position = entry.lastPositionMs,
            duration = entry.durationMs,
            lastWatched = entry.lastUpdatedEpochMs,
            progressPercent = entry.progressPercent,
            progressKey = entry.resolvedProgressKey(),
            lastServerUrl = item.lastServerUrl,
        )
    }
}

internal fun CompletedSeriesCandidate.toContinueWatchingSeed(meta: com.rajatsolankii.vortex.features.details.MetaDetails) =
    WatchProgressEntry(
        contentType = content.type,
        parentMetaId = content.id,
        parentMetaType = content.type,
        videoId = "${content.id}:${seasonNumber}:${episodeNumber}",
        title = meta.name,
        logo = meta.logo,
        poster = meta.poster,
        background = meta.background,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        lastPositionMs = 0L,
        durationMs = 0L,
        lastUpdatedEpochMs = markedAtEpochMs,
        isCompleted = true,
    )

private fun ContinueWatchingItem.shouldDisplayInContinueWatching(): Boolean =
    isNextUp || progressFraction < 0.995f

private fun CachedNextUpItem.toContinueWatchingItem(
    releaseEpochMs: Long?,
    nowEpochMs: Long,
): ContinueWatchingItem {
    val alertState = com.rajatsolankii.vortex.features.watchprogress.calculateReleaseAlertState(
        seedLastUpdatedEpochMs = lastWatched,
        seedSeasonNumber = seedSeason,
        nextSeasonNumber = season,
        releasedIso = released,
        releaseEpochMs = releaseEpochMs,
        nowEpochMs = nowEpochMs,
    )
    val resolvedPoster = poster.nonBlankOrNull()
    val resolvedBackdrop = backdrop.nonBlankOrNull()
    val resolvedEpisodeThumbnail = episodeThumbnail.nonBlankOrNull()
    return ContinueWatchingItem(
        parentMetaId = contentId,
        parentMetaType = contentType,
        videoId = videoId,
        title = name,
        subtitle = buildContinueWatchingEpisodeSubtitle(
            seasonNumber = season,
            episodeNumber = episode,
            episodeTitle = episodeTitle,
        ),
        imageUrl = resolvedEpisodeThumbnail ?: resolvedBackdrop ?: resolvedPoster,
        logo = logo.nonBlankOrNull(),
        poster = resolvedPoster,
        background = resolvedBackdrop,
        seasonNumber = season,
        episodeNumber = episode,
        episodeTitle = episodeTitle.nonBlankOrNull(),
        episodeThumbnail = resolvedEpisodeThumbnail,
        pauseDescription = pauseDescription.nonBlankOrNull(),
        released = released.nonBlankOrNull(),
        isNextUp = true,
        nextUpSeedSeasonNumber = seedSeason,
        nextUpSeedEpisodeNumber = seedEpisode,
        resumePositionMs = 0L,
        resumeProgressFraction = null,
        durationMs = 0L,
        progressFraction = 0f,
        isReleaseAlert = alertState.isReleaseAlert,
        isNewSeasonRelease = alertState.isNewSeasonRelease,
    )
}

private fun CachedInProgressItem.toContinueWatchingItem(): ContinueWatchingItem {
    val explicitResumeProgressFraction = progressPercent
        ?.takeIf { duration <= 0L && it > 0f }
        ?.let { (it / 100f).coerceIn(0f, 1f) }
    val normalizedProgressFraction = progressPercent
        ?.let { (it / 100f).coerceIn(0f, 1f) }
        ?: if (duration > 0L) {
            (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
    val resolvedPoster = poster.nonBlankOrNull()
    val resolvedBackdrop = backdrop.nonBlankOrNull()
    val resolvedEpisodeThumbnail = episodeThumbnail.nonBlankOrNull()

    return ContinueWatchingItem(
        parentMetaId = contentId,
        parentMetaType = contentType,
        videoId = videoId,
        title = name,
        subtitle = buildContinueWatchingEpisodeSubtitle(
            seasonNumber = season,
            episodeNumber = episode,
            episodeTitle = episodeTitle,
        ),
        imageUrl = resolvedEpisodeThumbnail ?: resolvedBackdrop ?: resolvedPoster,
        logo = logo.nonBlankOrNull(),
        poster = resolvedPoster,
        background = resolvedBackdrop,
        seasonNumber = season,
        episodeNumber = episode,
        episodeTitle = episodeTitle.nonBlankOrNull(),
        episodeThumbnail = resolvedEpisodeThumbnail,
        pauseDescription = pauseDescription.nonBlankOrNull(),
        isNextUp = false,
        nextUpSeedSeasonNumber = null,
        nextUpSeedEpisodeNumber = null,
        resumePositionMs = if (explicitResumeProgressFraction != null) 0L else position,
        resumeProgressFraction = explicitResumeProgressFraction,
        durationMs = duration,
        progressFraction = normalizedProgressFraction,
        lastServerUrl = lastServerUrl.nonBlankOrNull(),
    )
}

private fun ContinueWatchingItem.withFallbackMetadata(
    fallback: ContinueWatchingItem?,
    preserveFallbackPlaybackIdentity: Boolean = false,
): ContinueWatchingItem {
    val nonBlankFallbackTitle = fallback?.title?.takeIf { it.isNotBlank() }
    val fallbackHasPlaceholderTitle = fallback?.hasPlaceholderHomeTitle() == true
    val fallbackTitle = nonBlankFallbackTitle
        ?.takeUnless { fallbackHasPlaceholderTitle }

    return copy(
        title = when {
            title.isBlank() && nonBlankFallbackTitle != null -> nonBlankFallbackTitle
            hasPlaceholderHomeTitle() && fallbackTitle != null -> fallbackTitle
            else -> title
        },
        subtitle = when {
            subtitle.isBlank() -> fallback?.subtitle?.takeIf { it.isNotBlank() }.orEmpty()
            preserveFallbackPlaybackIdentity && !fallback?.subtitle.isNullOrBlank() -> fallback.subtitle
            else -> subtitle
        },
        imageUrl = imageUrl.orNonBlank(fallback?.imageUrl),
        logo = logo.orNonBlank(fallback?.logo),
        poster = poster.orNonBlank(fallback?.poster),
        background = background.orNonBlank(fallback?.background),
        videoId = if (preserveFallbackPlaybackIdentity) {
            fallback?.videoId?.takeIf { it.isNotBlank() } ?: videoId
        } else {
            videoId
        },
        episodeTitle = episodeTitle.orNonBlank(fallback?.episodeTitle),
        episodeThumbnail = episodeThumbnail.orNonBlank(fallback?.episodeThumbnail),
        pauseDescription = pauseDescription.orNonBlank(fallback?.pauseDescription),
        released = released.orNonBlank(fallback?.released),
        lastServerUrl = lastServerUrl.orNonBlank(fallback?.lastServerUrl),
    )
}

private fun String?.nonBlankOrNull(): String? = this?.takeIf { it.isNotBlank() }

private fun String?.orNonBlank(fallback: String?): String? =
    nonBlankOrNull() ?: fallback.nonBlankOrNull()

private fun ContinueWatchingItem.withCloudLibraryMetadata(
    cloudLibraryUiState: CloudLibraryUiState?,
): ContinueWatchingItem {
    if (!isCloudLibraryContinueWatchingItem() || cloudLibraryUiState == null) return this
    val target = cloudLibraryUiState.findPlaybackTargetForProgress(
        contentId = parentMetaId,
        videoId = videoId,
    ) ?: return this
    val fileName = target.file.name.trim().takeIf { it.isNotBlank() }
        ?: target.item.name.trim().takeIf { it.isNotBlank() }
        ?: return this
    return copy(
        title = fileName,
        pauseDescription = pauseDescription
            ?: target.item.name.takeIf { itemName -> itemName.isNotBlank() && itemName != fileName },
    )
}

private fun ContinueWatchingItem.hasPlaceholderHomeTitle(): Boolean {
    val normalizedTitle = title.trim()
    return normalizedTitle.equals(parentMetaId, ignoreCase = true) ||
        (isCloudLibraryContinueWatchingItem() && normalizedTitle.equals(videoId, ignoreCase = true))
}

private fun ContinueWatchingItem.isCloudLibraryContinueWatchingItem(): Boolean =
    parentMetaType.equals(CloudLibraryContentType, ignoreCase = true)

private fun WatchProgressEntry.isCloudLibraryProgressEntry(): Boolean =
    contentType.equals(CloudLibraryContentType, ignoreCase = true) ||
        parentMetaType.equals(CloudLibraryContentType, ignoreCase = true)

private data class HomeAddonSignals(
    val metaProviderKey: List<String>,
    val metaProviderReadinessKey: String,
    val hasActiveAddons: Boolean,
    val manifestsLoading: Boolean,
    val manifestErrorMessage: String?,
)

private fun List<ManagedAddon>.toHomeAddonSignals(): HomeAddonSignals =
    HomeAddonSignals(
        metaProviderKey = mapNotNull { addon -> addon.manifest }
            .filter { manifest -> manifest.resources.any { resource -> resource.name == "meta" } }
            .map { manifest -> manifest.transportUrl }
            .sorted(),
        metaProviderReadinessKey = sortedBy { addon -> addon.manifestUrl }
            .joinToString(separator = "|") { addon ->
                "${addon.manifestUrl}:${addon.manifest != null}:${addon.isRefreshing}:${addon.errorMessage.orEmpty()}"
            },
        hasActiveAddons = any { it.manifest != null },
        manifestsLoading = any { it.isRefreshing },
        manifestErrorMessage = firstEnabledManifestError(),
    )
