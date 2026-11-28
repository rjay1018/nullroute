package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AppSettings
import com.example.data.local.BlockResponseMode
import com.example.data.local.UPSTREAM_DNS_PRESETS
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalNullRouteColors
import com.example.ui.theme.ThemeMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onNavigateBack: () -> Unit,
    onSelectUpstreamDns: (ip: String, name: String) -> Unit,
    onSelectBlockResponseMode: (BlockResponseMode) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onOpenNetworkSettings: () -> Unit,
    onClearLogs: () -> Unit,
    onResetStats: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onNavigateBack)

    val extendedColors = LocalNullRouteColors.current
    var showCustomDnsDialog by remember { mutableStateOf(false) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }

    val isCustomDns = UPSTREAM_DNS_PRESETS.none { it.ip == settings.upstreamDnsIp }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = "Engine Settings",
                    style = MaterialTheme.typography.titleLarge
                )
            },
            navigationIcon = {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.testTag("settings_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back"
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Upstream DNS Resolver
            item {
                SettingsSectionCard(
                    title = "Upstream DNS Resolver",
                    subtitle = "Allowed queries are forwarded directly over a protected UDP socket.",
                    icon = Icons.Filled.Dns
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        UPSTREAM_DNS_PRESETS.forEach { preset ->
                            val selected = settings.upstreamDnsIp == preset.ip
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectUpstreamDns(preset.ip, preset.name) }
                                    .padding(vertical = 8.dp, horizontal = 4.dp)
                                    .testTag("dns_preset_${preset.id}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = { onSelectUpstreamDns(preset.ip, preset.name) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = preset.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = preset.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = preset.ip,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) extendedColors.shieldActive else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showCustomDnsDialog = true }
                                .padding(vertical = 8.dp, horizontal = 4.dp)
                                .testTag("dns_custom_option"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isCustomDns,
                                onClick = { showCustomDnsDialog = true }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Custom IPv4 DNS",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (isCustomDns) settings.upstreamDnsIp else "Enter your own resolver IP",
                                    fontFamily = if (isCustomDns) JetBrainsMonoFontFamily else null,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isCustomDns) extendedColors.shieldActive else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Configure custom DNS",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Block Response Mode
            item {
                SettingsSectionCard(
                    title = "Blocked Query Response",
                    subtitle = "Choose how NullRoute answers blocked ad & tracker DNS lookups.",
                    icon = Icons.Filled.Tune
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        BlockResponseMode.entries.forEach { mode ->
                            val selected = settings.blockResponseMode == mode
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectBlockResponseMode(mode) }
                                    .padding(vertical = 8.dp, horizontal = 4.dp)
                                    .testTag("response_mode_${mode.name}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = { onSelectBlockResponseMode(mode) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = mode.summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Appearance
            item {
                SettingsSectionCard(
                    title = "Appearance",
                    subtitle = "Choose your preferred console theme.",
                    icon = Icons.Filled.DarkMode
                ) {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("theme_mode_selector")
                    ) {
                        val modes = listOf(
                            ThemeMode.DARK to "Dark",
                            ThemeMode.LIGHT to "Light",
                            ThemeMode.SYSTEM to "System"
                        )
                        modes.forEachIndexed { index, (mode, label) ->
                            SegmentedButton(
                                selected = settings.themeMode == mode,
                                onClick = { onSelectThemeMode(mode) },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size)
                            ) {
                                Text(label)
                            }
                        }
                    }
                }
            }

            // Rootless Setup & Private DNS Note
            item {
                SettingsSectionCard(
                    title = "How Rootless Blocking Works",
                    subtitle = "100% on-device local VPN tunnel — zero traffic leaves your phone through third-party VPN servers.",
                    icon = Icons.Filled.Info
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "NullRoute registers a local DNS-only VPN tunnel (10.111.222.2) so only DNS lookups are inspected while your regular app traffic runs at full speed. If you use custom Private DNS in Android Network Settings, switch it to Automatic or Off so apps use NullRoute's DNS shield.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = onOpenNetworkSettings,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, extendedColors.subtleBorder),
                            modifier = Modifier.testTag("settings_open_network_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.action_open_network_settings))
                        }
                    }
                }
            }

            // Data & Logs Management
            item {
                SettingsSectionCard(
                    title = "Local Storage & Logs",
                    subtitle = "All DNS logs and rules stay strictly on your device.",
                    icon = Icons.Filled.DeleteForever
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onClearLogs,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_clear_logs_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Clear Logs")
                        }
                        Button(
                            onClick = { showResetConfirmDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_reset_stats_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = extendedColors.blockedContainer,
                                contentColor = extendedColors.blocked
                            )
                        ) {
                            Text("Reset All Stats", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showCustomDnsDialog) {
        var ipInput by remember { mutableStateOf(if (isCustomDns) settings.upstreamDnsIp else "") }
        AlertDialog(
            onDismissRequest = { showCustomDnsDialog = false },
            title = { Text("Custom Upstream DNS") },
            text = {
                OutlinedTextField(
                    value = ipInput,
                    onValueChange = { ipInput = it },
                    label = { Text("IPv4 Address") },
                    placeholder = { Text("e.g. 1.0.0.1 or 9.9.9.10") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSelectUpstreamDns(ipInput, "Custom DNS")
                        showCustomDnsDialog = false
                    },
                    enabled = ipInput.isNotBlank()
                ) {
                    Text("Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDnsDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            title = { Text("Reset Logs & Lifetime Stats?") },
            text = {
                Text("This clears all saved DNS activity entries and resets your all-time blocked counter back to zero. Your filter lists and custom rules will remain untouched.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onResetStats()
                        showResetConfirmDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = extendedColors.blocked,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Reset")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit
) {
    val extendedColors = LocalNullRouteColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 680.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extendedColors.subtleBorder)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = extendedColors.shieldActive,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                content()
            }
        }
    }
}
