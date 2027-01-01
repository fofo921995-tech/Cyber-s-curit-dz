package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.model.AppTab
import com.example.model.OwnerAuthState
import com.example.model.ScanUiState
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb())
        )
        setContent {
            WebGuardTheme(darkTheme = true) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AlgerianFlagBackground()
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = Color.Transparent
                    ) {
                        WebGuardApp()
                    }
                }
            }
        }
    }
}

@Composable
fun WebGuardApp(viewModel: AuditViewModel = viewModel()) {
    val urlInput by viewModel.urlInput.collectAsStateWithLifecycle()
    val scanState by viewModel.scanState.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val selectedReport by viewModel.selectedReport.collectAsStateWithLifecycle()
    val findingFilter by viewModel.findingFilter.collectAsStateWithLifecycle()
    val historyQuery by viewModel.historyQuery.collectAsStateWithLifecycle()
    val allHistory by viewModel.historyReports.collectAsStateWithLifecycle()
    val filteredHistory by viewModel.filteredHistory.collectAsStateWithLifecycle()
    val activeUser by viewModel.activeUser.collectAsStateWithLifecycle()
    val registeredUsers by viewModel.registeredUsers.collectAsStateWithLifecycle()
    val ownerAuthState by viewModel.ownerAuthState.collectAsStateWithLifecycle()
    val authBusy by viewModel.authBusy.collectAsStateWithLifecycle()
    val authError by viewModel.authError.collectAsStateWithLifecycle()
    val targets by viewModel.targets.collectAsStateWithLifecycle()
    val triageMap by viewModel.selectedReportTriage.collectAsStateWithLifecycle()
    val selectedAiStack by viewModel.selectedAiStack.collectAsStateWithLifecycle()
    val globalAiState by viewModel.globalAiState.collectAsStateWithLifecycle()
    val findingAiStates by viewModel.findingAiStates.collectAsStateWithLifecycle()

    val isAuthorized = activeUser != null || ownerAuthState is OwnerAuthState.Unlocked

    if (!isAuthorized) {
        AuthGateScreen(
            ownerAuthState = ownerAuthState,
            existingUsers = registeredUsers,
            isBusy = authBusy,
            errorMessage = authError,
            onClearError = viewModel::clearAuthError,
            onRegisterUser = viewModel::registerUser,
            onLoginByEmail = viewModel::loginByEmail,
            onSelectSavedUser = viewModel::selectSavedUser,
            onSetupOwner = viewModel::setupOwnerCredentials,
            onLoginOwner = viewModel::loginOwner
        )
        return
    }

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
                            AppTab.entries.forEach { tab ->
                                val selected = activeTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { TabIcon(tab = tab, selected = selected) },
                                    label = { Text(tab.labelFr) },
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
                                allHistory = allHistory,
                                filteredHistory = filteredHistory,
                                historyQuery = historyQuery,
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
                                AppTab.entries.forEach { tab ->
                                    val selected = activeTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { viewModel.selectTab(tab) },
                                        icon = { TabIcon(tab = tab, selected = selected) },
                                        label = {
                                            Text(
                                                text = tab.labelFr,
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
                                allHistory = allHistory,
                                filteredHistory = filteredHistory,
                                historyQuery = historyQuery,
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
    allHistory: List<com.example.model.AuditReport>,
    filteredHistory: List<com.example.model.AuditReport>,
    historyQuery: String,
    viewModel: AuditViewModel
) {
    Crossfade(targetState = activeTab, label = "tab_content_transition") { tab ->
        when (tab) {
            AppTab.SCANNER -> ScannerScreen(
                urlInput = urlInput,
                scanState = scanState,
                recentReports = allHistory,
                onUrlChange = viewModel::onUrlChange,
                onStartScan = viewModel::runAudit,
                onOpenReport = viewModel::openReport,
                onViewAllHistory = { viewModel.selectTab(AppTab.HISTORY) }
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
                        viewModel.selectTab(AppTab.SCANNER)
                        viewModel.runAudit(target.url)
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
                    onUpdateProfile = viewModel::updateActiveUserProfile,
                    onLogoutUser = viewModel::logoutUser,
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
private fun TabIcon(tab: AppTab, selected: Boolean) {
    val icon = when (tab) {
        AppTab.SCANNER -> if (selected) Icons.Rounded.Radar else Icons.Outlined.Radar
        AppTab.TARGETS -> if (selected) Icons.Rounded.TrackChanges else Icons.Outlined.TrackChanges
        AppTab.HISTORY -> if (selected) Icons.Rounded.History else Icons.Outlined.History
        AppTab.GUIDE -> if (selected) Icons.Rounded.MenuBook else Icons.Outlined.MenuBook
        AppTab.ACCOUNT -> if (selected) Icons.Rounded.Person else Icons.Outlined.Person
    }
    Icon(imageVector = icon, contentDescription = tab.labelFr)
}
