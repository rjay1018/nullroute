package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.NullRouteViewModel
import com.example.ui.components.DiagnosticReportDialog
import com.example.ui.screens.ActivityScreen
import com.example.ui.screens.AppsScreen
import com.example.ui.screens.FiltersScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ShieldScreen
import com.example.ui.theme.LocalNullRouteColors
import com.example.ui.theme.NullRouteTheme
import com.example.vpn.VpnStatus

private enum class MainTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    SHIELD("shield", R.string.nav_shield, Icons.Filled.Shield, Icons.Outlined.Shield),
    ACTIVITY("activity", R.string.nav_activity, Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq),
    FILTERS("filters", R.string.nav_filters, Icons.Filled.FilterList, Icons.Outlined.FilterList),
    APPS("apps", R.string.nav_apps, Icons.Filled.Apps, Icons.Outlined.Apps)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: NullRouteViewModel = viewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()

            NullRouteTheme(themeMode = settings.themeMode) {
                NullRouteApp(viewModel = viewModel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NullRouteApp(
    viewModel: NullRouteViewModel
) {
    val context = LocalContext.current
    val extendedColors = LocalNullRouteColors.current
    val snackbarHostState = remember { SnackbarHostState() }

    val shieldState by viewModel.shieldState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val activityLogs by viewModel.filteredActivityLogs.collectAsStateWithLifecycle()
    val activityFilter by viewModel.activityFilter.collectAsStateWithLifecycle()
    val activitySearch by viewModel.activitySearch.collectAsStateWithLifecycle()
    val filterLists by viewModel.filterLists.collectAsStateWithLifecycle()
    val domainOverrides by viewModel.domainOverrides.collectAsStateWithLifecycle()
    val activeDomainCount by viewModel.activeDomainCount.collectAsStateWithLifecycle()
    val isSyncingLists by viewModel.isSyncingLists.collectAsStateWithLifecycle()
    val appsUiState by viewModel.appsUiState.collectAsStateWithLifecycle()
    val isLoadingApps by viewModel.isLoadingApps.collectAsStateWithLifecycle()
    val appsSearch by viewModel.appsSearch.collectAsStateWithLifecycle()
    val isRunningDiagnostic by viewModel.isRunningDiagnostic.collectAsStateWithLifecycle()
    val diagnosticReport by viewModel.diagnosticReport.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(MainTab.SHIELD) }
    var showSettingsScreen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    // VPN consent launcher
    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.startVpnTunnel()
        }
    }

    val launchVpnStart: () -> Unit = {
        val prepareIntent = VpnService.prepare(context)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            viewModel.startVpnTunnel()
        }
    }

    // Android 13+ notification permission launcher (gracefully proceeds even if denied)
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        launchVpnStart()
    }

    val onToggleShield: () -> Unit = {
        val currentStatus = shieldState.vpn.status
        if (currentStatus == VpnStatus.ACTIVE || currentStatus == VpnStatus.STARTING) {
            viewModel.stopVpnTunnel()
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    launchVpnStart()
                } else {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            } else {
                launchVpnStart()
            }
        }
    }

    val openNetworkSettings: () -> Unit = {
        runCatching {
            val intent = Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
        }
    }

    if (showSettingsScreen) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { innerPadding ->
            SettingsScreen(
                settings = settings,
                onNavigateBack = { showSettingsScreen = false },
                onSelectUpstreamDns = viewModel::updateUpstreamDns,
                onSelectBlockResponseMode = viewModel::updateBlockResponseMode,
                onSelectThemeMode = viewModel::updateThemeMode,
                onOpenNetworkSettings = openNetworkSettings,
                onClearLogs = viewModel::clearLogs,
                onResetStats = viewModel::resetAllStats,
                modifier = Modifier.padding(innerPadding)
            )
        }
    } else {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 600.dp
            val isVpnActive = shieldState.vpn.status == VpnStatus.ACTIVE

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = WindowInsets.safeDrawing,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(Modifier.size(16.dp))
                        MainTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = extendedColors.shieldActive,
                                    selectedTextColor = extendedColors.shieldActive,
                                    indicatorColor = extendedColors.shieldActiveContainer
                                ),
                                modifier = Modifier.testTag("nav_rail_${tab.route}")
                            )
                        }
                    }
                }

                Scaffold(
                    modifier = Modifier.weight(1f),
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.statusBars,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        TopAppBar(
                            title = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isVpnActive) {
                                                    extendedColors.shieldActive
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                                }
                                            )
                                    )
                                    Text(
                                        text = when (currentTab) {
                                            MainTab.SHIELD -> stringResource(R.string.app_name)
                                            MainTab.ACTIVITY -> "Live DNS Activity"
                                            MainTab.FILTERS -> "Filter Rules"
                                            MainTab.APPS -> stringResource(R.string.apps_top_bar_title)
                                        },
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                }
                            },
                            actions = {
                                IconButton(
                                    onClick = { showSettingsScreen = true },
                                    modifier = Modifier.testTag("open_settings_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Tune,
                                        contentDescription = stringResource(R.string.nav_settings)
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background
                            )
                        )
                    },
                    bottomBar = {
                        if (!useNavigationRail) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                MainTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = stringResource(tab.labelRes)
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = stringResource(tab.labelRes),
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = extendedColors.shieldActive,
                                            selectedTextColor = extendedColors.shieldActive,
                                            indicatorColor = extendedColors.shieldActiveContainer,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        modifier = Modifier.testTag("nav_bar_${tab.route}")
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        when (currentTab) {
                            MainTab.SHIELD -> ShieldScreen(
                                state = shieldState,
                                isRunningDiagnostic = isRunningDiagnostic,
                                onToggleShield = onToggleShield,
                                onRunDiagnostic = viewModel::runDiagnosticTest,
                                onSyncRemoteLists = viewModel::syncRemoteLists,
                                onOpenActivityTab = { currentTab = MainTab.ACTIVITY },
                                onOpenNetworkSettings = openNetworkSettings,
                                onDismissPrivateDnsBanner = viewModel::dismissPrivateDnsNotice
                            )
                            MainTab.ACTIVITY -> ActivityScreen(
                                logs = activityLogs,
                                filter = activityFilter,
                                searchQuery = activitySearch,
                                onFilterChange = viewModel::setActivityFilter,
                                onSearchChange = viewModel::setActivitySearch,
                                onAddCustomRule = viewModel::addCustomRule,
                                onClearLogs = viewModel::clearLogs,
                                onRunDiagnostic = viewModel::runDiagnosticTest
                            )
                            MainTab.FILTERS -> FiltersScreen(
                                filterLists = filterLists,
                                domainOverrides = domainOverrides,
                                activeDomainCount = activeDomainCount,
                                isSyncingLists = isSyncingLists,
                                onToggleFilterList = viewModel::toggleFilterList,
                                onSyncRemoteLists = viewModel::syncRemoteLists,
                                onSyncSingleBlocklist = viewModel::syncSingleBlocklist,
                                onAddCustomFilterList = viewModel::addCustomFilterList,
                                onUpdateCustomFilterList = viewModel::updateCustomFilterList,
                                onDeleteCustomFilterList = viewModel::deleteCustomFilterList,
                                onUpsertDomainOverride = viewModel::upsertDomainOverride,
                                onToggleDomainOverrideEnabled = viewModel::toggleDomainOverrideEnabled,
                                onDeleteDomainOverride = viewModel::deleteCustomRule
                            )
                            MainTab.APPS -> AppsScreen(
                                uiState = appsUiState,
                                isLoading = isLoadingApps,
                                searchQuery = appsSearch,
                                onSearchChange = viewModel::setAppsSearch,
                                onFilterModeChange = viewModel::setAppFilterMode,
                                onToggleBypass = viewModel::toggleAppBypass,
                                onEnableAllApps = viewModel::enableFilteringForAllApps,
                                onRefreshApps = viewModel::refreshInstalledApps
                            )
                        }
                    }
                }
            }
        }
    }

    diagnosticReport?.let { report ->
        DiagnosticReportDialog(
            report = report,
            onDismiss = viewModel::dismissDiagnosticReport
        )
    }
}
