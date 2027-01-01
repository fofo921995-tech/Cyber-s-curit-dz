package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Pending
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.ScanSchedule
import com.example.model.SecurityTarget
import com.example.model.TargetCriticality
import com.example.model.TargetType
import com.example.ui.components.GradeBadge
import com.example.ui.components.formatAuditTimestamp
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.WebGuardColors

@Composable
fun TargetsScreen(
    targets: List<SecurityTarget>,
    isBusy: Boolean,
    feedbackMessage: String?,
    errorMessage: String?,
    onClearFeedback: () -> Unit,
    onClearError: () -> Unit,
    onAddTarget: (
        name: String,
        url: String,
        type: TargetType,
        criticality: TargetCriticality,
        schedule: ScanSchedule
    ) -> Unit,
    onScanTarget: (SecurityTarget) -> Unit,
    onVerifyTarget: (SecurityTarget) -> Unit,
    onUpdateTargetSchedule: (SecurityTarget, ScanSchedule) -> Unit,
    onDeleteTarget: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }
    var verifyDialogTarget by remember { mutableStateOf<SecurityTarget?>(null) }
    var deleteDialogTarget by remember { mutableStateOf<SecurityTarget?>(null) }

    val averageScore = remember(targets) {
        val scored = targets.mapNotNull { it.lastScore }
        if (scored.isEmpty()) null else scored.average().toInt()
    }
    val openCriticalSum = remember(targets) { targets.sumOf { it.lastCriticalCount } }
    val verifiedCount = remember(targets) { targets.count { it.isVerified } }

    if (showAddDialog) {
        AddTargetDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { name, url, type, crit, sched ->
                onAddTarget(name, url, type, crit, sched)
                showAddDialog = false
            }
        )
    }

    verifyDialogTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { verifyDialogTarget = null },
            title = { Text("Vérifier le domaine ${target.host}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Comme sur Probely, prouvez la propriété du domaine en publiant ce jeton dans /.well-known/213webguard.txt :",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.background,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = target.verificationToken,
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("Jeton 213 WebGuard", target.verificationToken))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Copier le jeton")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onVerifyTarget(target)
                        verifyDialogTarget = null
                    },
                    modifier = Modifier.testTag("confirm_verify_target_button")
                ) {
                    Text("Vérifier maintenant")
                }
            },
            dismissButton = {
                TextButton(onClick = { verifyDialogTarget = null }) {
                    Text("Fermer")
                }
            }
        )
    }

    deleteDialogTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteDialogTarget = null },
            title = { Text("Retirer cette cible ?") },
            text = { Text("La cible ${target.name} (${target.host}) sera retirée de votre portefeuille de surveillance.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteTarget(target.id)
                        deleteDialogTarget = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_target_button")
                ) {
                    Text("Supprimer")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteDialogTarget = null }) {
                    Text("Annuler")
                }
            }
        )
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Cibles & Posture",
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Gestion continue de vos sites et APIs (style Probely).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = { showAddDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("add_target_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Cible")
                    }
                }
            }

            item {
                TargetsOverviewKpiCard(
                    targetsCount = targets.size,
                    averageScore = averageScore,
                    criticalCount = openCriticalSum,
                    verifiedCount = verifiedCount
                )
            }

            item {
                AnimatedVisibility(visible = feedbackMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = WebGuardColors.semantic.successContainer,
                        border = BorderStroke(1.dp, WebGuardColors.semantic.success.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = WebGuardColors.semantic.success,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = feedbackMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = WebGuardColors.semantic.onSuccessContainer
                                )
                            }
                            IconButton(onClick = onClearFeedback) {
                                Icon(Icons.Rounded.Clear, contentDescription = "Fermer", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            item {
                AnimatedVisibility(visible = errorMessage != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Icon(
                            Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onClearError) {
                            Icon(Icons.Rounded.Clear, contentDescription = "Fermer", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            if (targets.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = "Aucune cible configurée",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = "Ajoutez vos applications web ou APIs pour suivre leur niveau de risque, vérifier la propriété du domaine et relancer vos audits défensifs en un clic.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = { showAddDialog = true },
                                modifier = Modifier.testTag("empty_add_target_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Ajouter une première cible")
                            }
                        }
                    }
                }
            } else {
                items(targets, key = { it.id }) { target ->
                    SecurityTargetCard(
                        target = target,
                        isBusy = isBusy,
                        onScan = { onScanTarget(target) },
                        onOpenVerify = { verifyDialogTarget = target },
                        onCycleSchedule = {
                            val next = when (target.schedule) {
                                ScanSchedule.MANUAL -> ScanSchedule.WEEKLY
                                ScanSchedule.WEEKLY -> ScanSchedule.MONTHLY
                                ScanSchedule.MONTHLY -> ScanSchedule.MANUAL
                            }
                            onUpdateTargetSchedule(target, next)
                        },
                        onDelete = { deleteDialogTarget = target }
                    )
                }
            }

            item { Spacer(Modifier.height(14.dp)) }
        }
    }
}

@Composable
private fun TargetsOverviewKpiCard(
    targetsCount: Int,
    averageScore: Int?,
    criticalCount: Int,
    verifiedCount: Int
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TargetKpiTile("Cibles", targetsCount.toString(), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            TargetKpiTile("Score moy.", averageScore?.let { "$it%" } ?: "—", WebGuardColors.semantic.success, Modifier.weight(1f))
            TargetKpiTile("Critiques", criticalCount.toString(), MaterialTheme.colorScheme.error, Modifier.weight(1f))
            TargetKpiTile("Vérifiées", verifiedCount.toString(), WebGuardColors.semantic.info, Modifier.weight(1f))
        }
    }
}

@Composable
private fun TargetKpiTile(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SecurityTargetCard(
    target: SecurityTarget,
    isBusy: Boolean,
    onScan: () -> Unit,
    onOpenVerify: () -> Unit,
    onCycleSchedule: () -> Unit,
    onDelete: () -> Unit
) {
    val critColor = when (target.criticality) {
        TargetCriticality.CRITICAL -> MaterialTheme.colorScheme.error
        TargetCriticality.HIGH -> WebGuardColors.semantic.warning
        TargetCriticality.NORMAL -> WebGuardColors.semantic.info
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("target_card_${target.id}"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GradeBadge(grade = target.lastGrade ?: "?", size = 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = target.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = target.url,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (target.lastScannedAtMs != null) {
                            "Score ${target.lastScore ?: 0}/100 · ${target.lastCriticalCount} critiques · ${formatAuditTimestamp(target.lastScannedAtMs)}"
                        } else {
                            "Pas encore analysée"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_target_${target.id}")
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Supprimer la cible",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TargetMetaTag(text = target.type.labelFr, color = MaterialTheme.colorScheme.primary)
                TargetMetaTag(text = "Criticité : ${target.criticality.labelFr}", color = critColor)
                FilterChip(
                    selected = target.isVerified,
                    onClick = onOpenVerify,
                    leadingIcon = {
                        Icon(
                            imageVector = if (target.isVerified) Icons.Rounded.VerifiedUser else Icons.Rounded.Pending,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = {
                        Text(if (target.isVerified) "Domaine vérifié" else "Vérifier domaine")
                    },
                    modifier = Modifier.testTag("verify_target_${target.id}")
                )
                FilterChip(
                    selected = target.schedule != ScanSchedule.MANUAL,
                    onClick = onCycleSchedule,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(target.schedule.labelFr) },
                    modifier = Modifier.testTag("schedule_target_${target.id}")
                )
            }

            Button(
                onClick = onScan,
                enabled = !isBusy,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scan_target_${target.id}")
            ) {
                Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Lancer l'audit défensif")
            }
        }
    }
}

@Composable
private fun TargetMetaTag(text: String, color: androidx.compose.ui.graphics.Color) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun AddTargetDialog(
    onDismiss: () -> Unit,
    onConfirm: (
        name: String,
        url: String,
        type: TargetType,
        criticality: TargetCriticality,
        schedule: ScanSchedule
    ) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf(TargetType.WEB_APP) }
    var criticality by rememberSaveable { mutableStateOf(TargetCriticality.HIGH) }
    var schedule by rememberSaveable { mutableStateOf(ScanSchedule.WEEKLY) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nouvelle cible Probely-style") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Nom du projet / service") },
                    placeholder = { Text("Ex. Portail E-Commerce") },
                    modifier = Modifier.testTag("dialog_target_name")
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    label = { Text("URL du site ou API *") },
                    placeholder = { Text("https://exemple.dz") },
                    modifier = Modifier.testTag("dialog_target_url")
                )
                Text("Type d'actif", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TargetType.entries.forEach { item ->
                        FilterChip(
                            selected = type == item,
                            onClick = { type = item },
                            label = { Text(item.labelFr) }
                        )
                    }
                }
                Text("Criticité métier", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TargetCriticality.entries.forEach { item ->
                        FilterChip(
                            selected = criticality == item,
                            onClick = { criticality = item },
                            label = { Text(item.labelFr) }
                        )
                    }
                }
                Text("Fréquence de suivi", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ScanSchedule.entries.forEach { item ->
                        FilterChip(
                            selected = schedule == item,
                            onClick = { schedule = item },
                            label = { Text(item.labelFr) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name, url, type, criticality, schedule) },
                modifier = Modifier.testTag("confirm_add_target_button")
            ) {
                Text("Enregistrer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annuler")
            }
        }
    )
}
