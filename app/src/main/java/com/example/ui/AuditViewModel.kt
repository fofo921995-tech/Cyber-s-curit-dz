package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AuditDatabase
import com.example.data.AuditRepository
import com.example.data.SecurityAuditEngine
import com.example.model.AppTab
import com.example.model.AuditReport
import com.example.model.AuditSeverity
import com.example.model.AuditStep
import com.example.model.ChecklistCategory
import com.example.model.FindingFilter
import com.example.model.GuideSubTab
import com.example.model.HardeningOptions
import com.example.model.ScanUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AuditViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AuditDatabase.getInstance(application)
    private val repository = AuditRepository(database.auditDao(), database.checklistDao())
    private val auditEngine = SecurityAuditEngine()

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

    fun openReport(report: AuditReport) {
        _findingFilter.value = FindingFilter.ALL
        _selectedReport.value = report
    }

    fun closeReport() {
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
        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE)
            .format(Date(report.timestampMs))
        val issues = report.findings.filter { it.severity != AuditSeverity.PASS }
        return buildString {
            appendLine("Rapport d'audit défensif 213 WebGuard")
            appendLine("Site : ${report.finalUrl}")
            appendLine("Date : $dateStr")
            appendLine("Score : ${report.score}/100 (Note ${report.grade})")
            appendLine("HTTPS / TLS : ${report.tls.protocol ?: "Non chiffré"}")
            if (report.tls.issuer != null) {
                appendLine("Émetteur TLS : ${report.tls.issuer}")
            }
            if (report.tls.daysRemaining != null) {
                appendLine("Validité restante : ${report.tls.daysRemaining} jours")
            }
            appendLine()
            if (issues.isEmpty()) {
                appendLine("Aucun point critique ou avertissement majeur détecté.")
            } else {
                appendLine("Points à améliorer (${issues.size}) :")
                issues.forEach { finding ->
                    appendLine("- [${finding.severity.labelFr}] ${finding.title} (${finding.headerName})")
                    appendLine("  → ${finding.recommendation}")
                }
            }
            appendLine()
            appendLine("Note : Audit passif non intrusif (en-têtes HTTP, TLS, cookies, redirection HTTPS).")
        }
    }
}
