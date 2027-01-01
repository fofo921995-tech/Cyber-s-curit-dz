package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import com.example.R
import com.example.ai.AiStreamEvent
import com.example.ai.TechStackChoice
import com.example.data.OwnerReportBuilder
import com.example.model.AuditFinding
import com.example.model.AuditReport
import com.example.model.AuditSeverity
import com.example.model.FindingFilter
import com.example.model.FindingTriageStatus
import com.example.model.ResponseHeaderEntry
import com.example.ui.components.CodeSnippetBox
import com.example.ui.components.SecurityScoreGauge
import com.example.ui.components.SeverityChip
import com.example.ui.components.formatAuditTimestamp
import com.example.ui.components.severityColors
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.WebGuardColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportScreen(
    report: AuditReport,
    filter: FindingFilter,
    triageMap: Map<String, FindingTriageStatus>,
    isTargetPinned: Boolean,
    isRescanning: Boolean,
    selectedAiStack: TechStackChoice,
    globalAiState: AiStreamEvent?,
    findingAiStates: Map<String, AiStreamEvent>,
    shareTextProvider: (AuditReport) -> String,
    onFilterChange: (FindingFilter) -> Unit,
    onSelectAiStack: (TechStackChoice) -> Unit,
    onGenerateGlobalAiFix: () -> Unit,
    onGenerateFindingAiFix: (AuditFinding) -> Unit,
    onPinAsTarget: () -> Unit,
    onSetFindingStatus: (findingId: String, status: FindingTriageStatus) -> Unit,
    onRescan: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showRawHeaders by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    val filteredFindings = remember(report.findings, filter) {
        when (filter) {
            FindingFilter.ALL -> report.findings
            FindingFilter.ISSUES -> report.findings.filter { it.severity != AuditSeverity.PASS }
            FindingFilter.PASSED -> report.findings.filter { it.severity == AuditSeverity.PASS }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = report.host,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "HTTP ${report.httpStatusCode} · ${report.responseTimeMs} ms",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("report_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back_content_description)
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onPinAsTarget,
                        modifier = Modifier.testTag("report_pin_target_button")
                    ) {
                        Icon(
                            imageVector = if (isTargetPinned) Icons.Rounded.BookmarkAdded else Icons.Rounded.BookmarkAdd,
                            contentDescription = if (isTargetPinned) "Cible suivie" else "Suivre en cible",
                            tint = if (isTargetPinned) WebGuardColors.semantic.success else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(
                        onClick = onRescan,
                        enabled = !isRescanning,
                        modifier = Modifier.testTag("report_rescan_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.rescan_button)
                        )
                    }
                    IconButton(
                        onClick = {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "Rapport 213 WebGuard — ${report.host}")
                                putExtra(Intent.EXTRA_TEXT, shareTextProvider(report))
                            }
                            context.startActivity(
                                Intent.createChooser(sendIntent, "Partager le rapport")
                            )
                        },
                        modifier = Modifier.testTag("report_share_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.share_report)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    ReportSummaryHeroCard(report = report)
                }

                item {
                    OwnerReportConclusionCard(
                        report = report,
                        fullReportTextProvider = { shareTextProvider(report) }
                    )
                }

                item {
                    AiRemediationAssistantCard(
                        report = report,
                        selectedStack = selectedAiStack,
                        aiState = globalAiState,
                        onSelectStack = onSelectAiStack,
                        onGenerate = onGenerateGlobalAiFix
                    )
                }

                item {
                    TlsDetailsCard(report = report)
                }

                item {
                    DefensiveDomainsCard(report = report)
                }

                item {
                    OwaspTop10Card(report = report)
                }

                item {
                    ComplianceFrameworksCard(report = report)
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FindingFilter.entries.forEach { option ->
                            val count = when (option) {
                                FindingFilter.ALL -> report.findings.size
                                FindingFilter.ISSUES -> report.findings.count { it.severity != AuditSeverity.PASS }
                                FindingFilter.PASSED -> report.passedCount
                            }
                            FilterChip(
                                selected = filter == option,
                                onClick = { onFilterChange(option) },
                                label = {
                                    Text("${option.labelFr} ($count)")
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier.testTag("filter_chip_${option.name.lowercase()}")
                            )
                        }
                    }
                }

                items(filteredFindings, key = { it.id }) { finding ->
                    val status = triageMap[finding.id] ?: if (finding.severity == AuditSeverity.PASS) {
                        FindingTriageStatus.FIXED
                    } else {
                        FindingTriageStatus.OPEN
                    }
                    FindingExpandableCard(
                        finding = finding,
                        triageStatus = status,
                        selectedAiStack = selectedAiStack,
                        aiState = findingAiStates[finding.id],
                        onGenerateAiFix = { onGenerateFindingAiFix(finding) },
                        onSetTriageStatus = { next -> onSetFindingStatus(finding.id, next) }
                    )
                }

                item {
                    RawHeadersAccordionCard(
                        headers = report.rawHeaders,
                        expanded = showRawHeaders,
                        onToggle = { showRawHeaders = !showRawHeaders }
                    )
                }

                item {
                    Text(
                        text = stringResource(R.string.passive_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ReportSummaryHeroCard(report: AuditReport) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SecurityScoreGauge(score = report.score, grade = report.grade, size = 152.dp)

            Text(
                text = report.finalUrl,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryStatTile(
                    label = "Conformes",
                    value = report.passedCount.toString(),
                    color = WebGuardColors.semantic.success,
                    bg = WebGuardColors.semantic.successContainer,
                    modifier = Modifier.weight(1f)
                )
                SummaryStatTile(
                    label = "Alertes",
                    value = report.warningCount.toString(),
                    color = WebGuardColors.semantic.warning,
                    bg = WebGuardColors.semantic.warningContainer,
                    modifier = Modifier.weight(1f)
                )
                SummaryStatTile(
                    label = "Critiques",
                    value = report.criticalCount.toString(),
                    color = MaterialTheme.colorScheme.error,
                    bg = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = "Analysé le ${formatAuditTimestamp(report.timestampMs)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SummaryStatTile(
    label: String,
    value: String,
    color: Color,
    bg: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = bg
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                color = color
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = color
            )
        }
    }
}

@Composable
private fun TlsDetailsCard(report: AuditReport) {
    val tls = report.tls
    val dateFmt = remember { SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE) }
    val expiryText = tls.validUntilMs?.let { dateFmt.format(Date(it)) } ?: "—"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (tls.isHttps) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                    contentDescription = null,
                    tint = if (tls.isHttps) WebGuardColors.semantic.success else MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Transport & Certificat TLS",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            KeyValueRow("Protocole", tls.protocol ?: "HTTP non chiffré")
            KeyValueRow("Chiffrement", tls.cipherSuite ?: "—", mono = true)
            KeyValueRow("Autorité (Issuer)", tls.issuer ?: "—")
            KeyValueRow(
                "Expiration",
                if (tls.daysRemaining != null) "$expiryText (${tls.daysRemaining} j restants)" else expiryText
            )
            KeyValueRow(
                "Redirection HTTP→HTTPS",
                when (report.redirectsHttpToHttps) {
                    true -> "Active"
                    false -> "Absente"
                    null -> "Port 80 fermé / filtré"
                }
            )
            KeyValueRow(
                "security.txt (RFC 9116)",
                if (report.hasSecurityTxt) "Publié" else "Non trouvé"
            )
        }
    }
}

@Composable
private fun KeyValueRow(label: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.44f)
        )
        Text(
            text = value,
            style = if (mono) {
                MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily)
            } else {
                MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
            },
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.56f)
        )
    }
}

@Composable
private fun FindingExpandableCard(
    finding: AuditFinding,
    triageStatus: FindingTriageStatus,
    selectedAiStack: TechStackChoice,
    aiState: AiStreamEvent?,
    onGenerateAiFix: () -> Unit,
    onSetTriageStatus: (FindingTriageStatus) -> Unit
) {
    var expanded by remember(finding.id) {
        mutableStateOf(finding.severity == AuditSeverity.CRITICAL || finding.severity == AuditSeverity.HIGH)
    }
    var snippetTab by remember(finding.id) { mutableIntStateOf(0) }
    val (accent, _) = severityColors(finding.severity)

    val statusIcon = when (finding.severity) {
        AuditSeverity.PASS -> Icons.Rounded.CheckCircle
        AuditSeverity.LOW -> Icons.Outlined.Info
        AuditSeverity.MEDIUM -> Icons.Rounded.Warning
        AuditSeverity.HIGH, AuditSeverity.CRITICAL -> Icons.Rounded.Error
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("finding_card_${finding.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)),
        border = BorderStroke(
            width = 1.dp,
            color = if (expanded) accent.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = statusIcon,
                    contentDescription = finding.severity.labelFr,
                    tint = accent,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = finding.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        SeverityChip(severity = finding.severity)
                    }
                    Spacer(Modifier.height(4.dp))
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = finding.headerName,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "· ${finding.category.labelFr}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (finding.id.startsWith("ai_scan_")) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = "Détecté par IA",
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Text(
                                        text = "Détection IA",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                        if (finding.severity != AuditSeverity.PASS || triageStatus == FindingTriageStatus.FIXED) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest
                            ) {
                                Text(
                                    text = triageStatus.labelFr,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = finding.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Réduire" else "Développer",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(22.dp)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.45f))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = finding.details,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (!finding.detectedValue.isNullOrBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Valeur détectée",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.background,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = finding.detectedValue,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Recommandation défensive",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = finding.recommendation,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (finding.severity != AuditSeverity.PASS) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Cycle de traitement (Probely-style)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FindingTriageStatus.entries.forEach { option ->
                                    FilterChip(
                                        selected = triageStatus == option,
                                        onClick = { onSetTriageStatus(option) },
                                        label = {
                                            Text(option.labelFr, style = MaterialTheme.typography.labelSmall)
                                        },
                                        modifier = Modifier.testTag("triage_${finding.id}_${option.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        val tabs = listOf("En-tête", "Nginx", "Apache")
                        TabRow(
                            selectedTabIndex = snippetTab,
                            containerColor = Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.primary
                        ) {
                            tabs.forEachIndexed { idx, title ->
                                Tab(
                                    selected = snippetTab == idx,
                                    onClick = { snippetTab = idx },
                                    text = { Text(title, style = MaterialTheme.typography.labelMedium) }
                                )
                            }
                        }
                        val snippet = when (snippetTab) {
                            0 -> finding.headerSnippet
                            1 -> finding.nginxSnippet
                            else -> finding.apacheSnippet
                        }
                        CodeSnippetBox(
                            code = snippet,
                            label = tabs[snippetTab],
                            testTag = "copy_${finding.id}_snippet"
                        )

                        AiFindingFixBlock(
                            findingId = finding.id,
                            selectedStack = selectedAiStack,
                            aiState = aiState,
                            onGenerate = onGenerateAiFix
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RawHeadersAccordionCard(
    headers: List<ResponseHeaderEntry>,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(16.dp)
                    .testTag("raw_headers_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Code,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "En-têtes HTTP bruts (${headers.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Masquer" else "Afficher",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (headers.isEmpty()) {
                        Text(
                            text = "Aucun en-tête retourné.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        headers.forEach { entry ->
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = entry.name,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = entry.value,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        }
                    }
                }
            }
        }
    }
}

private data class DomainPostureRow(
    val label: String,
    val statusText: String,
    val severity: AuditSeverity,
    val requiresInternalAudit: Boolean = false
)

@Composable
private fun DefensiveDomainsCard(report: AuditReport) {
    val rows = remember(report.findings) {
        fun worstFor(id: String): AuditSeverity =
            report.findings.firstOrNull { it.id == id }?.severity ?: AuditSeverity.PASS

        val authSev = worstFor("auth_privilege_hygiene")
        val clickSev = worstFor("frame_protection")
        val xssSev = worstFor("xss_posture")
        val csrfSev = worstFor("csrf_posture")
        val mixedSev = worstFor("mixed_content")
        val rceSev = worstFor("server_rce_hygiene")
        val dataSev = worstFor("data_leak_hygiene")

        listOf(
            DomainPostureRow(
                label = "Auth & élévation de privilèges",
                statusText = if (authSev == AuditSeverity.PASS) "Hygiène OK*" else "À vérifier*",
                severity = authSev,
                requiresInternalAudit = true
            ),
            DomainPostureRow(
                label = "Clickjacking (iframe)",
                statusText = if (clickSev == AuditSeverity.PASS) "Protégé" else "À renforcer",
                severity = clickSev
            ),
            DomainPostureRow(
                label = "Cross-site scripting (XSS)",
                statusText = if (xssSev == AuditSeverity.PASS) "Défense OK" else "À renforcer",
                severity = xssSev
            ),
            DomainPostureRow(
                label = "CSRF / XSRF",
                statusText = if (csrfSev == AuditSeverity.PASS) "Signaux OK*" else "À renforcer*",
                severity = csrfSev,
                requiresInternalAudit = true
            ),
            DomainPostureRow(
                label = "Scripts à contenu mixte",
                statusText = if (mixedSev == AuditSeverity.PASS) "Protégé" else "À renforcer",
                severity = mixedSev
            ),
            DomainPostureRow(
                label = "Exécution de code serveur",
                statusText = "Audit interne*",
                severity = rceSev,
                requiresInternalAudit = true
            ),
            DomainPostureRow(
                label = "Violation de données utilisateur",
                statusText = if (dataSev == AuditSeverity.PASS) "Hygiène OK*" else "À renforcer*",
                severity = dataSev,
                requiresInternalAudit = true
            ),
            DomainPostureRow(
                label = "Exécution à distance (RCE)",
                statusText = "Audit interne*",
                severity = rceSev,
                requiresInternalAudit = true
            )
        )
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("defensive_domains_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Couverture par domaine défensif",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            rows.forEach { row ->
                val (fg, bg) = if (row.requiresInternalAudit && row.severity == AuditSeverity.PASS) {
                    WebGuardColors.semantic.info to WebGuardColors.semantic.infoContainer
                } else {
                    severityColors(row.severity)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = row.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = bg
                    ) {
                        Text(
                            text = row.statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = fg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = "* Analyse passive uniquement via en-têtes HTTP/TLS. Les failles logiques (auth, privilèges, CSRF serveur, fuite de données, RCE) ne sont pas sondées et nécessitent un audit interne autorisé.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private data class Owasp2025Row(
    val rank: Int,
    val title: String,
    val statusText: String,
    val severity: AuditSeverity,
    val requiresInternalAudit: Boolean
)

@Composable
private fun OwaspTop10Card(report: AuditReport) {
    val rows = remember(report.findings) {
        fun sev(id: String): AuditSeverity =
            report.findings.firstOrNull { it.id == id }?.severity ?: AuditSeverity.PASS

        fun worstOf(vararg ids: String): AuditSeverity =
            ids.map { sev(it) }.minByOrNull { it.sortOrder } ?: AuditSeverity.PASS

        val a01 = worstOf("frame_protection", "cors", "coop", "corp")
        val a02 = worstOf("hsts", "x_content_type", "referrer_policy", "permissions_policy", "server_disclosure")
        val a03 = sev("owasp25_supply_chain")
        val a04 = worstOf("https_transport", "tls_version", "cert_expiry")
        val a05 = sev("xss_posture")
        val a06 = sev("owasp25_insecure_design")
        val a07 = worstOf("auth_privilege_hygiene", "cookies")
        val a08 = sev("owasp25_integrity")
        val a09 = sev("owasp25_logging")
        val a10 = sev("owasp25_exceptions")

        listOf(
            Owasp2025Row(
                rank = 1,
                title = "Contrôle d'accès défaillant & SSRF",
                statusText = if (a01 == AuditSeverity.PASS) "Signaux OK*" else "À renforcer*",
                severity = a01,
                requiresInternalAudit = true
            ),
            Owasp2025Row(
                rank = 2,
                title = "Mauvaise configuration de sécurité",
                statusText = if (a02 == AuditSeverity.PASS) "Conforme" else "À corriger",
                severity = a02,
                requiresInternalAudit = false
            ),
            Owasp2025Row(
                rank = 3,
                title = "Chaîne logistique logicielle",
                statusText = if (a03 == AuditSeverity.PASS) "Pile discrète*" else "Exposée*",
                severity = a03,
                requiresInternalAudit = true
            ),
            Owasp2025Row(
                rank = 4,
                title = "Défaillances cryptographiques",
                statusText = if (a04 == AuditSeverity.PASS) "TLS conforme" else "À corriger",
                severity = a04,
                requiresInternalAudit = false
            ),
            Owasp2025Row(
                rank = 5,
                title = "Injections (SQLi / XSS)",
                statusText = if (a05 == AuditSeverity.PASS) "Défense OK*" else "À renforcer*",
                severity = a05,
                requiresInternalAudit = true
            ),
            Owasp2025Row(
                rank = 6,
                title = "Conception non sécurisée",
                statusText = "Audit interne*",
                severity = a06,
                requiresInternalAudit = true
            ),
            Owasp2025Row(
                rank = 7,
                title = "Défaillances d'authentification",
                statusText = if (a07 == AuditSeverity.PASS) "Signaux OK*" else "À renforcer*",
                severity = a07,
                requiresInternalAudit = true
            ),
            Owasp2025Row(
                rank = 8,
                title = "Intégrité logiciels & données",
                statusText = if (a08 == AuditSeverity.PASS) "CSP active*" else "À renforcer*",
                severity = a08,
                requiresInternalAudit = true
            ),
            Owasp2025Row(
                rank = 9,
                title = "Journalisation et alertes",
                statusText = "Audit interne*",
                severity = a09,
                requiresInternalAudit = true
            ),
            Owasp2025Row(
                rank = 10,
                title = "Conditions exceptionnelles",
                statusText = if (a10 == AuditSeverity.PASS) "Nominal*" else "À vérifier",
                severity = a10,
                requiresInternalAudit = a10 == AuditSeverity.PASS
            )
        )
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("owasp_2025_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Couverture OWASP Top 10 (2025)",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            rows.forEach { row ->
                val (fg, bg) = if (row.requiresInternalAudit && row.severity == AuditSeverity.PASS) {
                    WebGuardColors.semantic.info to WebGuardColors.semantic.infoContainer
                } else {
                    severityColors(row.severity)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "A${row.rank.toString().padStart(2, '0')}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = row.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = bg
                    ) {
                        Text(
                            text = row.statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = fg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = "* Évaluation passive par en-têtes HTTP et certificat TLS selon le référentiel OWASP Top 10 (2025). Les contrôles applicatifs internes (SQLi, logique métier, dépendances, journaux) nécessitent une revue du code.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private data class ComplianceScoreRow(
    val framework: String,
    val subtitle: String,
    val passed: Int,
    val total: Int
)

@Composable
private fun ComplianceFrameworksCard(report: AuditReport) {
    val rows = remember(report.findings) {
        fun isPass(id: String): Boolean =
            report.findings.firstOrNull { it.id == id }?.severity == AuditSeverity.PASS

        val pciIds = listOf("https_transport", "tls_version", "cert_expiry", "hsts", "csp", "cookies", "xss_posture")
        val isoIds = listOf("https_transport", "tls_version", "http_redirect", "hsts", "x_content_type", "frame_protection", "server_disclosure")
        val rgpdIds = listOf("https_transport", "hsts", "cookies", "referrer_policy", "data_leak_hygiene", "cors")
        val owaspIds = listOf("hsts", "csp", "frame_protection", "x_content_type", "cors", "https_transport", "cookies")

        listOf(
            ComplianceScoreRow(
                framework = "PCI-DSS v4.0 (Données bancaires)",
                subtitle = "Chiffrement TLS, HSTS, protection XSS/CSP et cookies",
                passed = pciIds.count { isPass(it) },
                total = pciIds.size
            ),
            ComplianceScoreRow(
                framework = "OWASP Top 10 (2025)",
                subtitle = "Contrôles défensifs HTTP et posture applicative",
                passed = owaspIds.count { isPass(it) },
                total = owaspIds.size
            ),
            ComplianceScoreRow(
                framework = "ISO / IEC 27001",
                subtitle = "Durcissement serveur, transport et réduction d'exposition",
                passed = isoIds.count { isPass(it) },
                total = isoIds.size
            ),
            ComplianceScoreRow(
                framework = "RGPD / Protection des données",
                subtitle = "Transport chiffré, fuite Referer et politiques CORS",
                passed = rgpdIds.count { isPass(it) },
                total = rgpdIds.size
            )
        )
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("compliance_frameworks_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Conformité multi-référentiels (Probely)",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            rows.forEach { row ->
                val ratio = if (row.total == 0) 0f else row.passed.toFloat() / row.total.toFloat()
                val pct = (ratio * 100).toInt()
                val barColor = when {
                    pct >= 80 -> WebGuardColors.semantic.success
                    pct >= 50 -> WebGuardColors.semantic.warning
                    else -> MaterialTheme.colorScheme.error
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = row.framework,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = row.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${row.passed}/${row.total} ($pct%)",
                            style = MaterialTheme.typography.labelMedium,
                            color = barColor
                        )
                    }
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = barColor,
                        trackColor = MaterialTheme.colorScheme.outlineVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun OwnerReportConclusionCard(
    report: AuditReport,
    fullReportTextProvider: () -> String
) {
    val context = LocalContext.current
    val conclusion = remember(report) { OwnerReportBuilder.buildConclusion(report) }
    val (verdictFg, verdictBg) = severityColors(conclusion.riskSeverity)
    var recipientEmail by rememberSaveable(report.host) { mutableStateOf("") }

    fun sendViaEmail() {
        val subject = OwnerReportBuilder.buildOwnerEmailSubject(report)
        val body = fullReportTextProvider()
        val emailAddress = recipientEmail.trim()
        val mailtoUri = if (emailAddress.isNotEmpty()) {
            Uri.parse("mailto:${Uri.encode(emailAddress)}")
        } else {
            Uri.parse("mailto:")
        }
        val mailIntent = Intent(Intent.ACTION_SENDTO).apply {
            data = mailtoUri
            if (emailAddress.isNotEmpty()) {
                putExtra(Intent.EXTRA_EMAIL, arrayOf(emailAddress))
            }
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        val sent = runCatching {
            context.startActivity(Intent.createChooser(mailIntent, "Envoyer au propriétaire du site"))
        }.isSuccess
        if (!sent) {
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                if (emailAddress.isNotEmpty()) {
                    putExtra(Intent.EXTRA_EMAIL, arrayOf(emailAddress))
                }
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
            }
            context.startActivity(Intent.createChooser(fallback, "Envoyer le rapport au propriétaire"))
        }
    }

    fun shareFullReport() {
        val subject = OwnerReportBuilder.buildOwnerEmailSubject(report)
        val body = fullReportTextProvider()
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        context.startActivity(Intent.createChooser(sendIntent, "Envoyer le rapport au propriétaire"))
    }

    fun copyFullReport() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Rapport propriétaire 213 WebGuard", fullReportTextProvider()))
        Toast.makeText(context, "Rapport détaillé et conclusion copiés.", Toast.LENGTH_SHORT).show()
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("owner_conclusion_card"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Rapport & Conclusion pour le propriétaire",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = verdictBg,
                border = BorderStroke(1.dp, verdictFg.copy(alpha = 0.35f))
            ) {
                Text(
                    text = conclusion.riskVerdictLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = verdictFg,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            ConclusionBlock(title = "Synthèse de l'audit", body = conclusion.executiveSummary)
            ConclusionBlock(title = "Transport & Chiffrement TLS", body = conclusion.transportConclusion)

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Plan d'action prioritaire",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                conclusion.priorityActions.forEachIndexed { idx, action ->
                    Text(
                        text = "${idx + 1}. $action",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Conclusion détaillée destinée au propriétaire",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = conclusion.finalConclusionParagraph,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            OutlinedTextField(
                value = recipientEmail,
                onValueChange = { recipientEmail = it },
                singleLine = true,
                label = { Text("E-mail du propriétaire du site (optionnel)") },
                placeholder = { Text("contact@${report.host}") },
                leadingIcon = { Icon(Icons.Rounded.Email, contentDescription = null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("owner_report_email_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = ::sendViaEmail,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("send_email_owner_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Envoyer", maxLines = 1)
                }
                OutlinedButton(
                    onClick = ::shareFullReport,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("share_full_owner_report_button")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Partager", maxLines = 1)
                }
                OutlinedButton(
                    onClick = ::copyFullReport,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("copy_owner_report_button")
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copier le rapport", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun ConclusionBlock(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun AiRemediationAssistantCard(
    report: AuditReport,
    selectedStack: TechStackChoice,
    aiState: AiStreamEvent?,
    onSelectStack: (TechStackChoice) -> Unit,
    onGenerate: () -> Unit
) {
    val context = LocalContext.current
    val isLoading = aiState is AiStreamEvent.Loading || aiState is AiStreamEvent.Streaming

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ai_remediation_card"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        text = "Solutions IA pour régler les failles",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Correctifs sur mesure générés pour ${report.host}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TechStackChoice.entries.forEach { stack ->
                    FilterChip(
                        selected = selectedStack == stack,
                        onClick = { onSelectStack(stack) },
                        enabled = !isLoading,
                        label = { Text(stack.labelFr, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("ai_stack_${stack.name.lowercase()}")
                    )
                }
            }

            Button(
                onClick = onGenerate,
                enabled = !isLoading,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("generate_global_ai_fix_button")
            ) {
                if (aiState is AiStreamEvent.Loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Analyse IA en cours…")
                } else {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (aiState is AiStreamEvent.Success) "Régénérer le plan de correction IA"
                        else "Générer les solutions avec l'IA"
                    )
                }
            }

            AiStreamResultPanel(
                aiState = aiState,
                onCopyText = { text ->
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Solutions IA 213 WebGuard", text))
                    Toast.makeText(context, "Solutions IA copiées.", Toast.LENGTH_SHORT).show()
                },
                copyTestTag = "copy_global_ai_fix_button"
            )
        }
    }
}

@Composable
private fun AiFindingFixBlock(
    findingId: String,
    selectedStack: TechStackChoice,
    aiState: AiStreamEvent?,
    onGenerate: () -> Unit
) {
    val context = LocalContext.current
    val isLoading = aiState is AiStreamEvent.Loading || aiState is AiStreamEvent.Streaming

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = onGenerate,
            enabled = !isLoading,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("ai_fix_button_$findingId")
        ) {
            if (aiState is AiStreamEvent.Loading) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Génération IA (${selectedStack.labelFr})…")
            } else {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (aiState is AiStreamEvent.Success) "Régénérer la solution IA (${selectedStack.labelFr})"
                    else "Solution IA ciblée (${selectedStack.labelFr})"
                )
            }
        }

        AiStreamResultPanel(
            aiState = aiState,
            onCopyText = { text ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Correctif IA $findingId", text))
                Toast.makeText(context, "Correctif IA copié.", Toast.LENGTH_SHORT).show()
            },
            copyTestTag = "copy_ai_fix_$findingId"
        )
    }
}

@Composable
private fun AiStreamResultPanel(
    aiState: AiStreamEvent?,
    onCopyText: (String) -> Unit,
    copyTestTag: String
) {
    when (aiState) {
        null -> Unit
        AiStreamEvent.Loading -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        text = "Rédaction des correctifs défensifs en cours…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        is AiStreamEvent.Streaming -> {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = aiState.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
        is AiStreamEvent.Success -> {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Correctif proposé par l'IA",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                        IconButton(
                            onClick = { onCopyText(aiState.text) },
                            modifier = Modifier.testTag(copyTestTag)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copier la solution IA",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Text(
                        text = aiState.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        is AiStreamEvent.Error -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = aiState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }
    }
}



