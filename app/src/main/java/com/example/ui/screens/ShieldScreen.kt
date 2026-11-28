package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.blocklist.FilterCategories
import com.example.data.local.CategoryBreakdownRow
import com.example.ui.ShieldDashboardState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalNullRouteColors
import com.example.vpn.LiveQueryPreview
import com.example.vpn.VpnStatus
import java.text.NumberFormat
import java.util.Locale

@Composable
fun ShieldScreen(
    state: ShieldDashboardState,
    isRunningDiagnostic: Boolean,
    onToggleShield: () -> Unit,
    onRunDiagnostic: () -> Unit,
    onSyncRemoteLists: () -> Unit,
    onOpenActivityTab: () -> Unit,
    onOpenNetworkSettings: () -> Unit,
    onDismissPrivateDnsBanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extendedColors = LocalNullRouteColors.current
    val isActive = state.vpn.status == VpnStatus.ACTIVE
    val isStarting = state.vpn.status == VpnStatus.STARTING

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Hero Shield Core Section with generated telemetry backdrop + animated Canvas radar
        item {
            ShieldHeroSection(
                status = state.vpn.status,
                upstreamName = state.settings.upstreamDnsName,
                upstreamIp = state.settings.upstreamDnsIp,
                responseModeLabel = state.settings.blockResponseMode.label,
                isDualStackIpv6 = state.vpn.isDualStackIpv6Active,
                errorMessage = state.vpn.errorMessage,
                onToggleShield = onToggleShield
            )
        }

        // Private DNS notice when strict DoT could override local VPN DNS
        if (state.vpn.isPrivateDnsActive && !state.settings.privateDnsNoticeDismissed) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    PrivateDnsAdvisoryBanner(
                        onOpenSettings = onOpenNetworkSettings,
                        onDismiss = onDismissPrivateDnsBanner
                    )
                }
            }
        }

        // Live Intercept Ticker Pill
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                LiveTickerCard(
                    latestQuery = state.vpn.latestQuery,
                    isActive = isActive,
                    onClick = onOpenActivityTab
                )
            }
        }

        // 2x2 Telemetry Metrics Grid
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                TelemetryMetricsGrid(
                    blockedToday = state.blockedToday,
                    totalBlocked = state.totalBlocked,
                    blockRatePercent = state.blockRatePercent,
                    activeDomainCount = state.activeDomainCount,
                    enabledListCount = state.enabledFilterListCount
                )
            }
        }

        // Category Breakdown Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                BlockedBreakdownCard(
                    breakdown = state.breakdown,
                    bypassedAppCount = state.bypassedAppCount
                )
            }
        }

        // Quick Actions Row (Diagnostic + Sync)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onRunDiagnostic,
                    enabled = !isRunningDiagnostic,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("run_diagnostic_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isActive) extendedColors.shieldActive else MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    if (isRunningDiagnostic) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Radar,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_test_blocker),
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                OutlinedButton(
                    onClick = onSyncRemoteLists,
                    enabled = !state.isSyncingLists && !isStarting,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("sync_lists_quick_button"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, extendedColors.subtleBorder)
                ) {
                    if (state.isSyncingLists) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Sync Lists",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun ShieldHeroSection(
    status: VpnStatus,
    upstreamName: String,
    upstreamIp: String,
    responseModeLabel: String,
    isDualStackIpv6: Boolean,
    errorMessage: String?,
    onToggleShield: () -> Unit
) {
    val extendedColors = LocalNullRouteColors.current
    val bg = MaterialTheme.colorScheme.background
    val isActive = status == VpnStatus.ACTIVE
    val isStarting = status == VpnStatus.STARTING

    val accentColor by animateColorAsState(
        targetValue = when (status) {
            VpnStatus.ACTIVE -> extendedColors.shieldActive
            VpnStatus.STARTING -> extendedColors.warning
            VpnStatus.ERROR -> extendedColors.blocked
            VpnStatus.STOPPED -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(350),
        label = "shieldAccent"
    )

    val coreScale by animateFloatAsState(
        targetValue = if (isActive) 1.03f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "coreScale"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "radar")
    val pulseProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse"
    )
    val sweepAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweep"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(332.dp),
        contentAlignment = Alignment.Center
    ) {
        // Generated subtle telemetry artwork blended cleanly into surface background
        Image(
            painter = painterResource(id = R.drawable.img_shield_backdrop_1795758998040),
            contentDescription = stringResource(R.string.cd_backdrop_art),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (isActive) 0.28f else 0.14f)
        )

        // Vertical gradient blend so hero melts seamlessly into screen background
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to bg.copy(alpha = 0.65f),
                        0.45f to Color.Transparent,
                        1.0f to bg
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Interactive Power Core with Radar Canvas
            Box(
                modifier = Modifier.size(196.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val baseRadius = size.minDimension * 0.36f

                    if (isActive) {
                        val rippleRadius = baseRadius + (size.minDimension * 0.16f * pulseProgress)
                        drawCircle(
                            color = accentColor.copy(alpha = (1f - pulseProgress) * 0.42f),
                            radius = rippleRadius,
                            center = center,
                            style = Stroke(width = 2.5.dp.toPx())
                        )
                        val secondProgress = (pulseProgress + 0.5f) % 1f
                        val rippleRadius2 = baseRadius + (size.minDimension * 0.16f * secondProgress)
                        drawCircle(
                            color = accentColor.copy(alpha = (1f - secondProgress) * 0.25f),
                            radius = rippleRadius2,
                            center = center,
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                    }

                    // Precision outer segmented dial ring
                    drawCircle(
                        color = accentColor.copy(alpha = if (isActive) 0.26f else 0.16f),
                        radius = baseRadius + 10.dp.toPx(),
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx())
                    )

                    if (isActive || isStarting) {
                        drawArc(
                            color = accentColor,
                            startAngle = sweepAngle,
                            sweepAngle = if (isStarting) 120f else 68f,
                            useCenter = false,
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                            topLeft = Offset(
                                center.x - (baseRadius + 10.dp.toPx()),
                                center.y - (baseRadius + 10.dp.toPx())
                            ),
                            size = androidx.compose.ui.geometry.Size(
                                (baseRadius + 10.dp.toPx()) * 2f,
                                (baseRadius + 10.dp.toPx()) * 2f
                            )
                        )
                    }
                }

                // Tactile Power Core Button
                Surface(
                    modifier = Modifier
                        .size(134.dp)
                        .scale(coreScale)
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.cd_shield_toggle),
                            onClick = onToggleShield
                        )
                        .testTag("shield_power_button"),
                    shape = CircleShape,
                    color = if (isActive) {
                        extendedColors.shieldActiveContainer
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    border = BorderStroke(
                        width = if (isActive) 2.5.dp else 1.5.dp,
                        color = accentColor.copy(alpha = if (isActive) 0.95f else 0.45f)
                    ),
                    shadowElevation = if (isActive) 12.dp else 4.dp
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (isActive) Icons.Filled.GppGood else Icons.Filled.PowerSettingsNew,
                            contentDescription = stringResource(R.string.cd_shield_toggle),
                            tint = accentColor,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = when (status) {
                                VpnStatus.ACTIVE -> "ON"
                                VpnStatus.STARTING -> "..."
                                else -> "OFF"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = accentColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = when (status) {
                    VpnStatus.ACTIVE -> stringResource(R.string.status_protected)
                    VpnStatus.STARTING -> stringResource(R.string.status_starting)
                    else -> stringResource(R.string.status_standby)
                },
                style = MaterialTheme.typography.headlineSmall,
                color = if (isActive) accentColor else MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.testTag("shield_status_text")
            )

            Spacer(Modifier.height(4.dp))

            Text(
                text = errorMessage ?: when (status) {
                    VpnStatus.ACTIVE -> stringResource(R.string.status_subtitle_active)
                    VpnStatus.STARTING -> stringResource(R.string.status_subtitle_starting)
                    else -> stringResource(R.string.status_subtitle_standby)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (errorMessage != null) {
                    extendedColors.blocked
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(14.dp))

            // Monospace Tunnel Spec Chips
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TunnelSpecPill(
                    icon = Icons.Filled.Dns,
                    text = "$upstreamName · $upstreamIp",
                    tint = if (isActive) extendedColors.shieldActive else MaterialTheme.colorScheme.onSurfaceVariant
                )
                TunnelSpecPill(
                    icon = Icons.Filled.Shield,
                    text = if (isActive && isDualStackIpv6) {
                        "IPv4/6 · ${responseModeLabel.substringBefore(" ")}"
                    } else {
                        responseModeLabel.substringBefore(" ")
                    },
                    tint = extendedColors.info
                )
            }
        }
    }
}

@Composable
private fun TunnelSpecPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    tint: Color
) {
    val extendedColors = LocalNullRouteColors.current
    Surface(
        shape = RoundedCornerShape(100.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
        border = BorderStroke(1.dp, extendedColors.subtleBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun PrivateDnsAdvisoryBanner(
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val extendedColors = LocalNullRouteColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = extendedColors.warningContainer,
        border = BorderStroke(1.dp, extendedColors.warning.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = extendedColors.warning,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Android Private DNS Detected",
                        style = MaterialTheme.typography.titleSmall,
                        color = extendedColors.warning
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss notice",
                        tint = extendedColors.warning,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Custom Private DNS (DNS-over-TLS) can bypass local VPN ad filtering. Set Private DNS to Automatic or Off for full system-wide blocking.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(6.dp))
            TextButton(
                onClick = onOpenSettings,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.testTag("open_private_dns_settings_button")
            ) {
                Text(
                    text = stringResource(R.string.action_open_network_settings),
                    style = MaterialTheme.typography.labelLarge,
                    color = extendedColors.warning
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = extendedColors.warning,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun LiveTickerCard(
    latestQuery: LiveQueryPreview?,
    isActive: Boolean,
    onClick: () -> Unit
) {
    val extendedColors = LocalNullRouteColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("live_ticker_card"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extendedColors.subtleBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (latestQuery != null) {
                Icon(
                    imageVector = if (latestQuery.isBlocked) Icons.Filled.Block else Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = if (latestQuery.isBlocked) extendedColors.blocked else extendedColors.shieldActive,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = latestQuery.domain,
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (latestQuery.isBlocked) {
                            "Blocked · ${latestQuery.source}"
                        } else {
                            "Allowed · ${latestQuery.source}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (latestQuery.isBlocked) extendedColors.blocked else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = if (isActive) extendedColors.shieldActive else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (isActive) {
                        "Listening for DNS traffic from apps across your device…"
                    } else {
                        "Live DNS stream appears here once Shield is active"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "Open Activity",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun TelemetryMetricsGrid(
    blockedToday: Int,
    totalBlocked: Long,
    blockRatePercent: Int,
    activeDomainCount: Int,
    enabledListCount: Int
) {
    val extendedColors = LocalNullRouteColors.current
    val formatter = NumberFormat.getIntegerInstance(Locale.getDefault())

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MetricCard(
                label = stringResource(R.string.metric_blocked_today),
                value = formatter.format(blockedToday),
                subtitle = "Intercepted since 00:00",
                accent = extendedColors.blocked,
                modifier = Modifier.weight(1f)
            )
            MetricCard(
                label = stringResource(R.string.metric_total_blocked),
                value = formatter.format(totalBlocked),
                subtitle = "All-time ads null-routed",
                accent = extendedColors.shieldActive,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MetricCard(
                label = stringResource(R.string.metric_block_rate),
                value = "$blockRatePercent%",
                subtitle = "Of intercepted queries",
                accent = extendedColors.info,
                modifier = Modifier.weight(1f)
            )
            MetricCard(
                label = stringResource(R.string.metric_active_rules),
                value = formatter.format(activeDomainCount),
                subtitle = "$enabledListCount active filter lists",
                accent = extendedColors.warning,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun MetricCard(
    label: String,
    value: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val extendedColors = LocalNullRouteColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extendedColors.subtleBorder)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Text(
                    text = label.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BlockedBreakdownCard(
    breakdown: List<CategoryBreakdownRow>,
    bypassedAppCount: Int
) {
    val extendedColors = LocalNullRouteColors.current
    val total = breakdown.sumOf { it.count }.coerceAtLeast(1)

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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.VerifiedUser,
                        contentDescription = null,
                        tint = extendedColors.shieldActive,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Protection Breakdown",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = if (bypassedAppCount == 0) "All apps filtered" else "$bypassedAppCount bypassed",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (breakdown.isEmpty()) {
                Text(
                    text = "Category telemetry will appear as NullRoute intercepts ad networks, trackers, and malvertising requests across your apps.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                // Proportional segmented bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(100.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    breakdown.forEach { row ->
                        val weight = (row.count.toFloat() / total.toFloat()).coerceAtLeast(0.04f)
                        Box(
                            modifier = Modifier
                                .weight(weight)
                                .fillMaxSize()
                                .background(categoryColor(row.category, extendedColors))
                        )
                    }
                }

                // Category legend rows
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    breakdown.take(4).forEach { row ->
                        val color = categoryColor(row.category, extendedColors)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                )
                                Text(
                                    text = row.category,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = "${row.count}",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun categoryColor(
    category: String,
    colors: com.example.ui.theme.NullRouteExtendedColors
): Color = when (category) {
    FilterCategories.ADS -> colors.blocked
    FilterCategories.TRACKERS -> colors.warning
    FilterCategories.MALWARE -> Color(0xFFA855F7)
    FilterCategories.SOCIAL -> colors.info
    else -> colors.shieldActive
}
