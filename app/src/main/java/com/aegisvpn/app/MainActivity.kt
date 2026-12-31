package com.aegisvpn.app

import android.Manifest
import android.app.Activity
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.aegisvpn.app.model.VpnProfile
import com.aegisvpn.app.model.VpnStatus
import com.aegisvpn.app.ui.AegisMainScreen
import com.aegisvpn.app.ui.MainViewModel
import com.aegisvpn.app.ui.theme.AegisTheme
import com.aegisvpn.app.vpn.AegisTileService

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_CONNECT_NOW = "extra_connect_now"
    }

    private val viewModel: MainViewModel by viewModels()
    private var pendingExportProfile: VpnProfile? = null

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.connectAfterPermission()
        } else {
            viewModel.showMessage("VPN permission is required to start protection")
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Notification is optional but recommended */ }

    private val importConfigLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            importConfigFromUri(uri)
        }
    }

    private val exportConfigLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val profile = pendingExportProfile
        pendingExportProfile = null
        if (uri != null && profile != null) {
            runCatching {
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(profile.configText.toByteArray(Charsets.UTF_8))
                }
                viewModel.showMessage("Exported \"${profile.name}.conf\"")
            }.onFailure { err ->
                viewModel.showMessage("Export failed: ${err.message}")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        requestNotificationPermissionIfNeeded()
        handleIncomingIntent(intent)

        setContent {
            AegisTheme {
                AegisMainScreen(
                    viewModel = viewModel,
                    onToggleConnection = ::onToggleConnection,
                    onRequestImportFile = {
                        importConfigLauncher.launch(arrayOf("*/*"))
                    },
                    onRequestExportFile = { profile ->
                        pendingExportProfile = profile
                        val safeName = profile.name.replace(Regex("[^a-zA-Z0-9_-]"), "_")
                        exportConfigLauncher.launch("$safeName.conf")
                    },
                    onInstallUpdateApk = ::installUpdateApk,
                    onOpenSystemVpnSettings = {
                        runCatching {
                            startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
                        }.onFailure {
                            viewModel.showMessage("Could not open system VPN settings")
                        }
                    },
                    onRequestAddTile = ::requestAddQuickSettingsTile
                )
            }
        }
    }

    private fun installUpdateApk(apkFile: java.io.File) {
        if (!viewModel.canInstallPackages()) {
            viewModel.showMessage("Allow ANWIN VPN to install updates, then tap Install Now again")
            runCatching { startActivity(viewModel.buildInstallSettingsIntent()) }
            return
        }
        runCatching {
            startActivity(viewModel.buildInstallApkIntent(apkFile))
        }.onFailure { err ->
            viewModel.showMessage("Unable to launch installer: ${err.message}")
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_CONNECT_NOW, false)) {
            onToggleConnection()
        }
        if (intent.action == Intent.ACTION_VIEW) {
            intent.data?.let { importConfigFromUri(it) }
        }
    }

    private fun onToggleConnection() {
        val status = viewModel.runtimeState.value.status
        if (status == VpnStatus.CONNECTED || status == VpnStatus.CONNECTING) {
            viewModel.toggleConnection()
            return
        }
        val consentIntent = viewModel.prepareVpnPermission()
        if (consentIntent != null) {
            vpnPermissionLauncher.launch(consentIntent)
        } else {
            viewModel.toggleConnection()
        }
    }

    private fun importConfigFromUri(uri: Uri) {
        runCatching {
            val displayName = resolveFileName(uri) ?: "Imported Server"
            val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("File is empty or unreadable")
            viewModel.importConfig(displayName, text)
        }.onFailure { err ->
            viewModel.showMessage("Failed to read .conf file: ${err.message}")
        }
    }

    private fun resolveFileName(uri: Uri): String? {
        val cursor = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        return cursor?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun requestAddQuickSettingsTile() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val manager = getSystemService(StatusBarManager::class.java)
            if (manager != null) {
                manager.requestAddTileService(
                    ComponentName(this, AegisTileService::class.java),
                    getString(R.string.tile_label),
                    Icon.createWithResource(this, R.drawable.ic_tile_vpn),
                    mainExecutor
                ) { result ->
                    when (result) {
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                            viewModel.showMessage("ANWIN VPN tile added to Quick Settings")
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                            viewModel.showMessage("ANWIN VPN tile is already in Quick Settings")
                        else -> Unit
                    }
                }
                return
            }
        }
        viewModel.showMessage("Swipe down twice, tap Edit, and drag the ANWIN VPN tile into Quick Settings")
    }
}
