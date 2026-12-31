package com.aegisvpn.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aegisvpn.app.model.DnsProvider
import com.aegisvpn.app.model.SplitTunnelMode
import com.aegisvpn.app.model.UserSettings
import com.aegisvpn.app.model.VpnCountries
import com.aegisvpn.app.model.VpnMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.aegisDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "aegis_vpn_settings"
)

class VpnPreferences(private val context: Context) {

    private object Keys {
        val SELECTED_MODE = stringPreferencesKey("selected_mode")
        val SELECTED_DNS = stringPreferencesKey("selected_dns")
        val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
        val SPLIT_MODE = stringPreferencesKey("split_tunnel_mode")
        val SPLIT_APPS = stringSetPreferencesKey("split_tunnel_apps")
        val AUTO_CONNECT_BOOT = booleanPreferencesKey("auto_connect_on_boot")
        val OVERRIDE_WG_DNS = booleanPreferencesKey("override_wg_dns")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val SELECTED_COUNTRY_CODE = stringPreferencesKey("selected_country_code")
        val SELECTED_PUBLIC_SERVER_ID = stringPreferencesKey("selected_public_server_id")
    }

    val settingsFlow: Flow<UserSettings> = context.aegisDataStore.data.map { prefs ->
        UserSettings(
            selectedMode = prefs[Keys.SELECTED_MODE]?.let {
                runCatching { VpnMode.valueOf(it) }.getOrNull()
            } ?: VpnMode.FREE_SERVERS,
            selectedDns = DnsProvider.fromId(prefs[Keys.SELECTED_DNS]),
            activeProfileId = prefs[Keys.ACTIVE_PROFILE_ID],
            splitTunnelMode = prefs[Keys.SPLIT_MODE]?.let {
                runCatching { SplitTunnelMode.valueOf(it) }.getOrNull()
            } ?: SplitTunnelMode.OFF,
            splitTunnelApps = prefs[Keys.SPLIT_APPS] ?: emptySet(),
            autoConnectOnBoot = prefs[Keys.AUTO_CONNECT_BOOT] ?: false,
            overrideWireGuardDns = prefs[Keys.OVERRIDE_WG_DNS] ?: false,
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
            lastUpdateCheckMs = prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L,
            selectedCountryCode = prefs[Keys.SELECTED_COUNTRY_CODE] ?: VpnCountries.AUTO_CODE,
            selectedPublicServerId = prefs[Keys.SELECTED_PUBLIC_SERVER_ID]
        )
    }

    suspend fun current(): UserSettings = settingsFlow.first()

    suspend fun setMode(mode: VpnMode) {
        context.aegisDataStore.edit { it[Keys.SELECTED_MODE] = mode.name }
    }

    suspend fun setDnsProvider(provider: DnsProvider) {
        context.aegisDataStore.edit { it[Keys.SELECTED_DNS] = provider.id }
    }

    suspend fun setActiveProfileId(profileId: String?) {
        context.aegisDataStore.edit {
            if (profileId == null) {
                it.remove(Keys.ACTIVE_PROFILE_ID)
            } else {
                it[Keys.ACTIVE_PROFILE_ID] = profileId
            }
        }
    }

    suspend fun setSplitTunnelMode(mode: SplitTunnelMode) {
        context.aegisDataStore.edit { it[Keys.SPLIT_MODE] = mode.name }
    }

    suspend fun toggleSplitTunnelApp(packageName: String) {
        context.aegisDataStore.edit { prefs ->
            val current = prefs[Keys.SPLIT_APPS]?.toMutableSet() ?: mutableSetOf()
            if (!current.add(packageName)) {
                current.remove(packageName)
            }
            prefs[Keys.SPLIT_APPS] = current
        }
    }

    suspend fun clearSplitTunnelApps() {
        context.aegisDataStore.edit { it[Keys.SPLIT_APPS] = emptySet() }
    }

    suspend fun setAutoConnectOnBoot(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.AUTO_CONNECT_BOOT] = enabled }
    }

    suspend fun setOverrideWireGuardDns(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.OVERRIDE_WG_DNS] = enabled }
    }

    suspend fun setAutoCheckUpdates(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.AUTO_CHECK_UPDATES] = enabled }
    }

    suspend fun setLastUpdateCheckMs(timestampMs: Long) {
        context.aegisDataStore.edit { it[Keys.LAST_UPDATE_CHECK_MS] = timestampMs }
    }

    suspend fun setSelectedCountryCode(code: String) {
        context.aegisDataStore.edit { it[Keys.SELECTED_COUNTRY_CODE] = code }
    }

    suspend fun setSelectedPublicServerId(serverId: String?) {
        context.aegisDataStore.edit {
            if (serverId == null) {
                it.remove(Keys.SELECTED_PUBLIC_SERVER_ID)
            } else {
                it[Keys.SELECTED_PUBLIC_SERVER_ID] = serverId
            }
        }
    }
}
