package com.aegisvpn.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aegisvpn.app.BuildConfig
import com.aegisvpn.app.model.DnsProvider
import com.aegisvpn.app.model.UserSettings
import com.aegisvpn.app.update.UpdateState
import com.aegisvpn.app.ui.components.ObsidianCard
import com.aegisvpn.app.ui.theme.CyanAccent
import com.aegisvpn.app.ui.theme.EmeraldPrimary
import com.aegisvpn.app.ui.theme.ObsidianBg
import com.aegisvpn.app.ui.theme.ObsidianBorder
import com.aegisvpn.app.ui.theme.ObsidianCard
import com.aegisvpn.app.ui.theme.ObsidianCardElevated
import com.aegisvpn.app.ui.theme.TextMuted
import com.aegisvpn.app.ui.theme.TextPrimary
import com.aegisvpn.app.ui.theme.TextSecondary

@Composable
fun SettingsScreen(
    settings: UserSettings,
    updateState: UpdateState,
    onSelectDns: (DnsProvider) -> Unit,
    onToggleAutoConnect: (Boolean) -> Unit,
    onToggleOverrideWgDns: (Boolean) -> Unit,
    onToggleAutoCheckUpdates: (Boolean) -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenSystemVpnSettings: () -> Unit,
    onRequestAddTile: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Encrypted DNS, kill switch, and automation",
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted
        )

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "DNS-OVER-HTTPS PROVIDER",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
        Spacer(modifier = Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DnsProvider.entries.forEach { provider ->
                val selected = settings.selectedDns == provider
                ObsidianCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = if (selected) EmeraldPrimary.copy(alpha = 0.65f) else ObsidianBorder,
                    containerColor = if (selected) ObsidianCardElevated else ObsidianCard,
                    onClick = { onSelectDns(provider) }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = if (selected) EmeraldPrimary else TextMuted,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = provider.displayName,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                if (provider.blocksTrackers) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = EmeraldPrimary.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.35f))
                                    ) {
                                        Text(
                                            text = "FILTER",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                            color = EmeraldPrimary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = provider.tagline,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = provider.dohUrl,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace
                                ),
                                color = CyanAccent
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = "TUNNEL & AUTOMATION",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
        Spacer(modifier = Modifier.height(10.dp))

        ObsidianCard(modifier = Modifier.fillMaxWidth()) {
            ToggleSettingRow(
                icon = Icons.Rounded.PowerSettingsNew,
                title = "Auto-connect on boot",
                subtitle = "Automatically restore your VPN after restarting your phone",
                checked = settings.autoConnectOnBoot,
                onCheckedChange = onToggleAutoConnect
            )
            Spacer(modifier = Modifier.height(14.dp))
            ToggleSettingRow(
                icon = Icons.Rounded.Dns,
                title = "Override WireGuard DNS",
                subtitle = "Force WireGuard profiles to use ${settings.selectedDns.displayName} (${settings.selectedDns.plainDnsFallback})",
                checked = settings.overrideWireGuardDns,
                onCheckedChange = onToggleOverrideWgDns
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        ObsidianCard(
            modifier = Modifier.fillMaxWidth(),
            onClick = onOpenSystemVpnSettings
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Security, contentDescription = null, tint = CyanAccent)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Always-on VPN & Kill Switch", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Open Android VPN settings to enable \"Block connections without VPN\"",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = TextMuted)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        ObsidianCard(
            modifier = Modifier.fillMaxWidth(),
            onClick = onRequestAddTile
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.DashboardCustomize, contentDescription = null, tint = EmeraldPrimary)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Add Quick Settings Tile", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Toggle ANWIN VPN directly from your notification shade",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = TextMuted)
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = "APP UPDATES",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
        Spacer(modifier = Modifier.height(10.dp))

        ObsidianCard(modifier = Modifier.fillMaxWidth()) {
            ToggleSettingRow(
                icon = Icons.Rounded.SystemUpdate,
                title = "Automatic update check",
                subtitle = "Check GitHub Releases automatically when you open ANWIN VPN",
                checked = settings.autoCheckUpdates,
                onCheckedChange = onToggleAutoCheckUpdates
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        ObsidianCard(
            modifier = Modifier.fillMaxWidth(),
            onClick = { if (updateState !is UpdateState.Checking) onCheckForUpdates() }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (updateState is UpdateState.Checking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = EmeraldPrimary
                    )
                } else {
                    Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = EmeraldPrimary)
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Check for updates", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = when (updateState) {
                            is UpdateState.Checking -> "Checking GitHub Releases…"
                            is UpdateState.UpToDate -> "Up to date (v${BuildConfig.VERSION_NAME})"
                            is UpdateState.Available -> "New version ${updateState.release.tagName} available"
                            is UpdateState.Downloading -> "Downloading update…"
                            is UpdateState.ReadyToInstall -> "Ready to install ${updateState.release.tagName}"
                            is UpdateState.Error -> updateState.message
                            UpdateState.Idle -> "Current version v${BuildConfig.VERSION_NAME} • GitHub Releases"
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = TextMuted)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        ObsidianCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Shield, contentDescription = null, tint = EmeraldPrimary, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text("ANWIN VPN v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Zero telemetry • Profiles encrypted with hardware-backed Android Keystore • Powered by WireGuard Go & RFC 8484 DoH",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
    }
}

@Composable
private fun ToggleSettingRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (checked) EmeraldPrimary else TextMuted,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianBg,
                checkedTrackColor = EmeraldPrimary,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = ObsidianCardElevated,
                uncheckedBorderColor = ObsidianBorder
            )
        )
    }
}
