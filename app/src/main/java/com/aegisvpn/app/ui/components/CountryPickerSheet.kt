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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.aegisvpn.app.model.VpnCountries
import com.aegisvpn.app.model.VpnCountry
import com.aegisvpn.app.model.VpnProfile
import com.aegisvpn.app.model.VpnRegion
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CountryPickerSheet(
    selectedCountryCode: String,
    profiles: List<VpnProfile>,
    latenciesMs: Map<String, Long>,
    isPinging: Boolean,
    onSelectCountry: (VpnCountry) -> Unit,
    onMeasureLatencies: () -> Unit,
    onRequestImportForCountry: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    var selectedRegion by remember { mutableStateOf(VpnRegion.ALL) }
    var onlyWithServers by remember { mutableStateOf(false) }

    val profilesByCountry = remember(profiles) {
        profiles.groupBy { it.countryCode?.uppercase() }
    }
    val serverCounts = remember(profilesByCountry) {
        profilesByCountry.mapNotNull { (k, v) -> if (k != null) k to v.size else null }.toMap()
    }
    val bestPingByCountry = remember(profilesByCountry, latenciesMs) {
        profilesByCountry.mapNotNull { (code, list) ->
            val best = list.mapNotNull { latenciesMs[it.id] }.minOrNull()
            if (code != null && best != null) code to best else null
        }.toMap()
    }

    val filteredCountries = remember(query, selectedRegion, onlyWithServers, serverCounts) {
        VpnCountries.filter(query, selectedRegion, onlyWithServers, serverCounts)
    }

    val selectedCountry = VpnCountries.fromCode(selectedCountryCode)
    val selectedHasNoServer = selectedCountry.code != VpnCountries.AUTO_CODE &&
        (serverCounts[selectedCountry.code] ?: 0) == 0

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .padding(horizontal = 20.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Select Country",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "${VpnCountries.ALL.size} regions • ${profiles.size} WireGuard server(s) ready",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )
                }

                IconButton(
                    onClick = onMeasureLatencies,
                    enabled = !isPinging && profiles.isNotEmpty()
                ) {
                    if (isPinging) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = EmeraldPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Test server latency",
                            tint = if (profiles.isNotEmpty()) CyanAccent else TextMuted
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Search bar
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search country, city, or code (e.g. IN, US)…", color = TextMuted) },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = TextMuted)
                },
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

            // Region filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = onlyWithServers,
                    onClick = { onlyWithServers = !onlyWithServers },
                    label = { Text("With Servers") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = EmeraldPrimary.copy(alpha = 0.16f),
                        selectedLabelColor = EmeraldPrimary,
                        containerColor = ObsidianCard,
                        labelColor = TextSecondary
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = onlyWithServers,
                        borderColor = ObsidianBorder,
                        selectedBorderColor = EmeraldPrimary.copy(alpha = 0.55f)
                    )
                )
                VpnRegion.entries.forEach { region ->
                    val selected = selectedRegion == region
                    FilterChip(
                        selected = selected,
                        onClick = { selectedRegion = region },
                        label = { Text(region.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyanAccent.copy(alpha = 0.16f),
                            selectedLabelColor = CyanAccent,
                            containerColor = ObsidianCard,
                            labelColor = TextSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = ObsidianBorder,
                            selectedBorderColor = CyanAccent.copy(alpha = 0.55f)
                        )
                    )
                }
            }

            // Honest notice when selected country has no WireGuard server configured
            if (selectedHasNoServer) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AmberConnecting.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, AmberConnecting.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = AmberConnecting,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "No WireGuard server for ${selectedCountry.flag} ${selectedCountry.name} yet",
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Encrypted DNS protects lookups but does not change your IP country. Import a WireGuard .conf file for ${selectedCountry.name} to route traffic there.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = { onRequestImportForCountry(selectedCountry.code) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldPrimary,
                                contentColor = ObsidianBg
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.FileUpload,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Import .conf for ${selectedCountry.code}")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Fastest / Auto option
                if (query.isBlank() && selectedRegion == VpnRegion.ALL && !onlyWithServers) {
                    item(key = VpnCountries.AUTO_CODE) {
                        val isAuto = selectedCountryCode.equals(VpnCountries.AUTO_CODE, ignoreCase = true)
                        CountryRow(
                            country = VpnCountries.AUTO,
                            isSelected = isAuto,
                            serverCount = profiles.size,
                            pingMs = latenciesMs.values.minOrNull(),
                            subtitleOverride = if (profiles.isNotEmpty()) {
                                "Picks fastest of ${profiles.size} saved server(s)"
                            } else {
                                "Uses optimal Encrypted DNS resolver"
                            },
                            onClick = { onSelectCountry(VpnCountries.AUTO) }
                        )
                    }
                }

                items(filteredCountries, key = { it.code }) { country ->
                    val count = serverCounts[country.code] ?: 0
                    val isSelected = selectedCountryCode.equals(country.code, ignoreCase = true)
                    CountryRow(
                        country = country,
                        isSelected = isSelected,
                        serverCount = count,
                        pingMs = bestPingByCountry[country.code],
                        onClick = { onSelectCountry(country) }
                    )
                }

                if (filteredCountries.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (onlyWithServers) {
                                    "No saved WireGuard servers match this filter."
                                } else {
                                    "No countries found matching \"$query\"."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CountryRow(
    country: VpnCountry,
    isSelected: Boolean,
    serverCount: Int,
    pingMs: Long?,
    subtitleOverride: String? = null,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) ObsidianCardElevated else ObsidianCard,
        border = BorderStroke(
            1.dp,
            if (isSelected) EmeraldPrimary.copy(alpha = 0.65f) else ObsidianBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianBg),
                contentAlignment = Alignment.Center
            ) {
                Text(text = country.flag, fontSize = 21.sp)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = country.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (country.code != VpnCountries.AUTO_CODE) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = country.code,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace
                            ),
                            color = TextMuted
                        )
                    }
                }
                Text(
                    text = subtitleOverride ?: country.city,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))

            Column(horizontalAlignment = Alignment.End) {
                if (pingMs != null) {
                    val pingColor = when {
                        pingMs < 80L -> EmeraldPrimary
                        pingMs < 180L -> AmberConnecting
                        else -> RoseError
                    }
                    Text(
                        text = "${pingMs} ms",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = FontFamily.Monospace
                        ),
                        color = pingColor
                    )
                }
                if (country.code != VpnCountries.AUTO_CODE) {
                    Text(
                        text = when {
                            serverCount == 1 -> "1 server"
                            serverCount > 1 -> "$serverCount servers"
                            else -> "No server"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (serverCount > 0) EmeraldPrimary else TextMuted
                    )
                }
            }

            if (isSelected) {
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = EmeraldPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
