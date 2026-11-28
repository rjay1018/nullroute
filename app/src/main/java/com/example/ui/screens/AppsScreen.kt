package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.RemoveModerator
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.example.R
import com.example.data.blocklist.InstalledAppInfo
import com.example.ui.AppFilterMode
import com.example.ui.AppsUiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalNullRouteColors

@Composable
fun AppsScreen(
    uiState: AppsUiState,
    isLoading: Boolean,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onFilterModeChange: (AppFilterMode) -> Unit,
    onToggleBypass: (InstalledAppInfo, Boolean) -> Unit,
    onEnableAllApps: () -> Unit,
    onRefreshApps: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extendedColors = LocalNullRouteColors.current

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

            // Per-App UID Filtering Header Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extendedColors.subtleBorder)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(extendedColors.shieldActiveContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = null,
                                tint = extendedColors.shieldActive,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.apps_header_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = extendedColors.shieldActiveContainer
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (uiState.isLiveUidEngine) {
                                                R.string.apps_mode_live_uid
                                            } else {
                                                R.string.apps_mode_split_tunnel
                                            }
                                        ),
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = extendedColors.shieldActive,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(
                                    if (uiState.isLiveUidEngine) {
                                        R.string.apps_header_desc_uid
                                    } else {
                                        R.string.apps_header_desc_split
                                    }
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onRefreshApps,
                            modifier = Modifier.testTag("apps_refresh_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = stringResource(R.string.cd_refresh_apps),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${uiState.protectedCount} filtering · ${uiState.bypassedCount} bypassed",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (uiState.bypassedCount > 0) {
                                extendedColors.warning
                            } else {
                                extendedColors.shieldActive
                            }
                        )
                        if (uiState.bypassedCount > 0) {
                            TextButton(
                                onClick = onEnableAllApps,
                                modifier = Modifier.testTag("apps_enable_all_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.size(6.dp))
                                Text(text = stringResource(R.string.apps_action_enable_all))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text(stringResource(R.string.apps_search_placeholder)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = stringResource(R.string.cd_search_icon)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchChange("") },
                            modifier = Modifier.testTag("apps_clear_search_button")
                        ) {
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
                    .testTag("apps_search_input")
            )

            Spacer(Modifier.height(8.dp))

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = uiState.filterMode == AppFilterMode.ALL,
                        onClick = { onFilterModeChange(AppFilterMode.ALL) },
                        label = {
                            Text("${stringResource(R.string.apps_filter_all)} (${uiState.totalCount})")
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = extendedColors.shieldActiveContainer,
                            selectedLabelColor = extendedColors.shieldActive
                        ),
                        modifier = Modifier.testTag("apps_filter_chip_all")
                    )
                }
                item {
                    FilterChip(
                        selected = uiState.filterMode == AppFilterMode.FILTERED,
                        onClick = { onFilterModeChange(AppFilterMode.FILTERED) },
                        label = {
                            Text("${stringResource(R.string.apps_filter_on)} (${uiState.protectedCount})")
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = extendedColors.shieldActiveContainer,
                            selectedLabelColor = extendedColors.shieldActive
                        ),
                        modifier = Modifier.testTag("apps_filter_chip_filtered")
                    )
                }
                item {
                    FilterChip(
                        selected = uiState.filterMode == AppFilterMode.BYPASSED,
                        onClick = { onFilterModeChange(AppFilterMode.BYPASSED) },
                        label = {
                            Text("${stringResource(R.string.apps_filter_bypassed)} (${uiState.bypassedCount})")
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = extendedColors.warning.copy(alpha = 0.18f),
                            selectedLabelColor = extendedColors.warning
                        ),
                        modifier = Modifier.testTag("apps_filter_chip_bypassed")
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
        }

        when {
            isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
            uiState.apps.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Apps,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = stringResource(R.string.empty_apps_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.empty_apps_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .widthIn(max = 680.dp)
                        .testTag("installed_apps_list"),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(items = uiState.apps, key = { it.packageName }) { appInfo ->
                        AppFilterRow(
                            appInfo = appInfo,
                            onFilteringToggle = { filteringEnabled ->
                                onToggleBypass(appInfo, !filteringEnabled)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppFilterRow(
    appInfo: InstalledAppInfo,
    onFilteringToggle: (Boolean) -> Unit
) {
    val extendedColors = LocalNullRouteColors.current
    val isFilteringEnabled = !appInfo.isBypassed
    val appBitmap = remember(appInfo.packageName) {
        runCatching { appInfo.icon?.toBitmap(width = 96, height = 96)?.asImageBitmap() }.getOrNull()
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("app_item_${appInfo.packageName}"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (appInfo.isBypassed) {
                extendedColors.warning.copy(alpha = 0.5f)
            } else {
                extendedColors.subtleBorder
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (appBitmap != null) {
                Image(
                    bitmap = appBitmap,
                    contentDescription = "${appInfo.label} icon",
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Android,
                        contentDescription = stringResource(R.string.cd_app_icon),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = appInfo.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (appInfo.uid >= 0) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "UID ${appInfo.uid}",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                Text(
                    text = appInfo.packageName,
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (isFilteringEnabled) {
                            Icons.Filled.Shield
                        } else {
                            Icons.Outlined.RemoveModerator
                        },
                        contentDescription = null,
                        tint = if (isFilteringEnabled) extendedColors.shieldActive else extendedColors.warning,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = stringResource(
                            if (isFilteringEnabled) {
                                R.string.apps_status_filtering
                            } else {
                                R.string.apps_status_bypassed
                            }
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isFilteringEnabled) extendedColors.shieldActive else extendedColors.warning,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Switch(
                checked = isFilteringEnabled,
                onCheckedChange = onFilteringToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = extendedColors.shieldActive
                ),
                modifier = Modifier
                    .testTag("app_filter_switch_${appInfo.packageName}")
                    .semantics {
                        contentDescription = if (isFilteringEnabled) {
                            "Disable ad filtering for ${appInfo.label}"
                        } else {
                            "Enable ad filtering for ${appInfo.label}"
                        }
                    }
            )
        }
    }
}
