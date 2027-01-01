package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.configureAppCheck
import com.example.auth.GoogleSignInScreen
import com.example.auth.signOutGoogleAccount
import com.example.data.AuditDatabase
import com.example.data.CloudRepository
import com.example.model.AppTab
import com.example.model.AuditReport
import com.example.model.AuditSectorProfile
import com.example.model.ProfileLoadState
import com.example.model.ScanUiState
import com.example.model.TargetType
import com.example.ui.AuditViewModel
import com.example.ui.components.AlgerianFlagBackground
import com.example.ui.screens.AccountAndOwnerScreen
import com.example.ui.screens.AuthGateScreen
import com.example.ui.screens.GuideScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.ReportScreen
import com.example.ui.screens.ScannerScreen
import com.example.ui.screens.TargetsScreen
import com.example.ui.theme.WebGuardTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private const val ADMIN_BOOTSTRAP_EMAIL = "fo.fo921995@gmail.com"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb())
        )
        configureAppCheck(this, intent)
        setContent {
            WebGuardTheme(darkTheme = true) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AlgerianFlagBackground()
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = Color.Transparent
                    ) {
                        AppNavigation()
                    }
                }
            }
        }
    }
}

@Composable
fun AppNavigation() {
    val auth = remember { Firebase.auth }
    var currentUser by remember { mutableStateOf(auth.currentUser) }
    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        GoogleSignInScreen(
            onAuthSuccess = { currentUser = auth.currentUser }
        )
    } else {
        key(user.uid) {
            AuthenticatedWebGuardApp(currentUser = user)
        }
    }
}

@Composable
private fun AuthenticatedWebGuardApp(currentUser: FirebaseUser) {
    val uid = currentUser.uid
    val isAdminUser = currentUser.email.equals(ADMIN_BOOTSTRAP_EMAIL, ignoreCase = true) &&
        currentUser.isEmailVerified

    val viewModel: AuditViewModel = viewModel(
        key = uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val firestore = FirebaseFirestore.getInstance(databaseId)
                val cloudRepo = CloudRepository(firestore)
                val localDb = AuditDatabase.getInstance(app)
                AuditViewModel(
                    cloudRepository = cloudRepo,
                    localDatabase = localDb,
                    currentUserId = uid,
                    currentUserEmail = currentUser.email,
                    currentUserDisplayName = currentUser.displayName,
                    isCurrentUserAdmin = isAdminUser
                )
            }
        }
    )

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val ownerAuthState by viewModel.ownerAuthState.collectAsStateWithLifecycle()
    val isAdminAccess by viewModel.isAdminAccessGranted.collectAsStateWithLifecycle()
    val isAdminConsoleActive by viewModel.isAdminConsoleActive.collectAsStateWithLifecycle()
    val adminOnboardingBypass by viewModel.adminOnboardingBypass.collectAsStateWithLifecycle()
    val authBusy by viewModel.authBusy.collectAsStateWithLifecycle()
    val authError by viewModel.authError.collectAsStateWithLifecycle()

    val onGoogleSignOut: () -> Unit = {
        signOutGoogleAccount(
            credentialManager = credentialManager,
            scope = scope
        )
    }

    when (val state = profileState) {
        ProfileLoadState.Loading -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = "Synchronisation du profil Firebase…",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            return
        }

        is ProfileLoadState.Error -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .padding(24.dp)
                        .widthIn(max = 500.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Erreur de connexion Firestore",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        OutlinedButton(
                            onClick = onGoogleSignOut,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Se déconnecter de Google")
                        }
                    }
                }
            }
            return
        }

        ProfileLoadState.NeedsOnboarding -> {
            if (!adminOnboardingBypass) {
                AuthGateScreen(
                    googleEmail = currentUser.email.orEmpty(),
                    googleDisplayName = currentUser.displayName.orEmpty(),
                    isAdminAccount = isAdminAccess,
                    ownerAuthState = ownerAuthState,
                    isBusy = authBusy,
                    errorMessage = authError,
                    onClearError = viewModel::clearAuthError,
                    onRegisterUser = viewModel::saveUserProfile,
                    onSetupOwner = viewModel::setupOwnerCredentials,
                    onLoginOwner = viewModel::loginOwner,
                    onUnlockCloudAdmin = viewModel::unlockCloudAdmin,
                    onGoogleSignOut = onGoogleSignOut
                )
                return
            }
        }

        is ProfileLoadState.Ready -> {
            // Proceed to main 213 WebGuard workspace
        }
    }

    val urlInput by viewModel.urlInput.collectAsStateWithLifecycle()
    val scanState by viewModel.scanState.collectAsStateWithLifecycle()
    val selectedSector by viewModel.selectedSector.collectAsStateWithLifecycle()
    val useAiScan by viewModel.useAiScan.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val selectedReport by viewModel.selectedReport.collectAsStateWithLifecycle()
    val findingFilter by viewModel.findingFilter.collectAsStateWithLifecycle()
    val historyQuery by viewModel.historyQuery.collectAsStateWithLifecycle()
    val allHistory by viewModel.historyReports.collectAsStateWithLifecycle()
    val filteredHistory by viewModel.filteredHistory.collectAsStateWithLifecycle()
    val targets by viewModel.targets.collectAsStateWithLifecycle()
    val triageMap by viewModel.selectedReportTriage.collectAsStateWithLifecycle()
    val selectedAiStack by viewModel.selectedAiStack.collectAsStateWithLifecycle()
    val globalAiState by viewModel.globalAiState.collectAsStateWithLifecycle()
    val findingAiStates by viewModel.findingAiStates.collectAsStateWithLifecycle()

    Crossfade(
        targetState = selectedReport,
        label = "screen_report_transition"
    ) { report ->
        if (report != null) {
            val isPinned = targets.any { it.host.equals(report.host, ignoreCase = true) }
            ReportScreen(
                report = report,
                filter = findingFilter,
                triageMap = triageMap,
                isTargetPinned = isPinned,
                isRescanning = scanState is ScanUiState.Scanning,
                selectedAiStack = selectedAiStack,
                globalAiState = globalAiState,
                findingAiStates = findingAiStates,
                shareTextProvider = viewModel::buildShareText,
                onFilterChange = viewModel::setFindingFilter,
                onSelectAiStack = viewModel::selectAiStack,
                onGenerateGlobalAiFix = { viewModel.generateGlobalAiRemediation(report) },
                onGenerateFindingAiFix = { finding ->
                    viewModel.generateFindingAiRemediation(report, finding)
                },
                onPinAsTarget = viewModel::pinCurrentReportAsTarget,
                onSetFindingStatus = { findingId, status ->
                    viewModel.setFindingTriageStatus(report.host, findingId, status)
                },
                onRescan = {
                    val target = report.targetUrl
                    viewModel.closeReport()
                    viewModel.runAudit(target)
                },
                onBack = viewModel::closeReport
            )
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavRail = maxWidth >= 700.dp

                if (useNavRail) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                    ) {
                        NavigationRail(
                            modifier = Modifier.fillMaxHeight(),
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.84f)
                        ) {
                            val showAdminTab = isAdminAccess || isAdminConsoleActive
                            AppTab.entries.forEach { tab ->
                                val selected = activeTab == tab
                                val tabLabel = if (tab == AppTab.ACCOUNT && showAdminTab) "Admin" else tab.labelFr
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { TabIcon(tab = tab, selected = selected, isAdmin = showAdminTab) },
                                    label = { Text(tabLabel) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                    ),
                                    modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                                )
                            }
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            TabContent(
                                activeTab = activeTab,
                                urlInput = urlInput,
                                scanState = scanState,
                                selectedSector = selectedSector,
                                useAiScan = useAiScan,
                                isAdminAccess = isAdminAccess,
                                isAdminConsoleActive = isAdminConsoleActive,
                                allHistory = allHistory,
                                filteredHistory = filteredHistory,
                                historyQuery = historyQuery,
                                onGoogleSignOut = onGoogleSignOut,
                                viewModel = viewModel
                            )
                        }
                    }
                } else {
                    Scaffold(
                        containerColor = Color.Transparent,
                        contentWindowInsets = WindowInsets.safeDrawing,
                        bottomBar = {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                val showAdminTab = isAdminAccess || isAdminConsoleActive
                                AppTab.entries.forEach { tab ->
                                    val selected = activeTab == tab
                                    val tabLabel = if (tab == AppTab.ACCOUNT && showAdminTab) "Admin" else tab.labelFr
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { viewModel.selectTab(tab) },
                                        icon = { TabIcon(tab = tab, selected = selected, isAdmin = showAdminTab) },
                                        label = {
                                            Text(
                                                text = tabLabel,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            TabContent(
                                activeTab = activeTab,
                                urlInput = urlInput,
                                scanState = scanState,
                                selectedSector = selectedSector,
                                useAiScan = useAiScan,
                                isAdminAccess = isAdminAccess,
                                isAdminConsoleActive = isAdminConsoleActive,
                                allHistory = allHistory,
                                filteredHistory = filteredHistory,
                                historyQuery = historyQuery,
                                onGoogleSignOut = onGoogleSignOut,
                                viewModel = viewModel
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabContent(
    activeTab: AppTab,
    urlInput: String,
    scanState: ScanUiState,
    selectedSector: AuditSectorProfile,
    useAiScan: Boolean,
    isAdminAccess: Boolean,
    isAdminConsoleActive: Boolean,
    allHistory: List<AuditReport>,
    filteredHistory: List<AuditReport>,
    historyQuery: String,
    onGoogleSignOut: () -> Unit,
    viewModel: AuditViewModel
) {
    Crossfade(targetState = activeTab, label = "tab_content_transition") { tab ->
        when (tab) {
            AppTab.SCANNER -> ScannerScreen(
                urlInput = urlInput,
                scanState = scanState,
                selectedSector = selectedSector,
                useAiScan = useAiScan,
                isAdminAccess = isAdminAccess || isAdminConsoleActive,
                recentReports = allHistory,
                onUrlChange = viewModel::onUrlChange,
                onSelectSector = viewModel::selectSectorProfile,
                onToggleAiScan = viewModel::toggleUseAiScan,
                onStartScan = { overrideUrl -> viewModel.runAudit(overrideUrl = overrideUrl) },
                onOpenReport = viewModel::openReport,
                onViewAllHistory = { viewModel.selectTab(AppTab.HISTORY) },
                onOpenAdmin = { viewModel.selectTab(AppTab.ACCOUNT) }
            )
            AppTab.TARGETS -> {
                val targets by viewModel.targets.collectAsStateWithLifecycle()
                val targetBusy by viewModel.targetBusy.collectAsStateWithLifecycle()
                val targetFeedback by viewModel.targetFeedback.collectAsStateWithLifecycle()
                val targetError by viewModel.targetError.collectAsStateWithLifecycle()
                TargetsScreen(
                    targets = targets,
                    isBusy = targetBusy || scanState is ScanUiState.Scanning,
                    feedbackMessage = targetFeedback,
                    errorMessage = targetError,
                    onClearFeedback = viewModel::clearTargetFeedback,
                    onClearError = viewModel::clearTargetError,
                    onAddTarget = viewModel::addTarget,
                    onScanTarget = { target ->
                        val targetSector = when (target.type) {
                            TargetType.BANKING -> AuditSectorProfile.BANKING
                            TargetType.GOVERNMENT -> AuditSectorProfile.GOVERNMENT
                            else -> AuditSectorProfile.AUTO
                        }
                        viewModel.selectTab(AppTab.SCANNER)
                        viewModel.runAudit(overrideUrl = target.url, overrideSector = targetSector)
                    },
                    onVerifyTarget = viewModel::verifyTarget,
                    onUpdateTargetSchedule = viewModel::updateTargetSchedule,
                    onDeleteTarget = viewModel::deleteTarget
                )
            }
            AppTab.HISTORY -> HistoryScreen(
                reports = filteredHistory,
                query = historyQuery,
                hasAnySaved = allHistory.isNotEmpty(),
                onQueryChange = viewModel::onHistoryQueryChange,
                onOpenReport = viewModel::openReport,
                onDeleteReport = viewModel::deleteReport,
                onClearAll = viewModel::clearHistory
            )
            AppTab.GUIDE -> {
                val guideSubTab by viewModel.guideSubTab.collectAsStateWithLifecycle()
                val checklistCategory by viewModel.checklistCategory.collectAsStateWithLifecycle()
                val checkedIds by viewModel.checkedChecklistIds.collectAsStateWithLifecycle()
                val hardeningOptions by viewModel.hardeningOptions.collectAsStateWithLifecycle()
                GuideScreen(
                    subTab = guideSubTab,
                    checklistCategory = checklistCategory,
                    checkedIds = checkedIds,
                    hardeningOptions = hardeningOptions,
                    onSubTabChange = viewModel::selectGuideSubTab,
                    onCategoryChange = viewModel::selectChecklistCategory,
                    onToggleChecklistItem = viewModel::toggleChecklistItem,
                    onResetChecklist = viewModel::resetChecklist,
                    onUpdateHardeningOptions = viewModel::updateHardeningOptions
                )
            }
            AppTab.ACCOUNT -> {
                val activeUser by viewModel.activeUser.collectAsStateWithLifecycle()
                val ownerAuthState by viewModel.ownerAuthState.collectAsStateWithLifecycle()
                val filteredUsers by viewModel.filteredRegisteredUsers.collectAsStateWithLifecycle()
                val registeredUsers by viewModel.registeredUsers.collectAsStateWithLifecycle()
                val ownerSearchQuery by viewModel.ownerSearchQuery.collectAsStateWithLifecycle()
                val authBusy by viewModel.authBusy.collectAsStateWithLifecycle()
                val authError by viewModel.authError.collectAsStateWithLifecycle()
                val accountFeedback by viewModel.accountFeedback.collectAsStateWithLifecycle()
                AccountAndOwnerScreen(
                    googleEmail = viewModel.currentUserEmail.orEmpty(),
                    isAdminAccess = isAdminAccess,
                    isAdminConsoleActive = isAdminConsoleActive,
                    activeUser = activeUser,
                    ownerAuthState = ownerAuthState,
                    filteredUsers = filteredUsers,
                    totalUsersCount = registeredUsers.size,
                    totalScansCount = allHistory.size,
                    ownerSearchQuery = ownerSearchQuery,
                    isBusy = authBusy,
                    errorMessage = authError,
                    feedbackMessage = accountFeedback,
                    onClearError = viewModel::clearAuthError,
                    onClearFeedback = viewModel::clearAccountFeedback,
                    onUpdateProfile = viewModel::saveUserProfile,
                    onLogoutUser = onGoogleSignOut,
                    onReturnToOnboarding = viewModel::returnToProfileOnboarding,
                    onUnlockCloudAdmin = viewModel::unlockCloudAdmin,
                    onSetupOwner = viewModel::setupOwnerCredentials,
                    onLoginOwner = viewModel::loginOwner,
                    onUpdateOwnerPassword = viewModel::updateOwnerPassword,
                    onLogoutOwner = viewModel::logoutOwner,
                    onOwnerSearchChange = viewModel::onOwnerSearchQueryChange,
                    onDeleteUser = viewModel::deleteRegisteredUser,
                    onBuildExportText = viewModel::buildUsersExportText
                )
            }
        }
    }
}

@Composable
private fun TabIcon(tab: AppTab, selected: Boolean, isAdmin: Boolean) {
    val icon = when (tab) {
        AppTab.SCANNER -> if (selected) Icons.Rounded.Radar else Icons.Outlined.Radar
        AppTab.TARGETS -> if (selected) Icons.Rounded.TrackChanges else Icons.Outlined.TrackChanges
        AppTab.HISTORY -> if (selected) Icons.Rounded.History else Icons.Outlined.History
        AppTab.GUIDE -> if (selected) Icons.Rounded.MenuBook else Icons.Outlined.MenuBook
        AppTab.ACCOUNT -> if (isAdmin) {
            if (selected) Icons.Rounded.AdminPanelSettings else Icons.Outlined.AdminPanelSettings
        } else {
            if (selected) Icons.Rounded.Person else Icons.Outlined.Person
        }
    }
    val description = if (tab == AppTab.ACCOUNT && isAdmin) "Admin" else tab.labelFr
    Icon(imageVector = icon, contentDescription = description)
}
