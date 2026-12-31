package com.aegisvpn.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aegisvpn.app.model.PublicVpnServer
import com.aegisvpn.app.model.VpnCountries
import com.aegisvpn.app.model.VpnProfile
import com.aegisvpn.app.ui.theme.AmberConnecting
import com.aegisvpn.app.ui.theme.CyanAccent
import com.aegisvpn.app.ui.theme.EmeraldPrimary
import com.aegisvpn.app.ui.theme.ObsidianBg
import com.aegisvpn.app.ui.theme.ObsidianBorder
import com.aegisvpn.app.ui.theme.ObsidianCard
import com.aegisvpn.app.ui.theme.ObsidianCardElevated
import com.aegisvpn.app.ui.theme.ObsidianSurface
import com.aegisvpn.app.ui.theme.RoseError
import com.aegisvpn.app.ui.theme.TextMuted
import com.aegisvpn.app.ui.theme.TextPrimary
import com.aegisvpn.app.ui.theme.TextSecondary

private data class LiveCountryGroup(
    val countryCode: String,
    val countryName: String,
    val flag: String,
    val servers: List<PublicVpnServer>,
    val wireGuardCount: Int
) {
    val bestServer: PublicVpnServer get() = servers.maxByOrNull { it.score } ?: servers.first()
    val bestPingMs: Int? get() = servers.mapNotNull { it.pingMs }.minOrNull()
    val topSpeedMbps: Float get() = servers.maxOfOrNull { it.speedMbps } ?: 0f
}

private enum class PickerFilter(val label: String) {
    LIVE("Live Free"),
    WIREGUARD("My WireGuard"),
    ALL("All Countries")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CountryPickerSheet(
    selectedCountryCode: String,
    publicServers: List<PublicVpnServer>,
    publicLoading: Boolean,
    publicError: String?,
    profiles: List<VpnProfile>,
    latenciesMs: Map<String, Long>,
    onSelectLiveCountry: (String, String, PublicVpnServer) -> Unit,
    onSelectAuto: () -> Unit,
    onSelectWireGuardProfile: (VpnProfile) -> Unit,
    onRefreshPublicServers: () -> Unit,
    onRequestImportForCountry: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(PickerFilter.LIVE) }

    val wgByCountry = remember(profiles) {
        profiles.groupBy { it.countryCode?.uppercase() }
    }

    val liveGroups = remember(publicServers, wgByCountry) {
        publicServers
            .groupBy { it.countryCode.uppercase() }
            .map { (code, list) ->
                val sample = list.first()
                LiveCountryGroup(
                    countryCode = code,
                    countryName = sample.countryName,
                    flag = sample.flag,
                    servers = list.sortedByDescending { it.score },
                    wireGuardCount = wgByCountry[code]?.size ?: 0
                )
            }
            .sortedWith(
                compareByDescending<LiveCountryGroup> { it.servers.size }
                    .thenBy { it.bestPingMs ?: Int.MAX_VALUE }
            )
    }

    val q = query.trim().lowercase()

    val filteredLive = remember(liveGroups, q) {
        if (q.isEmpty()) liveGroups
        else liveGroups.filter {
            it.countryName.lowercase().contains(q) ||
                it.countryCode.lowercase().contains(q)
        }
    }

    val filteredAllCountries = remember(q, liveGroups, wgByCountry) {
        val liveCodes = liveGroups.map { it.countryCode }.toSet()
        VpnCountries.ALL.filter { c ->
            c.code !in liveCodes && (
                q.isEmpty() ||
                    c.name.lowercase().contains(q) ||
                    c.code.lowercase().contains(q) ||
                    c.city.lowercase().contains(q)
                )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .padding(horizontal = 20.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Select Country",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = if (publicServers.isNotEmpty()) {
                            "${liveGroups.size} live countries • ${publicServers.size} free servers ready"
                        } else if (publicLoading) {
                            "Loading live free servers…"
                        } else {
                            "Tap Refresh to load free global servers"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (publicServers.isNotEmpty()) EmeraldPrimary else TextMuted
                    )
                }

                IconButton(
                    onClick = onRefreshPublicServers,
                    enabled = !publicLoading
                ) {
                    if (publicLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = EmeraldPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh live servers",
                            tint = CyanAccent
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Search bar
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search country (e.g. Japan, Korea, US)…", color = TextMuted) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = TextMuted) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = EmeraldPrimary,
                    unfocusedBorderColor = ObsidianBorder,
                    focusedContainerColor = ObsidianCard,
                    unfocusedContainerColor = ObsidianCard,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    cursorColor = EmeraldPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PickerFilter.entries.forEach { chip ->
                    val selected = filter == chip
                    FilterChip(
                        selected = selected,
                        onClick = { filter = chip },
                        label = {
                            Text(
                                when (chip) {
                                    PickerFilter.LIVE -> "Live Free (${liveGroups.size})"
                                    PickerFilter.WIREGUARD -> "WireGuard (${profiles.size})"
                                    PickerFilter.ALL -> "All Countries"
                                }
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = EmeraldPrimary.copy(alpha = 0.16f),
                            selectedLabelColor = EmeraldPrimary,
                            containerColor = ObsidianCard,
                            labelColor = TextSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = ObsidianBorder,
                            selectedBorderColor = EmeraldPrimary.copy(alpha = 0.55f)
                        )
                    )
                }
            }

            if (!publicError.isNullOrBlank() && publicServers.isEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = RoseError.copy(alpha = 0.1f),
                    border = BorderStroke(1.dp, RoseError.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = publicError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onRefreshPublicServers) {
                            Text("Retry", color = CyanAccent)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Fastest / Auto card
                if (filter != PickerFilter.WIREGUARD && q.isEmpty()) {
                    item(key = "auto") {
                        val isAuto = selectedCountryCode.equals(VpnCountries.AUTO_CODE, ignoreCase = true)
                        val best = publicServers.firstOrNull()
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isAuto) ObsidianCardElevated else ObsidianCard,
                            border = BorderStroke(
                                1.dp,
                                if (isAuto) EmeraldPrimary.copy(alpha = 0.7f) else CyanAccent.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onSelectAuto)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(EmeraldPrimary.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("🌐", fontSize = 22.sp)
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "Fastest Free Server",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        LiveBadge()
                                    }
                                    Text(
                                        text = best?.let {
                                            "Auto → ${it.flag} ${it.countryName} (${it.speedMbps.toInt()} Mbps)"
                                        } ?: "Automatically picks the highest-score relay",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary
                                    )
                                }
                                if (isAuto) {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = EmeraldPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Live free VPNGate countries (instant connect, zero files needed!)
                if (filter == PickerFilter.LIVE || filter == PickerFilter.ALL) {
                    if (publicLoading && filteredLive.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 36.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(color = EmeraldPrimary)
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "Fetching live global VPN relays…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }

                    items(filteredLive, key = { "live-${it.countryCode}" }) { group ->
                        val isSelected = selectedCountryCode.equals(group.countryCode, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) ObsidianCardElevated else ObsidianCard,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) EmeraldPrimary.copy(alpha = 0.7f) else ObsidianBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectLiveCountry(
                                        group.countryCode,
                                        group.countryName,
                                        group.bestServer
                                    )
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(ObsidianBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(group.flag, fontSize = 22.sp)
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = group.countryName,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        LiveBadge()
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "${group.servers.size} live",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = EmeraldPrimary
                                        )
                                        if (group.topSpeedMbps >= 1f) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Icon(
                                                Icons.Rounded.Speed,
                                                contentDescription = null,
                                                tint = CyanAccent,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text(
                                                text = "${group.topSpeedMbps.toInt()} Mbps",
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontFamily = FontFamily.Monospace
                                                ),
                                                color = CyanAccent
                                            )
                                        }
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    group.bestPingMs?.let { ping ->
                                        val pingColor = when {
                                            ping < 80 -> EmeraldPrimary
                                            ping < 180 -> AmberConnecting
                                            else -> RoseError
                                        }
                                        Text(
                                            text = "$ping ms",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontFamily = FontFamily.Monospace
                                            ),
                                            color = pingColor
                                        )
                                    }
                                    Text(
                                        text = "${group.bestServer.sessions} users",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted
                                    )
                                }
                                if (isSelected) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = EmeraldPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Custom WireGuard profiles section
                if (filter == PickerFilter.WIREGUARD) {
                    if (profiles.isEmpty()) {
                        item {
                            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text("No custom WireGuard profiles yet", style = MaterialTheme.typography.titleMedium)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        "Use the Live Free tab to connect instantly with zero files — or import your own WireGuard .conf here.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    TextButton(onClick = { onRequestImportForCountry("") }) {
                                        Icon(Icons.Rounded.FileUpload, contentDescription = null, tint = EmeraldPrimary, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Import .conf", color = EmeraldPrimary)
                                    }
                                }
                            }
                        }
                    } else {
                        items(profiles, key = { "wg-${it.id}" }) { profile ->
                            val flag = VpnCountries.findOrNull(profile.countryCode)?.flag ?: "🔒"
                            val ping = latenciesMs[profile.id]
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = ObsidianCard,
                                border = BorderStroke(1.dp, ObsidianBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectWireGuardProfile(profile) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(flag, fontSize = 22.sp)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(profile.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            profile.endpoint,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = CyanAccent
                                        )
                                    }
                                    if (ping != null) {
                                        Text(
                                            "$ping ms",
                                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                            color = EmeraldPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Remaining countries (only shown in "All Countries" tab)
                if (filter == PickerFilter.ALL && filteredAllCountries.isNotEmpty()) {
                    item {
                        Text(
                            text = "CUSTOM WIREGUARD ONLY (NO FREE RELAY ONLINE RIGHT NOW)",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                        )
                    }
                    items(filteredAllCountries, key = { "all-${it.code}" }) { country ->
                        val wgCount = wgByCountry[country.code]?.size ?: 0
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ObsidianCard.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, ObsidianBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val match = wgByCountry[country.code]?.firstOrNull()
                                    if (match != null) onSelectWireGuardProfile(match)
                                    else onRequestImportForCountry(country.code)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(country.flag, fontSize = 20.sp)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(country.name, style = MaterialTheme.typography.titleMedium, color = TextSecondary)
                                    Text(country.city, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                }
                                Text(
                                    text = if (wgCount > 0) "$wgCount WG" else "Add .conf",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (wgCount > 0) CyanAccent else TextMuted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveBadge() {
    Surface(
        shape = RoundedCornerShape(100.dp),
        color = EmeraldPrimary.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(EmeraldPrimary)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "LIVE",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = EmeraldPrimary
            )
        }
    }
}
