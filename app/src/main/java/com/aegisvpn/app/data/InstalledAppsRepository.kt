package com.aegisvpn.app.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import com.aegisvpn.app.model.AppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class InstalledAppsRepository(private val context: Context) {

    private var cache: List<AppInfo>? = null

    suspend fun getApps(includeSystem: Boolean = false): List<AppInfo> =
        withContext(Dispatchers.IO) {
            val all = cache ?: loadAll().also { cache = it }
            if (includeSystem) all else all.filterNot { it.isSystemApp }
        }

    private fun loadAll(): List<AppInfo> {
        val pm = context.packageManager
        val selfPkg = context.packageName
        return pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .asSequence()
            .filter { it.packageName != selfPkg }
            .filter { info ->
                // Include apps that can be launched or have internet permission
                val launchable = pm.getLaunchIntentForPackage(info.packageName) != null
                val hasInternet = pm.checkPermission(
                    android.Manifest.permission.INTERNET,
                    info.packageName
                ) == PackageManager.PERMISSION_GRANTED
                launchable || hasInternet
            }
            .map { info ->
                val isSys = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                    (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                AppInfo(
                    packageName = info.packageName,
                    label = pm.getApplicationLabel(info).toString().ifBlank { info.packageName },
                    isSystemApp = isSys,
                    icon = runCatching { pm.getApplicationIcon(info.packageName) }.getOrNull()
                )
            }
            .sortedBy { it.label.lowercase() }
            .toList()
    }
}
