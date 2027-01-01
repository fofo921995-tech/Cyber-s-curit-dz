package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiRemediationRepository
import com.example.ai.AiStreamEvent
import com.example.ai.TechStackChoice
import com.example.data.AuditDatabase
import com.example.data.AuditRepository
import com.example.data.OwnerReportBuilder
import com.example.data.SecurityAuditEngine
import com.example.data.TargetRepository
import com.example.data.UserRepository
import com.example.model.AppTab
import com.example.model.AuditFinding
import com.example.model.AuditReport
import com.example.model.AuditSeverity
import com.example.model.AuditStep
import com.example.model.ChecklistCategory
import com.example.model.FindingFilter
import com.example.model.FindingTriageStatus
import com.example.model.GuideSubTab
import com.example.model.HardeningOptions
import com.example.model.OwnerAuthState
import com.example.model.ScanSchedule
import com.example.model.ScanUiState
import com.example.model.SecurityTarget
import com.example.model.TargetCriticality
import com.example.model.TargetType
import com.example.model.UserAccount
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AuditViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AuditDatabase.getInstance(application)
    private val repository = AuditRepository(database.auditDao(), database.checklistDao())
    private val userRepository = UserRepository(
        context = application,
        userDao = database.userDao(),
        ownerConfigDao = database.ownerConfigDao()
    )
    private val targetRepository = TargetRepository(
        targetDao = database.targetDao(),
        triageDao = database.findingTriageDao()
    )
    private val auditEngine = SecurityAuditEngine()
    private val aiRepository = AiRemediationRepository()

    private val _selectedAiStack = MutableStateFlow(TechStackChoice.AUTO)
    val selectedAiStack: StateFlow<TechStackChoice> = _selectedAiStack.asStateFlow()

    private val _globalAiState = MutableStateFlow<AiStreamEvent?>(null)
    val globalAiState: StateFlow<AiStreamEvent?> = _globalAiState.asStateFlow()

    private val _findingAiStates = MutableStateFlow<Map<String, AiStreamEvent>>(emptyMap())
    val findingAiStates: StateFlow<Map<String, AiStreamEvent>> = _findingAiStates.asStateFlow()

    private var globalAiJob: Job? = null
    private val findingAiJobs = mutableMapOf<String, Job>()

    private val _urlInput = MutableStateFlow("")
    val urlInput: StateFlow<String> = _urlInput.asStateFlow()

    private val _scanState = MutableStateFlow<ScanUiState>(ScanUiState.Idle)
    val scanState: StateFlow<ScanUiState> = _scanState.asStateFlow()

    private val _activeTab = MutableStateFlow(AppTab.SCANNER)
    val activeTab: StateFlow<AppTab> = _activeTab.asStateFlow()

    private val _guideSubTab = MutableStateFlow(GuideSubTab.HEADERS)
    val guideSubTab: StateFlow<GuideSubTab> = _guideSubTab.asStateFlow()

    private val _checklistCategory = MutableStateFlow(ChecklistCategory.ALL)
    val checklistCategory: StateFlow<ChecklistCategory> = _checklistCategory.asStateFlow()

    private val _hardeningOptions = MutableStateFlow(HardeningOptions())
    val hardeningOptions: StateFlow<HardeningOptions> = _hardeningOptions.asStateFlow()

    val checkedChecklistIds: StateFlow<Set<String>> = repository.checkedChecklistIds
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptySet()
        )

    private val _selectedReport = MutableStateFlow<AuditReport?>(null)
    val selectedReport: StateFlow<AuditReport?> = _selectedReport.asStateFlow()

    private val _findingFilter = MutableStateFlow(FindingFilter.ALL)
    val findingFilter: StateFlow<FindingFilter> = _findingFilter.asStateFlow()

    private val _historyQuery = MutableStateFlow("")
    val historyQuery: StateFlow<String> = _historyQuery.asStateFlow()

    val historyReports: StateFlow<List<AuditReport>> = repository.allReports
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val filteredHistory: StateFlow<List<AuditReport>> = combine(
        historyReports,
        _historyQuery
    ) { reports, query ->
        val trimmed = query.trim()
        if (trimmed.isEmpty()) reports
        else reports.filter {
            it.host.contains(trimmed, ignoreCase = true) ||
                it.targetUrl.contains(trimmed, ignoreCase = true) ||
                it.grade.equals(trimmed, ignoreCase = true)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val activeUser: StateFlow<UserAccount?> = userRepository.activeUser
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    val registeredUsers: StateFlow<List<UserAccount>> = userRepository.allUsers
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _ownerSearchQuery = MutableStateFlow("")
    val ownerSearchQuery: StateFlow<String> = _ownerSearchQuery.asStateFlow()

    val filteredRegisteredUsers: StateFlow<List<UserAccount>> = combine(
        registeredUsers,
        _ownerSearchQuery
    ) { users, query ->
        val q = query.trim()
        if (q.isEmpty()) users
        else users.filter { user ->
            user.fullName.contains(q, ignoreCase = true) ||
                user.email.contains(q, ignoreCase = true) ||
                user.phone.contains(q, ignoreCase = true) ||
                user.city.contains(q, ignoreCase = true) ||
                user.organization.contains(q, ignoreCase = true) ||
                user.websiteUrl.contains(q, ignoreCase = true)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _ownerUnlockedUsername = MutableStateFlow<String?>(null)
    val ownerAuthState: StateFlow<OwnerAuthState> = combine(
        userRepository.ownerConfig,
        _ownerUnlockedUsername
    ) { config, unlockedName ->
        when {
            unlockedName != null -> OwnerAuthState.Unlocked(unlockedName)
            config == null -> OwnerAuthState.NeedsSetup
            else -> OwnerAuthState.Locked(config.username)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = OwnerAuthState.NeedsSetup
    )

    private val _authBusy = MutableStateFlow(false)
    val authBusy: StateFlow<Boolean> = _authBusy.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _accountFeedback = MutableStateFlow<String?>(null)
    val accountFeedback: StateFlow<String?> = _accountFeedback.asStateFlow()

    val targets: StateFlow<List<SecurityTarget>> = targetRepository.allTargets
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    val selectedReportTriage: StateFlow<Map<String, FindingTriageStatus>> = _selectedReport
        .flatMapLatest { report ->
            if (report == null) flowOf(emptyMap())
            else targetRepository.observeTriageForHost(report.host)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyMap()
        )

    private val _targetBusy = MutableStateFlow(false)
    val targetBusy: StateFlow<Boolean> = _targetBusy.asStateFlow()

    private val _targetError = MutableStateFlow<String?>(null)
    val targetError: StateFlow<String?> = _targetError.asStateFlow()

    private val _targetFeedback = MutableStateFlow<String?>(null)
    val targetFeedback: StateFlow<String?> = _targetFeedback.asStateFlow()

    fun clearTargetError() {
        _targetError.value = null
    }

    fun clearTargetFeedback() {
        _targetFeedback.value = null
    }

    fun addTarget(
        name: String,
        url: String,
        type: TargetType,
        criticality: TargetCriticality,
        schedule: ScanSchedule
    ) {
        if (_targetBusy.value) return
        _targetBusy.value = true
        _targetError.value = null
        viewModelScope.launch {
            val res = targetRepository.addTarget(name, url, type, criticality, schedule)
            _targetBusy.value = false
            res.fold(
                onSuccess = { created ->
                    _targetFeedback.value = "Cible « ${created.name} » ajoutée au suivi."
                },
                onFailure = { err ->
                    _targetError.value = err.message ?: "Impossible d'ajouter cette cible."
                }
            )
        }
    }

    fun verifyTarget(target: SecurityTarget) {
        if (_targetBusy.value) return
        _targetBusy.value = true
        _targetError.value = null
        viewModelScope.launch {
            val res = auditEngine.verifyTargetOwnership(target.url, target.verificationToken)
            _targetBusy.value = false
            res.fold(
                onSuccess = { verified ->
                    if (verified) {
                        targetRepository.markTargetVerified(target, true)
                        _targetFeedback.value = "Domaine ${target.host} vérifié avec succès."
                    } else {
                        _targetError.value =
                            "Jeton non détecté sur https://${target.host}/.well-known/213webguard.txt."
                    }
                },
                onFailure = { err ->
                    _targetError.value = err.message ?: "Vérification impossible."
                }
            )
        }
    }

    fun updateTargetSchedule(target: SecurityTarget, schedule: ScanSchedule) {
        viewModelScope.launch {
            targetRepository.updateTargetConfig(
                target = target,
                type = target.type,
                criticality = target.criticality,
                schedule = schedule
            )
            _targetFeedback.value = "Fréquence mise à jour : ${schedule.labelFr}."
        }
    }

    fun deleteTarget(id: Long) {
        viewModelScope.launch {
            targetRepository.deleteTarget(id)
            _targetFeedback.value = "Cible retirée du portefeuille."
        }
    }

    fun pinCurrentReportAsTarget() {
        val report = _selectedReport.value ?: return
        viewModelScope.launch {
            targetRepository.pinReportAsTarget(report)
            _targetFeedback.value = "Domaine ${report.host} ajouté aux Cibles."
        }
    }

    fun setFindingTriageStatus(host: String, findingId: String, status: FindingTriageStatus) {
        viewModelScope.launch {
            targetRepository.setFindingStatus(host, findingId, status)
        }
    }

    fun clearAuthError() {
        _authError.value = null
    }

    fun clearAccountFeedback() {
        _accountFeedback.value = null
    }

    fun onOwnerSearchQueryChange(query: String) {
        _ownerSearchQuery.value = query
    }

    fun registerUser(
        fullName: String,
        email: String,
        phone: String,
        organization: String,
        city: String,
        websiteUrl: String
    ) {
        if (_authBusy.value) return
        _authBusy.value = true
        _authError.value = null
        viewModelScope.launch {
            val result = userRepository.registerUser(
                fullName = fullName,
                email = email,
                phone = phone,
                organization = organization,
                city = city,
                websiteUrl = websiteUrl
            )
            _authBusy.value = false
            result.fold(
                onSuccess = {
                    _activeTab.value = AppTab.SCANNER
                    _accountFeedback.value = "Inscription enregistrée avec succès."
                },
                onFailure = { err ->
                    _authError.value = err.message ?: "Impossible d'enregistrer le compte."
                }
            )
        }
    }

    fun loginByEmail(email: String) {
        if (_authBusy.value) return
        _authBusy.value = true
        _authError.value = null
        viewModelScope.launch {
            val result = userRepository.loginByEmail(email)
            _authBusy.value = false
            result.fold(
                onSuccess = {
                    _activeTab.value = AppTab.SCANNER
                },
                onFailure = { err ->
                    _authError.value = err.message ?: "Connexion impossible."
                }
            )
        }
    }

    fun selectSavedUser(userId: Long) {
        _authError.value = null
        userRepository.selectUser(userId)
        _activeTab.value = AppTab.SCANNER
    }

    fun updateActiveUserProfile(
        fullName: String,
        email: String,
        phone: String,
        organization: String,
        city: String,
        websiteUrl: String
    ) {
        val current = activeUser.value ?: return
        if (_authBusy.value) return
        _authBusy.value = true
        _authError.value = null
        viewModelScope.launch {
            val result = userRepository.updateUserProfile(
                id = current.id,
                fullName = fullName,
                email = email,
                phone = phone,
                organization = organization,
                city = city,
                websiteUrl = websiteUrl,
                registeredAtMs = current.registeredAtMs
            )
            _authBusy.value = false
            result.fold(
                onSuccess = {
                    _accountFeedback.value = "Coordonnées mises à jour."
                },
                onFailure = { err ->
                    _authError.value = err.message ?: "Impossible de mettre à jour le profil."
                }
            )
        }
    }

    fun logoutUser() {
        _authError.value = null
        userRepository.logoutUser()
    }

    fun setupOwnerCredentials(
        username: String,
        password: String,
        confirmPassword: String
    ) {
        if (_authBusy.value) return
        _authBusy.value = true
        _authError.value = null
        viewModelScope.launch {
            val result = userRepository.setupOwnerCredentials(
                username = username,
                password = password,
                confirmPassword = confirmPassword
            )
            _authBusy.value = false
            result.fold(
                onSuccess = { ownerName ->
                    _ownerUnlockedUsername.value = ownerName
                    _activeTab.value = AppTab.ACCOUNT
                    _accountFeedback.value = "Accès propriétaire configuré et déverrouillé."
                },
                onFailure = { err ->
                    _authError.value = err.message ?: "Configuration impossible."
                }
            )
        }
    }

    fun loginOwner(username: String, password: String) {
        if (_authBusy.value) return
        _authBusy.value = true
        _authError.value = null
        viewModelScope.launch {
            val result = userRepository.verifyOwnerCredentials(
                username = username,
                password = password
            )
            _authBusy.value = false
            result.fold(
                onSuccess = { ownerName ->
                    _ownerUnlockedUsername.value = ownerName
                    _activeTab.value = AppTab.ACCOUNT
                },
                onFailure = { err ->
                    _authError.value = err.message ?: "Échec de l'authentification propriétaire."
                }
            )
        }
    }

    fun updateOwnerPassword(
        currentPassword: String,
        newPassword: String,
        confirmNewPassword: String
    ) {
        if (_authBusy.value) return
        _authBusy.value = true
        _authError.value = null
        viewModelScope.launch {
            val result = userRepository.updateOwnerPassword(
                currentPassword = currentPassword,
                newPassword = newPassword,
                confirmNewPassword = confirmNewPassword
            )
            _authBusy.value = false
            result.fold(
                onSuccess = {
                    _accountFeedback.value = "Mot de passe propriétaire modifié."
                },
                onFailure = { err ->
                    _authError.value = err.message ?: "Modification impossible."
                }
            )
        }
    }

    fun logoutOwner() {
        _authError.value = null
        _ownerUnlockedUsername.value = null
    }

    fun deleteRegisteredUser(userId: Long) {
        viewModelScope.launch {
            userRepository.deleteUser(userId)
            _accountFeedback.value = "Utilisateur supprimé de la base locale."
        }
    }

    fun buildUsersExportText(): String {
        val users = registeredUsers.value
        val fmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE)
        return buildString {
            appendLine("Annuaire des utilisateurs — 213 WebGuard")
            appendLine("Total inscrits : ${users.size}")
            appendLine()
            users.forEachIndexed { index, user ->
                appendLine("${index + 1}. ${user.fullName}")
                appendLine("   E-mail : ${user.email}")
                appendLine("   Téléphone : ${user.phone}")
                appendLine("   Ville / Wilaya : ${user.city}")
                if (user.organization.isNotBlank()) {
                    appendLine("   Organisation : ${user.organization}")
                }
                if (user.websiteUrl.isNotBlank()) {
                    appendLine("   Site web : ${user.websiteUrl}")
                }
                appendLine("   Inscrit le : ${fmt.format(Date(user.registeredAtMs))}")
                appendLine()
            }
        }
    }

    fun onUrlChange(newValue: String) {
        _urlInput.value = newValue
        if (_scanState.value is ScanUiState.Error) {
            _scanState.value = ScanUiState.Idle
        }
    }

    fun selectTab(tab: AppTab) {
        _activeTab.value = tab
    }

    fun selectGuideSubTab(subTab: GuideSubTab) {
        _guideSubTab.value = subTab
    }

    fun selectChecklistCategory(category: ChecklistCategory) {
        _checklistCategory.value = category
    }

    fun toggleChecklistItem(id: String) {
        val currentlyChecked = id in checkedChecklistIds.value
        viewModelScope.launch {
            repository.setChecklistChecked(id = id, checked = !currentlyChecked)
        }
    }

    fun resetChecklist() {
        viewModelScope.launch {
            repository.resetChecklist()
        }
    }

    fun updateHardeningOptions(transform: (HardeningOptions) -> HardeningOptions) {
        _hardeningOptions.value = transform(_hardeningOptions.value)
    }

    fun onHistoryQueryChange(query: String) {
        _historyQuery.value = query
    }

    fun setFindingFilter(filter: FindingFilter) {
        _findingFilter.value = filter
    }

    fun selectAiStack(stack: TechStackChoice) {
        _selectedAiStack.value = stack
    }

    fun generateGlobalAiRemediation(report: AuditReport) {
        globalAiJob?.cancel()
        val stack = _selectedAiStack.value
        globalAiJob = viewModelScope.launch {
            aiRepository.streamFullReportRemediation(report, stack).collect { event ->
                _globalAiState.value = event
            }
        }
    }

    fun generateFindingAiRemediation(report: AuditReport, finding: AuditFinding) {
        findingAiJobs[finding.id]?.cancel()
        val stack = _selectedAiStack.value
        findingAiJobs[finding.id] = viewModelScope.launch {
            aiRepository.streamFindingFix(report, finding, stack).collect { event ->
                _findingAiStates.value = _findingAiStates.value + (finding.id to event)
            }
        }
    }

    private fun resetAiStates() {
        globalAiJob?.cancel()
        findingAiJobs.values.forEach { it.cancel() }
        findingAiJobs.clear()
        _globalAiState.value = null
        _findingAiStates.value = emptyMap()
    }

    fun openReport(report: AuditReport) {
        resetAiStates()
        _findingFilter.value = FindingFilter.ALL
        _selectedReport.value = report
    }

    fun closeReport() {
        resetAiStates()
        _selectedReport.value = null
    }

    fun runAudit(overrideUrl: String? = null) {
        val target = (overrideUrl ?: _urlInput.value).trim()
        if (_scanState.value is ScanUiState.Scanning) return
        if (overrideUrl != null) {
            _urlInput.value = overrideUrl
        }
        _scanState.value = ScanUiState.Scanning(
            url = target,
            currentStep = AuditStep.VALIDATING,
            stepIndex = 0
        )

        viewModelScope.launch {
            val result = auditEngine.runAudit(target) { step, index ->
                _scanState.value = ScanUiState.Scanning(
                    url = target,
                    currentStep = step,
                    stepIndex = index
                )
            }
            result.fold(
                onSuccess = { report ->
                    val saved = repository.save(report)
                    targetRepository.ensureTargetForReport(saved)
                    targetRepository.syncRetestTriage(saved)
                    resetAiStates()
                    _scanState.value = ScanUiState.Idle
                    _findingFilter.value = FindingFilter.ALL
                    _selectedReport.value = saved
                },
                onFailure = { error ->
                    _scanState.value = ScanUiState.Error(
                        error.message ?: "Impossible d'analyser ce site web."
                    )
                }
            )
        }
    }

    fun deleteReport(id: Long) {
        viewModelScope.launch {
            repository.deleteById(id)
            if (_selectedReport.value?.id == id) {
                resetAiStates()
                _selectedReport.value = null
            }
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearAll()
        }
    }

    fun buildShareText(report: AuditReport): String {
        val ownerName = (ownerAuthState.value as? OwnerAuthState.Unlocked)?.username
        val base = OwnerReportBuilder.buildDetailedOwnerReportText(
            report = report,
            triageMap = selectedReportTriage.value,
            auditorUser = activeUser.value,
            ownerUsername = ownerName
        )
        val aiSuccess = (_globalAiState.value as? AiStreamEvent.Success)?.text
        return if (aiSuccess.isNullOrBlank()) {
            base
        } else {
            buildString {
                appendLine(base)
                appendLine()
                appendLine("9. SOLUTIONS TECHNIQUES GÉNÉRÉES PAR IA (${_selectedAiStack.value.labelFr})")
                appendLine(aiSuccess)
            }
        }
    }
}
