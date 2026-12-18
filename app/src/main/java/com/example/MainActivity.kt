package com.example

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.auth.authStateFlow
import com.example.auth.findActivity
import com.example.auth.signOut
import com.example.core.configureAppCheck
import com.example.data.ai.AppearanceVerifier
import com.example.data.model.CameraMode
import com.example.data.model.CaptureFlowState
import com.example.data.model.ConfidenceTier
import com.example.data.model.UiState
import com.example.data.model.VerificationMethod
import com.example.data.repository.TallyRepository
import com.example.ui.TallyViewModel
import com.example.ui.components.AccountSettingsSheet
import com.example.ui.components.SessionTagSheet
import com.example.ui.components.VerificationBottomSheet
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.PeopleScreen
import com.example.ui.screens.PersonDetailScreen
import com.example.ui.screens.VerifyScreen
import com.example.ui.theme.LocalStudioColors
import com.example.ui.theme.TallyCamTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

const val ROUTE_VERIFY = "verify"
const val ROUTE_PEOPLE = "people"
const val ROUTE_HISTORY = "history"
const val ROUTE_PERSON_DETAIL = "person_detail/{personId}"

private data class TopDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String,
)

private val TOP_DESTINATIONS = listOf(
    TopDestination(
        route = ROUTE_VERIFY,
        labelRes = R.string.nav_verify,
        selectedIcon = Icons.Rounded.CenterFocusStrong,
        unselectedIcon = Icons.Outlined.CenterFocusStrong,
        tag = "nav_tab_verify",
    ),
    TopDestination(
        route = ROUTE_PEOPLE,
        labelRes = R.string.nav_people,
        selectedIcon = Icons.Rounded.Groups,
        unselectedIcon = Icons.Outlined.Groups,
        tag = "nav_tab_people",
    ),
    TopDestination(
        route = ROUTE_HISTORY,
        labelRes = R.string.nav_history,
        selectedIcon = Icons.Rounded.History,
        unselectedIcon = Icons.Outlined.History,
        tag = "nav_tab_history",
    ),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure App Check with launch intent before rendering UI or invoking Firebase.
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )

        setContent {
            TallyCamRoot()
        }
    }
}

@Composable
private fun TallyCamRoot() {
    val auth = remember { Firebase.auth }
    val authFlow = remember(auth) { auth.authStateFlow() }
    val currentUser by authFlow.collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        TallyCamTheme(darkTheme = true) {
            SyncSystemBars(useDarkIcons = false)
            AuthScreen(onAuthSuccess = { /* AuthStateListener updates currentUser reactively */ })
        }
    } else {
        // Key composition and ViewModel by uid so sign-out/account switches dispose listeners cleanly.
        key(user.uid) {
            AuthenticatedShell(user = user)
        }
    }
}

@Composable
private fun AuthenticatedShell(user: FirebaseUser) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManagerLazy = remember(context) { lazy { CredentialManager.create(context) } }

    val viewModel: TallyViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                TallyViewModel(
                    appContext = app.applicationContext,
                    repository = TallyRepository(
                        dbProvider = { FirebaseFirestore.getInstance(databaseId) },
                    ),
                    verifier = AppearanceVerifier(),
                    currentUserId = user.uid,
                    initialDisplayName = user.displayName,
                )
            }
        },
    )

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val peopleState by viewModel.peopleState.collectAsStateWithLifecycle()
    val appearancesState by viewModel.appearancesState.collectAsStateWithLifecycle()
    val stats by viewModel.rosterStats.collectAsStateWithLifecycle()
    val cameraMode by viewModel.cameraMode.collectAsStateWithLifecycle()
    val useFrontCamera by viewModel.useFrontCamera.collectAsStateWithLifecycle()
    val flashSetting by viewModel.flashSetting.collectAsStateWithLifecycle()
    val lowLight by viewModel.lowLightDetected.collectAsStateWithLifecycle()
    val captureFlow by viewModel.captureFlow.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val actionError by viewModel.actionError.collectAsStateWithLifecycle()
    val recentBanner by viewModel.recentBanner.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val peopleSort by viewModel.peopleSort.collectAsStateWithLifecycle()
    val historyFilter by viewModel.historyFilter.collectAsStateWithLifecycle()
    val historyTagFilter by viewModel.historyTagFilter.collectAsStateWithLifecycle()
    val portraitVersion by viewModel.portraitVersion.collectAsStateWithLifecycle()
    val useDarkTheme by viewModel.useDarkTheme.collectAsStateWithLifecycle()
    val showGrid by viewModel.showGrid.collectAsStateWithLifecycle()

    var showSessionSheet by remember { mutableStateOf(false) }
    var showAccountSheet by remember { mutableStateOf(false) }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_VERIFY
    val showTopNav = currentRoute in setOf(ROUTE_VERIFY, ROUTE_PEOPLE, ROUTE_HISTORY)
    val isVerifyRoute = currentRoute == ROUTE_VERIFY

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(actionError, captureFlow) {
        val msg = actionError ?: return@LaunchedEffect
        val isSheetOpen = captureFlow is CaptureFlowState.Verified ||
            captureFlow is CaptureFlowState.EnrollDirect ||
            captureFlow is CaptureFlowState.VerificationFailed
        if (!isSheetOpen) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearActionError()
        }
    }

    fun navigateTop(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun openPersonDetail(personId: String) {
        navController.navigate("person_detail/$personId")
    }

    val peopleList = (peopleState as? UiState.Success)?.data.orEmpty()
    val appearancesList = (appearancesState as? UiState.Success)?.data.orEmpty()
    val userPhotoUrl = user.photoUrl?.toString()

    TallyCamTheme(darkTheme = useDarkTheme) {
        val studio = LocalStudioColors.current
        SyncSystemBars(useDarkIcons = !useDarkTheme && !isVerifyRoute)

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp
            val isExpanded = maxWidth >= 840.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (useRail && showTopNav) {
                    NavigationRail(
                        containerColor = if (isVerifyRoute) {
                            studio.cameraBackdrop
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        modifier = Modifier.navigationBarsPadding(),
                    ) {
                        TOP_DESTINATIONS.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTop(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes),
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.tag),
                            )
                        }
                    }
                }

                Scaffold(
                    modifier = Modifier.weight(1f),
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (!useRail && showTopNav) {
                            val barBg = if (isVerifyRoute) {
                                studio.cameraBackdrop
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            }
                            NavigationBar(
                                containerColor = barBg,
                                windowInsets = WindowInsets.navigationBars,
                                tonalElevation = 0.dp,
                            ) {
                                TOP_DESTINATIONS.forEach { dest ->
                                    val selected = currentRoute == dest.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTop(dest.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = stringResource(dest.labelRes),
                                            )
                                        },
                                        label = { Text(stringResource(dest.labelRes)) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = if (isVerifyRoute) studio.cameraBackdrop else MaterialTheme.colorScheme.onPrimaryContainer,
                                            selectedTextColor = if (isVerifyRoute) studio.verifiedAccent else MaterialTheme.colorScheme.primary,
                                            indicatorColor = if (isVerifyRoute) studio.verifiedAccent else MaterialTheme.colorScheme.primaryContainer,
                                            unselectedIconColor = if (isVerifyRoute) studio.cameraHudMuted else MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = if (isVerifyRoute) studio.cameraHudMuted else MaterialTheme.colorScheme.onSurfaceVariant,
                                        ),
                                        modifier = Modifier.testTag(dest.tag),
                                    )
                                }
                            }
                        }
                    },
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .then(if (!showTopNav) Modifier.navigationBarsPadding() else Modifier),
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = ROUTE_VERIFY,
                            enterTransition = { fadeIn(animationSpec = tween(150)) },
                            exitTransition = { fadeOut(animationSpec = tween(150)) },
                        ) {
                            composable(ROUTE_VERIFY) {
                                VerifyScreen(
                                    stats = stats,
                                    activeSessionTag = settings.activeSessionTag,
                                    cameraMode = cameraMode,
                                    useFrontCamera = useFrontCamera,
                                    flashSetting = flashSetting,
                                    showGrid = showGrid,
                                    lowLightDetected = lowLight,
                                    captureFlow = captureFlow,
                                    recentBanner = recentBanner,
                                    userPhotoUrl = userPhotoUrl,
                                    userDisplayName = user.displayName,
                                    onModeChange = viewModel::setCameraMode,
                                    onToggleLens = viewModel::toggleCameraLens,
                                    onCycleFlash = viewModel::cycleFlashSetting,
                                    onLowLightChanged = viewModel::updateLowLight,
                                    onCapturedBitmap = { bmp -> viewModel.handleCapturedBitmap(bmp) },
                                    onPickedPhotoUri = { uri -> viewModel.handlePickedPhotoUri(uri) },
                                    onCancelAnalysis = viewModel::dismissCaptureFlow,
                                    onOpenSessionSheet = { showSessionSheet = true },
                                    onOpenAccountSheet = { showAccountSheet = true },
                                    onUndoBanner = viewModel::undoRecentBanner,
                                    onViewPerson = { personId -> openPersonDetail(personId) },
                                )
                            }

                            composable(ROUTE_PEOPLE) {
                                PeopleScreen(
                                    userId = user.uid,
                                    peopleState = peopleState,
                                    appearances = appearancesList,
                                    stats = stats,
                                    searchQuery = searchQuery,
                                    sort = peopleSort,
                                    portraitVersion = portraitVersion,
                                    userPhotoUrl = userPhotoUrl,
                                    userDisplayName = user.displayName,
                                    isExpanded = isExpanded,
                                    isSaving = isSaving,
                                    onSearchChange = viewModel::updateSearchQuery,
                                    onSortChange = viewModel::updatePeopleSort,
                                    onPersonClick = ::openPersonDetail,
                                    onVerifyWithCamera = {
                                        viewModel.setCameraMode(CameraMode.VERIFY)
                                        navigateTop(ROUTE_VERIFY)
                                    },
                                    onEnrollWithCamera = {
                                        viewModel.setCameraMode(CameraMode.ENROLL)
                                        navigateTop(ROUTE_VERIFY)
                                    },
                                    onEnrollFromPhoto = { uri ->
                                        viewModel.handlePickedPhotoUri(uri, forceEnroll = true)
                                    },
                                    onOpenAccountSheet = { showAccountSheet = true },
                                    onUpdatePerson = viewModel::updatePersonProfile,
                                    onDeletePerson = viewModel::deletePerson,
                                    onDeleteAppearance = viewModel::deleteAppearanceEntry,
                                    onManualLogPerson = { person, note ->
                                        viewModel.confirmAppearance(
                                            person = person,
                                            capturedBitmap = null,
                                            method = VerificationMethod.MANUAL,
                                            confidenceTier = ConfidenceTier.HIGH,
                                            confidencePercent = 100,
                                            aiSummary = null,
                                            sessionTag = settings.activeSessionTag,
                                            note = note,
                                        )
                                    },
                                )
                            }

                            composable(ROUTE_HISTORY) {
                                HistoryScreen(
                                    appearancesState = appearancesState,
                                    people = peopleList,
                                    filter = historyFilter,
                                    selectedTag = historyTagFilter,
                                    userPhotoUrl = userPhotoUrl,
                                    userDisplayName = user.displayName,
                                    onFilterChange = viewModel::updateHistoryFilter,
                                    onTagFilterChange = viewModel::updateHistoryTagFilter,
                                    onOpenPerson = ::openPersonDetail,
                                    onOpenCamera = {
                                        viewModel.setCameraMode(CameraMode.VERIFY)
                                        navigateTop(ROUTE_VERIFY)
                                    },
                                    onOpenAccountSheet = { showAccountSheet = true },
                                )
                            }

                            composable(
                                route = ROUTE_PERSON_DETAIL,
                                arguments = listOf(navArgument("personId") { type = NavType.StringType }),
                            ) { entry ->
                                val personId = entry.arguments?.getString("personId").orEmpty()
                                val person = peopleList.firstOrNull { it.id == personId }
                                val personEntries = remember(appearancesList, personId) {
                                    appearancesList.filter { it.personId == personId }
                                }
                                PersonDetailScreen(
                                    userId = user.uid,
                                    person = person,
                                    appearances = personEntries,
                                    portraitVersion = portraitVersion,
                                    isSaving = isSaving,
                                    onBack = { navController.popBackStack() },
                                    onVerifyWithCamera = {
                                        viewModel.setCameraMode(CameraMode.VERIFY)
                                        navigateTop(ROUTE_VERIFY)
                                    },
                                    onManualLog = { target, note ->
                                        viewModel.confirmAppearance(
                                            person = target,
                                            capturedBitmap = null,
                                            method = VerificationMethod.MANUAL,
                                            confidenceTier = ConfidenceTier.HIGH,
                                            confidencePercent = 100,
                                            aiSummary = null,
                                            sessionTag = settings.activeSessionTag,
                                            note = note,
                                        )
                                    },
                                    onUpdatePerson = viewModel::updatePersonProfile,
                                    onDeletePerson = viewModel::deletePerson,
                                    onDeleteAppearance = viewModel::deleteAppearanceEntry,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Verification & enrollment modal sheet (accessible from Verify camera or People photo import)
        if (captureFlow is CaptureFlowState.Verified ||
            captureFlow is CaptureFlowState.EnrollDirect ||
            captureFlow is CaptureFlowState.VerificationFailed
        ) {
            VerificationBottomSheet(
                userId = user.uid,
                captureFlow = captureFlow,
                roster = peopleList,
                portraitVersion = portraitVersion,
                activeSessionTag = settings.activeSessionTag,
                cooldownMinutes = settings.cooldownMinutes.toInt(),
                isSaving = isSaving,
                errorMessage = actionError,
                onDismiss = viewModel::dismissCaptureFlow,
                onRetryAi = viewModel::retryAiVerification,
                onConfirmAppearance = { person, bitmap, method, tier, pct, summary, note ->
                    viewModel.confirmAppearance(
                        person = person,
                        capturedBitmap = bitmap,
                        method = method,
                        confidenceTier = tier,
                        confidencePercent = pct,
                        aiSummary = summary,
                        sessionTag = settings.activeSessionTag,
                        note = note,
                    )
                },
                onEnrollNew = { bitmap, name, label, notes, consent, checkInNote ->
                    viewModel.enrollNewPerson(
                        bitmap = bitmap,
                        fullName = name,
                        label = label,
                        notes = notes,
                        consentRecorded = consent,
                        sessionTag = settings.activeSessionTag,
                        checkInNote = checkInNote,
                    )
                },
            )
        }

        if (showSessionSheet) {
            val recentTags = remember(appearancesList) {
                appearancesList.mapNotNull { it.sessionTag.takeIf { t -> t.isNotBlank() } }.distinct()
            }
            SessionTagSheet(
                currentTag = settings.activeSessionTag,
                recentTags = recentTags,
                onSelectTag = viewModel::setActiveSessionTag,
                onDismiss = { showSessionSheet = false },
            )
        }

        if (showAccountSheet) {
            AccountSettingsSheet(
                displayName = user.displayName,
                email = user.email,
                photoUrl = userPhotoUrl,
                useDarkTheme = useDarkTheme,
                showGrid = showGrid,
                cooldownMinutes = settings.cooldownMinutes.toInt(),
                onDarkThemeChange = viewModel::setDarkTheme,
                onShowGridChange = viewModel::setShowGrid,
                onCooldownChange = viewModel::setCooldownMinutes,
                onSignOut = { signOut(credentialManagerLazy.value, scope) },
                onDismiss = { showAccountSheet = false },
            )
        }
    }
}

@Composable
private fun SyncSystemBars(useDarkIcons: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val activity = LocalContext.current.findActivity() ?: return
    LaunchedEffect(view, useDarkIcons) {
        val controller = WindowCompat.getInsetsController(activity.window, view)
        if (controller.isAppearanceLightStatusBars != useDarkIcons) {
            controller.isAppearanceLightStatusBars = useDarkIcons
        }
        if (controller.isAppearanceLightNavigationBars != useDarkIcons) {
            controller.isAppearanceLightNavigationBars = useDarkIcons
        }
    }
}
