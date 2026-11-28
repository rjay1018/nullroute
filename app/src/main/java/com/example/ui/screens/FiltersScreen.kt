package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Rule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.BlocklistSourceEntity
import com.example.data.local.DomainOverrideEntity
import com.example.data.local.OverrideAction
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalNullRouteColors

private enum class OverrideFilter {
    ALL, ALLOW, BLOCK
}

@Composable
fun FiltersScreen(
    filterLists: List<BlocklistSourceEntity>,
    domainOverrides: List<DomainOverrideEntity>,
    activeDomainCount: Int,
    isSyncingLists: Boolean,
    onToggleFilterList: (String, Boolean) -> Unit,
    onSyncRemoteLists: () -> Unit,
    onSyncSingleBlocklist: (id: String, name: String) -> Unit,
    onAddCustomFilterList: (name: String, url: String, category: String) -> Unit,
    onUpdateCustomFilterList: (id: String, name: String, url: String, category: String) -> Unit,
    onDeleteCustomFilterList: (String) -> Unit,
    onUpsertDomainOverride: (domain: String, action: OverrideAction, matchSubdomains: Boolean, note: String, isEnabled: Boolean) -> Unit,
    onToggleDomainOverrideEnabled: (domain: String, enabled: Boolean) -> Unit,
    onDeleteDomainOverride: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val extendedColors = LocalNullRouteColors.current
    var selectedSection by remember { mutableIntStateOf(0) } // 0 = Blocklists, 1 = Overrides
    var overrideFilter by remember { mutableStateOf(OverrideFilter.ALL) }
    var editingOverride by remember { mutableStateOf<DomainOverrideEntity?>(null) }
    var showAddOverrideDialog by remember { mutableStateOf(false) }

    val visibleOverrides = remember(domainOverrides, overrideFilter) {
        when (overrideFilter) {
            OverrideFilter.ALL -> domainOverrides
            OverrideFilter.ALLOW -> domainOverrides.filter { it.action == OverrideAction.ALLOW }
            OverrideFilter.BLOCK -> domainOverrides.filter { it.action == OverrideAction.BLOCK }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
        ) {
            Spacer(Modifier.height(8.dp))

            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("filters_section_switcher")
            ) {
                SegmentedButton(
                    selected = selectedSection == 0,
                    onClick = { selectedSection = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.testTag("tab_filter_lists")
                ) {
                    Text("Blocklists (${filterLists.count { it.isEnabled }})")
                }
                SegmentedButton(
                    selected = selectedSection == 1,
                    onClick = { selectedSection = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.testTag("tab_custom_rules")
                ) {
                    Text("Overrides (${domainOverrides.size})")
                }
            }

            Spacer(Modifier.height(12.dp))
        }

        if (selectedSection == 0) {
            BlocklistsScreen(
                blocklists = filterLists,
                activeDomainCount = activeDomainCount,
                isSyncingAll = isSyncingLists,
                onToggleBlocklist = onToggleFilterList,
                onRefreshAllRemote = onSyncRemoteLists,
                onRefreshSingle = onSyncSingleBlocklist,
                onImportBlocklist = onAddCustomFilterList,
                onUpdateBlocklist = onUpdateCustomFilterList,
                onDeleteBlocklist = onDeleteCustomFilterList,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .widthIn(max = 680.dp)
            ) {
                Button(
                    onClick = { showAddOverrideDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("add_custom_rule_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_add_rule))
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = overrideFilter == OverrideFilter.ALL,
                        onClick = { overrideFilter = OverrideFilter.ALL },
                        label = { Text("All (${domainOverrides.size})") },
                        modifier = Modifier.testTag("override_filter_all")
                    )
                    FilterChip(
                        selected = overrideFilter == OverrideFilter.ALLOW,
                        onClick = { overrideFilter = OverrideFilter.ALLOW },
                        label = { Text("Allow (${domainOverrides.count { it.action == OverrideAction.ALLOW }})") },
                        modifier = Modifier.testTag("override_filter_allow")
                    )
                    FilterChip(
                        selected = overrideFilter == OverrideFilter.BLOCK,
                        onClick = { overrideFilter = OverrideFilter.BLOCK },
                        label = { Text("Block (${domainOverrides.count { it.action == OverrideAction.BLOCK }})") },
                        modifier = Modifier.testTag("override_filter_block")
                    )
                }

                Spacer(Modifier.height(10.dp))

                if (visibleOverrides.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, extendedColors.subtleBorder),
                                modifier = Modifier.size(68.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Rule,
                                        contentDescription = null,
                                        tint = extendedColors.info,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.empty_custom_rules_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = stringResource(R.string.empty_custom_rules_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(items = visibleOverrides, key = { it.domain }) { rule ->
                            DomainOverrideCard(
                                rule = rule,
                                onEdit = { editingOverride = rule },
                                onToggleEnabled = { enabled -> onToggleDomainOverrideEnabled(rule.domain, enabled) },
                                onDelete = { onDeleteDomainOverride(rule.domain) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddOverrideDialog) {
        DomainOverrideDialog(
            initialRule = null,
            onDismiss = { showAddOverrideDialog = false },
            onConfirm = { domain, action, matchSubdomains, note ->
                onUpsertDomainOverride(domain, action, matchSubdomains, note, true)
                showAddOverrideDialog = false
            }
        )
    }

    editingOverride?.let { existing ->
        DomainOverrideDialog(
            initialRule = existing,
            onDismiss = { editingOverride = null },
            onConfirm = { domain, action, matchSubdomains, note ->
                onUpsertDomainOverride(domain, action, matchSubdomains, note, existing.isEnabled)
                editingOverride = null
            }
        )
    }
}

@Composable
private fun DomainOverrideCard(
    rule: DomainOverrideEntity,
    onEdit: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val extendedColors = LocalNullRouteColors.current
    val isAllow = rule.action == OverrideAction.ALLOW
    val accent = if (isAllow) extendedColors.shieldActive else extendedColors.blocked
    val bg = if (isAllow) extendedColors.shieldActiveContainer else extendedColors.blockedContainer

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (rule.isEnabled) 1f else 0.6f)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onEdit),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extendedColors.subtleBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isAllow) Icons.Filled.CheckCircle else Icons.Filled.Block,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = rule.domain,
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (isAllow) "ALLOW" else "BLOCK",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (rule.matchSubdomains) "• +Subdomains" else "• Exact only",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!rule.isEnabled) {
                        Text(
                            text = "• Paused",
                            style = MaterialTheme.typography.labelSmall,
                            color = extendedColors.warning
                        )
                    }
                }
                if (rule.note.isNotBlank()) {
                    Text(
                        text = rule.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Switch(
                checked = rule.isEnabled,
                onCheckedChange = onToggleEnabled,
                modifier = Modifier.testTag("toggle_override_${rule.domain}")
            )

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .size(36.dp)
                    .testTag("delete_rule_${rule.domain}")
            ) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = stringResource(R.string.cd_delete_rule),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun DomainOverrideDialog(
    initialRule: DomainOverrideEntity?,
    onDismiss: () -> Unit,
    onConfirm: (domain: String, action: OverrideAction, matchSubdomains: Boolean, note: String) -> Unit
) {
    var domainText by remember { mutableStateOf(initialRule?.domain.orEmpty()) }
    var action by remember { mutableStateOf(initialRule?.action ?: OverrideAction.BLOCK) }
    var matchSubdomains by remember { mutableStateOf(initialRule?.matchSubdomains ?: true) }
    var noteText by remember { mutableStateOf(initialRule?.note.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(imageVector = Icons.Filled.Rule, contentDescription = null) },
        title = { Text(if (initialRule == null) "Add Domain Override" else "Edit Domain Override") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = domainText,
                    onValueChange = { domainText = it },
                    enabled = initialRule == null,
                    label = { Text("Domain") },
                    placeholder = { Text("e.g. ads.example.com") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_rule_domain_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = action == OverrideAction.BLOCK,
                        onClick = { action = OverrideAction.BLOCK },
                        label = { Text("Block") },
                        leadingIcon = {
                            Icon(Icons.Filled.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    )
                    FilterChip(
                        selected = action == OverrideAction.ALLOW,
                        onClick = { action = OverrideAction.ALLOW },
                        label = { Text("Allowlist") },
                        leadingIcon = {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { matchSubdomains = !matchSubdomains }
                ) {
                    Checkbox(
                        checked = matchSubdomains,
                        onCheckedChange = { matchSubdomains = it }
                    )
                    Column {
                        Text(
                            text = "Include subdomains",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = if (matchSubdomains) {
                                "Matches domain and all *.domain hosts"
                            } else {
                                "Matches only this exact hostname"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Note (optional)") },
                    placeholder = { Text("e.g. Required for reward video") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(domainText, action, matchSubdomains, noteText) },
                enabled = domainText.isNotBlank(),
                modifier = Modifier.testTag("confirm_add_rule_button")
            ) {
                Text("Save Override")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
