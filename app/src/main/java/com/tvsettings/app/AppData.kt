package com.tvsettings.app

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class PermissionEntry(
    val name: String,
    val label: String,
    val granted: Boolean,
    val description: String? = null,
    val kind: String = "runtime",
)

data class AppOpEntry(
    val op: String,
    val label: String,
    val mode: String,
    val uidMode: Boolean = false,
)

enum class AppFilter(@StringRes val labelRes: Int) {
    ALL(R.string.filter_all),
    USER(R.string.filter_installed),
    SYSTEM(R.string.filter_system),
}

/** Each key sorts ascending; the UI reverses it. Dates read newest first, so the chevron down shows the latest. */
enum class AppSort(@StringRes val labelRes: Int, val comparator: Comparator<AppRecord>) {
    NAME(R.string.sort_name, compareBy<AppRecord> { it.appName.lowercase() }),
    PACKAGE(R.string.sort_package, compareBy<AppRecord> { it.packageName }),
    INSTALLED(R.string.sort_install_date, compareByDescending<AppRecord> { it.firstInstallTime }),
    UPDATED(R.string.sort_updated, compareByDescending<AppRecord> { it.lastUpdateTime }),
    // ascending = running first
    ACTIVE(R.string.sort_active, compareByDescending<AppRecord> { it.isActive && it.isEnabled }.thenBy { it.appName.lowercase() }),
    CPU(R.string.sort_cpu, compareBy<AppRecord> { 0f }),
    RAM(R.string.sort_ram, compareBy<AppRecord> { 0L }),
    // ascending = frozen (disabled) first
    NETWORK(R.string.sort_network, compareBy<AppRecord> { 0L }),
    FROZEN(R.string.sort_frozen, compareByDescending<AppRecord> { !it.isEnabled }.thenBy { it.appName.lowercase() }),
    DEBLOAT(R.string.sort_debloat, compareBy<AppRecord> { Debloat.rank(Debloat.infoFor(it.packageName)?.tone) }),
}

class AppRecord(
    val packageName: String,
    val appName: String,
    val isLauncher: Boolean = false,
    val isSystem: Boolean = false,
    val firstInstallTime: Long = 0L,
    val lastUpdateTime: Long = 0L,
    enabled: Boolean = true,
    isDefaultLauncher: Boolean = false,
) {
    var isEnabled by mutableStateOf(enabled)
    var isActive by mutableStateOf(false) // only known with Shizuku
    var idleWhitelisted by mutableStateOf(false)
    var idleSystem by mutableStateOf(false)
    var autoRevokePerms by mutableStateOf(true)
    var notificationsAllowed by mutableStateOf(true)
    var isVpn by mutableStateOf(false)
    var alwaysOnVpn by mutableStateOf(false)
    var vpnLockdown by mutableStateOf(false)
    var vpnPermission by mutableStateOf(false)
    var defaultLauncher by mutableStateOf(isDefaultLauncher)
    var appBindWidgets by mutableStateOf(false)
    val accessibilityServices = mutableStateListOf<ServiceEntry>()
    val inputMethods = mutableStateListOf<ServiceEntry>()
    val dreams = mutableStateListOf<ServiceEntry>()
    val notificationListeners = mutableStateListOf<ServiceEntry>()
    val permissions = mutableStateListOf<PermissionEntry>()
    val appOps = mutableStateListOf<AppOpEntry>()
}

class AppRegistry(private val context: Context) {
    private val packageManager = context.packageManager

    fun loadInstalledApps(): List<AppRecord> {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val launcherPackages = packageManager
            .queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.packageName }
            .toSet()
        // a launcher pinned by this app wins over what HOME resolves to
        val pinned = context.getSharedPreferences(AppActionController.PREFS, Context.MODE_PRIVATE)
            .getString(AppActionController.KEY_HOME_PIN, null)
        val defaultHome = pinned ?: AppActionController.currentHomePackage(packageManager)

        // MATCH_DISABLED_*: list disabled apps too
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or
            PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS

        return packageManager.getInstalledPackages(flags)
            .mapNotNull { pkgInfo ->
                val pkg = pkgInfo.packageName
                val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
                AppRecord(
                    packageName = pkg,
                    appName = appInfo.loadLabel(packageManager).toString(),
                    isLauncher = pkg in launcherPackages,
                    isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                    firstInstallTime = pkgInfo.firstInstallTime,
                    lastUpdateTime = pkgInfo.lastUpdateTime,
                    enabled = appInfo.enabled,
                    isDefaultLauncher = pkg == defaultHome,
                )
            }
            .sortedBy { it.appName.lowercase() }
    }
}

// Changes made from the app pane that the list has to show: force stop, enable and disable, uninstall
object AppEvents {
    var activeTick by mutableIntStateOf(0)
    var reloadTick by mutableIntStateOf(0)
    // set when an app was uninstalled: the list drops that row in place, without a reload or a jump to the top
    var removed by mutableStateOf<String?>(null)
}
