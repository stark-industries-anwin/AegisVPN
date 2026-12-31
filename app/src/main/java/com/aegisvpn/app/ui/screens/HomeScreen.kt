package com.aegisvpn.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aegisvpn.app.model.Formatters
import com.aegisvpn.app.model.PublicVpnServer
import com.aegisvpn.app.model.SplitTunnelMode
import com.aegisvpn.app.model.UserSettings
import com.aegisvpn.app.model.VpnCountry
import com.aegisvpn.app.model.VpnMode
import com.aegisvpn.app.model.VpnProfile
import com.aegisvpn.app.model.VpnRuntimeState
import com.aegisvpn.app.model.VpnStatus
import com.aegisvpn.app.ui.components.ObsidianCard
import com.aegisvpn.app.ui.components.PowerOrb
import com.aegisvpn.app.ui.components.StatusBadge
import com.aegisvpn.app.ui.components.TrafficGraph
import com.aegisvpn.app.ui.theme.AmberConnecting
import com.aegisvpn.app.ui.theme.CyanAccent
import com.aegisvpn.app.ui.theme.EmeraldPrimary
import com.aegisvpn.app.ui.theme.MonoMetricStyle
import com.aegisvpn.app.ui.theme.MonoTimerStyle
import com.aegisvpn.app.ui.theme.ObsidianBg
import com.aegisvpn.app.ui.theme.ObsidianBorder
import com.aegisvpn.app.ui.theme.ObsidianCard
import com.aegisvpn.app.ui.theme.ObsidianCardElevated
import com.aegisvpn.app.ui.theme.RoseError
import com.aegisvpn.app.ui.theme.TextMuted
import com.aegisvpn.app.ui.theme.TextPrimary
import com.aegisvpn.app.ui.theme.TextSecondary
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    runtime: VpnRuntimeState,
    settings: UserSettings,
    activeProfile: VpnProfile?,
    activePublicServer: PublicVpnServer?,
    liveServerCount: Int,
    selectedCountry: VpnCountry,
    countryServerCount: Int,
    countryPingMs: Long?,
    onToggleConnection: () -> Unit,
    onSelectMode: (VpnMode) -> Unit,
    onOpenCountryPicker: () -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenSplitTunnel: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismissError: () -> Unit
) {
    var elapsedMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(runtime.status, runtime.stats.connectedSinceMs) {
        if (runtime.status == VpnStatus.CONNECTED && runtime.stats.connectedSinceMs > 0L) {
            while (true) {
                elapsedMs = (System.currentTimeMillis() - runtime.stats.connectedSinceMs).coerceAtLeast(0L)
                delay(1000L)
            }
        } else {
            elapsedMs = 0L
        }
    }

    val isConnected = runtime.status == VpnStatus.CONNECTED
    val topGlowColor = when (runtime.status) {
        VpnStatus.CONNECTED -> EmeraldPrimary.copy(alpha = 0.14f)
        VpnStatus.CONNECTING -> AmberConnecting.copy(alpha = 0.12f)
        VpnStatus.ERROR -> RoseError.copy(alpha = 0.12f)
        else -> CyanAccent.copy(alpha = 0.06f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(topGlowColor, ObsidianBg, ObsidianBg),
                    endY = 900f
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "ANWIN VPN",
                        style = MaterialTheme.typography.titleLarge.copy(
                            letterSpacing = 2.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = TextPrimary
                    )
                    Text(
                        text = if (isConnected) "Encrypted tunnel active" else "Zero-knowledge shield",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )
                }

                StatusBadge(
                    label = when (runtime.status) {
                        VpnStatus.CONNECTED -> "PROTECTED"
                        VpnStatus.CONNECTING -> "CONNECTING"
                        VpnStatus.DISCONNECTING -> "STOPPING"
                        VpnStatus.ERROR -> "ATTENTION"
                        VpnStatus.DISCONNECTED -> "UNPROTECTED"
                    },
                    dotColor = when (runtime.status) {
                        VpnStatus.CONNECTED -> EmeraldPrimary
                        VpnStatus.CONNECTING -> AmberConnecting
                        VpnStatus.DISCONNECTING -> CyanAccent
                        VpnStatus.ERROR -> RoseError
                        VpnStatus.DISCONNECTED -> TextSecondary
                    }
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Mode switcher pill
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ObsidianCard,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    VpnMode.entries.forEach { mode ->
                        val selected = settings.selectedMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (selected) ObsidianCardElevated else Color.Transparent
                                )
                                .clickable { onSelectMode(mode) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = when (mode) {
                                        VpnMode.FREE_SERVERS -> Icons.Rounded.Public
                                        VpnMode.ENCRYPTED_DNS -> Icons.Rounded.Dns
                                        VpnMode.WIREGUARD -> Icons.Rounded.Lock
                                    },
                                    contentDescription = null,
                                    tint = if (selected) EmeraldPrimary else TextMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                                    color = if (selected) TextPrimary else TextSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Error banner if needed
            AnimatedVisibility(visible = runtime.errorMessage != null) {
                ObsidianCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    borderColor = RoseError.copy(alpha = 0.5f),
                    containerColor = RoseError.copy(alpha = 0.10f),
                    onClick = onDismissError
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = RoseError,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = runtime.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Hero glowing orb
            PowerOrb(
                status = runtime.status,
                onClick = onToggleConnection
            )

            // Session timer & hint
            Text(
                text = if (isConnected) Formatters.duration(elapsedMs) else "00:00",
                style = MonoTimerStyle,
                color = if (isConnected) TextPrimary else TextMuted
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = when (runtime.status) {
                    VpnStatus.CONNECTED -> "Tap shield to disconnect"
                    VpnStatus.CONNECTING -> runtime.activeEndpoint.ifBlank { "Establishing encrypted route…" }
                    VpnStatus.DISCONNECTING -> "Closing tunnel cleanly…"
                    else -> "Tap power to protect this phone"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(22.dp))

            // Prominent Country Selector Card
            val displayFlag = if (settings.selectedMode == VpnMode.FREE_SERVERS && activePublicServer != null) {
                activePublicServer.flag
            } else {
                selectedCountry.flag
            }
            val displayCountryName = if (settings.selectedMode == VpnMode.FREE_SERVERS && activePublicServer != null) {
                activePublicServer.countryName
            } else {
                selectedCountry.name
            }
            val displayCountrySub = when {
                settings.selectedMode == VpnMode.FREE_SERVERS && activePublicServer != null -> {
                    val pingPart = activePublicServer.pingMs?.let { "${it} ms • " }.orEmpty()
                    "${pingPart}${activePublicServer.speedMbps.toInt()} Mbps • $liveServerCount live"
                }
                countryServerCount > 0 && countryPingMs != null ->
                    "${selectedCountry.city} • ${countryPingMs} ms"
                countryServerCount > 0 ->
                    "${selectedCountry.city} • $countryServerCount server(s)"
                liveServerCount > 0 ->
                    "$liveServerCount free live servers ready"
                else ->
                    "${selectedCountry.city} • Tap to load servers"
            }

            ObsidianCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = if (isConnected) EmeraldPrimary.copy(alpha = 0.45f) else CyanAccent.copy(alpha = 0.35f),
                onClick = onOpenCountryPicker
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(ObsidianCardElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = displayFlag, fontSize = 24.sp)
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "COUNTRY / LOCATION",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                        Text(
                            text = displayCountryName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = displayCountrySub,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (countryServerCount > 0 || activePublicServer != null) EmeraldPrimary else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "Change",
                        style = MaterialTheme.typography.labelLarge,
                        color = CyanAccent
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "Select country",
                        tint = CyanAccent
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Active Endpoint / Provider Selector Card
            val targetTitle = when (settings.selectedMode) {
                VpnMode.FREE_SERVERS -> activePublicServer?.hostName ?: "Fastest Free Server"
                VpnMode.ENCRYPTED_DNS -> "${settings.selectedDns.displayName} (DoH)"
                VpnMode.WIREGUARD -> activeProfile?.name ?: "No WireGuard profile"
            }
            val targetSubtitle = when (settings.selectedMode) {
                VpnMode.FREE_SERVERS -> activePublicServer?.let { "${it.ip} • OpenVPN 3" } ?: "Tap to choose a live free relay"
                VpnMode.ENCRYPTED_DNS -> settings.selectedDns.tagline
                VpnMode.WIREGUARD -> activeProfile?.endpoint ?: "Tap to import a .conf file or create keys"
            }
            val targetAction = when (settings.selectedMode) {
                VpnMode.FREE_SERVERS -> onOpenCountryPicker
                VpnMode.ENCRYPTED_DNS -> onOpenSettings
                VpnMode.WIREGUARD -> onOpenProfiles
            }

            ObsidianCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = if (isConnected) EmeraldPrimary.copy(alpha = 0.4f) else ObsidianBorder,
                onClick = targetAction
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isConnected) EmeraldPrimary.copy(alpha = 0.14f) else ObsidianCardElevated
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when (settings.selectedMode) {
                                VpnMode.FREE_SERVERS -> Icons.Rounded.Public
                                VpnMode.ENCRYPTED_DNS -> Icons.Rounded.Dns
                                VpnMode.WIREGUARD -> Icons.Rounded.Lock
                            },
                            contentDescription = null,
                            tint = if (isConnected) EmeraldPrimary else CyanAccent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (settings.selectedMode) {
                                VpnMode.FREE_SERVERS -> "FREE OPENVPN RELAY"
                                VpnMode.ENCRYPTED_DNS -> "DNS RESOLVER"
                                VpnMode.WIREGUARD -> "WIREGUARD SERVER"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                        Text(
                            text = targetTitle,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = targetSubtitle,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = if (settings.selectedMode != VpnMode.ENCRYPTED_DNS) {
                                    FontFamily.Monospace
                                } else {
                                    FontFamily.Default
                                }
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "Change",
                        tint = TextMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Live Traffic Stats & Sparkline Card
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "LIVE THROUGHPUT",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LegendDot(label = "Down", color = EmeraldPrimary)
                        LegendDot(label = "Up", color = CyanAccent)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                TrafficGraph(samples = runtime.stats.samples)

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MetricBox(
                        icon = Icons.Rounded.ArrowDownward,
                        label = "Download",
                        speed = Formatters.speed(runtime.stats.rxBytesPerSec),
                        total = Formatters.bytes(runtime.stats.rxBytes),
                        accent = EmeraldPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    MetricBox(
                        icon = Icons.Rounded.ArrowUpward,
                        label = "Upload",
                        speed = Formatters.speed(runtime.stats.txBytesPerSec),
                        total = Formatters.bytes(runtime.stats.txBytes),
                        accent = CyanAccent,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (settings.selectedMode == VpnMode.ENCRYPTED_DNS) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MiniStatChip(
                            icon = Icons.Rounded.Dns,
                            label = "Queries",
                            value = runtime.stats.dnsQueries.toString(),
                            color = CyanAccent,
                            modifier = Modifier.weight(1f)
                        )
                        MiniStatChip(
                            icon = Icons.Rounded.Block,
                            label = "Blocked",
                            value = runtime.stats.dnsBlocked.toString(),
                            color = EmeraldPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Split Tunneling quick status card
            val splitSummary = when (settings.splitTunnelMode) {
                SplitTunnelMode.OFF -> "All apps protected"
                SplitTunnelMode.EXCLUDE -> "${settings.splitTunnelApps.size} apps bypassed"
                SplitTunnelMode.INCLUDE -> "${settings.splitTunnelApps.size} apps routed"
            }

            ObsidianCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = onOpenSplitTunnel
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = if (settings.splitTunnelMode == SplitTunnelMode.OFF) TextMuted else CyanAccent,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Split Tunneling",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "${settings.splitTunnelMode.label} • $splitSummary",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = TextMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(RoundedCornerShape(50))
                .background(color)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary
        )
    }
}

@Composable
private fun MetricBox(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    speed: String,
    total: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = ObsidianCardElevated,
        border = BorderStroke(1.dp, ObsidianBorder)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(text = speed, style = MonoMetricStyle, maxLines = 1)
            Text(
                text = "Total $total",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
        }
    }
}

@Composable
private fun MiniStatChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = ObsidianCardElevated,
        border = BorderStroke(1.dp, ObsidianBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            }
            Text(value, style = MonoMetricStyle.copy(fontSize = 14.sp), color = TextPrimary)
        }
    }
}
