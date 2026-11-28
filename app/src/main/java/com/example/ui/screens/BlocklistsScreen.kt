package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.blocklist.FilterCategories
import com.example.data.local.BlocklistSourceEntity
import com.example.data.local.SyncStatus
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalNullRouteColors
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class BlocklistFilterTab(val label: String) {
    ALL("All"),
    REMOTE("Remote URLs"),
    BUNDLED("Bundled"),
    ENABLED("Active")
}

private data class CommunityBlocklistPreset(
    val name: String,
    val url: String,
    val category: String
)

private val COMMUNITY_BLOCKLIST_PRESETS = listOf(
    CommunityBlocklistPreset(
        name = "OISD Small",
        url = "https://small.oisd.nl/domainswild2",
        category = FilterCategories.ADS
    ),
    CommunityBlocklistPreset(
        name = "HaGeZi Light",
        url = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/hosts/light.txt",
        category = FilterCategories.ADS
    ),
    CommunityBlocklistPreset(
        name = "URLHaus Malware",
        url = "https://urlhaus.abuse.ch/downloads/hostfile/",
        category = FilterCategories.MALWARE
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlocklistsScreen(
    blocklists: List<BlocklistSourceEntity>,
    activeDomainCount: Int,
    isSyncingAll: Boolean,
    onToggleBlocklist: (id: String, enabled: Boolean) -> Unit,
    onRefreshAllRemote: () -> Unit,
    onRefreshSingle: (id: String, name: String) -> Unit,
    onImportBlocklist: (name: String, url: String, category: String) -> Unit,
    onUpdateBlocklist: (id: String, name: String, url: String, category: String) -> Unit,
    onDeleteBlocklist: (id: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val extendedColors = LocalNullRouteColors.current
    var selectedFilter by remember { mutableStateOf(BlocklistFilterTab.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var showImportDialog by remember { mutableStateOf(false) }
    var editingList by remember { mutableStateOf<BlocklistSourceEntity?>(null) }
    var pendingDeleteList by remember { mutableStateOf<BlocklistSourceEntity?>(null) }

    val numberFormatter = remember { NumberFormat.getIntegerInstance(Locale.getDefault()) }
    val dateFormatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    val remoteCount = remember(blocklists) { blocklists.count { it.sourceUrl != null } }
    val enabledCount = remember(blocklists) { blocklists.count { it.isEnabled } }

    val visibleLists = remember(blocklists, selectedFilter, searchQuery) {
        val q = searchQuery.trim().lowercase()
        blocklists.filter { list ->
            val matchesTab = when (selectedFilter) {
                BlocklistFilterTab.ALL -> true
                BlocklistFilterTab.REMOTE -> list.sourceUrl != null
                BlocklistFilterTab.BUNDLED -> list.sourceUrl == null
                BlocklistFilterTab.ENABLED -> list.isEnabled
            }
            val matchesQuery = q.isEmpty() ||
                list.name.lowercase().contains(q) ||
                list.category.lowercase().contains(q) ||
                (list.sourceUrl?.lowercase()?.contains(q) == true)
            matchesTab && matchesQuery
        }
    }

    PullToRefreshBox(
        isRefreshing = isSyncingAll,
        onRefresh = onRefreshAllRemote,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Engine Telemetry & Bulk Actions Card
            item {
                BlocklistsSummaryCard(
                    activeDomainCountFormatted = numberFormatter.format(activeDomainCount),
                    enabledCount = enabledCount,
                    totalCount = blocklists.size,
                    remoteCount = remoteCount,
                    isSyncingAll = isSyncingAll,
                    onRefreshAll = onRefreshAllRemote,
                    onImportUrl = { showImportDialog = true }
                )
            }

            // Search & Source Filter Controls
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search blocklists or remote URLs…") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = stringResource(R.string.cd_search_icon)
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = stringResource(R.string.cd_clear_search)
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("blocklists_search_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BlocklistFilterTab.entries.forEach { tab ->
                            val selected = selectedFilter == tab
                            FilterChip(
                                selected = selected,
                                onClick = { selectedFilter = tab },
                                label = {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = extendedColors.shieldActiveContainer,
                                    selectedLabelColor = extendedColors.shieldActive
                                ),
                                modifier = Modifier.testTag("blocklist_filter_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            if (visibleLists.isEmpty()) {
                item {
                    BlocklistsEmptyState(
                        isFiltered = searchQuery.isNotBlank() || selectedFilter != BlocklistFilterTab.ALL,
                        onClearFilters = {
                            searchQuery = ""
                            selectedFilter = BlocklistFilterTab.ALL
                        },
                        onImportUrl = { showImportDialog = true }
                    )
                }
            } else {
                items(items = visibleLists, key = { it.id }) { list ->
                    ImportedBlocklistCard(
                        list = list,
                        domainCountFormatted = numberFormatter.format(list.domainCount),
                        lastUpdatedLabel = if (list.lastUpdatedEpochMs > 0L) {
                            dateFormatter.format(Date(list.lastUpdatedEpochMs))
                        } else {
                            "Not refreshed yet"
                        },
                        onToggle = { enabled -> onToggleBlocklist(list.id, enabled) },
                        onRefresh = if (list.sourceUrl != null) {
                            { onRefreshSingle(list.id, list.name) }
                        } else {
                            null
                        },
                        onEdit = if (!list.isBuiltIn) {
                            { editingList = list }
                        } else {
                            null
                        },
                        onDelete = if (!list.isBuiltIn) {
                            { pendingDeleteList = list }
                        } else {
                            null
                        }
                    )
                }
            }
        }
    }

    if (showImportDialog) {
        BlocklistImportDialog(
            initialList = null,
            onDismiss = { showImportDialog = false },
            onConfirm = { name, url, category ->
                onImportBlocklist(name, url, category)
                showImportDialog = false
            }
        )
    }

    editingList?.let { existing ->
        BlocklistImportDialog(
            initialList = existing,
            onDismiss = { editingList = null },
            onConfirm = { name, url, category ->
                onUpdateBlocklist(existing.id, name, url, category)
                editingList = null
            }
        )
    }

    pendingDeleteList?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteList = null },
            icon = {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = null,
                    tint = extendedColors.blocked
                )
            },
            title = { Text("Remove Blocklist?") },
            text = {
                Text(
                    "Remove \"${target.name}\" and delete all ${numberFormatter.format(target.domainCount)} locally cached domains from this list?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteBlocklist(target.id)
                        pendingDeleteList = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = extendedColors.blocked,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteList = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun BlocklistsSummaryCard(
    activeDomainCountFormatted: String,
    enabledCount: Int,
    totalCount: Int,
    remoteCount: Int,
    isSyncingAll: Boolean,
    onRefreshAll: () -> Unit,
    onImportUrl: () -> Unit
) {
    val extendedColors = LocalNullRouteColors.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extendedColors.subtleBorder)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "ACTIVE BLOCKLIST ENGINE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "$activeDomainCountFormatted unique domains",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.titleLarge,
                        color = extendedColors.shieldActive,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "$enabledCount of $totalCount lists enabled · $remoteCount remote URLs",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(extendedColors.shieldActiveContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = null,
                        tint = extendedColors.shieldActive,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onRefreshAll,
                    enabled = !isSyncingAll,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("sync_remote_lists_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (isSyncingAll) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(if (isSyncingAll) "Refreshing…" else "Refresh All")
                }

                OutlinedButton(
                    onClick = onImportUrl,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("add_filter_url_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, extendedColors.subtleBorder)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Import URL")
                }
            }
        }
    }
}

@Composable
private fun ImportedBlocklistCard(
    list: BlocklistSourceEntity,
    domainCountFormatted: String,
    lastUpdatedLabel: String,
    onToggle: (Boolean) -> Unit,
    onRefresh: (() -> Unit)?,
    onEdit: (() -> Unit)?,
    onDelete: (() -> Unit)?
) {
    val extendedColors = LocalNullRouteColors.current
    val isRemote = list.sourceUrl != null
    val isSyncing = list.syncStatus == SyncStatus.SYNCING

    val categoryAccent = when (list.category) {
        FilterCategories.ADS -> extendedColors.blocked
        FilterCategories.TRACKERS -> extendedColors.warning
        FilterCategories.MALWARE -> MaterialTheme.colorScheme.secondary
        FilterCategories.SOCIAL -> extendedColors.info
        else -> extendedColors.shieldActive
    }

    val statusDotColor = when (list.syncStatus) {
        SyncStatus.SUCCESS -> extendedColors.shieldActive
        SyncStatus.SYNCING -> extendedColors.info
        SyncStatus.ERROR -> extendedColors.blocked
        SyncStatus.IDLE -> extendedColors.warning
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("blocklist_card_${list.id}"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                list.syncStatus == SyncStatus.ERROR -> extendedColors.blocked.copy(alpha = 0.45f)
                list.isEnabled -> extendedColors.shieldActive.copy(alpha = 0.34f)
                else -> extendedColors.subtleBorder
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header: Badges + Title + On/Off Switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = categoryAccent.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = list.category.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = categoryAccent,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (isRemote) Icons.Filled.CloudDownload else Icons.Filled.CloudDone,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = if (isRemote) "REMOTE" else "BUNDLED",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Text(
                        text = list.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (!isRemote || list.description != list.sourceUrl) {
                        Text(
                            text = list.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Switch(
                    checked = list.isEnabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier.testTag("filter_switch_${list.id}")
                )
            }

            // Explicit Remote URL Pill for imported / remote blocklists
            if (isRemote && !list.sourceUrl.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Link,
                            contentDescription = "Blocklist URL",
                            tint = extendedColors.info,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = list.sourceUrl,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Sync Error Callout if last fetch failed
            if (list.syncStatus == SyncStatus.ERROR && !list.lastSyncError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = extendedColors.blockedContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ErrorOutline,
                            contentDescription = "Refresh error",
                            tint = extendedColors.blocked,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Refresh failed: ${list.lastSyncError}",
                            style = MaterialTheme.typography.bodySmall,
                            color = extendedColors.blocked,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Footer: Domain Count + Sync Timestamp + Refresh/Edit/Delete Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.5.dp,
                            color = extendedColors.info
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(statusDotColor)
                        )
                    }
                    Text(
                        text = "$domainCountFormatted domains",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = when {
                            isSyncing -> "• Refreshing…"
                            isRemote -> "• $lastUpdatedLabel"
                            else -> "• Offline"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (onRefresh != null) {
                        TextButton(
                            onClick = onRefresh,
                            enabled = !isSyncing,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("sync_single_${list.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Refresh ${list.name}",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Refresh",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                    if (onEdit != null) {
                        IconButton(
                            onClick = onEdit,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("edit_blocklist_${list.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Edit ${list.name}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (onDelete != null) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("delete_blocklist_${list.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Delete ${list.name}",
                                tint = extendedColors.blocked,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BlocklistsEmptyState(
    isFiltered: Boolean,
    onClearFilters: () -> Unit,
    onImportUrl: () -> Unit
) {
    val extendedColors = LocalNullRouteColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extendedColors.subtleBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Language,
                contentDescription = null,
                tint = extendedColors.info,
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = if (isFiltered) "No Matching Blocklists" else "No Blocklists Imported Yet",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = if (isFiltered) {
                    "Adjust your search query or filter chip, or import a new remote hosts URL."
                } else {
                    "Import a remote hosts or Adblock filter URL to expand system-wide ad blocking."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isFiltered) {
                    OutlinedButton(onClick = onClearFilters) {
                        Text("Reset Filter")
                    }
                }
                Button(onClick = onImportUrl) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import URL")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BlocklistImportDialog(
    initialList: BlocklistSourceEntity?,
    onDismiss: () -> Unit,
    onConfirm: (name: String, url: String, category: String) -> Unit
) {
    var name by remember { mutableStateOf(initialList?.name.orEmpty()) }
    var url by remember { mutableStateOf(initialList?.sourceUrl.orEmpty()) }
    var category by remember { mutableStateOf(initialList?.category ?: FilterCategories.ADS) }
    val categories = listOf(
        FilterCategories.ADS,
        FilterCategories.TRACKERS,
        FilterCategories.MALWARE,
        FilterCategories.SOCIAL,
        FilterCategories.CUSTOM
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(imageVector = Icons.Filled.Language, contentDescription = null) },
        title = { Text(if (initialList == null) "Import Remote Blocklist URL" else "Edit Blocklist URL") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (initialList == null) {
                    Text(
                        text = "QUICK COMMUNITY PRESETS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        COMMUNITY_BLOCKLIST_PRESETS.forEach { preset ->
                            AssistChip(
                                onClick = {
                                    name = preset.name
                                    url = preset.url
                                    category = preset.category
                                },
                                label = { Text(preset.name, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("List Name") },
                    placeholder = { Text("e.g. OISD Small") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_blocklist_name_input")
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Remote Hosts / Filter URL") },
                    placeholder = { Text("https://example.org/hosts.txt") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_blocklist_url_input")
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Text(
                    text = "Supports hosts (0.0.0.0 domain), Adblock (||domain^), and plain domain files.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, url, category) },
                enabled = url.isNotBlank(),
                modifier = Modifier.testTag("confirm_import_blocklist_button")
            ) {
                Text(if (initialList == null) "Import & Refresh" else "Save Changes")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
