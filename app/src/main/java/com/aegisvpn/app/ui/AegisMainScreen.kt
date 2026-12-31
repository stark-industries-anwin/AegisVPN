package com.aegisvpn.app.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.aegisvpn.app.model.VpnCountries
import com.aegisvpn.app.model.VpnProfile
import com.aegisvpn.app.ui.components.CountryPickerSheet
import com.aegisvpn.app.ui.components.UpdateDialog
import com.aegisvpn.app.ui.screens.HomeScreen
import com.aegisvpn.app.ui.screens.ProfilesScreen
import com.aegisvpn.app.ui.screens.SettingsScreen
import com.aegisvpn.app.ui.screens.SplitTunnelScreen
import com.aegisvpn.app.ui.theme.EmeraldPrimary
import com.aegisvpn.app.ui.theme.ObsidianBg
import com.aegisvpn.app.ui.theme.ObsidianBorderSubtle
import com.aegisvpn.app.ui.theme.ObsidianCardElevated
import com.aegisvpn.app.ui.theme.ObsidianSurface
import com.aegisvpn.app.ui.theme.TextMuted
import com.aegisvpn.app.ui.theme.TextPrimary
import java.io.File

private enum class AegisTab(val label: String, val icon: ImageVector) {
    HOME("Shield", Icons.Rounded.Shield),
    PROFILES("Servers", Icons.Rounded.Lock),
    APPS("Apps", Icons.Rounded.Tune),
    SETTINGS("Settings", Icons.Rounded.Settings)
}

@Composable
fun AegisMainScreen(
    viewModel: MainViewModel,
    onToggleConnection: () -> Unit,
    onRequestImportFile: () -> Unit,
    onRequestExportFile: (VpnProfile) -> Unit,
    onInstallUpdateApk: (File) -> Unit,
    onOpenSystemVpnSettings: () -> Unit,
    onRequestAddTile: () -> Unit
) {
    val runtime by viewModel.runtimeState.collectAsState()
    val updateState by viewModel.updateState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val profiles by viewModel.profiles.collectAsState()
    val publicServers by viewModel.publicServers.collectAsState()
    val publicServersLoading by viewModel.publicServersLoading.collectAsState()
    val publicServersError by viewModel.publicServersError.collectAsState()
    val apps by viewModel.apps.collectAsState()
    val appsLoading by viewModel.appsLoading.collectAsState()
    val latenciesMs by viewModel.latenciesMs.collectAsState()

    var currentTab by rememberSaveable { mutableStateOf(AegisTab.HOME) }
    var showCountryPicker by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.toastMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(currentTab) {
        if (currentTab == AegisTab.APPS) {
            viewModel.ensureAppsLoaded()
        }
    }

    val activeProfile = profiles.firstOrNull { it.id == settings.activeProfileId }
        ?: profiles.firstOrNull()
    val selectedCountry = VpnCountries.fromCode(settings.selectedCountryCode)
    val activePublicServer = publicServers.firstOrNull { it.id == settings.selectedPublicServerId }
        ?: if (settings.selectedCountryCode.equals(VpnCountries.AUTO_CODE, ignoreCase = true)) {
            publicServers.firstOrNull()
        } else {
            publicServers.firstOrNull { it.countryCode.equals(settings.selectedCountryCode, ignoreCase = true) }
        }
    val matchingProfiles = if (selectedCountry.code == VpnCountries.AUTO_CODE) {
        profiles
    } else {
        profiles.filter { it.countryCode.equals(selectedCountry.code, ignoreCase = true) }
    }
    val bestPing = matchingProfiles.mapNotNull { latenciesMs[it.id] }.minOrNull()

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        containerColor = ObsidianBg,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = ObsidianCardElevated,
                    contentColor = TextPrimary,
                    actionColor = EmeraldPrimary
                )
            }
        },
        bottomBar = {
            Column(modifier = Modifier.navigationBarsPadding()) {
                HorizontalDivider(color = ObsidianBorderSubtle, thickness = 1.dp)
                NavigationBar(
                    containerColor = ObsidianSurface,
                    tonalElevation = 0.dp
                ) {
                    AegisTab.entries.forEach { tab ->
                        val selected = currentTab == tab
                        NavigationBarItem(
                            selected = selected,
                            onClick = { currentTab = tab },
                            icon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label
                                )
                            },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = EmeraldPrimary,
                                selectedTextColor = EmeraldPrimary,
                                unselectedIconColor = TextMuted,
                                unselectedTextColor = TextMuted,
                                indicatorColor = Color(0x1F00E5A0)
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(innerPadding)
        ) {
            Crossfade(
                targetState = currentTab,
                animationSpec = tween(220),
                label = "tabTransition"
            ) { tab ->
                when (tab) {
                    AegisTab.HOME -> HomeScreen(
                        runtime = runtime,
                        settings = settings,
                        activeProfile = activeProfile,
                        activePublicServer = activePublicServer,
                        liveServerCount = publicServers.size,
                        selectedCountry = selectedCountry,
                        countryServerCount = matchingProfiles.size,
                        countryPingMs = bestPing,
                        onToggleConnection = onToggleConnection,
                        onSelectMode = viewModel::selectMode,
                        onOpenCountryPicker = { showCountryPicker = true },
                        onOpenProfiles = { currentTab = AegisTab.PROFILES },
                        onOpenSplitTunnel = { currentTab = AegisTab.APPS },
                        onOpenSettings = { currentTab = AegisTab.SETTINGS },
                        onDismissError = viewModel::dismissError
                    )
                    AegisTab.PROFILES -> ProfilesScreen(
                        profiles = profiles,
                        activeProfileId = activeProfile?.id,
                        onSelectProfile = viewModel::selectProfile,
                        onAssignCountry = viewModel::assignProfileCountry,
                        onRequestImportFile = {
                            viewModel.setPendingImportCountry(null)
                            onRequestImportFile()
                        },
                        onRequestExportFile = onRequestExportFile,
                        onSaveManualProfile = viewModel::saveManualProfile,
                        onGenerateKeyPair = viewModel::generateKeyPair,
                        onDeleteProfile = viewModel::deleteProfile
                    )
                    AegisTab.APPS -> SplitTunnelScreen(
                        apps = apps,
                        loading = appsLoading,
                        settings = settings,
                        onSelectMode = viewModel::setSplitTunnelMode,
                        onToggleApp = viewModel::toggleSplitTunnelApp,
                        onClearAll = viewModel::clearSplitTunnelApps
                    )
                    AegisTab.SETTINGS -> SettingsScreen(
                        settings = settings,
                        updateState = updateState,
                        onSelectDns = viewModel::selectDns,
                        onToggleAutoConnect = viewModel::setAutoConnectOnBoot,
                        onToggleOverrideWgDns = viewModel::setOverrideWireGuardDns,
                        onToggleAutoCheckUpdates = viewModel::setAutoCheckUpdates,
                        onCheckForUpdates = viewModel::checkForUpdates,
                        onOpenSystemVpnSettings = onOpenSystemVpnSettings,
                        onRequestAddTile = onRequestAddTile
                    )
                }
            }
        }
    }

    if (showCountryPicker) {
        CountryPickerSheet(
            selectedCountryCode = settings.selectedCountryCode,
            publicServers = publicServers,
            publicLoading = publicServersLoading,
            publicError = publicServersError,
            profiles = profiles,
            latenciesMs = latenciesMs,
            onSelectLiveCountry = { code, name, server ->
                viewModel.selectLiveCountry(code, name, server)
                showCountryPicker = false
            },
            onSelectAuto = {
                viewModel.selectAutoCountry()
                showCountryPicker = false
            },
            onSelectWireGuardProfile = { profile ->
                viewModel.selectProfile(profile)
                showCountryPicker = false
            },
            onRefreshPublicServers = viewModel::refreshPublicServers,
            onRequestImportForCountry = { code ->
                viewModel.setPendingImportCountry(code.ifBlank { null })
                showCountryPicker = false
                onRequestImportFile()
            },
            onDismiss = { showCountryPicker = false }
        )
    }

    UpdateDialog(
        updateState = updateState,
        onDownload = { release ->
            viewModel.downloadUpdate(release, onReady = onInstallUpdateApk)
        },
        onInstall = onInstallUpdateApk,
        onDismiss = viewModel::dismissUpdate
    )
}
