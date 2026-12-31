package com.aegisvpn.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.aegisvpn.app.model.VpnProfile
import com.aegisvpn.app.ui.components.ObsidianCard
import com.aegisvpn.app.ui.theme.CyanAccent
import com.aegisvpn.app.ui.theme.EmeraldPrimary
import com.aegisvpn.app.ui.theme.ObsidianBg
import com.aegisvpn.app.ui.theme.ObsidianBorder
import com.aegisvpn.app.ui.theme.ObsidianCard
import com.aegisvpn.app.ui.theme.ObsidianCardElevated
import com.aegisvpn.app.ui.theme.RoseError
import com.aegisvpn.app.ui.theme.TextMuted
import com.aegisvpn.app.ui.theme.TextPrimary
import com.aegisvpn.app.ui.theme.TextSecondary
import androidx.compose.foundation.clickable

@Composable
fun ProfilesScreen(
    profiles: List<VpnProfile>,
    activeProfileId: String?,
    onSelectProfile: (VpnProfile) -> Unit,
    onAssignCountry: (VpnProfile, String?) -> Unit,
    onRequestImportFile: () -> Unit,
    onRequestExportFile: (VpnProfile) -> Unit,
    onSaveManualProfile: (
        name: String,
        privateKey: String,
        address: String,
        dns: String,
        peerPublicKey: String,
        presharedKey: String,
        endpoint: String,
        allowedIps: String,
        keepalive: String
    ) -> Unit,
    onGenerateKeyPair: () -> Pair<String, String>,
    onDeleteProfile: (VpnProfile) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<VpnProfile?>(null) }
    var countryTargetProfile by remember { mutableStateOf<VpnProfile?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Text(
            text = "WireGuard Profiles",
            style = MaterialTheme.typography.headlineMedium
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Encrypted with Android Keystore AES-256-GCM",
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Action row: Import .conf / Create manual
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onRequestImportFile,
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmeraldPrimary,
                    contentColor = ObsidianBg
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Import .conf")
            }

            OutlinedButton(
                onClick = { showCreateDialog = true },
                border = BorderStroke(1.dp, ObsidianBorder),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Create New")
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        if (profiles.isEmpty()) {
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(ObsidianCardElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = CyanAccent,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "No WireGuard servers yet",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Import a .conf file from your VPN provider (Mullvad, Proton, IVPN, or your own server), or create one with built-in Curve25519 key generation.\n\nNo server? Switch to Encrypted DNS on Home for instant protection.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(profiles, key = { it.id }) { profile ->
                    val isSelected = profile.id == activeProfileId
                    ObsidianCard(
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = if (isSelected) EmeraldPrimary.copy(alpha = 0.6f) else ObsidianBorder,
                        containerColor = if (isSelected) ObsidianCardElevated else ObsidianCard,
                        onClick = { onSelectProfile(profile) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = if (isSelected) {
                                    Icons.Rounded.CheckCircle
                                } else {
                                    Icons.Rounded.Lock
                                },
                                contentDescription = null,
                                tint = if (isSelected) EmeraldPrimary else TextMuted,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = profile.endpoint,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp
                                    ),
                                    color = CyanAccent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onRequestExportFile(profile) }) {
                                Icon(
                                    imageVector = Icons.Rounded.FileDownload,
                                    contentDescription = "Export .conf",
                                    tint = TextSecondary
                                )
                            }
                            IconButton(onClick = { deleteCandidate = profile }) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete profile",
                                    tint = RoseError.copy(alpha = 0.85f)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val assignedCountry = VpnCountries.findOrNull(profile.countryCode)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ObsidianBg,
                                border = BorderStroke(
                                    1.dp,
                                    if (assignedCountry != null) CyanAccent.copy(alpha = 0.4f) else ObsidianBorder
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { countryTargetProfile = profile }
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                    Text("Country", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                    Text(
                                        text = assignedCountry?.let { "${it.flag} ${it.code}" } ?: "🌍 Assign",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (assignedCountry != null) TextPrimary else CyanAccent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            ProfileTag(label = "Address", value = profile.address, modifier = Modifier.weight(1f))
                            ProfileTag(label = "DNS", value = profile.dnsServers, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    countryTargetProfile?.let { target ->
        AlertDialog(
            onDismissRequest = { countryTargetProfile = null },
            containerColor = ObsidianCardElevated,
            title = { Text("Assign Country", color = TextPrimary) },
            text = {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(VpnCountries.ALL, key = { it.code }) { country ->
                        val selected = target.countryCode.equals(country.code, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) ObsidianCard else ObsidianBg,
                            border = BorderStroke(
                                1.dp,
                                if (selected) EmeraldPrimary.copy(alpha = 0.6f) else ObsidianBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onAssignCountry(target, country.code)
                                    countryTargetProfile = null
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(country.flag, fontSize = 18.sp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "${country.name} (${country.code})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                if (selected) {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = EmeraldPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { countryTargetProfile = null }) {
                    Text("Close", color = TextSecondary)
                }
            }
        )
    }

    if (showCreateDialog) {
        CreateWireGuardDialog(
            onDismiss = { showCreateDialog = false },
            onGenerateKeyPair = onGenerateKeyPair,
            onSave = { name, priv, addr, dns, pub, psk, ep, allowed, keepalive ->
                onSaveManualProfile(name, priv, addr, dns, pub, psk, ep, allowed, keepalive)
                showCreateDialog = false
            }
        )
    }

    deleteCandidate?.let { candidate ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            containerColor = ObsidianCardElevated,
            title = { Text("Delete profile?", color = TextPrimary) },
            text = {
                Text(
                    "Remove \"${candidate.name}\" permanently from encrypted storage?",
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteProfile(candidate)
                        deleteCandidate = null
                    }
                ) {
                    Text("Delete", color = RoseError)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun ProfileTag(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = ObsidianBg,
        border = BorderStroke(1.dp, ObsidianBorder)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CreateWireGuardDialog(
    onDismiss: () -> Unit,
    onGenerateKeyPair: () -> Pair<String, String>,
    onSave: (String, String, String, String, String, String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var privateKey by remember { mutableStateOf("") }
    var publicPreview by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("10.0.0.2/32") }
    var dns by remember { mutableStateOf("1.1.1.1") }
    var peerPublicKey by remember { mutableStateOf("") }
    var presharedKey by remember { mutableStateOf("") }
    var endpoint by remember { mutableStateOf("") }
    var allowedIps by remember { mutableStateOf("0.0.0.0/0, ::/0") }
    var keepalive by remember { mutableStateOf("25") }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = EmeraldPrimary,
        unfocusedBorderColor = ObsidianBorder,
        focusedLabelColor = EmeraldPrimary,
        unfocusedLabelColor = TextMuted,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        cursorColor = EmeraldPrimary
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianCardElevated,
        title = { Text("New WireGuard Profile", color = TextPrimary) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Profile Name") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = privateKey,
                    onValueChange = { privateKey = it },
                    label = { Text("Interface PrivateKey") },
                    singleLine = true,
                    colors = fieldColors,
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                val (priv, pub) = onGenerateKeyPair()
                                privateKey = priv
                                publicPreview = pub
                            }
                        ) {
                            Icon(Icons.Rounded.Key, contentDescription = "Generate KeyPair", tint = EmeraldPrimary)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (publicPreview.isNotBlank()) {
                    Text(
                        text = "Your public key: $publicPreview",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = EmeraldPrimary
                    )
                }
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Interface Address") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = dns,
                    onValueChange = { dns = it },
                    label = { Text("DNS Server") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = peerPublicKey,
                    onValueChange = { peerPublicKey = it },
                    label = { Text("Peer PublicKey") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = presharedKey,
                    onValueChange = { presharedKey = it },
                    label = { Text("PresharedKey (optional)") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = endpoint,
                    onValueChange = { endpoint = it },
                    label = { Text("Endpoint (host:port)") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = allowedIps,
                    onValueChange = { allowedIps = it },
                    label = { Text("AllowedIPs") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = keepalive,
                    onValueChange = { keepalive = it },
                    label = { Text("PersistentKeepalive (sec)") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(name, privateKey, address, dns, peerPublicKey, presharedKey, endpoint, allowedIps, keepalive)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmeraldPrimary,
                    contentColor = ObsidianBg
                )
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}
