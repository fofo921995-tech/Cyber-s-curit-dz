package com.example.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.GuideContent
import com.example.data.HardeningConfigGenerator
import com.example.model.ChecklistCategory
import com.example.model.ChecklistItem
import com.example.model.GuideSubTab
import com.example.model.GuideTopic
import com.example.model.HardeningOptions
import com.example.ui.components.CodeSnippetBox
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.WebGuardColors

@Composable
fun GuideScreen(
    subTab: GuideSubTab,
    checklistCategory: ChecklistCategory,
    checkedIds: Set<String>,
    hardeningOptions: HardeningOptions,
    onSubTabChange: (GuideSubTab) -> Unit,
    onCategoryChange: (ChecklistCategory) -> Unit,
    onToggleChecklistItem: (String) -> Unit,
    onResetChecklist: () -> Unit,
    onUpdateHardeningOptions: ((HardeningOptions) -> HardeningOptions) -> Unit,
    modifier: Modifier = Modifier
) {
    val allChecklist = GuideContent.checklistItems
    val filteredChecklist = remember(checklistCategory) {
        if (checklistCategory == ChecklistCategory.ALL) allChecklist
        else allChecklist.filter { it.category == checklistCategory }
    }

    var confirmReset by remember { mutableStateOf(false) }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Réinitialiser la checklist ?") },
            text = { Text("Toutes les cases cochées seront décochées sur cet appareil.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmReset = false
                        onResetChecklist()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.testTag("confirm_reset_checklist_button")
                ) {
                    Text("Réinitialiser")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) {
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.MenuBook,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.guide_title),
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = stringResource(R.string.guide_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    GuideSubTab.entries.forEachIndexed { idx, tab ->
                        SegmentedButton(
                            selected = subTab == tab,
                            onClick = { onSubTabChange(tab) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = idx,
                                count = GuideSubTab.entries.size
                            ),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                inactiveContainerColor = MaterialTheme.colorScheme.surface,
                                inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier.testTag("guide_subtab_${tab.name.lowercase()}")
                        ) {
                            Text(tab.labelFr, maxLines = 1)
                        }
                    }
                }
            }

            when (subTab) {
                GuideSubTab.HEADERS -> {
                    items(GuideContent.topics, key = { it.id }) { topic ->
                        GuideTopicCard(topic = topic)
                    }
                }

                GuideSubTab.CHECKLIST -> {
                    item {
                        ChecklistProgressCard(
                            completed = allChecklist.count { it.id in checkedIds },
                            total = allChecklist.size,
                            onResetClick = { confirmReset = true }
                        )
                    }

                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ChecklistCategory.entries.forEach { cat ->
                                FilterChip(
                                    selected = checklistCategory == cat,
                                    onClick = { onCategoryChange(cat) },
                                    label = { Text(cat.labelFr) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier.testTag("checklist_filter_${cat.name.lowercase()}")
                                )
                            }
                        }
                    }

                    items(filteredChecklist, key = { it.id }) { item ->
                        ChecklistItemCard(
                            item = item,
                            checked = item.id in checkedIds,
                            onToggle = { onToggleChecklistItem(item.id) }
                        )
                    }
                }

                GuideSubTab.GENERATOR -> {
                    item {
                        HardeningGeneratorSection(
                            options = hardeningOptions,
                            onUpdateOptions = onUpdateHardeningOptions
                        )
                    }
                }
            }

            item {
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun ChecklistProgressCard(
    completed: Int,
    total: Int,
    onResetClick: () -> Unit
) {
    val ratio = if (total == 0) 0f else completed.toFloat() / total.toFloat()
    val percent = (ratio * 100).toInt()
    val accent = when {
        percent >= 85 -> WebGuardColors.semantic.success
        percent >= 50 -> MaterialTheme.colorScheme.primary
        else -> WebGuardColors.semantic.warning
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Conformité OWASP & PCI-DSS",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "$completed / $total contrôles validés ($percent %)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (completed > 0) {
                    IconButton(
                        onClick = onResetClick,
                        modifier = Modifier.testTag("reset_checklist_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = "Réinitialiser la checklist",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            LinearProgressIndicator(
                progress = { ratio },
                color = accent,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(999.dp))
            )
            Text(
                text = "Auto-évaluation défensive locale pour renforcer vos propres applications et protéger les données sensibles.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ChecklistItemCard(
    item: ChecklistItem,
    checked: Boolean,
    onToggle: () -> Unit
) {
    var expanded by remember(item.id) { mutableStateOf(false) }
    val badgeBg = when (item.category) {
        ChecklistCategory.PCI_DSS -> WebGuardColors.semantic.warningContainer
        ChecklistCategory.OWASP -> MaterialTheme.colorScheme.primaryContainer
        else -> WebGuardColors.semantic.infoContainer
    }
    val badgeFg = when (item.category) {
        ChecklistCategory.PCI_DSS -> WebGuardColors.semantic.onWarningContainer
        ChecklistCategory.OWASP -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> WebGuardColors.semantic.onInfoContainer
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("checklist_item_${item.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (checked) MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.65f)
            else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (checked) WebGuardColors.semantic.success.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(start = 6.dp, top = 10.dp, bottom = 10.dp, end = 12.dp),
                verticalAlignment = Alignment.Top
            ) {
                IconButton(
                    onClick = onToggle,
                    modifier = Modifier.testTag("checkbox_${item.id}")
                ) {
                    Icon(
                        imageVector = if (checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                        contentDescription = if (checked) "Marquer comme non validé" else "Marquer comme validé",
                        tint = if (checked) WebGuardColors.semantic.success else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeBg
                    ) {
                        Text(
                            text = item.code,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeFg,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None
                        ),
                        color = if (checked) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = item.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Réduire" else "Détails",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp)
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
                        .padding(start = 52.dp, end = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Mise en œuvre recommandée",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = item.recommendation,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun HardeningGeneratorSection(
    options: HardeningOptions,
    onUpdateOptions: ((HardeningOptions) -> HardeningOptions) -> Unit
) {
    val context = LocalContext.current
    var serverTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Nginx", "Apache", "Express")

    val generatedCode = remember(options, serverTab) {
        when (serverTab) {
            0 -> HardeningConfigGenerator.generateNginx(options)
            1 -> HardeningConfigGenerator.generateApache(options)
            else -> HardeningConfigGenerator.generateExpress(options)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Options de durcissement",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Activez les protections à inclure dans la configuration de votre serveur.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))

                GeneratorToggleRow(
                    title = "HSTS (HTTPS obligatoire 1 an)",
                    checked = options.enableHsts,
                    onCheckedChange = { checked ->
                        onUpdateOptions {
                            it.copy(
                                enableHsts = checked,
                                enableHstsPreload = if (checked) it.enableHstsPreload else false
                            )
                        }
                    }
                )
                if (options.enableHsts) {
                    GeneratorToggleRow(
                        title = "Inclure HSTS preload",
                        subtitle = "Uniquement si tous les sous-domaines utilisent HTTPS",
                        checked = options.enableHstsPreload,
                        onCheckedChange = { checked ->
                            onUpdateOptions { it.copy(enableHstsPreload = checked) }
                        }
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                GeneratorToggleRow(
                    title = "Content-Security-Policy (CSP stricte)",
                    checked = options.enableCsp,
                    onCheckedChange = { checked ->
                        onUpdateOptions { it.copy(enableCsp = checked) }
                    }
                )
                GeneratorToggleRow(
                    title = "X-Frame-Options: DENY (anti-clickjacking)",
                    checked = options.enableXfoDeny,
                    onCheckedChange = { checked ->
                        onUpdateOptions { it.copy(enableXfoDeny = checked) }
                    }
                )
                GeneratorToggleRow(
                    title = "X-Content-Type-Options: nosniff",
                    checked = options.enableNosniff,
                    onCheckedChange = { checked ->
                        onUpdateOptions { it.copy(enableNosniff = checked) }
                    }
                )
                GeneratorToggleRow(
                    title = "Referrer-Policy stricte",
                    checked = options.enableReferrerStrict,
                    onCheckedChange = { checked ->
                        onUpdateOptions { it.copy(enableReferrerStrict = checked) }
                    }
                )
                GeneratorToggleRow(
                    title = "Permissions-Policy (caméra, micro, GPS)",
                    checked = options.enablePermissionsPolicy,
                    onCheckedChange = { checked ->
                        onUpdateOptions { it.copy(enablePermissionsPolicy = checked) }
                    }
                )
                GeneratorToggleRow(
                    title = "Isolation COOP & CORP",
                    checked = options.enableCoopCorp,
                    onCheckedChange = { checked ->
                        onUpdateOptions { it.copy(enableCoopCorp = checked) }
                    }
                )
                GeneratorToggleRow(
                    title = "Masquer les bannières serveur",
                    checked = options.hideServerTokens,
                    onCheckedChange = { checked ->
                        onUpdateOptions { it.copy(hideServerTokens = checked) }
                    }
                )
            }
        }

        TabRow(
            selectedTabIndex = serverTab,
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.primary
        ) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = serverTab == idx,
                    onClick = { serverTab = idx },
                    text = { Text(label) },
                    modifier = Modifier.testTag("generator_tab_${label.lowercase()}")
                )
            }
        }

        CodeSnippetBox(
            code = generatedCode,
            label = "${tabs[serverTab]} · Prêt à déployer",
            testTag = "copy_generated_config"
        )

        OutlinedButton(
            onClick = {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Configuration défensive ${tabs[serverTab]} — 213 WebGuard")
                    putExtra(Intent.EXTRA_TEXT, generatedCode)
                }
                context.startActivity(
                    Intent.createChooser(sendIntent, "Partager la configuration")
                )
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("share_generated_config")
        ) {
            Icon(
                imageVector = Icons.Rounded.Share,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text("Partager la configuration ${tabs[serverTab]}")
        }
    }
}

@Composable
private fun GeneratorToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary
            )
        )
    }
}

@Composable
private fun GuideTopicCard(topic: GuideTopic) {
    var expanded by remember(topic.id) { mutableStateOf(topic.id == "hsts") }
    var serverTab by remember(topic.id) { mutableIntStateOf(0) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("guide_card_${topic.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)),
        border = BorderStroke(
            width = 1.dp,
            color = if (expanded) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(16.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = topic.priorityLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = topic.headerName,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = topic.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = topic.shortDescription,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Réduire" else "Développer",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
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
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = topic.whyItMatters,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    TabRow(
                        selectedTabIndex = serverTab,
                        containerColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.primary
                    ) {
                        Tab(
                            selected = serverTab == 0,
                            onClick = { serverTab = 0 },
                            text = { Text("Nginx") }
                        )
                        Tab(
                            selected = serverTab == 1,
                            onClick = { serverTab = 1 },
                            text = { Text("Apache") }
                        )
                    }

                    CodeSnippetBox(
                        code = if (serverTab == 0) topic.nginxConfig else topic.apacheConfig,
                        label = if (serverTab == 0) "Nginx" else "Apache",
                        testTag = "copy_guide_${topic.id}"
                    )
                }
            }
        }
    }
}
