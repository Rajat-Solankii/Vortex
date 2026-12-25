package com.rajatsolankii.vortex

import com.rajatsolankii.vortex.features.streams.StreamLinkCacheRepository
import com.rajatsolankii.vortex.features.vortex.VortexAnimeBackend
import com.rajatsolankii.vortex.features.vortex.VortexBuiltinAddon
import com.rajatsolankii.vortex.features.vortex.VortexMediaExtractor
import com.rajatsolankii.vortex.features.vortex.VortexServers
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rajatsolankii.vortex.core.ui.NuvioLoadingIndicator
import com.rajatsolankii.vortex.core.ui.PlatformBackHandler
import kotlinx.coroutines.Job
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import com.rajatsolankii.vortex.core.ui.LocalPosterClickAnchor
import com.rajatsolankii.vortex.core.ui.LocalVerticalBarPadding
import com.rajatsolankii.vortex.core.ui.collectMappedAsState
import com.rajatsolankii.vortex.navigation.PosterNavigationState
import com.rajatsolankii.vortex.navigation.posterNavigationEntry
import com.rajatsolankii.vortex.core.auth.AuthRepository
import com.rajatsolankii.vortex.core.auth.AuthState
import com.rajatsolankii.vortex.core.auth.DeviceSessionRegistration
import com.rajatsolankii.vortex.core.build.AppFeaturePolicy
import com.rajatsolankii.vortex.core.deeplink.AppDeepLink
import com.rajatsolankii.vortex.core.deeplink.AppDeepLinkRepository
import com.rajatsolankii.vortex.core.format.formatReleaseDateForDisplay
import com.rajatsolankii.vortex.core.network.NetworkCondition
import com.rajatsolankii.vortex.core.network.NetworkStatusRepository
import com.rajatsolankii.vortex.core.sync.AppForegroundMonitor
import com.rajatsolankii.vortex.core.sync.AppVisibility
import com.rajatsolankii.vortex.core.sync.ProfileSettingsSync
import com.rajatsolankii.vortex.core.sync.SyncManager
import com.rajatsolankii.vortex.core.ui.DisintegrationRequestController
import com.rajatsolankii.vortex.core.ui.NativeTabBridge
import com.rajatsolankii.vortex.core.ui.NuvioCardDepthSurface
import com.rajatsolankii.vortex.core.ui.NuvioContinueWatchingActionSheet
import com.rajatsolankii.vortex.core.ui.NuvioFloatingPrompt
import com.rajatsolankii.vortex.core.ui.NuvioPosterZoomActionOverlay
import com.rajatsolankii.vortex.core.ui.NuvioStatusModal
import com.rajatsolankii.vortex.core.ui.NuvioToastController
import com.rajatsolankii.vortex.core.ui.NuvioToastHost
import com.rajatsolankii.vortex.core.ui.PosterZoomAnchor
import com.rajatsolankii.vortex.core.ui.PosterZoomAnchorHolder
import com.rajatsolankii.vortex.core.ui.PosterZoomOverlayAction
import com.rajatsolankii.vortex.core.ui.PosterZoomOverlayExitAnimation
import com.rajatsolankii.vortex.core.ui.TrackingListPickerDialog
import com.rajatsolankii.vortex.core.ui.isLiquidGlassNativeTabBarSupported
import com.rajatsolankii.vortex.core.ui.localizedContinueWatchingSubtitle
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.core.ui.platformExitApp
import com.rajatsolankii.vortex.features.addons.AddAddonResult
import com.rajatsolankii.vortex.features.addons.AddonRepository
import com.rajatsolankii.vortex.features.addons.enabledAddons
import com.rajatsolankii.vortex.features.addons.isWaitingForFirstEnabledManifest
import com.rajatsolankii.vortex.features.catalog.CatalogTarget
import com.rajatsolankii.vortex.features.cloud.CloudLibraryContentType
import com.rajatsolankii.vortex.features.cloud.CloudLibraryFile
import com.rajatsolankii.vortex.features.cloud.CloudLibraryItem
import com.rajatsolankii.vortex.features.cloud.CloudLibraryPlaybackResult
import com.rajatsolankii.vortex.features.cloud.CloudLibraryPlaybackTargetLookupResult
import com.rajatsolankii.vortex.features.cloud.CloudLibraryRepository
import com.rajatsolankii.vortex.features.cloud.cloudLibraryDisplayArtworkUrl
import com.rajatsolankii.vortex.features.cloud.playbackVideoId
import com.rajatsolankii.vortex.features.cloud.providerPosterUrl
import com.rajatsolankii.vortex.features.collection.CollectionRepository
import com.rajatsolankii.vortex.features.collection.CollectionSyncService
import com.rajatsolankii.vortex.features.details.MetaDetailsRepository
import com.rajatsolankii.vortex.features.details.MetaScreenSettingsRepository
import com.rajatsolankii.vortex.features.downloads.DownloadItem
import com.rajatsolankii.vortex.features.downloads.DownloadSubtitles
import com.rajatsolankii.vortex.features.downloads.DownloadsRepository
import com.rajatsolankii.vortex.features.home.HomeCatalogSection
import com.rajatsolankii.vortex.features.home.isUnreleased
import com.rajatsolankii.vortex.features.home.HomeCatalogSettingsRepository
import com.rajatsolankii.vortex.features.home.HomeRepository
import com.rajatsolankii.vortex.features.home.buildAddonCatalogRefreshSignature
import com.rajatsolankii.vortex.features.home.isUpcoming
import com.rajatsolankii.vortex.features.home.opensDetails
import com.rajatsolankii.vortex.features.home.components.shouldBlurContinueWatchingArtwork
import com.rajatsolankii.vortex.features.library.LibraryItem
import com.rajatsolankii.vortex.features.library.LibraryRepository
import com.rajatsolankii.vortex.features.library.LibrarySection
import com.rajatsolankii.vortex.features.library.rememberLibrarySectionTitleResolver
import com.rajatsolankii.vortex.features.library.LibrarySortOption
import com.rajatsolankii.vortex.features.library.LibrarySourceMode
import com.rajatsolankii.vortex.features.library.PendingTrackingMembershipRemoval
import com.rajatsolankii.vortex.features.library.TrackingMembershipRemovalConfirmationHost
import com.rajatsolankii.vortex.features.library.executeTrackingMembershipOperation
import com.rajatsolankii.vortex.features.library.librarySectionItemKey
import com.rajatsolankii.vortex.features.library.showTrackingMembershipRewriteFeedback
import com.rajatsolankii.vortex.features.library.toLibraryItem
import com.rajatsolankii.vortex.features.library.toMetaPreview
import com.rajatsolankii.vortex.features.membership.MemberAccessRepository
import com.rajatsolankii.vortex.features.notifications.EpisodeReleaseNotificationsRepository
import com.rajatsolankii.vortex.features.p2p.P2pSettingsRepository
import com.rajatsolankii.vortex.features.party.PartyEvent
import com.rajatsolankii.vortex.features.party.PartyMedia
import com.rajatsolankii.vortex.features.party.PartyRepository
import com.rajatsolankii.vortex.features.party.PartyScreen
import com.rajatsolankii.vortex.features.party.PartySync
import com.rajatsolankii.vortex.features.player.ExternalPlayerIntentResult
import com.rajatsolankii.vortex.features.player.externalPlaybackSession
import com.rajatsolankii.vortex.features.player.infusePlaybackCallbacks
import com.rajatsolankii.vortex.features.player.recordExternalPlaybackProgress
import com.rajatsolankii.vortex.features.player.ExternalPlayerPlatform
import com.rajatsolankii.vortex.features.player.PlayerLaunch
import com.rajatsolankii.vortex.features.player.PlayerLaunchStore
import com.rajatsolankii.vortex.features.player.PlayerSettingsRepository
import com.rajatsolankii.vortex.features.player.SubtitleLanguageOption
import com.rajatsolankii.vortex.features.player.prepareExternalPlayerLaunch
import com.rajatsolankii.vortex.features.player.LockPlayerToLandscape
import com.rajatsolankii.vortex.features.player.HidePlayerSystemBars
import com.rajatsolankii.vortex.features.player.rememberExternalPlayerLauncher
import com.rajatsolankii.vortex.features.profiles.ProfileRepository
import com.rajatsolankii.vortex.features.settings.AccountSettingsScreen
import com.rajatsolankii.vortex.features.settings.AddonsSettingsScreen
import com.rajatsolankii.vortex.features.settings.ContinueWatchingSettingsScreen
import com.rajatsolankii.vortex.features.settings.HomescreenSettingsScreen
import com.rajatsolankii.vortex.features.settings.LicensesAttributionsSettingsScreen
import com.rajatsolankii.vortex.features.settings.MetaScreenSettingsScreen
import com.rajatsolankii.vortex.features.settings.PluginsSettingsScreen
import com.rajatsolankii.vortex.features.settings.SupportersContributorsSettingsScreen
import com.rajatsolankii.vortex.features.settings.ThemeSettingsRepository
import com.rajatsolankii.vortex.features.streams.BingeGroupCacheRepository
import com.rajatsolankii.vortex.features.streams.StreamAutoPlayPolicy
import com.rajatsolankii.vortex.features.streams.StreamLaunch
import com.rajatsolankii.vortex.features.streams.PlaybackAvailability
import com.rajatsolankii.vortex.features.streams.rememberPlaybackAvailability
import com.rajatsolankii.vortex.features.streams.StreamLaunchStore
import com.rajatsolankii.vortex.features.streams.StreamsRepository
import com.rajatsolankii.vortex.features.tracking.TrackingLibraryTab
import com.rajatsolankii.vortex.features.tracking.TrackingMembershipApplyResult
import com.rajatsolankii.vortex.features.tracking.TrackingProviderId
import com.rajatsolankii.vortex.features.tracking.toggleTrackingLibraryMembership
import com.rajatsolankii.vortex.features.updater.AppUpdaterHost
import com.rajatsolankii.vortex.features.updater.AppUpdaterPlatform
import com.rajatsolankii.vortex.features.updater.rememberAppUpdaterController
import com.rajatsolankii.vortex.features.watched.WatchedRepository
import com.rajatsolankii.vortex.features.watching.application.WatchingActions
import com.rajatsolankii.vortex.features.watching.application.WatchingState
import com.rajatsolankii.vortex.features.watching.application.canMarkWatched
import com.rajatsolankii.vortex.features.watchprogress.ContinueWatchingItem
import com.rajatsolankii.vortex.features.downloads.DownloadEpisodeRef
import com.rajatsolankii.vortex.features.downloads.DownloadRequest
import com.rajatsolankii.vortex.features.downloads.DownloadRequestSheet
import com.rajatsolankii.vortex.features.downloads.DownloadTitleRef
import com.rajatsolankii.vortex.features.watchprogress.ContinueWatchingPreferencesRepository
import com.rajatsolankii.vortex.features.watchprogress.ResumePromptRepository
import com.rajatsolankii.vortex.features.watchprogress.WatchProgressRepository
import com.rajatsolankii.vortex.features.watchprogress.WatchProgressSourceCoordinator
import com.rajatsolankii.vortex.features.watchprogress.continueWatchingItemKey
import com.rajatsolankii.vortex.features.watchprogress.nextUpDismissKey
import com.rajatsolankii.vortex.features.watchprogress.toContinueWatchingItem
import com.rajatsolankii.vortex.navigation.*
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import com.rajatsolankii.vortex.features.servers.ServerRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.rajatsolankii.vortex.generated.resources.*
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun MainAppContent(
    initialTab: AppScreenTab = AppScreenTab.Home,
    initialRoute: AppRoute = TabsRoute,
    useNativeNavigation: Boolean = false,
    useNativeTabBar: Boolean = false,
    useTabletFloatingTabBar: Boolean = false,
    ownsAppRuntime: Boolean = true,
    showLaunchOverlay: Boolean = true,
    onNavigate: ((AppRoute, launchSingleTop: Boolean) -> Unit)? = null,
    onGoBack: (() -> Unit)? = null,
    onReplace: ((AppRoute) -> Unit)? = null,
    onActivate: ((AppScreenTab) -> Unit)? = null,
    onTabTitles: ((home: String, search: String, library: String, profile: String, switchProfile: String, addProfile: String) -> Unit)? = null,
    appGateController: AppGateController? = null,
    onRootContentReady: ((Boolean) -> Unit)? = null,
    onSwitchProfile: () -> Unit = {},
) {
        val navBackStack = rememberNavBackStack(navigationSavedStateConfiguration, initialRoute)
        val posterNavigation = remember { PosterNavigationState() }
        val posterTransitionEnabled by remember {
            MetaScreenSettingsRepository.ensureLoaded()
            MetaScreenSettingsRepository.uiState
        }.collectMappedAsState { it.posterTransitionEnabled }
        val posterNavigationEnabled = supportsPosterNavigationMotion &&
            posterTransitionEnabled && onNavigate == null
        val routeDisposalDecorator = remember {
            RouteDisposalNavEntryDecorator<NavKey> { key ->
                if (key is AppRoute) disposeRoute(key)
            }
        }
        val navController = remember(navBackStack, onNavigate, onGoBack, onReplace, posterNavigationEnabled) {
            NuvioNavigator(
                backStack = navBackStack,
                onExternalNavigate = onNavigate,
                onExternalBack = onGoBack,
                onExternalReplace = onReplace,
                onLocalNavigate = if (posterNavigationEnabled) posterNavigation::navigate else null,
                onLocalPop = if (posterNavigationEnabled) posterNavigation::clear else null,
            )
        }
        val appUpdaterController = rememberAppUpdaterController()
        if (ownsAppRuntime) {
            remember {
                EpisodeReleaseNotificationsRepository.ensureLoaded()
            }
            remember {
                CollectionSyncService.startObserving()
            }
            remember {
                ProfileSettingsSync.startObserving()
            }
        }
        val hapticFeedback = LocalHapticFeedback.current
        val focusManager = LocalFocusManager.current
        val uriHandler = LocalUriHandler.current
        val coroutineScope = rememberCoroutineScope()
        var selectedTab by rememberSaveable(initialTab) { mutableStateOf(initialTab) }
        var searchFocusRequestCount by remember { mutableStateOf(0) }
        val homeScrollToTopRequests = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
        val searchScrollToTopRequests = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
        val moodShuffleRequests = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
        val searchListState = rememberLazyListState()
        val libraryScrollToTopRequests = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
        val settingsRootActionRequests = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
        val currentRoute = navBackStack.lastOrNull() as? AppRoute
        LaunchedEffect(currentRoute, posterNavigationEnabled) {
            val request = posterNavigation.active
            if (!posterNavigationEnabled || (request != null && currentRoute != request.to)) posterNavigation.clear()
        }
        LaunchedEffect(posterNavigation.active?.to) {
            posterNavigation.active?.to?.let { route ->
                MetaDetailsRepository.load(route.type, route.id)
            }
        }
        DisposableEffect(posterNavigation) {
            onDispose { posterNavigation.clear() }
        }
        val liquidGlassNativeTabBarEnabled by remember {
            ThemeSettingsRepository.liquidGlassNativeTabBarEnabled
        }.collectAsStateWithLifecycle()
        val liquidGlassNativeTabBarSupported = remember { isLiquidGlassNativeTabBarSupported() }
        var showExitConfirmation by rememberSaveable { mutableStateOf(false) }
        var selectedPosterActionTarget by remember { mutableStateOf<PosterActionTarget?>(null) }
        var selectedPosterAnchor by remember { mutableStateOf<PosterZoomAnchor?>(null) }
        val posterOverlayHazeState = rememberHazeState()
        var selectedContinueWatchingForActions by remember { mutableStateOf<ContinueWatchingItem?>(null) }
        var homeDownloadRequest by remember { mutableStateOf<DownloadRequest?>(null) }
        var selectedContinueWatchingZoomAnchor by remember { mutableStateOf<PosterZoomAnchor?>(null) }
        val libraryDisintegrationRequests = remember { DisintegrationRequestController<String>() }
        val continueWatchingDisintegrationRequests = remember { DisintegrationRequestController<String>() }
        var requestedSettingsPageName by rememberSaveable { mutableStateOf<String?>(null) }
        var showLibraryListPicker by remember { mutableStateOf(false) }
        var pickerItem by remember { mutableStateOf<LibraryItem?>(null) }
        var pickerTitle by remember { mutableStateOf("") }
        var pickerTabs by remember { mutableStateOf<List<TrackingLibraryTab>>(emptyList()) }
        var pickerMembership by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
        var pickerPending by remember { mutableStateOf(false) }
        var pickerError by remember { mutableStateOf<String?>(null) }
        var pendingTrackingRemoval by remember { mutableStateOf<PendingTrackingMembershipRemoval?>(null) }
        val trackingListsUpdateFailedMessage = stringResource(Res.string.tracking_lists_update_failed)
        remember { AddonRepository.initialize() }
        val librarySourceMode by remember {
            LibraryRepository.ensureLoaded()
            LibraryRepository.uiState
        }.collectMappedAsState { it.sourceMode }
        val authState by AuthRepository.state.collectAsStateWithLifecycle()
        val openPosterActions: (PosterActionTarget) -> Unit = { target ->
            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
            focusManager.clearFocus(force = true)
            selectedPosterAnchor = PosterZoomAnchorHolder.consume()
            coroutineScope.launch {
                withFrameNanos { }
                selectedPosterActionTarget = target
            }
        }
        val launchOverlayProfile by ProfileRepository.state.collectMappedAsState { state ->
            state.activeProfile ?: state.profiles.firstOrNull()
        }
        val activeProfileIndex by ProfileRepository.state.collectMappedAsState { it.activeProfile?.profileIndex }
    val playerSettingsUiState by remember {
        PlayerSettingsRepository.ensureLoaded()
        PlayerSettingsRepository.uiState
    }.collectAsStateWithLifecycle()
    val streamAutoPlayEnabled by PlayerSettingsRepository.uiState.collectMappedAsState(
        StreamAutoPlayPolicy::isEffectivelyEnabled,
    )
    var visiblePlayerEntries by remember { mutableIntStateOf(0) }
    var streamLandscapeLoadingVisible by remember(currentRoute) { mutableStateOf(false) }
    if (streamLandscapeLoadingVisible) {
        LockPlayerToLandscape()
        HidePlayerSystemBars()
    }
    val p2pSettingsUiState by remember {
        P2pSettingsRepository.ensureLoaded()
        P2pSettingsRepository.uiState
    }.collectAsStateWithLifecycle()
    val watchedUiState by remember {
        WatchedRepository.ensureLoaded()
        WatchedRepository.uiState
    }.collectAsStateWithLifecycle()
    val fullyWatchedSeriesKeys by WatchedRepository.fullyWatchedSeriesKeys.collectAsStateWithLifecycle()
    val completedDownloads by remember {
        DownloadsRepository.ensureLoaded()
        DownloadsRepository.uiState
    }.collectMappedAsState { it.completedItems }
    val networkCondition by NetworkStatusRepository.uiState.collectMappedAsState { it.condition }
    val playbackAvailability = rememberPlaybackAvailability()
    val playbackUnavailableMessage = stringResource(Res.string.playback_unavailable_message)
    val downloadedProviderLabel = stringResource(Res.string.provider_downloaded)
    val externalPlayerNotConfiguredText = stringResource(Res.string.external_player_not_configured)
    val externalPlayerUnavailableText = stringResource(Res.string.external_player_unavailable)
    val externalPlayerFailedText = stringResource(Res.string.external_player_failed)
    val failedOpenBrowserText = stringResource(Res.string.settings_trakt_failed_open_browser)
    val cloudLibraryPlayFailedText = stringResource(Res.string.cloud_library_play_failed)
    val cloudLibraryPlayDisabledText = stringResource(Res.string.cloud_library_play_disabled)
    val cloudLibraryPlayNotConnectedText = stringResource(Res.string.cloud_library_play_not_connected)
    val nativeTabHomeTitle = stringResource(Res.string.compose_nav_home)
    val nativeTabSearchTitle = stringResource(Res.string.compose_nav_search)
    val nativeTabLibraryTitle = stringResource(Res.string.compose_nav_library)
    val nativeTabProfileTitle = stringResource(Res.string.compose_nav_profile)
    val nativeSwitchProfileTitle = stringResource(Res.string.compose_settings_root_switch_profile_title)
    val nativeAddProfileTitle = stringResource(Res.string.compose_profile_add_profile)
    val homescreenSettingsTitle = stringResource(Res.string.compose_settings_page_homescreen)
    val metaScreenSettingsTitle = stringResource(Res.string.compose_settings_page_meta_screen)
    val continueWatchingSettingsTitle = stringResource(Res.string.compose_settings_page_continue_watching)
    val downloadsTitle = stringResource(Res.string.compose_settings_root_downloads_title)
    val addonsSettingsTitle = stringResource(Res.string.compose_settings_page_addons)
    val pluginsSettingsTitle = stringResource(Res.string.compose_settings_page_plugins)
    val accountSettingsTitle = stringResource(Res.string.compose_settings_page_account)
    val supportersSettingsTitle = stringResource(Res.string.compose_settings_page_supporters_contributors)
    val licensesSettingsTitle = stringResource(Res.string.compose_settings_page_licenses_attributions)
    val collectionsTitle = stringResource(Res.string.collections_header)
    val newCollectionTitle = stringResource(Res.string.collections_new)
    val detailsFallbackTitle = stringResource(Res.string.meta_section_details_title)
    val watchPartyTitle = stringResource(Res.string.party_title)
    val isRemoteLibrarySource = librarySourceMode != LibrarySourceMode.LOCAL
    val appContentGeneration = if (ownsAppRuntime && appGateController != null) {
        val generation by appGateController.contentGeneration.collectAsStateWithLifecycle()
        generation
    } else {
        0
    }
    var initialHomeReady by rememberSaveable(ownsAppRuntime, appContentGeneration) {
        mutableStateOf(!ownsAppRuntime)
    }
    var offlineLaunchRouteHandled by rememberSaveable { mutableStateOf(false) }
    var networkToastBaselineReady by rememberSaveable { mutableStateOf(false) }
    var lastNetworkToastCondition by rememberSaveable { mutableStateOf(NetworkCondition.Unknown.name) }
    var watchSourceReconnectPending by remember { mutableStateOf(false) }
    val serversRevision by remember {
        ServerRepository.ensureLoaded()
        ServerRepository.uiState
    }.collectMappedAsState { it.revision }

    LaunchedEffect(appContentGeneration, serversRevision) {
        if (!ownsAppRuntime) return@LaunchedEffect
        AddonRepository.uiState
            .map { state -> buildAddonCatalogRefreshSignature(state.addons) }
            .distinctUntilChanged()
            .collectLatest {
                val enabledAddons = AddonRepository.uiState.value.addons.enabledAddons()
                if (enabledAddons.isWaitingForFirstEnabledManifest()) return@collectLatest
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    HomeCatalogSettingsRepository.syncCatalogs(enabledAddons)
                    HomeRepository.refresh(enabledAddons)
                }
            }
    }

    fun activateTab(tab: AppScreenTab) {
        if (useNativeNavigation && onActivate != null) {
            onActivate(tab)
        } else {
            selectedTab = tab
        }
    }

    fun handleRootTabClick(tab: AppScreenTab) {
        if (selectedTab != tab) {
            activateTab(tab)
            return
        }

        when (tab) {
            AppScreenTab.Home -> homeScrollToTopRequests.tryEmit(Unit)
            AppScreenTab.Search -> {
                searchFocusRequestCount++
                searchScrollToTopRequests.tryEmit(Unit)
            }
            AppScreenTab.Mood -> moodShuffleRequests.tryEmit(Unit)
            AppScreenTab.Library -> libraryScrollToTopRequests.tryEmit(Unit)
            AppScreenTab.Settings -> settingsRootActionRequests.tryEmit(Unit)
        }
    }

    LaunchedEffect(
        liquidGlassNativeTabBarSupported,
        liquidGlassNativeTabBarEnabled,
        useNativeNavigation,
        onActivate,
        initialTab,
        currentRoute,
    ) {
        NativeTabBridge.requestedTabs.collectLatest { requestedTab ->
            val requestedAppTab = requestedTab.toAppScreenTab()
            if (
                useNativeNavigation &&
                currentRoute is TabsRoute &&
                requestedAppTab == selectedTab
            ) {
                handleRootTabClick(requestedAppTab)
            } else if (
                !useNativeNavigation &&
                liquidGlassNativeTabBarSupported &&
                liquidGlassNativeTabBarEnabled
            ) {
                handleRootTabClick(requestedAppTab)
            }
        }
    }

    LaunchedEffect(
        nativeTabHomeTitle,
        nativeTabSearchTitle,
        nativeTabLibraryTitle,
        nativeTabProfileTitle,
        nativeSwitchProfileTitle,
        nativeAddProfileTitle,
        onTabTitles,
    ) {
        NativeTabBridge.publishTabTitles(
            home = nativeTabHomeTitle,
            search = nativeTabSearchTitle,
            library = nativeTabLibraryTitle,
            profile = nativeTabProfileTitle,
        )
        onTabTitles?.invoke(
            nativeTabHomeTitle,
            nativeTabSearchTitle,
            nativeTabLibraryTitle,
            nativeTabProfileTitle,
            nativeSwitchProfileTitle,
            nativeAddProfileTitle,
        )
    }

    LaunchedEffect(initialTab) {
        snapshotFlow { selectedTab }.collectLatest { tab ->
            NativeTabBridge.publishSelectedTab(tab.toNativeNavigationTab())
            if (tab != AppScreenTab.Search) {
                searchFocusRequestCount = 0
            }
        }
    }

    var profileSwitchLoading by remember { mutableStateOf(false) }

    val rootContentReady = !ownsAppRuntime || (initialHomeReady && !profileSwitchLoading)
    val launchOverlayVisible = ownsAppRuntime && showLaunchOverlay && !rootContentReady
    val launchOverlayState = remember(ownsAppRuntime, showLaunchOverlay) {
        MutableTransitionState(
            launchOverlayVisible,
        )
    }
    launchOverlayState.targetState = launchOverlayVisible

    LaunchedEffect(
        rootContentReady,
        ownsAppRuntime,
        onRootContentReady,
    ) {
        if (ownsAppRuntime) {
            onRootContentReady?.invoke(rootContentReady)
        }
    }

    LaunchedEffect(
        currentRoute,
        liquidGlassNativeTabBarSupported,
        liquidGlassNativeTabBarEnabled,
        initialHomeReady,
        profileSwitchLoading,
        useNativeNavigation,
    ) {
        val visible = !useNativeNavigation &&
            liquidGlassNativeTabBarSupported &&
            liquidGlassNativeTabBarEnabled &&
            initialHomeReady &&
            !profileSwitchLoading &&
            currentRoute is TabsRoute
        NativeTabBridge.publishTabBarVisible(visible)
    }

    DisposableEffect(Unit) {
        onDispose {
            NativeTabBridge.publishTabBarVisible(false)
        }
    }

    LaunchedEffect(appContentGeneration) {
        if (!ownsAppRuntime) return@LaunchedEffect
        NetworkStatusRepository.ensureStarted()
        EpisodeReleaseNotificationsRepository.refreshAsync()
        kotlinx.coroutines.delay(LAUNCH_OVERLAY_MAX_WAIT_MS)
        initialHomeReady = true
    }

    LaunchedEffect(networkCondition) {
        if (!ownsAppRuntime) return@LaunchedEffect
        val condition = networkCondition
        if (!networkToastBaselineReady) {
            networkToastBaselineReady = true
            lastNetworkToastCondition = condition.name
            return@LaunchedEffect
        }

        val previousConditionName = lastNetworkToastCondition
        if (previousConditionName == condition.name) return@LaunchedEffect

        when (condition) {
            NetworkCondition.NoInternet -> {
                NuvioToastController.show(getString(Res.string.network_no_internet_connection))
            }

            NetworkCondition.ServersUnreachable -> {
                NuvioToastController.show(getString(Res.string.network_cannot_reach_servers))
            }

            NetworkCondition.Online -> {
                if (
                    previousConditionName == NetworkCondition.NoInternet.name ||
                    previousConditionName == NetworkCondition.ServersUnreachable.name
                ) {
                    MemberAccessRepository.refresh()
                    NuvioToastController.show(getString(Res.string.network_back_online))
                }
            }

            NetworkCondition.Unknown,
            NetworkCondition.Checking,
            -> Unit
        }

        lastNetworkToastCondition = condition.name
    }

    LaunchedEffect(
        networkCondition,
        (authState as? AuthState.Authenticated)?.userId,
        activeProfileIndex,
    ) {
        if (!ownsAppRuntime) return@LaunchedEffect
        when (networkCondition) {
            NetworkCondition.NoInternet,
            NetworkCondition.ServersUnreachable,
            -> watchSourceReconnectPending = true

            NetworkCondition.Online -> {
                if (!watchSourceReconnectPending) return@LaunchedEffect

                val profileId = activeProfileIndex
                    ?: ProfileRepository.activeProfileId
                val authenticatedState = authState as? AuthState.Authenticated
                if (authenticatedState != null && !authenticatedState.isAnonymous) {
                    SyncManager.requestForegroundPull(profileId = profileId)
                    watchSourceReconnectPending = false
                } else {
                    val result = WatchProgressSourceCoordinator.refreshActiveSource(
                        profileId = profileId,
                        force = true,
                    )
                    if (result.succeeded) {
                        watchSourceReconnectPending = false
                    }
                }
            }

            NetworkCondition.Unknown,
            NetworkCondition.Checking,
            -> Unit
        }
    }

    LaunchedEffect(
        initialHomeReady,
        offlineLaunchRouteHandled,
        networkCondition,
        completedDownloads,
    ) {
        if (!ownsAppRuntime) return@LaunchedEffect
        if (!initialHomeReady || offlineLaunchRouteHandled) return@LaunchedEffect

        when (networkCondition) {
            NetworkCondition.Unknown,
            NetworkCondition.Checking,
            -> return@LaunchedEffect

            NetworkCondition.Online -> {
                offlineLaunchRouteHandled = true
            }

            NetworkCondition.NoInternet,
            NetworkCondition.ServersUnreachable,
            -> {
                offlineLaunchRouteHandled = true
                val hasPlayableDownload = completedDownloads.any {
                    DownloadsRepository.playableLocalFileUri(it) != null
                }
                if (hasPlayableDownload) {
                    activateTab(AppScreenTab.Library)
                    navController.navigate(DownloadsRoute(downloadsTitle)) {
                        launchSingleTop = true
                    }
                }
            }
        }
    }

    LaunchedEffect(authState, activeProfileIndex) {
        if (!ownsAppRuntime) return@LaunchedEffect
        val authenticatedState = authState as? AuthState.Authenticated
        val activeProfileId = activeProfileIndex
        val syncProfileId = activeProfileId?.takeIf {
            authenticatedState != null && !authenticatedState.isAnonymous
        }
        syncProfileId?.let(SyncManager::pullAllForProfile)
        try {
            AppForegroundMonitor.events().collect { visibility ->
                when (visibility) {
                    AppVisibility.Foreground -> {
                        NetworkStatusRepository.requestForegroundRefresh()
                        DeviceSessionRegistration.registerIfAuthenticated()
                        MemberAccessRepository.refreshIfStale()
                        if (syncProfileId != null) {
                            SyncManager.startPeriodicNuvioSyncPull(syncProfileId)
                            SyncManager.requestForegroundPull(syncProfileId)
                        } else {
                            SyncManager.stopPeriodicNuvioSyncPull()
                        }
                    }
                    AppVisibility.Background -> SyncManager.stopPeriodicNuvioSyncPull()
                }
            }
        } finally {
            SyncManager.stopPeriodicNuvioSyncPull()
        }
    }
    var resumePromptItem by remember { mutableStateOf<ContinueWatchingItem?>(null) }
    var lastExternalPlayerLaunch by remember { mutableStateOf<PlayerLaunch?>(null) }
    val activePlaybackProfileId = activeProfileIndex ?: ProfileRepository.activeProfileId
    val launchExternalPlayer = rememberExternalPlayerLauncher { result ->
        if (result != null) {
            val fallbackSession = lastExternalPlayerLaunch?.externalPlaybackSession()
            coroutineScope.launch {
                recordExternalPlaybackProgress(result, fallbackSession)
                result.callbackId?.let(infusePlaybackCallbacks::consume)
            }
        }
    }
    val continueWatchingPreferencesUiState by remember {
        ContinueWatchingPreferencesRepository.ensureLoaded()
        ContinueWatchingPreferencesRepository.uiState
    }.collectAsStateWithLifecycle()
    val showResumePromptOnLaunch by ContinueWatchingPreferencesRepository.uiState.collectMappedAsState {
        it.showResumePromptOnLaunch
    }

    LaunchedEffect(
        initialHomeReady,
        profileSwitchLoading,
        activeProfileIndex,
        showResumePromptOnLaunch,
    ) {
        if (!ownsAppRuntime) return@LaunchedEffect
        if (!initialHomeReady || profileSwitchLoading) return@LaunchedEffect
        if (resumePromptItem != null) return@LaunchedEffect
        if (currentRoute is StreamRoute || currentRoute is PlayerRoute || currentRoute is PartyRoute) return@LaunchedEffect
        if (showResumePromptOnLaunch) {
            resumePromptItem = ResumePromptRepository.consumeResumePrompt()
        }
    }

    LaunchedEffect(currentRoute) {
        val inPlaybackFlow = currentRoute is StreamRoute || currentRoute is PlayerRoute || currentRoute is PartyRoute
        if (inPlaybackFlow) {
            resumePromptItem = null
        }
    }

        LaunchedEffect(navController) {
            if (!ownsAppRuntime) return@LaunchedEffect
            AppDeepLinkRepository.pendingDeepLink.collectLatest { deepLink ->
                when (deepLink) {
                    is AppDeepLink.Meta -> {
                        activateTab(AppScreenTab.Home)
                        val linkedMeta = runCatching {
                            MetaDetailsRepository.fetch(deepLink.type, deepLink.id)
                        }.getOrNull()
                        val routeTitle = linkedMeta?.name.orEmpty().ifBlank { detailsFallbackTitle }
                        navController.navigate(
                            DetailRoute(
                                type = linkedMeta?.type ?: deepLink.type,
                                id = deepLink.id,
                                title = routeTitle,
                            )
                        ) {
                            launchSingleTop = true
                        }
                        AppDeepLinkRepository.markConsumed(deepLink)
                    }

                    is AppDeepLink.AddonInstall -> {
                        // Vortex uses its built-in source; add-on install links are ignored.
                        AppDeepLinkRepository.markConsumed(deepLink)
                    }

                    AppDeepLink.Downloads -> {
                        activateTab(AppScreenTab.Library)
                        navController.navigate(DownloadsRoute(downloadsTitle)) {
                            launchSingleTop = true
                        }
                        AppDeepLinkRepository.markConsumed(deepLink)
                    }

                    // Handled below, once the playback actions exist.
                    is AppDeepLink.Play -> Unit

                    AppDeepLink.UpdatePreview -> {
                        appUpdaterController.showDebugTestUpdate()
                        AppDeepLinkRepository.markConsumed(deepLink)
                    }

                    is AppDeepLink.Party -> {
                        appGateController?.appReady?.first { it }
                        navController.navigate(PartyRoute(code = deepLink.code, title = watchPartyTitle)) {
                            launchSingleTop = true
                        }
                        AppDeepLinkRepository.markConsumed(deepLink)
                    }

                    null -> Unit
                }
            }
        }

        suspend fun openExternalPlayback(launch: PlayerLaunch): Boolean {
            lastExternalPlayerLaunch = launch

            val bingeGroup = launch.bingeGroup
            if (bingeGroup != null && launch.parentMetaId.isNotBlank()) {
                BingeGroupCacheRepository.save(launch.parentMetaId, bingeGroup)
            }

            val baseRequest = launch.toExternalPlayerPlaybackRequest()
            val shouldForwardSubtitles = playerSettingsUiState.externalPlayerForwardSubtitles &&
                !playerSettingsUiState.preferredSubtitleLanguage.equals(SubtitleLanguageOption.NONE, ignoreCase = true)
            val shouldSendSkipSegments = playerSettingsUiState.externalPlayerSendSkipSegments
            if (shouldForwardSubtitles) {
                StreamsRepository.setOverlayVisible(true, getString(Res.string.streams_loading_subtitles))
            } else if (shouldSendSkipSegments) {
                StreamsRepository.setOverlayVisible(true, getString(Res.string.streams_loading_skip_segments))
            }
            val enrichedRequest = prepareExternalPlayerLaunch(
                request = baseRequest,
                type = launch.contentType ?: launch.parentMetaType,
                videoId = launch.videoId ?: launch.parentMetaId,
                contentId = launch.parentMetaId,
                forwardSubtitles = playerSettingsUiState.externalPlayerForwardSubtitles,
                sendSkipSegments = shouldSendSkipSegments,
                preferredLanguage = playerSettingsUiState.preferredSubtitleLanguage,
                secondaryLanguage = playerSettingsUiState.secondaryPreferredSubtitleLanguage,
                subtitleExtras = launch.subtitleExtras,
                onOverlayMessage = { message -> StreamsRepository.setOverlayVisible(true, message) },
            )
            StreamsRepository.setOverlayVisible(false)
            return when (
                val intentResult = ExternalPlayerPlatform.buildIntent(
                    request = enrichedRequest,
                    playerId = playerSettingsUiState.externalPlayerId,
                )
            ) {
                is ExternalPlayerIntentResult.Success -> {
                    val launched = launchExternalPlayer(intentResult)
                    if (!launched) {
                        NuvioToastController.show(externalPlayerFailedText)
                    }
                    launched
                }
                ExternalPlayerIntentResult.NotConfigured -> {
                    NuvioToastController.show(externalPlayerNotConfiguredText)
                    false
                }
                ExternalPlayerIntentResult.Failed -> {
                    NuvioToastController.show(externalPlayerFailedText)
                    false
                }
            }
        }

        fun openDownloadedItem(item: DownloadItem) {
            val sourceUrl = DownloadsRepository.playableLocalFileUri(item) ?: return
            val resumeEntry = item.videoId
                .takeIf { it.isNotBlank() }
                ?.let(WatchProgressRepository::progressForVideo)
                ?.takeIf { it.isResumable }

            val playerLaunch = PlayerLaunch(
                profileId = activePlaybackProfileId,
                title = item.title,
                sourceUrl = sourceUrl,
                sourceHeaders = emptyMap(),
                sourceResponseHeaders = emptyMap(),
                externalSubtitles = DownloadSubtitles.localSubtitles(sourceUrl),
                streamType = null,
                logo = item.logo,
                poster = item.poster,
                background = item.background,
                seasonNumber = item.seasonNumber,
                episodeNumber = item.episodeNumber,
                episodeTitle = item.episodeTitle,
                episodeThumbnail = item.episodeThumbnail,
                streamTitle = item.streamTitle,
                streamSubtitle = item.streamSubtitle,
                providerName = item.providerName,
                providerAddonId = item.providerAddonId,
                contentType = item.contentType,
                videoId = item.videoId,
                parentMetaId = item.parentMetaId,
                parentMetaType = item.parentMetaType,
                initialPositionMs = resumeEntry?.lastPositionMs?.takeIf { it > 0L } ?: 0L,
                initialProgressFraction = resumeEntry?.progressFraction?.takeIf { it > 0f },
            )
            if (playerSettingsUiState.externalPlayerEnabled && !VortexMediaExtractor.isResolvableUrl(playerLaunch.sourceUrl)) {
                coroutineScope.launch { openExternalPlayback(playerLaunch) }
                return
            }
            val launchId = PlayerLaunchStore.put(playerLaunch)
            navController.navigate(PlayerRoute(launchId = launchId, title = playerLaunch.title))
        }

        fun openExternalStreamUrl(url: String): Boolean {
            val opened = runCatching {
                uriHandler.openUri(url)
            }.isSuccess
            if (!opened) {
                NuvioToastController.show(failedOpenBrowserText)
            }
            return opened
        }

        suspend fun launchCloudLibraryFile(
            item: CloudLibraryItem,
            file: CloudLibraryFile,
            resumePositionMs: Long? = null,
            resumeProgressFraction: Float? = null,
            startFromBeginning: Boolean = false,
        ): Boolean {
            return when (
                val resolved = CloudLibraryRepository.resolvePlayback(
                    item = item,
                    file = file,
                )
            ) {
                is CloudLibraryPlaybackResult.Success -> {
                    val playbackTitle = resolved.filename
                        ?.takeIf { it.isNotBlank() }
                        ?: file.name.ifBlank { item.name }
                    val playerLaunch = PlayerLaunch(
                        profileId = activePlaybackProfileId,
                        title = playbackTitle,
                        sourceUrl = resolved.url,
                        streamTitle = playbackTitle,
                        streamSubtitle = item.name.takeIf { it != playbackTitle },
                        providerName = item.providerName,
                        providerAddonId = "cloud:${item.providerId}",
                        poster = item.providerPosterUrl(),
                        contentType = CloudLibraryContentType,
                        videoId = item.playbackVideoId(file),
                        parentMetaId = item.stableKey,
                        parentMetaType = CloudLibraryContentType,
                        initialPositionMs = if (startFromBeginning) 0L else (resumePositionMs ?: 0L),
                        initialProgressFraction = if (startFromBeginning) null else resumeProgressFraction,
                    )
                    if (playerSettingsUiState.externalPlayerEnabled) {
                        openExternalPlayback(playerLaunch)
                        true
                    } else {
                        val launchId = PlayerLaunchStore.put(playerLaunch)
                        navController.navigate(PlayerRoute(launchId = launchId, title = playerLaunch.title))
                        true
                    }
                }

                else -> false
            }
        }

        fun launchPlaybackWithDownloadPreference(
            type: String,
            videoId: String,
            parentMetaId: String,
            parentMetaType: String,
            title: String,
            logo: String?,
            poster: String?,
            background: String?,
            seasonNumber: Int?,
            episodeNumber: Int?,
            episodeTitle: String?,
            episodeThumbnail: String?,
            pauseDescription: String?,
            resumePositionMs: Long?,
            resumeProgressFraction: Float?,
            manualSelection: Boolean,
            startFromBeginning: Boolean,
            preferredServerUrl: String? = null,
        ) {
            val targetResumePositionMs = if (startFromBeginning) 0L else (resumePositionMs ?: 0L)
            val targetResumeProgressFraction = if (startFromBeginning) null else resumeProgressFraction

            if (!manualSelection) {
                val downloadedItem = DownloadsRepository.findPlayableDownload(
                    parentMetaId = parentMetaId,
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber,
                    videoId = videoId,
                )
                val localSourceUrl = downloadedItem?.let(DownloadsRepository::playableLocalFileUri)
                if (!localSourceUrl.isNullOrBlank()) {
                    val playerLaunch = PlayerLaunch(
                        profileId = activePlaybackProfileId,
                        title = title,
                        sourceUrl = localSourceUrl,
                        sourceHeaders = emptyMap(),
                        sourceResponseHeaders = emptyMap(),
                        externalSubtitles = DownloadSubtitles.localSubtitles(localSourceUrl),
                        logo = logo,
                        poster = poster,
                        background = background,
                        seasonNumber = seasonNumber,
                        episodeNumber = episodeNumber,
                        episodeTitle = episodeTitle,
                        episodeThumbnail = episodeThumbnail,
                        streamTitle = downloadedItem.streamTitle.ifBlank { title },
                        streamSubtitle = downloadedItem.streamSubtitle,
                        pauseDescription = pauseDescription,
                        providerName = downloadedItem.providerName.ifBlank { downloadedProviderLabel },
                        providerAddonId = downloadedItem.providerAddonId,
                        contentType = type,
                        videoId = videoId,
                        parentMetaId = parentMetaId,
                        parentMetaType = parentMetaType,
                        initialPositionMs = targetResumePositionMs,
                        initialProgressFraction = targetResumeProgressFraction,
                    )
                    if (playerSettingsUiState.externalPlayerEnabled && !VortexMediaExtractor.isResolvableUrl(playerLaunch.sourceUrl)) {
                        coroutineScope.launch { openExternalPlayback(playerLaunch) }
                        return
                    }
                    val launchId = PlayerLaunchStore.put(playerLaunch)
                    navController.navigate(PlayerRoute(launchId = launchId, title = playerLaunch.title))
                    return
                }
            }

            if (!PlaybackAvailability.current().canStream(type, videoId)) {
                NuvioToastController.show(playbackUnavailableMessage)
                return
            }

            // Vortex titles open straight in the Vortex player on the last used server; the
            // other servers are picked inside the player. "Choose source" still shows the list.
            fun openStreamList() {
                val streamLaunchId = StreamLaunchStore.put(
                    StreamLaunch(
                        profileId = activePlaybackProfileId,
                        type = type,
                        videoId = videoId,
                        parentMetaId = parentMetaId,
                        parentMetaType = parentMetaType,
                        title = title,
                        logo = logo,
                        poster = poster,
                        background = background,
                        seasonNumber = seasonNumber,
                        episodeNumber = episodeNumber,
                        episodeTitle = episodeTitle,
                        episodeThumbnail = episodeThumbnail,
                        pauseDescription = pauseDescription,
                        resumePositionMs = if (startFromBeginning) 0L else resumePositionMs,
                        resumeProgressFraction = targetResumeProgressFraction,
                        manualSelection = manualSelection,
                        startFromBeginning = startFromBeginning,
                    ),
                )
                navController.navigate(
                    StreamRoute(launchId = streamLaunchId, title = title),
                )
            }

            if (!manualSelection) {
                if (!playerSettingsUiState.externalPlayerEnabled) {
                    val reuseCacheAgeMs = if (playerSettingsUiState.streamReuseLastLinkEnabled) {
                        playerSettingsUiState.streamReuseLastLinkCacheHours.coerceAtLeast(1) * 60L * 60L * 1000L
                    } else {
                        5L * 60L * 1000L
                    }
                    val reuseKey = StreamLinkCacheRepository.contentKey(
                        type = type,
                        videoId = videoId,
                        parentMetaId = parentMetaId,
                        season = seasonNumber,
                        episode = episodeNumber,
                    )
                    val cachedLink = StreamLinkCacheRepository.getValid(reuseKey, reuseCacheAgeMs)
                        ?.takeIf { cached ->
                            cached.url.isNotBlank() && !VortexMediaExtractor.isResolvableUrl(cached.url)
                        }
                    if (cachedLink != null) {
                        val launchId = PlayerLaunchStore.put(
                            PlayerLaunch(
                                profileId = activePlaybackProfileId,
                                title = title,
                                sourceUrl = cachedLink.url,
                                sourceHeaders = cachedLink.requestHeaders,
                                sourceResponseHeaders = cachedLink.responseHeaders,
                                streamType = cachedLink.streamType,
                                logo = logo,
                                poster = poster,
                                background = background,
                                seasonNumber = seasonNumber,
                                episodeNumber = episodeNumber,
                                episodeTitle = episodeTitle,
                                episodeThumbnail = episodeThumbnail,
                                streamTitle = cachedLink.streamName,
                                streamSubtitle = cachedLink.streamDescription,
                                bingeGroup = cachedLink.bingeGroup,
                                pauseDescription = pauseDescription,
                                providerName = cachedLink.addonName,
                                providerAddonId = cachedLink.addonId,
                                contentType = type,
                                videoId = videoId,
                                parentMetaId = parentMetaId,
                                parentMetaType = parentMetaType,
                                initialPositionMs = targetResumePositionMs,
                                initialProgressFraction = targetResumeProgressFraction,
                                contentLanguage = cachedLink.contentLanguage,
                                sourceFromLinkCache = true,
                                sourceAutoSelected = true,
                            ),
                        )
                        navController.navigate(PlayerRoute(launchId = launchId, title = title))
                        return
                    }

                    // For Continue Watching resumes, try the saved server from that entry first
                    // for this launch only without modifying VortexServers.userPickedServer.
                    val matchedSavedServerUrl = VortexMediaExtractor.matchingResolvableServerUrl(
                        candidateServerUrl = preferredServerUrl,
                        videoId = videoId,
                        parentMetaId = parentMetaId,
                        type = type,
                        season = seasonNumber,
                        episode = episodeNumber,
                    )
                    if (matchedSavedServerUrl != null) {
                        val isAnimeSaved = VortexAnimeBackend.isAnimeStreamUrl(matchedSavedServerUrl)
                        val cachedSaved = VortexMediaExtractor.cachedMediaFor(matchedSavedServerUrl)
                        val directStream = cachedSaved?.let { VortexMediaExtractor.toDirectStreamItem(it) }
                        val savedServerLabel = VortexAnimeBackend.displayNameForStreamUrl(matchedSavedServerUrl)
                            ?: VortexServers.serverFor(matchedSavedServerUrl)?.displayName
                            ?: directStream?.streamLabel
                            ?: title
                        val savedAnimeEp = if (isAnimeSaved) {
                            VortexAnimeBackend.parseStreamUrl(matchedSavedServerUrl)?.episode
                        } else {
                            null
                        }
                        val launchId = PlayerLaunchStore.put(
                            PlayerLaunch(
                                profileId = activePlaybackProfileId,
                                title = title,
                                sourceUrl = cachedSaved?.url ?: matchedSavedServerUrl,
                                sourceHeaders = cachedSaved?.headers.orEmpty(),
                                externalSubtitles = cachedSaved?.subtitles.orEmpty(),
                                streamType = cachedSaved?.streamType,
                                logo = logo,
                                poster = poster,
                                background = background,
                                seasonNumber = if (isAnimeSaved) (seasonNumber ?: 1) else seasonNumber,
                                episodeNumber = savedAnimeEp ?: episodeNumber,
                                episodeTitle = episodeTitle,
                                episodeThumbnail = episodeThumbnail,
                                streamTitle = savedServerLabel,
                                streamSubtitle = directStream?.streamSubtitle,
                                bingeGroup = directStream?.behaviorHints?.bingeGroup,
                                pauseDescription = pauseDescription,
                                providerName = if (isAnimeSaved) savedServerLabel else VortexBuiltinAddon.NAME,
                                providerAddonId = VortexBuiltinAddon.ADDON_ID,
                                contentType = type,
                                videoId = videoId,
                                parentMetaId = parentMetaId,
                                parentMetaType = parentMetaType,
                                initialPositionMs = targetResumePositionMs,
                                initialProgressFraction = targetResumeProgressFraction,
                                stream = directStream,
                                sourceAutoSelected = true,
                                useSourceServerOnce = true,
                            ),
                        )
                        navController.navigate(PlayerRoute(launchId = launchId, title = title))
                        return
                    }

                    val anilistTarget = VortexAnimeBackend.parseAnilistTarget(
                        videoId = videoId,
                        parentMetaId = parentMetaId,
                        episode = episodeNumber,
                    )
                    if (anilistTarget != null) {
                        val cachedAnime = VortexAnimeBackend.cachedBestStream(
                            anilistId = anilistTarget.anilistId,
                            episode = anilistTarget.episode,
                        )
                        val directStream = cachedAnime?.let { VortexMediaExtractor.toDirectStreamItem(it) }
                        val initialSourceUrl = cachedAnime?.url
                            ?: VortexAnimeBackend.autoStreamUrl(anilistTarget.anilistId, anilistTarget.episode)
                        val launchId = PlayerLaunchStore.put(
                            PlayerLaunch(
                                profileId = activePlaybackProfileId,
                                title = title,
                                sourceUrl = initialSourceUrl,
                                sourceHeaders = cachedAnime?.headers.orEmpty(),
                                externalSubtitles = cachedAnime?.subtitles.orEmpty(),
                                streamType = cachedAnime?.streamType,
                                logo = logo,
                                poster = poster,
                                background = background,
                                seasonNumber = seasonNumber ?: 1,
                                episodeNumber = anilistTarget.episode,
                                episodeTitle = episodeTitle,
                                episodeThumbnail = episodeThumbnail,
                                streamTitle = directStream?.streamLabel ?: directStream?.name ?: title,
                                streamSubtitle = directStream?.streamSubtitle,
                                bingeGroup = directStream?.behaviorHints?.bingeGroup,
                                pauseDescription = pauseDescription,
                                providerName = directStream?.addonName ?: "VortexAnime",
                                providerAddonId = VortexBuiltinAddon.ADDON_ID,
                                contentType = type,
                                videoId = videoId,
                                parentMetaId = parentMetaId,
                                parentMetaType = parentMetaType,
                                initialPositionMs = targetResumePositionMs,
                                initialProgressFraction = targetResumeProgressFraction,
                                stream = directStream,
                                sourceAutoSelected = true,
                            ),
                        )
                        navController.navigate(PlayerRoute(launchId = launchId, title = title))
                        return
                    }

                    val isSeriesType = type.equals("series", true) || type.equals("tv", true)
                    val directTmdbTarget = VortexServers.targetFromVideoId(videoId, type)
                        ?: VortexServers.targetFromVideoId(parentMetaId, type)?.let { base ->
                            if (isSeriesType && seasonNumber != null && episodeNumber != null) {
                                base.copy(season = seasonNumber, episode = episodeNumber)
                            } else {
                                base
                            }
                        }
                    if (directTmdbTarget != null) {
                        val cachedExtracted = VortexMediaExtractor.cachedBestForTarget(
                            target = directTmdbTarget,
                            preferredServer = VortexServers.preferredServer,
                        )
                        val directStream = cachedExtracted?.let { VortexMediaExtractor.toDirectStreamItem(it) }
                        val initialSourceUrl = cachedExtracted?.url
                            ?: VortexServers.preferredSource(directTmdbTarget).url
                        val launchId = PlayerLaunchStore.put(
                            PlayerLaunch(
                                profileId = activePlaybackProfileId,
                                title = title,
                                sourceUrl = initialSourceUrl,
                                sourceHeaders = cachedExtracted?.headers.orEmpty(),
                                externalSubtitles = cachedExtracted?.subtitles.orEmpty(),
                                streamType = cachedExtracted?.streamType,
                                logo = logo,
                                poster = poster,
                                background = background,
                                seasonNumber = seasonNumber,
                                episodeNumber = episodeNumber,
                                episodeTitle = episodeTitle,
                                episodeThumbnail = episodeThumbnail,
                                streamTitle = directStream?.streamLabel ?: directStream?.name ?: title,
                                streamSubtitle = directStream?.streamSubtitle,
                                bingeGroup = directStream?.behaviorHints?.bingeGroup,
                                pauseDescription = pauseDescription,
                                providerName = VortexBuiltinAddon.NAME,
                                providerAddonId = VortexBuiltinAddon.ADDON_ID,
                                contentType = type,
                                videoId = videoId,
                                parentMetaId = parentMetaId,
                                parentMetaType = parentMetaType,
                                initialPositionMs = targetResumePositionMs,
                                initialProgressFraction = targetResumeProgressFraction,
                                stream = directStream,
                                sourceAutoSelected = true,
                            ),
                        )
                        navController.navigate(PlayerRoute(launchId = launchId, title = title))
                        return
                    }
                }

                if (!playerSettingsUiState.externalPlayerEnabled) {
                    val launchId = PlayerLaunchStore.put(
                        PlayerLaunch(
                            profileId = activePlaybackProfileId,
                            title = title,
                            sourceUrl = VortexMediaExtractor.PENDING_EXTRACT_URL,
                            logo = logo,
                            poster = poster,
                            background = background,
                            seasonNumber = seasonNumber,
                            episodeNumber = episodeNumber,
                            episodeTitle = episodeTitle,
                            episodeThumbnail = episodeThumbnail,
                            streamTitle = VortexServers.preferredServer.displayName,
                            pauseDescription = pauseDescription,
                            providerName = VortexBuiltinAddon.NAME,
                            providerAddonId = VortexBuiltinAddon.ADDON_ID,
                            contentType = type,
                            videoId = videoId,
                            parentMetaId = parentMetaId,
                            parentMetaType = parentMetaType,
                            initialPositionMs = targetResumePositionMs,
                            initialProgressFraction = targetResumeProgressFraction,
                            sourceAutoSelected = true,
                        ),
                    )
                    navController.navigate(PlayerRoute(launchId = launchId, title = title))
                    return
                }
            }
            openStreamList()
        }

        fun openPartyMedia(media: PartyMedia) {
            if (navController.currentRoute is PlayerRoute) navController.popBackStack()
            val resumePositionMs = PartyRepository.playback.value
                ?.takeIf { it.mediaKey == null || it.mediaKey == media.key }
                ?.let { PartySync.expectedPositionMs(it, PartyRepository.nowMs()) }
            launchPlaybackWithDownloadPreference(
                type = media.type,
                videoId = media.videoId ?: media.metaId,
                parentMetaId = media.metaId,
                parentMetaType = media.metaType,
                title = media.title,
                logo = media.logo,
                poster = media.poster,
                background = media.background,
                seasonNumber = media.season,
                episodeNumber = media.episode,
                episodeTitle = media.episodeTitle,
                episodeThumbnail = null,
                pauseDescription = null,
                resumePositionMs = resumePositionMs,
                resumeProgressFraction = null,
                manualSelection = true,
                startFromBeginning = resumePositionMs == null,
            )
        }

        val onPlay: ContentPlayAction =
            { type, videoId, parentMetaId, parentMetaType, title, logo, poster, background, seasonNumber, episodeNumber, episodeTitle, episodeThumbnail, pauseDescription, resumePositionMs ->
                launchPlaybackWithDownloadPreference(
                    type = type,
                    videoId = videoId,
                    parentMetaId = parentMetaId,
                    parentMetaType = parentMetaType,
                    title = title,
                    logo = logo,
                    poster = poster,
                    background = background,
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber,
                    episodeTitle = episodeTitle,
                    episodeThumbnail = episodeThumbnail,
                    pauseDescription = pauseDescription,
                    resumePositionMs = resumePositionMs,
                    resumeProgressFraction = null,
                    manualSelection = false,
                    startFromBeginning = false,
                )
            }

        val onPlayManually: ContentPlayAction =
            { type, videoId, parentMetaId, parentMetaType, title, logo, poster, background, seasonNumber, episodeNumber, episodeTitle, episodeThumbnail, pauseDescription, resumePositionMs ->
                launchPlaybackWithDownloadPreference(
                    type = type,
                    videoId = videoId,
                    parentMetaId = parentMetaId,
                    parentMetaType = parentMetaType,
                    title = title,
                    logo = logo,
                    poster = poster,
                    background = background,
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber,
                    episodeTitle = episodeTitle,
                    episodeThumbnail = episodeThumbnail,
                    pauseDescription = pauseDescription,
                    resumePositionMs = resumePositionMs,
                    resumeProgressFraction = null,
                    manualSelection = true,
                    startFromBeginning = false,
                )
            }

        // watchvortex.me/watch/... links: open the title's details, then play the linked episode
        // there, so Back returns to the details page.
        LaunchedEffect(navController) {
            if (!ownsAppRuntime) return@LaunchedEffect
            AppDeepLinkRepository.pendingDeepLink.collectLatest { deepLink ->
                if (deepLink !is AppDeepLink.Play) return@collectLatest
                appGateController?.appReady?.first { it }
                activateTab(AppScreenTab.Home)
                val meta = runCatching { MetaDetailsRepository.fetch(deepLink.type, deepLink.id) }.getOrNull()
                AppDeepLinkRepository.markConsumed(deepLink)
                if (meta == null) {
                    // Unknown title: fall back to the details route, which shows its own error.
                    navController.navigate(DetailRoute(type = deepLink.type, id = deepLink.id, title = detailsFallbackTitle)) {
                        launchSingleTop = true
                    }
                    return@collectLatest
                }
                navController.navigate(DetailRoute(type = meta.type, id = meta.id, title = meta.name)) {
                    launchSingleTop = true
                }
                val episodes = meta.videos.filter { it.season != null && it.episode != null }
                val video = if (deepLink.episode != null) {
                    episodes.firstOrNull { it.season == (deepLink.season ?: 1) && it.episode == deepLink.episode }
                        ?: episodes.firstOrNull { it.episode == deepLink.episode }
                } else {
                    null
                }
                if (episodes.isNotEmpty() && video == null) return@collectLatest // stay on details
                onPlay(
                    meta.type,
                    video?.id ?: meta.id,
                    meta.id,
                    meta.type,
                    meta.name,
                    meta.logo,
                    meta.poster,
                    meta.background,
                    video?.season,
                    video?.episode,
                    video?.title,
                    video?.thumbnail,
                    video?.overview ?: meta.description,
                    null,
                )
            }
        }

        LaunchedEffect(Unit) {
            if (!ownsAppRuntime) return@LaunchedEffect
            PartyRepository.events.collect { event ->
                val message = when (event) {
                    is PartyEvent.MemberJoined -> getString(Res.string.party_member_joined, event.name)
                    is PartyEvent.MemberLeft -> getString(Res.string.party_member_left, event.name)
                    PartyEvent.Removed -> getString(Res.string.party_removed)
                    PartyEvent.Ended -> getString(Res.string.party_ended)
                    is PartyEvent.MediaChanged -> getString(Res.string.party_media_changed, event.media.title)
                    is PartyEvent.ControlChanged -> getString(
                        if (event.hostOnly) Res.string.party_control_host_only else Res.string.party_control_everyone,
                    )
                }
                NuvioToastController.show(message)
            }
        }

        val onCatalogClick: (HomeCatalogSection) -> Unit = { section ->
            val launchId = CatalogLaunchStore.put(
                CatalogLaunch(
                    title = section.title,
                    subtitle = section.subtitle,
                    target = section.target,
                ),
            )
            navController.navigate(
                CatalogRoute(
                    launchId = launchId,
                    title = section.title,
                    subtitle = section.subtitle,
                ),
            )
        }

        val librarySectionSubtitle = when (librarySourceMode) {
            LibrarySourceMode.LOCAL -> stringResource(Res.string.compose_catalog_subtitle_library)
        }

        val resolveLibrarySectionTitle = rememberLibrarySectionTitleResolver()

        val onLibrarySectionViewAllClick: (LibrarySection, LibrarySortOption) -> Unit = { section, sortOption ->
            val sectionTitle = resolveLibrarySectionTitle(section.type, section.displayTitle)
            val launchId = CatalogLaunchStore.put(
                CatalogLaunch(
                    title = sectionTitle,
                    subtitle = librarySectionSubtitle,
                    target = CatalogTarget.Library(
                        contentType = section.items.firstOrNull()?.type ?: "movie",
                        sectionType = section.type,
                        sortOption = sortOption,
                    ),
                ),
            )
            navController.navigate(
                CatalogRoute(
                    launchId = launchId,
                    title = sectionTitle,
                    subtitle = librarySectionSubtitle,
                ),
            )
        }

        fun canPlayContinueWatching(item: ContinueWatchingItem): Boolean =
            item.isCloudLibraryContinueWatchingItem() || playbackAvailability.canPlay(
                type = item.parentMetaType,
                videoId = item.videoId,
                parentMetaId = item.parentMetaId,
                seasonNumber = item.seasonNumber,
                episodeNumber = item.episodeNumber,
            )

        fun canSelectContinueWatchingStreams(item: ContinueWatchingItem): Boolean =
            !item.isCloudLibraryContinueWatchingItem() &&
                playbackAvailability.canStream(item.parentMetaType, item.videoId)

        val openContinueWatching: (ContinueWatchingItem, Boolean, Boolean) -> Unit = { item, manualSelection, startFromBeginning ->
            resumePromptItem = null
            if (item.isCloudLibraryContinueWatchingItem()) {
                coroutineScope.launch {
                    when (
                        val lookup = CloudLibraryRepository.findPlaybackTargetForProgressResult(
                            contentId = item.parentMetaId,
                            videoId = item.videoId,
                        )
                    ) {
                        is CloudLibraryPlaybackTargetLookupResult.Found -> {
                            val launched = launchCloudLibraryFile(
                                item = lookup.target.item,
                                file = lookup.target.file,
                                resumePositionMs = item.resumePositionMs,
                                resumeProgressFraction = item.resumeProgressFraction,
                                startFromBeginning = startFromBeginning,
                            )
                            if (!launched) {
                                NuvioToastController.show(cloudLibraryPlayFailedText)
                            }
                        }

                        CloudLibraryPlaybackTargetLookupResult.Disabled -> {
                            NuvioToastController.show(cloudLibraryPlayDisabledText)
                        }

                        is CloudLibraryPlaybackTargetLookupResult.NotConnected -> {
                            val providerName = lookup.providerName?.takeIf { it.isNotBlank() }
                            NuvioToastController.show(
                                providerName?.let { name ->
                                    getString(Res.string.cloud_library_play_provider_not_connected, name)
                                }
                                    ?: cloudLibraryPlayNotConnectedText,
                            )
                        }

                        CloudLibraryPlaybackTargetLookupResult.NotFound -> {
                            NuvioToastController.show(cloudLibraryPlayFailedText)
                        }
                    }
                }
            } else {
                launchPlaybackWithDownloadPreference(
                    type = item.parentMetaType,
                    videoId = item.videoId,
                    parentMetaId = item.parentMetaId,
                    parentMetaType = item.parentMetaType,
                    title = item.title,
                    logo = item.logo,
                    poster = item.poster,
                    background = item.background,
                    seasonNumber = item.seasonNumber,
                    episodeNumber = item.episodeNumber,
                    episodeTitle = item.episodeTitle,
                    episodeThumbnail = item.episodeThumbnail,
                    pauseDescription = item.pauseDescription,
                    resumePositionMs = item.resumePositionMs,
                    resumeProgressFraction = item.resumeProgressFraction,
                    manualSelection = manualSelection,
                    startFromBeginning = startFromBeginning,
                    preferredServerUrl = item.lastServerUrl.takeUnless { item.isNextUp },
                )
            }
        }

        val onContinueWatchingClick: (ContinueWatchingItem) -> Unit = { item ->
            if (item.isUpcoming()) {
                navController.navigate(
                    DetailRoute(
                        type = item.parentMetaType,
                        id = item.parentMetaId,
                        title = item.title,
                    ),
                )
            } else {
                openContinueWatching(item, false, false)
            }
        }

        val onContinueWatchingStartFromBeginning: (ContinueWatchingItem) -> Unit = { item ->
            openContinueWatching(item, false, true)
        }

        val onContinueWatchingPlayManually: (ContinueWatchingItem) -> Unit = { item ->
            openContinueWatching(item, true, false)
        }

        val onContinueWatchingRemove: (ContinueWatchingItem) -> Unit = { item ->
            continueWatchingDisintegrationRequests.arm(continueWatchingItemKey(item))
            if (item.isNextUp) {
                ContinueWatchingPreferencesRepository.addDismissedNextUpKey(
                    nextUpDismissKey(
                        item.parentMetaId,
                        item.nextUpSeedSeasonNumber,
                        item.nextUpSeedEpisodeNumber,
                    ),
                )
            } else {
                WatchProgressRepository.removeProgress(contentId = item.parentMetaId)
            }
        }

        val onContinueWatchingMarkWatched: (ContinueWatchingItem) -> Unit = { item ->
            continueWatchingDisintegrationRequests.arm(continueWatchingItemKey(item))
            WatchingActions.markContinueWatchingWatched(item)
        }

        val onContinueWatchingLongPress: (ContinueWatchingItem) -> Unit = { item ->
            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
            val zoomAnchor = PosterZoomAnchorHolder.consume()
            selectedContinueWatchingZoomAnchor = zoomAnchor
            selectedContinueWatchingForActions = item
        }

        AppUpdaterHost(
            controller = appUpdaterController,
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.nuvio.colors.background),
            ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (selectedPosterActionTarget != null || selectedContinueWatchingZoomAnchor != null) {
                            Modifier.hazeSource(state = posterOverlayHazeState)
                        } else {
                            Modifier
                        },
                    )
                    .background(MaterialTheme.nuvio.colors.background),
            ) {
            val verticalBarPadding = LocalVerticalBarPadding.current
            val drawsUnderVerticalBar = currentRoute.drawsUnderVerticalBar(selectedTab)
            SharedTransitionLayout {
                CompositionLocalProvider(
                    LocalPosterClickAnchor provides if (posterNavigationEnabled) posterNavigation::prepare else null,
                    LocalUseNativeNavigation provides useNativeNavigation,
                    LocalNativeNavigationBarHidden provides (currentRoute?.hidesNavigationBar == true),
                    LocalVerticalBarPadding provides if (drawsUnderVerticalBar) verticalBarPadding else PaddingValues(),
                ) {
                NavDisplay(
                    backStack = navBackStack,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(if (drawsUnderVerticalBar) PaddingValues() else verticalBarPadding),
                    onBack = { navController.popBackStack() },
                    entryDecorators = listOf(
                        rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
                        routeDisposalDecorator,
                    ),
                    sharedTransitionScope = this@SharedTransitionLayout,
                    entryProvider = entryProvider<NavKey> {
                entry<TabsRoute> {
                    MainTabsDestination(
                        selectedTab = selectedTab,
                        initialHomeReady = initialHomeReady,
                        rootRouteActive = currentRoute is TabsRoute,
                        useTabletFloatingTabBar = useTabletFloatingTabBar,
                        useNativeNavigation = useNativeNavigation,
                        useNativeTabBar = useNativeTabBar,
                        liquidGlassNativeTabBarSupported = liquidGlassNativeTabBarSupported,
                        liquidGlassNativeTabBarEnabled = liquidGlassNativeTabBarEnabled,
                        requests = remember(
                            homeScrollToTopRequests,
                            searchScrollToTopRequests,
                            moodShuffleRequests,
                            libraryScrollToTopRequests,
                            settingsRootActionRequests,
                        ) {
                            AppTabRequests(
                                homeScrollToTopRequests = homeScrollToTopRequests,
                                searchScrollToTopRequests = searchScrollToTopRequests,
                                moodShuffleRequests = moodShuffleRequests,
                                libraryScrollToTopRequests = libraryScrollToTopRequests,
                                settingsRootActionRequests = settingsRootActionRequests,
                            )
                        },
                        state = remember(
                            searchListState,
                            appContentGeneration,
                            activeProfileIndex,
                            searchFocusRequestCount,
                            currentRoute is TabsRoute,
                            libraryDisintegrationRequests.current,
                            continueWatchingDisintegrationRequests.current,
                            requestedSettingsPageName,
                        ) {
                            AppTabState(
                                searchListState = searchListState,
                                homeContentGeneration = appContentGeneration,
                                profileId = activeProfileIndex,
                                searchFocusRequestCount = searchFocusRequestCount,
                                rootActionsEnabled = currentRoute is TabsRoute,
                                animateHomeCollectionGifs = currentRoute is TabsRoute,
                                libraryDisintegrationRequest = libraryDisintegrationRequests.current,
                                continueWatchingDisintegrationRequest = continueWatchingDisintegrationRequests.current,
                                requestedSettingsPageName = requestedSettingsPageName,
                            )
                        },
                        actions = { isTabletLayout ->
                            AppTabActions(
                                onCatalogClick = onCatalogClick,
                                onPosterClick = navController::openPreview,
                                onPosterLongClick = { meta ->
                                    openPosterActions(PosterActionTarget(preview = meta))
                                },
                                onOpenContentFilterSetting = {
                                    navController.navigate(
                                        SettingsPageRoute(
                                            pageName = com.rajatsolankii.vortex.features.settings.SettingsPage.Sources.name,
                                            title = "Sources",
                                        ),
                                    )
                                },
                                onLibraryPosterClick = { item ->
                                    navController.navigate(
                                        DetailRoute(type = item.type, id = item.id, title = item.name),
                                    )
                                },
                                onLibraryPosterLongClick = { item, section ->
                                    openPosterActions(
                                        PosterActionTarget(
                                            preview = item.toMetaPreview(),
                                            libraryItem = item,
                                            libraryListKey = section.type,
                                        ),
                                    )
                                },
                                onLibrarySectionViewAllClick = onLibrarySectionViewAllClick,
                                onDownloadsClick = { navController.navigate(DownloadsRoute(downloadsTitle)) },
                                onContinueWatchingClick = onContinueWatchingClick,
                                onContinueWatchingLongPress = onContinueWatchingLongPress,
                                onSwitchProfile = onSwitchProfile,
                                onSettingsPageClick = if (useNativeNavigation && !isTabletLayout) {
                                    { pageName, title ->
                                        navController.navigate(SettingsPageRoute(pageName, title))
                                    }
                                } else {
                                    null
                                },
                                onHomescreenSettingsClick = { navController.navigate(HomescreenSettingsRoute(homescreenSettingsTitle)) },
                                onMetaScreenSettingsClick = { navController.navigate(MetaScreenSettingsRoute(metaScreenSettingsTitle)) },
                                onContinueWatchingSettingsClick = { navController.navigate(ContinueWatchingSettingsRoute(continueWatchingSettingsTitle)) },
                                onPluginsSettingsClick = {
                                    if (AppFeaturePolicy.pluginsEnabled) {
                                        navController.navigate(PluginsSettingsRoute(pluginsSettingsTitle))
                                    }
                                },
                                onAccountSettingsClick = { navController.navigate(AccountSettingsRoute(accountSettingsTitle)) },
                                onSupportersContributorsSettingsClick = {
                                    if (AppFeaturePolicy.supportersContributorsPageEnabled) {
                                        navController.navigate(SupportersContributorsSettingsRoute(supportersSettingsTitle))
                                    }
                                },
                                onLicensesAttributionsSettingsClick = {
                                    navController.navigate(LicensesAttributionsSettingsRoute(licensesSettingsTitle))
                                },
                                onCheckForUpdatesClick = if (AppFeaturePolicy.inAppUpdaterEnabled) {
                                    {
                                        appUpdaterController.checkForUpdates(
                                            force = true,
                                            showNoUpdateFeedback = true,
                                        )
                                    }
                                } else {
                                    null
                                },
                                onTestUpdateBannerClick = if (
                                    AppFeaturePolicy.inAppUpdaterEnabled && AppUpdaterPlatform.isDebugBuild
                                ) {
                                    appUpdaterController::showDebugTestUpdate
                                } else {
                                    null
                                },
                                onCollectionsSettingsClick = { navController.navigate(CollectionsRoute(collectionsTitle)) },
                                onWatchPartySettingsClick = { navController.navigate(PartyRoute(title = watchPartyTitle)) },
                                onFolderClick = { collectionId, folderId ->
                                    val folderTitle = CollectionRepository.collections.value
                                        .firstOrNull { it.id == collectionId }
                                        ?.folders
                                        ?.firstOrNull { it.id == folderId }
                                        ?.title
                                        .orEmpty()
                                    navController.navigate(
                                        FolderDetailRoute(
                                            collectionId = collectionId,
                                            folderId = folderId,
                                            title = folderTitle.ifBlank { collectionsTitle },
                                        )
                                    )
                                },
                                onXperienceHubClick = { hub ->
                                    navController.navigate(
                                        XperienceHubRoute(
                                            hubId = hub.id,
                                            title = hub.title,
                                        ),
                                    )
                                },
                                onRequestedSettingsPageConsumed = {
                                    requestedSettingsPageName = null
                                },
                                onInitialHomeContentRendered = { initialHomeReady = true },
                            )
                        },
                        onBack = {
                            if (selectedTab != AppScreenTab.Home) {
                                activateTab(AppScreenTab.Home)
                            } else {
                                showExitConfirmation = !showExitConfirmation
                            }
                        },
                        onTabSelected = ::handleRootTabClick,
                        onProfileSelected = { profile ->
                            if (profile.profileIndex != ProfileRepository.state.value.activeProfile?.profileIndex) {
                                profileSwitchLoading = true
                                NativeTabBridge.publishTabBarVisible(false)
                                activateTab(AppScreenTab.Home)
                                ProfileRepository.selectProfile(profile.profileIndex)
                                SyncManager.pullAllForProfile(profile.profileIndex)
                            }
                        },
                        onAddProfileRequested = onSwitchProfile,
                    )
                }
                entry<DetailRoute> { route ->
                    DetailsDestination(
                        route = route,
                        navController = navController,
                        onPlay = onPlay,
                        onPlayManually = onPlayManually,
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = LocalNavAnimatedContentScope.current,
                    )
                }
                entry<MangaDetailRoute> { route ->
                    val onBack = rememberGuardedPopBackStack(navController, route)
                    com.rajatsolankii.vortex.features.manga.MangaDetailScreen(
                        mangaId = route.id,
                        initialTitle = route.title,
                        initialCoverUrl = route.coverUrl,
                        onBack = onBack,
                        onOpenManga = { next ->
                            navController.navigate(
                                MangaDetailRoute(
                                    id = next.stableId,
                                    title = next.title,
                                    coverUrl = next.bestCover,
                                ),
                            )
                        },
                        onOpenReader = { mangaId, mangaTitle, coverUrl, sourceId, sourceMangaId, chapterId, chapterNumber, initialPage ->
                            navController.navigate(
                                MangaReaderRoute(
                                    mangaId = mangaId,
                                    mangaTitle = mangaTitle,
                                    coverUrl = coverUrl,
                                    sourceId = sourceId,
                                    sourceMangaId = sourceMangaId,
                                    chapterId = chapterId,
                                    chapterNumber = chapterNumber,
                                    initialPage = initialPage,
                                ),
                            )
                        },
                    )
                }
                entry<MangaReaderRoute> { route ->
                    val onBack = rememberGuardedPopBackStack(navController, route)
                    com.rajatsolankii.vortex.features.manga.MangaReaderScreen(
                        mangaId = route.mangaId,
                        mangaTitle = route.mangaTitle,
                        coverUrl = route.coverUrl,
                        sourceId = route.sourceId,
                        sourceMangaId = route.sourceMangaId,
                        initialChapterId = route.chapterId,
                        initialChapterNumber = route.chapterNumber,
                        initialPage = route.initialPage,
                        onBack = onBack,
                    )
                }
                entry<PersonDetailRoute> { route ->
                    PersonDestination(
                        route = route,
                        navController = navController,
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = LocalNavAnimatedContentScope.current,
                    )
                }
                entry<EntityBrowseRoute> { route ->
                    EntityDestination(route = route, navController = navController)
                }
                entry<StreamRoute> { route ->
                    StreamDestination(
                        route = route,
                        onLandscapeLoadingChanged = { visible ->
                            if (currentRoute == route) streamLandscapeLoadingVisible = visible
                        },
                        navController = navController,
                        p2pEnabled = p2pSettingsUiState.p2pEnabled,
                        openExternalPlayback = ::openExternalPlayback,
                        openExternalStreamUrl = ::openExternalStreamUrl,
                    )
                }
                entry<PlayerRoute>(
                    // Quick fades: leaving the player should feel instant, not slide the video away.
                    metadata = NavDisplay.transitionSpec {
                        fadeIn(animationSpec = tween(if (isIos) 220 else 160)) togetherWith
                            fadeOut(animationSpec = tween(if (isIos) 220 else 120))
                    } + NavDisplay.popTransitionSpec {
                        fadeIn(animationSpec = tween(if (isIos) 220 else 90)) togetherWith
                            fadeOut(animationSpec = tween(if (isIos) 220 else 90))
                    },
                ) { route ->
                    // Vortex & VortexAnime play directly inside the native player in fullscreen landscape.
                    if (!isIos) {
                        DisposableEffect(route) {
                            visiblePlayerEntries += 1
                            onDispose { visiblePlayerEntries -= 1 }
                        }
                    }
                    PlayerDestination(
                        route = route,
                        navController = navController,
                        externalPlayerId = playerSettingsUiState.externalPlayerId,
                        externalPlayerNotConfiguredText = externalPlayerNotConfiguredText,
                        externalPlayerFailedText = externalPlayerFailedText,
                        onExternalPlayerLaunch = { launch -> lastExternalPlayerLaunch = launch },
                        launchExternalPlayer = launchExternalPlayer,
                        openExternalStreamUrl = ::openExternalStreamUrl,
                        onOpenPartyMedia = ::openPartyMedia,
                        onOpenMeta = { preview ->
                            if (preview.type == "manga" || com.rajatsolankii.vortex.features.manga.MangaDiscoveryBackend.isAnilistMangaId(preview.id)) {
                                navController.navigate(
                                    MangaDetailRoute(
                                        id = preview.id,
                                        title = preview.name,
                                        coverUrl = preview.poster,
                                    ),
                                )
                            } else {
                                navController.navigate(
                                    DetailRoute(
                                        type = preview.type,
                                        id = preview.id,
                                        title = preview.name,
                                    ),
                                )
                            }
                        },
                    )
                }
                entry<CatalogRoute> { route ->
                    CatalogDestination(
                        route = route,
                        navController = navController,
                        onPosterLongClick = openPosterActions,
                    )
                }
                entry<XperienceHubRoute> { route ->
                    val onBack = rememberGuardedPopBackStack(navController, route)
                    com.rajatsolankii.vortex.features.xperience.XperienceHubDetailScreen(
                        hubId = route.hubId,
                        fallbackTitle = route.title,
                        onBack = onBack,
                        onOpenSourcesSettings = {
                            navController.navigate(
                                SettingsPageRoute(
                                    pageName = com.rajatsolankii.vortex.features.settings.SettingsPage.Sources.name,
                                    title = "Sources",
                                ),
                            )
                        },
                        onItemClick = { preview ->
                            navController.navigate(
                                DetailRoute(
                                    type = preview.type,
                                    id = preview.id,
                                    title = preview.name,
                                ),
                            )
                        },
                    )
                }
                entry<HomescreenSettingsRoute> { route ->
                    SettingsDestination(route, navController) { onBack ->
                        HomescreenSettingsScreen(onBack = onBack)
                    }
                }
                entry<MetaScreenSettingsRoute> { route ->
                    SettingsDestination(route, navController) { onBack ->
                        MetaScreenSettingsScreen(onBack = onBack)
                    }
                }
                entry<ContinueWatchingSettingsRoute> { route ->
                    SettingsDestination(route, navController) { onBack ->
                        ContinueWatchingSettingsScreen(onBack = onBack)
                    }
                }
                entry<SettingsPageRoute> { route ->
                    SettingsRootDestination(
                        route = route,
                        navController = navController,
                        useNativeNavigation = useNativeNavigation,
                        collectionsTitle = collectionsTitle,
                        onCheckForUpdates = if (AppFeaturePolicy.inAppUpdaterEnabled) {
                            { appUpdaterController.checkForUpdates(force = true, showNoUpdateFeedback = true) }
                        } else null,
                        onTestUpdateBanner = if (
                            AppFeaturePolicy.inAppUpdaterEnabled && AppUpdaterPlatform.isDebugBuild
                        ) appUpdaterController::showDebugTestUpdate else null,
                    )
                }
                entry<DownloadsRoute> { route ->
                    DownloadsDestination(
                        route = route,
                        navController = navController,
                        useNativeNavigation = useNativeNavigation,
                        onOpenDownload = ::openDownloadedItem,
                    )
                }
                entry<DownloadShowRoute> { route ->
                    DownloadShowDestination(
                        route = route,
                        navController = navController,
                        onOpenDownload = ::openDownloadedItem,
                    )
                }
                entry<AddonsSettingsRoute> { route ->
                    SettingsDestination(route, navController) { onBack ->
                        AddonsSettingsScreen(onBack = onBack)
                    }
                }
                if (AppFeaturePolicy.pluginsEnabled) {
                    entry<PluginsSettingsRoute> { route ->
                        SettingsDestination(route, navController) { onBack ->
                            PluginsSettingsScreen(onBack = onBack)
                        }
                    }
                }
                entry<PartyRoute> { route ->
                    SettingsDestination(route, navController) { onBack ->
                        PartyScreen(
                            initialCode = route.code,
                            onBack = onBack,
                            onWatch = ::openPartyMedia,
                        )
                    }
                }
                entry<AccountSettingsRoute> { route ->
                    SettingsDestination(route, navController) { onBack ->
                        AccountSettingsScreen(onBack = onBack)
                    }
                }
                entry<SupportersContributorsSettingsRoute> { route ->
                    SettingsDestination(route, navController) { onBack ->
                        if (AppFeaturePolicy.supportersContributorsPageEnabled) {
                            SupportersContributorsSettingsScreen(onBack = onBack)
                        } else {
                            LaunchedEffect(Unit) { onBack() }
                        }
                    }
                }
                entry<LicensesAttributionsSettingsRoute> { route ->
                    SettingsDestination(route, navController) { onBack ->
                        LicensesAttributionsSettingsScreen(onBack = onBack)
                    }
                }
                entry<CollectionsRoute> { route ->
                    CollectionsDestination(
                        route = route,
                        navController = navController,
                        newCollectionTitle = newCollectionTitle,
                    )
                }
                entry<CollectionEditorRoute> { route ->
                    CollectionEditorDestination(
                        route = route,
                        navController = navController,
                        useNativeNavigation = useNativeNavigation,
                    )
                }
                entry<CollectionEditorPageRoute> { route ->
                    CollectionEditorPageDestination(
                        route = route,
                        navController = navController,
                    )
                }
                entry<FolderDetailRoute> { route ->
                    FolderDestination(
                        route = route,
                        navController = navController,
                        onCatalogClick = onCatalogClick,
                    )
                }
                    }.let { provider ->
                        { key ->
                            routeDisposalDecorator.register(
                                key = key,
                                entry = if (posterNavigationEnabled) {
                                    posterNavigationEntry(key, provider(key), posterNavigation)
                                } else {
                                    provider(key)
                                },
                            )
                        }
                    },
                )
                }
            }
            }

            selectedPosterActionTarget?.let { posterActionTarget ->
                key(posterActionTarget) {
                    val preview = posterActionTarget.preview
                    val isSaved = LibraryRepository.isSaved(preview.id, preview.type)
                    val isWatched = WatchingState.isPosterWatched(
                        watchedKeys = watchedUiState.watchedKeys,
                        item = preview,
                        fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
                    )
                    val removesFromLibrary = isSaved &&
                        (posterActionTarget.libraryItem != null || !isRemoteLibrarySource)
                    NuvioPosterZoomActionOverlay(
                        imageUrl = selectedPosterAnchor?.imageUrl ?: preview.poster,
                        title = preview.name,
                        subtitle = preview.releaseInfo
                            ?.takeIf { it.isNotBlank() }
                            ?.let { formatReleaseDateForDisplay(it) }
                            ?: preview.type.replaceFirstChar { char ->
                                if (char.isLowerCase()) char.titlecase() else char.toString()
                            },
                        isWatched = isWatched,
                        anchor = selectedPosterAnchor,
                        actions = listOfNotNull(
                            PosterZoomOverlayAction(
                                icon = if (isSaved) Icons.Default.DeleteOutline else Icons.Default.Add,
                                label = if (isSaved) {
                                    stringResource(Res.string.hero_remove_from_library)
                                } else {
                                    stringResource(Res.string.hero_add_to_library)
                                },
                                isDestructive = removesFromLibrary,
                                exitAnimation = if (removesFromLibrary && !isRemoteLibrarySource) {
                                    PosterZoomOverlayExitAnimation.DISINTEGRATE
                                } else {
                                    PosterZoomOverlayExitAnimation.COLLAPSE
                                },
                                onSelected = {
                                    val libraryItem = posterActionTarget.libraryItem
                                        ?: preview.toLibraryItem(savedAtEpochMs = 0L)
                                    if (posterActionTarget.libraryItem != null) {
                                        val animationKey = posterActionTarget.libraryListKey
                                            ?.let { listKey -> librarySectionItemKey(listKey, libraryItem) }
                                        if (isRemoteLibrarySource) {
                                            coroutineScope.launch {
                                                val listKey = posterActionTarget.libraryListKey
                                                val removeMembership: suspend (Set<TrackingProviderId>) ->
                                                    TrackingMembershipApplyResult = { confirmedProviders ->
                                                    if (listKey.isNullOrBlank()) {
                                                        val currentMembership = LibraryRepository.getMembershipSnapshot(libraryItem)
                                                        LibraryRepository.applyMembershipChanges(
                                                            item = libraryItem,
                                                            desiredMembership = currentMembership.mapValues { false },
                                                            confirmedRemovalProviders = confirmedProviders,
                                                        )
                                                    } else {
                                                        LibraryRepository.removeFromList(
                                                            item = libraryItem,
                                                            listKey = listKey,
                                                            confirmedRemovalProviders = confirmedProviders,
                                                        )
                                                    }
                                                }
                                                val removeMembershipWithAnimation:
                                                    suspend (Set<TrackingProviderId>) -> TrackingMembershipApplyResult =
                                                    { confirmedProviders ->
                                                        val request = if (removesFromLibrary) {
                                                            animationKey?.let(libraryDisintegrationRequests::arm)
                                                        } else {
                                                            null
                                                        }
                                                        try {
                                                            removeMembership(confirmedProviders).also { result ->
                                                                if (result.requiresRemovalConfirmation && request != null) {
                                                                    libraryDisintegrationRequests.cancel(request)
                                                                }
                                                            }
                                                        } catch (error: Throwable) {
                                                            request?.let(libraryDisintegrationRequests::cancel)
                                                            throw error
                                                        }
                                                    }
                                                executeTrackingMembershipOperation(
                                                    operation = { removeMembershipWithAnimation(emptySet()) },
                                                    onSuccess = { result ->
                                                        if (result.requiresRemovalConfirmation) {
                                                            pendingTrackingRemoval = PendingTrackingMembershipRemoval(
                                                                itemTitle = libraryItem.name,
                                                                confirmations = result.requiredRemovalConfirmations,
                                                                retry = removeMembershipWithAnimation,
                                                                onApplied = {},
                                                                onFailure = { error ->
                                                                    NuvioToastController.show(
                                                                        error.message
                                                                            ?: trackingListsUpdateFailedMessage,
                                                                    )
                                                                },
                                                            )
                                                        }
                                                    },
                                                    onFailure = { error ->
                                                        NuvioToastController.show(
                                                            error.message ?: trackingListsUpdateFailedMessage,
                                                        )
                                                    },
                                                )
                                            }
                                        } else {
                                            if (removesFromLibrary) {
                                                animationKey?.let(libraryDisintegrationRequests::arm)
                                            }
                                            LibraryRepository.remove(libraryItem.id)
                                        }
                                    } else {
                                        if (!isRemoteLibrarySource) {
                                            LibraryRepository.toggleLocalSaved(libraryItem)
                                        } else {
                                            pickerItem = libraryItem
                                            pickerTitle = preview.name
                                            pickerTabs = LibraryRepository.libraryListTabs(libraryItem)
                                            pickerMembership = pickerTabs.associate { it.key to false }
                                            pickerPending = true
                                            pickerError = null
                                            showLibraryListPicker = true
                                            coroutineScope.launch {
                                                runCatching {
                                                    val snapshot = LibraryRepository.getMembershipSnapshot(libraryItem)
                                                    val tabs = LibraryRepository.libraryListTabs(libraryItem)
                                                    pickerTabs = tabs
                                                    pickerMembership = tabs.associate { tab ->
                                                        tab.key to (snapshot[tab.key] == true)
                                                    }
                                                }.onFailure { error ->
                                                    pickerError = error.message ?: getString(Res.string.trakt_lists_load_failed)
                                                }
                                                pickerPending = false
                                            }
                                        }
                                    }
                                },
                            ),
                            PosterZoomOverlayAction(
                                icon = if (isWatched) Icons.Default.CheckCircle else Icons.Default.CheckCircleOutline,
                                label = if (isWatched) {
                                    stringResource(Res.string.hero_mark_unwatched)
                                } else {
                                    stringResource(Res.string.hero_mark_watched)
                                },
                                onSelected = {
                                    coroutineScope.launch {
                                        WatchingActions.togglePosterWatched(preview)
                                    }
                                },
                            ),
                            // Nothing can be downloaded before a title is out.
                            PosterZoomOverlayAction(
                                icon = Icons.Default.Download,
                                label = "Download",
                                onSelected = { homeDownloadRequest = preview.downloadRequest() },
                            ).takeUnless {
                                preview.isUnreleased(
                                    com.rajatsolankii.vortex.features.watchprogress.CurrentDateProvider.todayIsoDate(),
                                )
                            },
                        ),
                        hazeState = posterOverlayHazeState,
                        onDismissed = {
                            selectedPosterActionTarget = null
                            selectedPosterAnchor = null
                        },
                    )
                }
            }

            selectedContinueWatchingForActions?.let { item ->
                selectedContinueWatchingZoomAnchor?.let { anchor ->
                    key(item.videoId, anchor) {
                        val showManualPlayOption = streamAutoPlayEnabled && canSelectContinueWatchingStreams(item)
                        val showDetailsOption = !item.isCloudLibraryContinueWatchingItem()
                        NuvioPosterZoomActionOverlay(
                            imageUrl = cloudLibraryDisplayArtworkUrl(anchor.imageUrl ?: item.poster ?: item.imageUrl),
                            title = item.title,
                            subtitle = localizedContinueWatchingSubtitle(item),
                            blurred = item.shouldBlurContinueWatchingArtwork(
                                blurUnwatchedEpisodes = continueWatchingPreferencesUiState.blurNextUp,
                                useEpisodeThumbnails = continueWatchingPreferencesUiState.useEpisodeThumbnails,
                                artworkUrl = anchor.imageUrl ?: item.poster ?: item.imageUrl,
                            ),
                            depthSurface = NuvioCardDepthSurface.ContinueWatching,
                            anchor = anchor,
                            actions = buildList {
                                if (showDetailsOption) {
                                    add(
                                        PosterZoomOverlayAction(
                                            icon = Icons.Default.Info,
                                            label = stringResource(Res.string.cw_action_go_to_details),
                                            onSelected = {
                                                navController.navigate(
                                                    DetailRoute(
                                                        type = item.parentMetaType,
                                                        id = item.parentMetaId,
                                                        title = item.title,
                                                    ),
                                                )
                                            },
                                        ),
                                    )
                                }
                                if (showManualPlayOption) {
                                    add(
                                        PosterZoomOverlayAction(
                                            icon = Icons.Default.PlayArrow,
                                            label = stringResource(Res.string.play_manually),
                                            onSelected = { onContinueWatchingPlayManually(item) },
                                        ),
                                    )
                                }
                                if (!item.isNextUp && canPlayContinueWatching(item)) {
                                    add(
                                        PosterZoomOverlayAction(
                                            icon = Icons.Default.Replay,
                                            label = stringResource(Res.string.cw_action_start_from_beginning),
                                            onSelected = { onContinueWatchingStartFromBeginning(item) },
                                        ),
                                    )
                                }
                                if (item.canMarkWatched()) {
                                    add(
                                        PosterZoomOverlayAction(
                                            icon = Icons.Default.CheckCircle,
                                            label = stringResource(Res.string.hero_mark_watched),
                                            onSelected = { onContinueWatchingMarkWatched(item) },
                                        ),
                                    )
                                }
                                if (showDetailsOption) {
                                    add(
                                        PosterZoomOverlayAction(
                                            icon = Icons.Default.Download,
                                            label = "Download",
                                            onSelected = { homeDownloadRequest = item.downloadRequest() },
                                        ),
                                    )
                                }
                                add(
                                    PosterZoomOverlayAction(
                                        icon = Icons.Default.DeleteOutline,
                                        label = stringResource(Res.string.cw_action_remove),
                                        isDestructive = true,
                                        onSelected = { onContinueWatchingRemove(item) },
                                    ),
                                )
                            },
                            hazeState = posterOverlayHazeState,
                            onDismissed = {
                                selectedContinueWatchingForActions = null
                                selectedContinueWatchingZoomAnchor = null
                            },
                        )
                    }
                }
            }

            NuvioContinueWatchingActionSheet(
                item = selectedContinueWatchingForActions.takeIf { selectedContinueWatchingZoomAnchor == null },
                showManualPlayOption = streamAutoPlayEnabled &&
                    selectedContinueWatchingForActions?.let(::canSelectContinueWatchingStreams) == true,
                showDetailsOption = selectedContinueWatchingForActions?.isCloudLibraryContinueWatchingItem() != true,
                onDismiss = { selectedContinueWatchingForActions = null },
                onOpenDetails = {
                    selectedContinueWatchingForActions?.let { item ->
                        navController.navigate(
                            DetailRoute(
                                type = item.parentMetaType,
                                id = item.parentMetaId,
                                title = item.title,
                            ),
                        )
                    }
                },
                onStartFromBeginning = selectedContinueWatchingForActions
                    ?.takeIf { !it.isNextUp && canPlayContinueWatching(it) }
                    ?.let { item -> { onContinueWatchingStartFromBeginning(item) } },
                onPlayManually = selectedContinueWatchingForActions
                    ?.let { item -> { onContinueWatchingPlayManually(item) } },
                onMarkWatched = selectedContinueWatchingForActions
                    ?.takeIf { it.canMarkWatched() }
                    ?.let { item -> { onContinueWatchingMarkWatched(item) } },
                onRemove = {
                    selectedContinueWatchingForActions?.let(onContinueWatchingRemove)
                },
                onDownload = selectedContinueWatchingForActions
                    ?.takeIf { !it.isCloudLibraryContinueWatchingItem() }
                    ?.let { item -> { homeDownloadRequest = item.downloadRequest() } },
            )

            homeDownloadRequest?.let { request ->
                key(request) {
                    DownloadRequestSheet(request = request, onDismiss = { homeDownloadRequest = null })
                }
            }

            TrackingListPickerDialog(
                visible = showLibraryListPicker,
                title = pickerTitle,
                tabs = pickerTabs,
                membership = pickerMembership,
                isPending = pickerPending,
                errorMessage = pickerError,
                onToggle = { listKey ->
                    pickerMembership = toggleTrackingLibraryMembership(
                        tabs = pickerTabs,
                        membership = pickerMembership,
                        key = listKey,
                    )
                },
                onDismiss = {
                    if (!pickerPending) {
                        showLibraryListPicker = false
                        pickerItem = null
                        pickerError = null
                    }
                },
                onSave = {
                    val item = pickerItem ?: return@TrackingListPickerDialog
                    coroutineScope.launch {
                        pickerPending = true
                        pickerError = null
                        val desiredMembership = pickerMembership.toMap()
                        val applyMembership: suspend (Set<TrackingProviderId>) ->
                            TrackingMembershipApplyResult = { confirmedProviders ->
                            LibraryRepository.applyMembershipChanges(
                                item = item,
                                desiredMembership = desiredMembership,
                                confirmedRemovalProviders = confirmedProviders,
                            )
                        }
                        val completeMembershipUpdate: suspend (TrackingMembershipApplyResult) -> Unit = { result ->
                            showTrackingMembershipRewriteFeedback(result)
                            showLibraryListPicker = false
                            pickerItem = null
                            pickerError = null
                        }
                        executeTrackingMembershipOperation(
                            operation = { applyMembership(emptySet()) },
                            onSuccess = { result ->
                                if (result.requiresRemovalConfirmation) {
                                    pendingTrackingRemoval = PendingTrackingMembershipRemoval(
                                        itemTitle = item.name,
                                        confirmations = result.requiredRemovalConfirmations,
                                        retry = applyMembership,
                                        onApplied = completeMembershipUpdate,
                                        onFailure = { error ->
                                            pickerError = error.message ?: trackingListsUpdateFailedMessage
                                        },
                                    )
                                } else {
                                    completeMembershipUpdate(result)
                                }
                            },
                            onFailure = { error ->
                                pickerError = error.message ?: trackingListsUpdateFailedMessage
                            },
                        )
                        pickerPending = false
                    }
                },
            )

            TrackingMembershipRemovalConfirmationHost(
                pending = pendingTrackingRemoval,
                onPendingChange = { pendingTrackingRemoval = it },
            )

            NuvioStatusModal(
                title = stringResource(Res.string.app_exit_title),
                message = stringResource(Res.string.app_exit_message),
                isVisible = showExitConfirmation,
                confirmText = stringResource(Res.string.action_yes),
                dismissText = stringResource(Res.string.action_no),
                onConfirm = {
                    showExitConfirmation = false
                    platformExitApp()
                },
                onDismiss = {
                    showExitConfirmation = false
                },
            )

            androidx.compose.animation.AnimatedVisibility(
                visibleState = launchOverlayState,
                enter = fadeIn(androidx.compose.animation.core.tween(180)),
                exit = fadeOut(androidx.compose.animation.core.tween(280)),
            ) {
                AppLaunchOverlay(
                    profile = launchOverlayProfile,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (profileSwitchLoading) {
                LaunchedEffect(Unit) {
                    kotlinx.coroutines.delay(1200)
                    profileSwitchLoading = false
                }
            }

            NuvioFloatingPrompt(
                visible = resumePromptItem != null,
                imageUrl = resumePromptItem?.poster ?: resumePromptItem?.imageUrl,
                title = resumePromptItem?.title.orEmpty(),
                subtitle = resumePromptItem?.let { localizedContinueWatchingSubtitle(it) }.orEmpty(),
                progressFraction = resumePromptItem?.progressFraction ?: 0f,
                actionLabel = stringResource(Res.string.resume_prompt_action),
                onAction = {
                    val item = resumePromptItem ?: return@NuvioFloatingPrompt
                    resumePromptItem = null
                    openContinueWatching(item, false, false)
                },
                onDismiss = { resumePromptItem = null },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(15f),
            )

            NuvioToastHost(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .zIndex(20f),
            )

            }
        }
}

private const val LAUNCH_OVERLAY_MAX_WAIT_MS = 1_800L

private fun AppRoute?.drawsUnderVerticalBar(selectedTab: AppScreenTab): Boolean =
    when (this) {
        is DetailRoute, is StreamRoute, is PlayerRoute -> true
        is TabsRoute -> selectedTab == AppScreenTab.Home || selectedTab == AppScreenTab.Mood || selectedTab == AppScreenTab.Library
        else -> false
    }

private fun com.rajatsolankii.vortex.features.home.MetaPreview.downloadRequest(): DownloadRequest {
    val ref = DownloadTitleRef(type = type, metaId = id, title = name, logo = logo, poster = poster, background = banner)
    return if (ref.isMovie) DownloadRequest.Movie(ref) else DownloadRequest.PickSeason(ref)
}

private fun ContinueWatchingItem.downloadRequest(): DownloadRequest {
    val ref = DownloadTitleRef(
        type = parentMetaType,
        metaId = parentMetaId,
        title = title,
        logo = logo,
        poster = poster,
        background = background,
    )
    val season = seasonNumber
    val episode = episodeNumber
    if (ref.isMovie || season == null || episode == null) return DownloadRequest.Movie(ref)
    return DownloadRequest.Episodes(
        title = ref,
        episodes = listOf(
            DownloadEpisodeRef(
                videoId = videoId,
                season = season,
                episode = episode,
                title = episodeTitle,
                thumbnail = episodeThumbnail,
            ),
        ),
        label = listOfNotNull("S$season E$episode", episodeTitle?.takeIf { it.isNotBlank() }).joinToString(" · "),
    )
}
