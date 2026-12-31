package com.aegisvpn.app.vpn

import com.aegisvpn.app.model.SplitTunnelMode
import com.aegisvpn.app.model.UserSettings
import com.aegisvpn.app.model.VpnProfile
import com.wireguard.config.Config
import java.io.BufferedReader
import java.io.StringReader

object WireGuardConfigBuilder {

    /**
     * Parses a WireGuard profile's wg-quick config and injects the user's current
     * split-tunneling and optional DNS override preferences before connecting.
     */
    fun build(
        profile: VpnProfile,
        settings: UserSettings,
        selfPackageName: String
    ): Config {
        val patched = patchInterfaceSection(
            rawConfig = profile.configText,
            settings = settings,
            selfPackageName = selfPackageName
        )
        return Config.parse(BufferedReader(StringReader(patched)))
    }

    private fun patchInterfaceSection(
        rawConfig: String,
        settings: UserSettings,
        selfPackageName: String
    ): String {
        val lines = rawConfig.lines()
        val output = mutableListOf<String>()
        var inInterface = false
        var interfaceInjected = false

        fun flushInterfaceOverrides() {
            if (interfaceInjected) return
            interfaceInjected = true

            if (settings.overrideWireGuardDns) {
                output.add("DNS = ${settings.selectedDns.plainDnsFallback}")
            }

            when (settings.splitTunnelMode) {
                SplitTunnelMode.OFF -> Unit
                SplitTunnelMode.EXCLUDE -> {
                    val excluded = (settings.splitTunnelApps + selfPackageName)
                        .filter { it.isNotBlank() }
                        .distinct()
                        .sorted()
                    if (excluded.isNotEmpty()) {
                        output.add("ExcludedApplications = ${excluded.joinToString(", ")}")
                    }
                }
                SplitTunnelMode.INCLUDE -> {
                    val included = settings.splitTunnelApps
                        .filter { it.isNotBlank() && it != selfPackageName }
                        .distinct()
                        .sorted()
                    if (included.isNotEmpty()) {
                        output.add("IncludedApplications = ${included.joinToString(", ")}")
                    }
                }
            }
        }

        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                if (inInterface) {
                    flushInterfaceOverrides()
                }
                inInterface = trimmed.equals("[Interface]", ignoreCase = true)
                output.add(line)
                continue
            }

            if (inInterface) {
                val lower = trimmed.lowercase()
                // Replace split tunneling directives with the app's live setting
                if (lower.startsWith("excludedapplications") || lower.startsWith("includedapplications")) {
                    continue
                }
                if (settings.overrideWireGuardDns && lower.startsWith("dns")) {
                    continue
                }
            }

            output.add(line)
        }

        if (inInterface) {
            flushInterfaceOverrides()
        }

        return output.joinToString("\n")
    }
}
