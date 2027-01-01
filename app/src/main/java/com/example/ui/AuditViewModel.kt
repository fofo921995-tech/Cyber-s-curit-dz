package com.example.ui

import android.util.Base64
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiRemediationRepository
import com.example.ai.AiStreamEvent
import com.example.ai.TechStackChoice
import com.example.data.AuditDatabase
import com.example.data.CloudRepository
import com.example.data.OwnerConfigEntity
import com.example.data.OwnerReportBuilder
import com.example.data.SecurityAuditEngine
import com.example.model.AppTab
import com.example.model.AuditFinding
import com.example.model.AuditReport
import com.example.model.AuditSectorProfile
import com.example.model.AuditStep
import com.example.model.ChecklistCategory
import com.example.model.FindingFilter
import com.example.model.FindingTriageStatus
import com.example.model.GuideSubTab
import com.example.model.HardeningOptions
import com.example.model.OwnerAuthState
import com.example.model.ProfileLoadState
import com.example.model.ScanSchedule
import com.example.model.ScanUiState
import com.example.model.SecurityTarget
import com.example.model.TargetCriticality
import com.example.model.TargetType
import com.example.model.UserAccount
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

private const val TAG = "AuditViewModel"

class AuditViewModel(
    private val cloudRepository: CloudRepository,
    private val localDatabase: AuditDatabase,
    private val currentUserId: String,
    val currentUserEmail: String?,
    val currentUserDisplayName: String?,
    val isCurrentUserAdmin: Boolean
) : ViewModel() {

    private val auditEngine = SecurityAuditEngine()
    private val aiRepository = AiRemediationRepository()
    private val ownerConfigDao = localDatabase.ownerConfigDao()

    private val _selectedAiStack = MutableStateFlow(TechStackChoice.AUTO)
    val selectedAiStack: StateFlow<TechStackChoice> = _selectedAiStack.asStateFlow()

    private val _selectedSector = MutableStateFlow(AuditSectorProfile.AUTO)
    val selectedSector: StateFlow<AuditSectorProfile> = _selectedSector.asStateFlow()

    private val _useAiScan = MutableStateFlow(true)
    val useAiScan: StateFlow<Boolean> = _useAiScan.asStateFlow()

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

    private val _cloudSyncError = MutableStateFlow<String?>(null)
    val cloudSyncError: StateFlow<String?> = _cloudSyncError.asStateFlow()

    private val _cloudAdminDocVerified = MutableStateFlow(false)
    val isAdminAccessGranted: StateFlow<Boolean> = _cloudAdminDocVerified
        .map { it || isCurrentUserAdmin }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = isCurrentUserAdmin
        )

    private val _adminManuallyLocked = MutableStateFlow(false)
    private val _adminOnboardingBypass = MutableStateFlow(false)
    val adminOnboardingBypass: StateFlow<Boolean> = _adminOnboardingBypass.asStateFlow()

    init {
        viewModelScope.launch {
            _cloudAdminDocVerified.value = cloudRepository.isAdminUidDocumentPresent(currentUserId)
        }
    }

    val profileState: StateFlow<ProfileLoadState> = cloudRepository.observeUserProfile(currentUserId)
        .map<UserAccount?, ProfileLoadState> { account ->
            if (account == null) ProfileLoadState.NeedsOnboarding
            else ProfileLoadState.Ready(account)
        }
        .catch { error ->
            val root = unwrapFirestoreOrThrow(error)
            Log.w(TAG, "Error observing user profile", root)
            emit(ProfileLoadState.Error(root.localizedMessage ?: "Erreur lors du chargement du profil."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = ProfileLoadState.Loading
        )

    val activeUser: StateFlow<UserAccount?> = profileState
        .map { (it as? ProfileLoadState.Ready)?.account }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = null
        )

    val checkedChecklistIds: StateFlow<Set<String>> = cloudRepository.observeChecklist(currentUserId)
        .catch { error ->
            val root = unwrapFirestoreOrThrow(error)
            Log.w(TAG, "Error observing checklist", root)
            emit(emptySet())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptySet()
        )

    private val _selectedReport = MutableStateFlow<AuditReport?>(null)
    val selectedReport: StateFlow<AuditReport?> = _selectedReport.asStateFlow()

    private val _findingFilter = MutableStateFlow(FindingFilter.ALL)
    val findingFilter: StateFlow<FindingFilter> = _findingFilter.asStateFlow()

    private val _historyQuery = MutableStateFlow("")
    val historyQuery: StateFlow<String> = _historyQuery.asStateFlow()

    val historyReports: StateFlow<List<AuditReport>> = cloudRepository.observeAudits(currentUserId)
        .catch { error ->
            val root = unwrapFirestoreOrThrow(error)
            Log.w(TAG, "Error observing audit history", root)
            _cloudSyncError.value = root.localizedMessage ?: "Impossible de synchroniser l'historique Cloud."
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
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
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = emptyList()
    )

    private val _ownerUnlockedUsername = MutableStateFlow<String?>(null)
    val ownerAuthState: StateFlow<OwnerAuthState> = combine(
        ownerConfigDao.observeConfig(),
        _ownerUnlockedUsername
    ) { config, unlockedName ->
        when {
            unlockedName != null -> OwnerAuthState.Unlocked(unlockedName)
            config == null -> OwnerAuthState.NeedsSetup
            else -> OwnerAuthState.Locked(config.username)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = OwnerAuthState.NeedsSetup
    )

    val isAdminConsoleActive: StateFlow<Boolean> = combine(
        isAdminAccessGranted,
        ownerAuthState,
        _adminManuallyLocked
    ) { isCloudAdmin, ownerState, manuallyLocked ->
        (isCloudAdmin && !manuallyLocked) || ownerState is OwnerAuthState.Unlocked
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = isCurrentUserAdmin
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    val registeredUsers: StateFlow<List<UserAccount>> = combine(
        isAdminAccessGranted,
        isAdminConsoleActive
    ) { isCloudAdmin, consoleActive ->
        isCloudAdmin && consoleActive
    }.flatMapLatest { allowAdminList ->
        if (allowAdminList) {
            cloudRepository.observeAllUsersForAdmin()
                .catch { error ->
                    val root = unwrapFirestoreOrThrow(error)
                    Log.w(TAG, "Error observing admin directory", root)
                    emit(emptyList())
                }
        } else {
            activeUser.map { listOfNotNull(it) }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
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
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = emptyList()
    )

    private val _authBusy = MutableStateFlow(false)
    val authBusy: StateFlow<Boolean> = _authBusy.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _accountFeedback = MutableStateFlow<String?>(null)
    val accountFeedback: StateFlow<String?> = _accountFeedback.asStateFlow()

    val targets: StateFlow<List<SecurityTarget>> = cloudRepository.observeTargets(currentUserId)
        .catch { error ->
            val root = unwrapFirestoreOrThrow(error)
            Log.w(TAG, "Error observing targets", root)
            _cloudSyncError.value = root.localizedMessage ?: "Impossible de synchroniser les cibles."
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    val selectedReportTriage: StateFlow<Map<String, FindingTriageStatus>> = _selectedReport
        .flatMapLatest { report ->
            if (report == null) flowOf(emptyMap())
            else cloudRepository.observeTriageForHost(currentUserId, report.host)
                .catch { error ->
                    val root = unwrapFirestoreOrThrow(error)
                    Log.w(TAG, "Error observing triage", root)
                    emit(emptyMap())
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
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

    fun clearAuthError() {
        _authError.value = null
    }

    fun clearAccountFeedback() {
        _accountFeedback.value = null
    }

    fun clearCloudError() {
        _cloudSyncError.value = null
    }

    fun selectSectorProfile(profile: AuditSectorProfile) {
        _selectedSector.value = profile
    }

    fun toggleUseAiScan(enabled: Boolean) {
        _useAiScan.value = enabled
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
            val res = cloudRepository.addTarget(
                userId = currentUserId,
                name = name,
                rawUrl = url,
                type = type,
                criticality = criticality,
                schedule = schedule
            )
            _targetBusy.value = false
            res.fold(
                onSuccess = { created ->
                    _targetFeedback.value = "Cible « ${created.name} » synchronisée dans le Cloud."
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
                        cloudRepository.markTargetVerified(currentUserId, target, true)
                            .onSuccess {
                                _targetFeedback.value = "Domaine ${target.host} vérifié avec succès."
                            }
                            .onFailure { err ->
                                _targetError.value = err.message ?: "Erreur Cloud lors de la validation."
                            }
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
            cloudRepository.updateTargetConfig(
                userId = currentUserId,
                target = target,
                type = target.type,
                criticality = target.criticality,
                schedule = schedule
            ).fold(
                onSuccess = { _targetFeedback.value = "Fréquence mise à jour : ${schedule.labelFr}." },
                onFailure = { err -> _targetError.value = err.message ?: "Erreur de mise à jour." }
            )
        }
    }

    fun deleteTarget(id: Long) {
        val target = targets.value.firstOrNull { it.id == id } ?: return
        viewModelScope.launch {
            cloudRepository.deleteTarget(currentUserId, target.cloudId).fold(
                onSuccess = { _targetFeedback.value = "Cible retirée du Cloud." },
                onFailure = { err -> _targetError.value = err.message ?: "Suppression impossible." }
            )
        }
    }

    fun pinCurrentReportAsTarget() {
        val report = _selectedReport.value ?: return
        val resolvedSector = auditEngine.resolveEffectiveSector(report.host, _selectedSector.value)
        val inferredType = when (resolvedSector) {
            AuditSectorProfile.BANKING -> TargetType.BANKING
            AuditSectorProfile.GOVERNMENT -> TargetType.GOVERNMENT
            else -> TargetType.WEB_APP
        }
        val inferredCriticality = if (
            resolvedSector == AuditSectorProfile.BANKING ||
            resolvedSector == AuditSectorProfile.GOVERNMENT
        ) {
            TargetCriticality.CRITICAL
        } else {
            TargetCriticality.HIGH
        }
        viewModelScope.launch {
            cloudRepository.pinReportAsTarget(
                userId = currentUserId,
                report = report,
                type = inferredType,
                criticality = inferredCriticality
            ).fold(
                onSuccess = { _targetFeedback.value = "Domaine ${report.host} ajouté aux Cibles Cloud." },
                onFailure = { err -> _targetError.value = err.message ?: "Impossible d'épingler la cible." }
            )
        }
    }

    fun setFindingTriageStatus(host: String, findingId: String, status: FindingTriageStatus) {
        viewModelScope.launch {
            cloudRepository.setFindingStatus(currentUserId, host, findingId, status)
        }
    }

    fun onOwnerSearchQueryChange(query: String) {
        _ownerSearchQuery.value = query
    }

    fun saveUserProfile(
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
            val result = cloudRepository.saveUserProfile(
                userId = currentUserId,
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
                    _accountFeedback.value = "Coordonnées enregistrées dans Firebase Firestore."
                },
                onFailure = { err ->
                    _authError.value = err.message ?: "Impossible d'enregistrer le profil."
                }
            )
        }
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
            val cleanUser = username.trim()
            val error = when {
                cleanUser.length < 3 -> "Le nom d'utilisateur doit contenir au moins 3 caractères."
                password.length < 6 -> "Le mot de passe propriétaire doit contenir au moins 6 caractères."
                password != confirmPassword -> "La confirmation du mot de passe ne correspond pas."
                else -> null
            }
            if (error != null) {
                _authBusy.value = false
                _authError.value = error
                return@launch
            }
            val (saltB64, hashB64) = hashPassword(password)
            ownerConfigDao.upsert(
                OwnerConfigEntity(
                    id = 1,
                    username = cleanUser,
                    passwordSaltBase64 = saltB64,
                    passwordHashBase64 = hashB64,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            _authBusy.value = false
            _ownerUnlockedUsername.value = cleanUser
            _adminManuallyLocked.value = false
            _adminOnboardingBypass.value = true
            _activeTab.value = AppTab.ACCOUNT
            _accountFeedback.value = "Accès admin ($cleanUser) configuré et déverrouillé."
        }
    }

    fun loginOwner(username: String, password: String) {
        if (_authBusy.value) return
        _authBusy.value = true
        _authError.value = null
        viewModelScope.launch {
            val config = ownerConfigDao.getConfig()
            if (config == null) {
                _authBusy.value = false
                _authError.value = "Le compte administrateur doit d'abord être configuré."
                return@launch
            }
            val cleanUser = username.trim()
            if (cleanUser.isEmpty() || password.isEmpty()) {
                _authBusy.value = false
                _authError.value = "Saisissez votre nom administrateur et votre mot de passe."
                return@launch
            }
            val matches = withContext(Dispatchers.Default) {
                val expectedSalt = Base64.decode(config.passwordSaltBase64, Base64.NO_WRAP)
                val expectedHash = Base64.decode(config.passwordHashBase64, Base64.NO_WRAP)
                val candidateHash = deriveKey(password, expectedSalt)
                MessageDigest.isEqual(candidateHash, expectedHash) &&
                    config.username.equals(cleanUser, ignoreCase = true)
            }
            _authBusy.value = false
            if (matches) {
                _ownerUnlockedUsername.value = config.username
                _adminManuallyLocked.value = false
                _adminOnboardingBypass.value = true
                _activeTab.value = AppTab.ACCOUNT
                _accountFeedback.value = "Console Admin déverrouillée (${config.username})."
            } else {
                _authError.value = "Nom administrateur ou mot de passe incorrect."
            }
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
            val config = ownerConfigDao.getConfig()
            if (config == null) {
                _authBusy.value = false
                _authError.value = "Configuration propriétaire introuvable."
                return@launch
            }
            val validCurrent = withContext(Dispatchers.Default) {
                val expectedSalt = Base64.decode(config.passwordSaltBase64, Base64.NO_WRAP)
                val expectedHash = Base64.decode(config.passwordHashBase64, Base64.NO_WRAP)
                val candidateHash = deriveKey(currentPassword, expectedSalt)
                MessageDigest.isEqual(candidateHash, expectedHash)
            }
            val err = when {
                !validCurrent -> "Le mot de passe actuel est incorrect."
                newPassword.length < 6 -> "Le nouveau mot de passe doit contenir au moins 6 caractères."
                newPassword != confirmNewPassword -> "Les nouveaux mots de passe ne correspondent pas."
                else -> null
            }
            if (err != null) {
                _authBusy.value = false
                _authError.value = err
                return@launch
            }
            val (saltB64, hashB64) = hashPassword(newPassword)
            ownerConfigDao.upsert(
                config.copy(
                    passwordSaltBase64 = saltB64,
                    passwordHashBase64 = hashB64,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            _authBusy.value = false
            _accountFeedback.value = "Mot de passe propriétaire modifié."
        }
    }

    fun unlockCloudAdmin() {
        if (!isAdminAccessGranted.value) return
        _authError.value = null
        _adminManuallyLocked.value = false
        _adminOnboardingBypass.value = true
        _activeTab.value = AppTab.ACCOUNT
        _accountFeedback.value = "Console Administrateur déverrouillée."
    }

    fun returnToProfileOnboarding() {
        _adminOnboardingBypass.value = false
    }

    fun logoutOwner() {
        _authError.value = null
        _ownerUnlockedUsername.value = null
        _adminManuallyLocked.value = true
        _adminOnboardingBypass.value = false
    }

    fun deleteRegisteredUser(userId: Long) {
        val target = registeredUsers.value.firstOrNull { it.id == userId } ?: return
        if (target.cloudId.isBlank()) return
        viewModelScope.launch {
            cloudRepository.deleteUserProfile(target.cloudId).fold(
                onSuccess = { _accountFeedback.value = "Profil supprimé de Firestore." },
                onFailure = { err -> _authError.value = err.message ?: "Suppression refusée." }
            )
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
            cloudRepository.setChecklistChecked(
                userId = currentUserId,
                itemId = id,
                checked = !currentlyChecked
            )
        }
    }

    fun resetChecklist() {
        viewModelScope.launch {
            cloudRepository.resetChecklist(currentUserId)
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

    fun runAudit(
        overrideUrl: String? = null,
        overrideSector: AuditSectorProfile? = null
    ) {
        val target = (overrideUrl ?: _urlInput.value).trim()
        if (_scanState.value is ScanUiState.Scanning) return
        if (overrideUrl != null) {
            _urlInput.value = overrideUrl
        }
        if (overrideSector != null) {
            _selectedSector.value = overrideSector
        }
        val sectorForRun = overrideSector ?: _selectedSector.value
        _scanState.value = ScanUiState.Scanning(
            url = target,
            currentStep = AuditStep.VALIDATING,
            stepIndex = 0
        )

        viewModelScope.launch {
            val aiHook: (suspend (AuditReport, com.example.data.PassiveHtmlSignals, AuditSectorProfile) -> List<AuditFinding>)? =
                if (_useAiScan.value) {
                    { preliminaryReport, htmlSignals, effectiveSector ->
                        aiRepository.discoverPassiveVulnerabilities(
                            report = preliminaryReport,
                            htmlSignals = htmlSignals,
                            sectorProfile = effectiveSector
                        )
                    }
                } else {
                    null
                }

            val result = auditEngine.runAudit(
                rawUrl = target,
                sectorProfile = sectorForRun,
                aiSurfaceAnalyzer = aiHook
            ) { step, index ->
                _scanState.value = ScanUiState.Scanning(
                    url = target,
                    currentStep = step,
                    stepIndex = index
                )
            }
            result.fold(
                onSuccess = { report ->
                    val savedResult = cloudRepository.saveAudit(currentUserId, report)
                    val savedReport = savedResult.getOrElse {
                        _cloudSyncError.value = "Audit terminé mais non synchronisé dans le Cloud."
                        report
                    }
                    cloudRepository.ensureTargetForReport(currentUserId, savedReport)
                    cloudRepository.syncRetestTriage(currentUserId, savedReport)
                    resetAiStates()
                    _scanState.value = ScanUiState.Idle
                    _findingFilter.value = FindingFilter.ALL
                    _selectedReport.value = savedReport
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
        val target = historyReports.value.firstOrNull { it.id == id }
        val cloudId = target?.cloudId ?: _selectedReport.value?.takeIf { it.id == id }?.cloudId
        viewModelScope.launch {
            if (!cloudId.isNullOrBlank()) {
                cloudRepository.deleteAudit(currentUserId, cloudId)
            }
            if (_selectedReport.value?.id == id) {
                resetAiStates()
                _selectedReport.value = null
            }
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            cloudRepository.clearAudits(currentUserId)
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

    private fun unwrapFirestoreOrThrow(error: Throwable): Throwable {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        return firestoreError ?: error
    }

    private suspend fun hashPassword(password: String): Pair<String, String> = withContext(Dispatchers.Default) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = deriveKey(password, salt)
        Base64.encodeToString(salt, Base64.NO_WRAP) to Base64.encodeToString(hash, Base64.NO_WRAP)
    }

    private fun deriveKey(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, PBKDF2_KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .encoded
        } finally {
            spec.clearPassword()
        }
    }

    companion object {
        private const val PBKDF2_ITERATIONS = 120_000
        private const val PBKDF2_KEY_BITS = 256
    }
}
