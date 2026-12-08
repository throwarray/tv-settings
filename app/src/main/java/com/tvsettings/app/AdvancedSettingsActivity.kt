package com.tvsettings.app

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.text.font.FontFamily

// An app and an activity on one row. Picking the app sets its first activity; the platform key is the empty value.
private fun RowBuilder.appActivityPair(
    caption: Int,
    context: Context,
    apps: List<Pair<String, String>>,
    activities: List<Pair<String, String>>,
    selected: String,
    enabled: Boolean,
    focusRequester: FocusRequester? = null,
    onSet: (String) -> Unit,
) = pair(
    caption,
    Pick(apps, selected.substringBefore('/'), enabled) { pkg ->
        onSet(if (pkg.isEmpty()) "" else ActivityList.defaultTarget(context, pkg).orEmpty())
    },
    Pick(activities, selected, enabled) { onSet(it) },
    focusRequester,
)

// The choices shared by the mouse, Home and recents backends
private fun backendOptions(context: Context) = listOf(
    OverlayPrefs.HOME_OFF to context.getString(R.string.option_off),
    MouseBackend.AUTO to context.getString(R.string.backend_auto),
    MouseBackend.REMAP to context.getString(R.string.backend_remap),
    MouseBackend.ACCESSIBILITY to context.getString(R.string.backend_accessibility),
)

// The mouse's Remap and Accessibility both start through Shizuku, so both carry the star
private fun mouseOptions(context: Context) = backendOptions(context).map { (id, label) ->
    if (id == MouseBackend.REMAP || id == MouseBackend.ACCESSIBILITY) id to "$label *" else id to label
}

private fun delayOptions(context: Context, vararg ms: String) =
    ms.map { it to context.getString(R.string.delay_ms, it.toInt()) }

private const val BOOT_HOME = "home"
private const val BOOT_CUSTOM = "custom"

class AdvancedSettingsActivity : ComponentActivity() {
    override fun onStop() {
        super.onStop()
        Debloat.clearIndex(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            TVSettingsTheme {
                AdvancedSettingsScreen()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ShizukuManager.refresh()
    }
}

@Composable
fun AdvancedSettingsScreen() {
    val context = LocalContext.current
    val activity = context as Activity
    val scope = rememberCoroutineScope()
    val shizukuState by ShizukuManager.state
    val shizukuReady = shizukuState == ShizukuManager.State.READY
    var refreshTick by remember { mutableIntStateOf(0) }
    var loaded by remember { mutableStateOf(false) }
    var writeSecure by remember { mutableStateOf(false) }
    var diagRows by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var vpnDot by remember { mutableStateOf(OverlayPrefs.dotEnabled(context)) }
    var enforcerOn by remember { mutableStateOf(OverlayPrefs.enforcerEnabled(context)) }
    var location by remember { mutableStateOf(false) }
    var adbDebugging by remember { mutableStateOf(false) }
    var wirelessDebugging by remember { mutableStateOf(false) }
    var unknownSources by remember { mutableStateOf(false) }
    var macSupported by remember { mutableStateOf(false) }
    var macRandomization by remember { mutableStateOf(false) }
    var dnsMode by remember { mutableStateOf("opportunistic") }
    var dnsHost by remember { mutableStateOf("") }
    var customDns by remember { mutableStateOf(false) }
    var mockOn by remember { mutableStateOf(MockLocation.isEnabled(context)) }
    var mockLat by remember { mutableStateOf(MockLocation.latitude(context)) }
    var mockLon by remember { mutableStateOf(MockLocation.longitude(context)) }
    var advertisingId by remember { mutableStateOf<String?>(null) }
    var wifiOn by remember { mutableStateOf(false) }
    var bluetoothOn by remember { mutableStateOf(false) }
    var currentFix by remember { mutableStateOf("") }
    var locationGranted by remember { mutableStateOf(false) }
    var homeOn by remember { mutableStateOf(false) }
    var homeIntercept by remember { mutableStateOf("") }
    var homeLaunch by remember { mutableStateOf("") }
    var homeBoot by remember { mutableStateOf(false) }
    var showTouches by remember { mutableStateOf(false) }
    var windowAnim by remember { mutableStateOf("1") }
    var transAnim by remember { mutableStateOf("1") }
    var fontScale by remember { mutableStateOf("1") }
    var secInstall by rememberSaveable { mutableStateOf(false) }
    var secDebloat by rememberSaveable { mutableStateOf(false) }
    var debloatUrl by remember { mutableStateOf(Debloat.customUrl(context)) }
    var debloatStatus by remember { mutableStateOf(Debloat.loadedName(context)?.let { "Applied: $it" } ?: "") }
    var debloatDevices by remember { mutableStateOf<List<Debloat.Device>>(emptyList()) }
    var debloatChoice by remember { mutableStateOf("") }
    var debloatSource by remember { mutableStateOf(Debloat.sourceKind(context)) }
    var npOn by remember { mutableStateOf(false) }
    var cacheMb by remember { mutableStateOf<Long?>(null) }
    var apkUrl by remember { mutableStateOf("https://f-droid.org/F-Droid.apk") }
    var lastDownload by remember { mutableStateOf(ApkDownloads.last(context)) }
    var clearing by remember { mutableStateOf(false) }
    var cacheOnBoost by remember { mutableStateOf(Caches.clearOnBoost(context)) }
    var browsingApk by remember { mutableStateOf(false) }
    var listBusy by remember { mutableStateOf(false) }
    var installBusy by remember { mutableStateOf(false) }
    var dlName by remember { mutableStateOf("") }
    var dlFolder by remember { mutableStateOf<String?>(null) }
    var pickingFolder by remember { mutableStateOf(false) }
    var dlProgress by remember { mutableStateOf<ApkDownloads.Progress?>(null) }
    val dlRunning = dlProgress?.running == true
    val dlText = dlProgress?.let { p ->
        when {
            p.total > 0 -> context.getString(R.string.download_progress, (p.done * 100 / p.total).toInt())
            p.running -> context.getString(R.string.download_progress_bytes, (p.done / 1048576).toInt())
            else -> ""
        }
    } ?: ""
    // Polls while a download runs; stops once it has finished
    LaunchedEffect(lastDownload) {
        while (lastDownload >= 0) {
            dlProgress = onIo { ApkDownloads.progress(context) }
            if (dlProgress?.running != true) break
            kotlinx.coroutines.delay(1000)
        }
    }
    // Matches the cached index against this TV; no network unless the automatic update is on
    fun applyIndex(list: List<Debloat.Device>) {
        debloatDevices = list
        debloatStatus = if (list.isEmpty()) context.getString(R.string.debloat_no_index) else context.getString(R.string.debloat_pick_tv)
    }


    // Reads the live CEC setting and the app cache size from the shell, once Shizuku is ready
    LaunchedEffect(shizukuReady) {
        if (shizukuReady) {
            cacheMb = onIo { Caches.totalMb(context) }
        }
    }

    // The parsed list is memory: released when its section closes, read again when it opens
    LaunchedEffect(secDebloat) {
        if (!secDebloat) debloatDevices = emptyList()
    }

    // Reads the saved index only while the debloat section is open; nothing is fetched here
    LaunchedEffect(secDebloat, debloatSource) {
        if (secDebloat && debloatSource == Debloat.CLEANYOURTV && debloatDevices.isEmpty()) {
            applyIndex(onIo { Debloat.cachedIndex(context) })
        }
    }

    fun runDebloat(url: String, source: String) {
        listBusy = true
        scope.launch {
            debloatStatus = onIo {
                runCatching { Debloat.download(context, url, source) }
                    .fold({ "Loaded $it packages" }, { "Download failed: ${it.message}" })
            }
            listBusy = false
        }
    }
    // The play button beside the list select: fetches the chosen list again
    fun fetchSelected() {
        when (debloatSource) {
            Debloat.UAD -> runDebloat(Debloat.UAD_NG, "uad-ng")
            Debloat.CUSTOM -> {
                val url = Debloat.resolve(debloatUrl, debloatChoice)
                if (url != null) runDebloat(url, "custom") else debloatStatus = context.getString(R.string.debloat_needs_json)
            }
            Debloat.CLEANYOURTV -> {
                listBusy = true
                scope.launch {
                    // the index first: a list is checked against the checksum the index holds
                    val index = onIo { runCatching { Debloat.updateIndex(context) } }
                    index.onSuccess { applyIndex(it) }
                    val device = debloatDevices.firstOrNull { it.id == debloatChoice }
                    debloatStatus = when {
                        device != null -> onIo {
                            runCatching { Debloat.downloadDevice(context, device) }
                                .fold({ "Loaded $it packages for ${device.name}" }, { "Download failed: ${it.message}" })
                        }
                        index.isFailure -> "Index update failed: ${index.exceptionOrNull()?.message}"
                        else -> context.getString(R.string.debloat_pick_tv)
                    }
                    listBusy = false
                }
            }
        }
    }
    var installUri by remember { mutableStateOf<Uri?>(null) }
    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            installUri = uri
        }
    }
    var homeDelay by remember { mutableStateOf("1000") }
    var recentsBackendSel by remember { mutableStateOf(MouseBackend.AUTO) }
    var secWeather by rememberSaveable { mutableStateOf(false) }
    var secNetLoc by rememberSaveable { mutableStateOf(false) }
    var secAddRemove by rememberSaveable { mutableStateOf(false) }
    var secWake by rememberSaveable { mutableStateOf(false) }
    var wakeMode by remember { mutableStateOf(WakeAction.MODE_OFF) }
    var wakeTarget by remember { mutableStateOf("") }
    var wakeHandler by remember { mutableStateOf(WakeAction.HANDLER_ACCESSIBILITY) }
    var bootHandler by remember { mutableStateOf(BootLaunch.handler(context)) }
    var wakeDelaySel by remember { mutableStateOf(0) }
    var wakeStatic by remember { mutableStateOf(false) }
    var confirmReenable by remember { mutableStateOf(false) }
    var weatherSource by remember { mutableStateOf(Weather.SOURCE_CURRENT) }
    var weatherOn by remember { mutableStateOf(false) }
    var recentsIntercept by remember { mutableStateOf("") }
    var weatherLat by remember { mutableStateOf("") }
    var weatherLon by remember { mutableStateOf("") }
    var weatherNote by remember { mutableStateOf("") }
    var weatherUnits by remember { mutableStateOf("c") }
    var weatherMinutes by remember { mutableStateOf(60) }
    var secRecents by rememberSaveable { mutableStateOf(false) }
    var copyingLogs by remember { mutableStateOf(false) }
    var doubleMsSel by remember { mutableStateOf(RemapEngine.doubleMs(context)) }
    var holdMsSel by remember { mutableStateOf(RemapEngine.holdMs(context)) }
    var remapperOnSel by remember { mutableStateOf(RemapEngine.remapperOn(context)) }
    var remapUp by remember { mutableStateOf(false) }
    var homeBackendSel by remember { mutableStateOf(MouseBackend.AUTO) }
    var secHome by rememberSaveable { mutableStateOf(false) }
    var secLogs by rememberSaveable { mutableStateOf(false) }
    var secDiag by rememberSaveable { mutableStateOf(false) }
    var logOn by remember { mutableStateOf(true) }
    var logTail by remember { mutableStateOf(emptyList<String>()) }
    var logStatus by remember { mutableStateOf("") }
    var bootMode by remember { mutableStateOf(OverlayPrefs.HOME_OFF) }
    var recentsTarget by remember { mutableStateOf("") }
    var confirmWhat by remember { mutableStateOf<String?>(null) }
    var mouseOn by remember { mutableStateOf(false) }
    var mouseBackendSel by remember { mutableStateOf(MouseBackend.AUTO) }
    var mouseSpeedSel by remember { mutableStateOf("medium") }
    var confirmCaches by remember { mutableStateOf(false) }
    var secStatus by rememberSaveable { mutableStateOf(false) }
    var secNetwork by rememberSaveable { mutableStateOf(false) }
    var secLocation by rememberSaveable { mutableStateOf(false) }
    var secMouse by rememberSaveable { mutableStateOf(false) }
    var secRemapper by rememberSaveable { mutableStateOf(false) }
    var secPrivacy by rememberSaveable { mutableStateOf(false) }
    var secScreensaver by rememberSaveable { mutableStateOf(false) }
    var privacyRaw by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var privacyOn by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var screenOff by remember { mutableStateOf("") }
    var customTimeout by remember { mutableStateOf(false) }
    var sleepTimeout by remember { mutableStateOf("") }
    var adbOnBoot by remember { mutableStateOf(false) }
    var wirelessOnBoot by remember { mutableStateOf(false) }
    var bootOn by remember { mutableStateOf(false) }
    var bootLaunch by remember { mutableStateOf("") }
    var secBoot by rememberSaveable { mutableStateOf(false) }
    var secRecommended by rememberSaveable { mutableStateOf(false) }
    var secDownload by rememberSaveable { mutableStateOf(false) }
    var boostBusy by remember { mutableStateOf(false) }

    // a recommended app's page is resolved to its newest APK first; a custom link or code is used as it is
    fun startDownload() {
        scope.launch {
            val pkg = listOf("org.fdroid.fdroid", "com.aurora.store", "dev.imranr.obtainium").firstOrNull { apkUrl == ApkDownloads.recommendedPage(it) }
            val link = if (pkg != null) onIo { ApkDownloads.recommendedApk(pkg) } else ApkDownloads.resolve(apkUrl)
            if (link == null) {
                context.toast(context.getString(R.string.recommended_fallback))
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ApkDownloads.recommendedPage(pkg ?: "org.fdroid.fdroid"))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                return@launch
            }
            lastDownload = ApkDownloads.start(context, link, dlFolder, dlName.ifEmpty { ApkDownloads.defaultName(link) })
            context.toast(context.getString(R.string.download_started))
        }
    }
    var screensaverLabel by remember { mutableStateOf("") }
    var secSleep by rememberSaveable { mutableStateOf(false) }
    var screenDim by remember { mutableStateOf(false) }
    var ambientTo by remember { mutableStateOf("") }
    var ambientOn by remember { mutableStateOf(false) }
    val showCustom = customTimeout || (screenOff.isNotEmpty() && TIMEOUT_PRESETS.none { it.first == screenOff })
    val latFocus = remember { FocusRequester() }
    val customFocus = remember { FocusRequester() }
    val ambientFocus = remember { FocusRequester() }
    val lonFocus = remember { FocusRequester() }
    val pickFocus = remember { FocusRequester() }
    val weatherLatFocus = remember { FocusRequester() }
    val homeApps = remember { AppActionController.homeApps(context.packageManager) }
    val interceptActs = remember(homeIntercept) {
        AppActionController.homeActivitiesOf(context.packageManager, homeIntercept.substringBefore('/'))
    }
    val launchActs = remember(homeLaunch) {
        val pkg = homeLaunch.substringBefore('/')
        ActivityList.load(context, pkg).map { android.content.ComponentName(pkg, it.className).flattenToString() to it.label }
    }
    val wakeActs = remember(wakeTarget) {
        val pkg = wakeTarget.substringBefore('/')
        if (pkg.isEmpty()) emptyList() else ActivityList.load(context, pkg).map { android.content.ComponentName(pkg, it.className).flattenToString() to it.label }
    }
    val recentsInterceptActs = remember(recentsIntercept) {
        val pkg = recentsIntercept.substringBefore('/')
        if (pkg.isEmpty()) emptyList() else ActivityList.load(context, pkg).map { android.content.ComponentName(pkg, it.className).flattenToString() to it.label }
    }
    val recentsActs = remember(recentsTarget) {
        val pkg = recentsTarget.substringBefore('/')
        if (pkg.isEmpty()) emptyList() else ActivityList.load(context, pkg).map { android.content.ComponentName(pkg, it.className).flattenToString() to it.label }
    }
    val launchApps = remember { ActivityList.appChoices(context) }
    val bootActs = remember(bootLaunch) {
        val pkg = bootLaunch.substringBefore('/')
        ActivityList.load(context, pkg).map { android.content.ComponentName(pkg, it.className).flattenToString() to it.label }
    }
    var nightMode by remember { mutableStateOf("system") }
    var appTheme by remember { mutableStateOf(AppTheme.mode(context)) }
    var locationMode by remember { mutableIntStateOf(0) }
    var rotationForced by remember { mutableStateOf(false) }
    var userRotation by remember { mutableIntStateOf(0) }
    var command by remember {
        mutableStateOf(
            context.getSharedPreferences(OverlayPrefs.PREFS, Context.MODE_PRIVATE)
                .getString("last_command", "dumpsys deviceidle whitelist") ?: "dumpsys deviceidle whitelist"
        )
    }
    var output by remember { mutableStateOf("") }

    val canChange = shizukuReady || writeSecure
    val pickMap = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == android.app.Activity.RESULT_OK && data != null) {
            MockLocation.setCoordinates(context, data.getDoubleExtra("lat", 0.0), data.getDoubleExtra("lon", 0.0))
        }
        refreshTick++
    }
    val pickWeather = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == android.app.Activity.RESULT_OK && data != null) {
            Weather.setCustom(context, "%.4f".format(data.getDoubleExtra("lat", 0.0)), "%.4f".format(data.getDoubleExtra("lon", 0.0)))
            Weather.setSource(context, Weather.SOURCE_CUSTOM)
        }
        weatherSource = Weather.source(context)
        weatherLat = Weather.customLat(context)
        weatherLon = Weather.customLon(context)
    }

    fun change(label: String, apply: () -> Boolean) {
        scope.launch {
            if (!onIo { apply() }) {
                context.toast("Couldn't change $label")
            }
            refreshTick++
        }
    }

    val secureTick = rememberSecureSettingsTick()
    LaunchedEffect(shizukuState, refreshTick, secureTick) {
        writeSecure = context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") ==
            PackageManager.PERMISSION_GRANTED
        diagRows = onIo { collectDiagnostics(context, shizukuState) }
        npOn = onIo { ServiceSettings.notificationListeners(context, context.packageName).any { it.enabled } }
        location = onIo { SystemSettings.locationEnabled(context) }
        adbDebugging = onIo { SystemSettings.adbDebugging(context) }
        wirelessDebugging = onIo { SystemSettings.wirelessDebugging(context) }
        unknownSources = onIo { SystemSettings.unknownSources(context) }
        macSupported = onIo { SystemSettings.macRandomizationSupported(context) }
        macRandomization = onIo { SystemSettings.macRandomization(context) }
        onIo { SystemSettings.privateDns(context) }.let { dnsMode = it.mode; dnsHost = it.host }
        advertisingId = onIo { SystemSettings.advertisingId(context) }
        vpnDot = OverlayPrefs.dotEnabled(context)
        enforcerOn = OverlayPrefs.enforcerEnabled(context)
        mockOn = MockLocation.isEnabled(context)
        wifiOn = onIo { SystemSettings.wifiEnabled(context) }
        bluetoothOn = onIo { SystemSettings.bluetoothEnabled(context) }
        currentFix = onIo { MockLocation.currentLocation(context) }
        locationGranted = context.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") == PackageManager.PERMISSION_GRANTED
        homeOn = OverlayPrefs.homeBackend(context) != OverlayPrefs.HOME_OFF
        homeIntercept = OverlayPrefs.homeRedirectTarget(context)
        homeLaunch = OverlayPrefs.homeLaunchTarget(context)
        homeBoot = OverlayPrefs.homeOnBoot(context)
        showTouches = onIo { TableSettings.read(context, "system", "show_touches") == "1" }
        windowAnim = onIo { TableSettings.read(context, "global", "window_animation_scale") ?: "1" }
        transAnim = onIo { TableSettings.read(context, "global", "transition_animation_scale") ?: "1" }
        fontScale = onIo { TableSettings.read(context, "system", "font_scale") ?: "1" }
        privacyOn = onIo { KeySettings.privacy.associate { it.key to KeySettings.isOn(context, it) } }
        privacyRaw = onIo {
            KeySettings.privacy.flatMap { flag ->
                flag.allKeys.map { it to (KeySettings.read(context, it) ?: "unset") }
            }.toMap()
        }
        screenOff = onIo { KeySettings.read(context, "screen_off_timeout") } ?: ""
        screensaverLabel = onIo { currentScreensaver(context) }
        screenDim = onIo { KeySettings.isOn(context, "screen_dimming") }
        sleepTimeout = onIo { KeySettings.read(context, "sleep_timeout") } ?: ""
        mouseOn = MouseBackend.enabled(context)
        mouseBackendSel = OverlayPrefs.backend(context)
        mouseSpeedSel = OverlayPrefs.speed(context)
        adbOnBoot = BootFlags.get(context, "adb_on_boot")
        wirelessOnBoot = BootFlags.get(context, "wireless_on_boot")
        bootOn = BootFlags.get(context, "launch_on")
        bootMode = if (OverlayPrefs.homeOnBoot(context)) BOOT_HOME else if (bootOn) BOOT_CUSTOM else OverlayPrefs.HOME_OFF
        bootLaunch = BootFlags.launchTarget(context)
        ambientTo = onIo { KeySettings.read(context, "ambient_inactivity_to") } ?: ""
        ambientOn = onIo { KeySettings.isOn(context, "ambient_experience_enabled") }
        homeDelay = OverlayPrefs.homeDelayMs(context).toString()
        homeBackendSel = OverlayPrefs.homeBackend(context)
        recentsBackendSel = RemapEngine.recentsBackend(context)
        weatherSource = Weather.source(context)
        weatherLat = Weather.customLat(context)
        weatherLon = Weather.customLon(context)
        weatherOn = Weather.enabled(context)
        wakeMode = WakeAction.mode(context)
        wakeTarget = WakeAction.target(context)
        wakeHandler = WakeAction.handler(context)
        wakeDelaySel = OverlayPrefs.wakeDelayMs(context)
        wakeStatic = WakeAction.isStatic(context)
        recentsIntercept = RemapEngine.recentsIntercept(context)
        weatherUnits = if (Weather.fahrenheit(context)) "f" else "c"
        weatherMinutes = Weather.intervalMinutes(context)
        if (shizukuReady) onIo { RemapEngine.ensure(context, OverlayPrefs.homeLaunchTarget(context)) }
        remapUp = RemapEngine.active(context)
        recentsTarget = RemapEngine.recentsTarget(context)
        logOn = AppLog.enabled()
        logTail = onIo { AppLog.tail(100).asReversed() }
        nightMode = AppTheme.systemNight(context)
        appTheme = AppTheme.mode(context)
        locationMode = onIo { SystemSettings.locationMode(context) }
        mockLat = MockLocation.latitude(context)
        mockLon = MockLocation.longitude(context)
        rotationForced = onIo { SystemSettings.rotationForced(context) }
        userRotation = onIo { SystemSettings.userRotation(context) }
        loaded = true
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Oled.background)
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.widthIn(max = Dimens.advancedMaxWidth).fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.padding(start = 8.dp)) {
                Text(
                    context.getString(R.string.advanced_title), color = Oled.textPrimary, fontSize = 18.sp, lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    context.getString(R.string.advanced_status_subtitle), color = Oled.textSecondary,
                    fontSize = 10.sp, lineHeight = 12.sp
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CompactIconButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back") { activity.finish() }
                CompactIconButton(Icons.Default.Refresh, "Refresh") { refreshTick++ }
                CompactTextButton("?", context.getString(R.string.about_button)) {
                    context.startActivity(Intent(context, HelpActivity::class.java))
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))

        // skeleton until everything is read, so a control can't be changed from stale state
        if (!loaded) {
            DetailSkeleton(Modifier.widthIn(max = Dimens.advancedMaxWidth).fillMaxSize())
        } else {
            Card(
                modifier = Modifier.widthIn(max = Dimens.advancedMaxWidth).fillMaxSize(),
                colors = CardDefaults.cardColors(containerColor = Oled.card),
                shape = RoundedCornerShape(14.dp)
            ) {
                // a plain scrolling column, not a lazy list: sections open and close here, and a lazy list
                // re-measures its items while they are being removed
                Column(
                    modifier = Modifier.fillMaxSize().padding(8.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    section(R.string.section_status, secStatus, onToggle = { secStatus = !secStatus }) {
                        rows {
                            toggle(R.string.label_np_access, npOn, R.string.subtitle_np_access) { want ->
                                npOn = want
                                scope.launch {
                                    val component = android.content.ComponentName(context, NowPlayingListener::class.java).flattenToString()
                                    val ok = onIo { ServiceSettings.setNotificationListenerEnabled(context, component, want) }
                                    if (!ok) {
                                        // no way to write the setting from here: the system screen can
                                        npOn = !want
                                        runCatching {
                                            context.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        }.onFailure { context.toast(context.getString(R.string.np_access_unavailable)) }
                                    }
                                }
                            }
                            toggle(
                                R.string.shizuku_permission, shizukuReady,
                                hintText = context.getString(when (shizukuState) {
                                    ShizukuManager.State.READY -> R.string.shizuku_connected
                                    ShizukuManager.State.CONNECTING -> R.string.shizuku_connecting
                                    ShizukuManager.State.NEEDS_PERMISSION -> R.string.shizuku_needs_permission
                                    ShizukuManager.State.NOT_RUNNING -> R.string.shizuku_startup_note
                                }),
                            ) { want ->
                                if (want) ShizukuManager.requestPermission(activity)
                                else context.toast(context.getString(R.string.shizuku_revoke_hint))
                            }
                            toggle(R.string.advanced_write_secure_settings, writeSecure, R.string.write_secure_settings_subtitle, enabled = shizukuReady) { want ->
                                scope.launch {
                                    val ok = onIo { ShizukuManager.setWriteSecureSettings(want) }
                                    if (!ok) context.toast("Couldn't change WRITE_SECURE_SETTINGS")
                                    refreshTick++
                                }
                            }
                            toggle(R.string.advanced_keep_accessibility_on, enforcerOn, R.string.accessibility_keep_alive_subtitle, enabled = canChange) { want ->
                                change("keep accessibility on") {
                                    OverlayPrefs.setEnforcer(context, want)
                                    KeepAlive.sync(context)
                                    KeepAlive.applyIdleWhitelist(context, want)
                                    true
                                }
                            }
                            toggle(R.string.label_cache_on_boost, cacheOnBoost, R.string.subtitle_cache_on_boost, enabled = shizukuReady) { want ->
                                cacheOnBoost = want
                                Caches.setClearOnBoost(context, want)
                            }
                            action(
                                R.string.advanced_clear_caches, AppIcons.Layers, enabled = shizukuReady, busy = clearing,
                                hintText = cacheMb?.let { context.getString(R.string.clear_caches_size, it.toInt()) } ?: context.getString(R.string.clear_caches_subtitle),
                            ) { confirmCaches = true }
                            if (confirmCaches) custom("confirmCaches") {
                                ConfirmDialog(
                                    title = context.getString(R.string.clear_caches_dialog_title),
                                    text = context.getString(R.string.clear_caches_dialog_text),
                                    confirmLabel = context.getString(R.string.clear_caches_confirm),
                                    onConfirm = {
                                        confirmCaches = false
                                        scope.launch {
                                            clearing = true
                                            val result = onIo { Caches.clear(context) }
                                            clearing = false
                                            cacheMb = onIo { Caches.totalMb(context) }
                                            val freed = (result.beforeMb - result.afterMb).coerceAtLeast(0L)
                                            context.toast(
                                                if (result.ok) context.getString(R.string.clear_caches_done, freed.toInt()) + " (${result.beforeMb} to ${result.afterMb} MB)"
                                                else context.getString(R.string.clear_caches_failed)
                                            )
                                        }
                                    },
                                    onDismiss = { confirmCaches = false },
                                )
                            }
                            action(R.string.boost_action, AppIcons.Bolt, busy = boostBusy) {
                                boostBusy = true
                                Booster.run(context) { message ->
                                    boostBusy = false
                                    context.toast(message)
                                }
                            }
                        }
                    }
                    section(R.string.section_network_location, secNetLoc, onToggle = { secNetLoc = !secNetLoc }) {
                        section(R.string.section_network, secNetwork, indented = true, onToggle = { secNetwork = !secNetwork }) {
                            val dnsSelected = when (dnsMode) {
                                "off" -> "off"
                                "opportunistic" -> "auto"
                                else -> SystemSettings.PRIVATE_DNS_PRESETS.firstOrNull { it.third == dnsHost }?.first ?: "custom"
                            }
                            val dnsIsCustom = dnsMode == "hostname" && SystemSettings.PRIVATE_DNS_PRESETS.none { it.third == dnsHost }
                            rows {
                                toggle(R.string.advanced_wifi, wifiOn, enabled = canChange) { want ->
                                    change(context.getString(R.string.label_wifi)) { SystemSettings.setWifi(context, want) }
                                }
                                toggle(R.string.advanced_bluetooth, bluetoothOn, R.string.subtitle_bluetooth, enabled = canChange) { want ->
                                    if (want) {
                                        bluetoothOn = true
                                        scope.launch {
                                            if (!onIo { SystemSettings.setBluetooth(context, true) }) {
                                                bluetoothOn = false
                                                context.toast("Couldn't turn Bluetooth on")
                                            }
                                        }
                                    } else {
                                        confirmWhat = "bluetooth"
                                    }
                                }
                                if (macSupported) toggle(R.string.advanced_mac_randomization, macRandomization, enabled = canChange) { want ->
                                    change(context.getString(R.string.label_mac_randomization)) { SystemSettings.setMacRandomization(context, want) }
                                }
                                toggle(R.string.label_adb_on_boot, adbOnBoot, R.string.subtitle_adb_on_boot, enabled = canChange) { want ->
                                    adbOnBoot = want
                                    BootFlags.set(context, "adb_on_boot", want)
                                }
                                toggle(R.string.advanced_adb_debugging, adbDebugging, enabled = canChange) { want ->
                                    change(context.getString(R.string.label_adb_debugging)) { SystemSettings.setAdbDebugging(context, want) }
                                }
                                toggle(R.string.label_wireless_on_boot, wirelessOnBoot, R.string.subtitle_wireless_on_boot, enabled = canChange) { want ->
                                    wirelessOnBoot = want
                                    BootFlags.set(context, "wireless_on_boot", want)
                                }
                                toggle(R.string.advanced_wireless_debugging, wirelessDebugging, enabled = canChange) { want ->
                                    change("wireless debugging") { SystemSettings.setWirelessDebugging(context, want) }
                                }
                                toggle(R.string.advanced_vpn_status_dot, vpnDot, R.string.vpn_status_dot_subtitle, enabled = canChange) { want ->
                                    change("VPN status dot") { OverlayPrefs.setDot(context, want) }
                                }
                                action(R.string.wireless_debugging_settings, AppIcons.ExternalLink) {
                                    runCatching {
                                        activity.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                                    }.onFailure {
                                        runCatching { activity.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                                            .onFailure { context.toast(context.getString(R.string.wireless_settings_unavailable)) }
                                    }
                                }
                                choice(
                                    R.string.advanced_private_dns,
                                    listOf("off" to context.getString(R.string.option_off), "auto" to "Automatic") +
                                        SystemSettings.PRIVATE_DNS_PRESETS.map { it.first to it.second } + ("custom" to "Custom"),
                                    dnsSelected, enabled = canChange,
                                ) { id ->
                                    customDns = id == "custom"
                                    val preset = SystemSettings.PRIVATE_DNS_PRESETS.firstOrNull { it.first == id }
                                    when {
                                        id == "off" -> change("private DNS") { SystemSettings.setPrivateDns(context, "off") }
                                        id == "auto" -> change("private DNS") { SystemSettings.setPrivateDns(context, "opportunistic") }
                                        preset != null -> change("private DNS") { SystemSettings.setPrivateDns(context, "hostname", preset.third) }
                                    }
                                }
                                if (customDns || dnsIsCustom) field(R.string.advanced_custom_hostname, dnsHost, R.string.custom_hostname_subtitle, enabled = canChange) { host ->
                                    change("private DNS") { SystemSettings.setPrivateDns(context, "hostname", host) }
                                }
                                custom("command") {
                                    CommandRow(
                                        command = command,
                                        enabled = shizukuReady,
                                        onChange = {
                                            command = it
                                            context.getSharedPreferences(OverlayPrefs.PREFS, Context.MODE_PRIVATE)
                                                .edit().putString("last_command", it).apply()
                                        },
                                    ) {
                                        scope.launch {
                                            val r = onIo {
                                                Shell.runUserCommand(command)
                                            }
                                            output = "exit ${r.exitCode}\n${r.output.trim()}".take(4000)
                                        }
                                    }
                                }
                                if (output.isNotEmpty()) custom("output") { OutputBox(output) }
                            }
                        }
                        section(R.string.section_weather, secWeather, indented = true, onToggle = { secWeather = !secWeather }) {
                            rows {
                                toggle(R.string.label_weather_on, weatherOn, R.string.subtitle_weather_on) { want ->
                                    weatherOn = want
                                    Weather.setEnabled(context, want)
                                    scope.launch {
                                        if (want) weatherNote = onIo { Weather.refresh(context) } ?: context.getString(R.string.weather_updated)
                                        else onIo { Weather.cancel(context) }
                                    }
                                }
                                action(R.string.label_weather_now, Icons.Default.Refresh, hintText = weatherNote.ifEmpty {
                                    Weather.cached(context)?.let {
                                        listOfNotNull(Weather.place(context), Weather.displayTemp(context, it.tempC),
                                            context.getString(Weather.condition(it.code))).joinToString(", ")
                                    } ?: context.getString(R.string.weather_none_yet)
                                }) {
                                    scope.launch { weatherNote = onIo { Weather.refresh(context) } ?: context.getString(R.string.weather_updated) }
                                }
                                choice(
                                    R.string.label_weather_source,
                                    listOf(
                                        Weather.SOURCE_CURRENT to context.getString(R.string.weather_source_current),
                                        Weather.SOURCE_MOCK to context.getString(R.string.weather_source_mock),
                                        Weather.SOURCE_CUSTOM to context.getString(R.string.weather_source_custom),
                                    ),
                                    weatherSource, R.string.subtitle_weather_source,
                                    focusDown = if (weatherSource == Weather.SOURCE_CUSTOM) weatherLatFocus else null,
                                ) { id ->
                                    weatherSource = id
                                    Weather.setSource(context, id)
                                    scope.launch { weatherNote = onIo { Weather.refresh(context) } ?: context.getString(R.string.weather_updated) }
                                }
                                if (weatherSource == Weather.SOURCE_CUSTOM) {
                                    note(context.getString(R.string.subtitle_latlon))
                                    coords(R.string.label_latlon, weatherLat, weatherLon, true, weatherLatFocus, null,
                                        onLat = { text ->
                                            weatherLat = text
                                            Weather.setCustom(context, text, weatherLon)
                                        },
                                        onLon = { text ->
                                            weatherLon = text
                                            Weather.setCustom(context, weatherLat, text)
                                        },
                                    )
                                    action(R.string.advanced_pick_on_map, Icons.Default.LocationOn, R.string.pick_on_map_subtitle) {
                                        pickWeather.launch(Intent(context, MapPickerActivity::class.java).putExtra("for_weather", true))
                                    }
                                }
                                choice(R.string.label_weather_units, listOf("c" to "\u00B0C", "f" to "\u00B0F"), weatherUnits) { id ->
                                    weatherUnits = id
                                    Weather.setFahrenheit(context, id == "f")
                                }
                                choice(
                                    R.string.label_weather_refresh,
                                    listOf(
                                        "30" to context.getString(R.string.weather_every_30),
                                        "60" to context.getString(R.string.weather_every_60),
                                        "180" to context.getString(R.string.weather_every_180),
                                        "360" to context.getString(R.string.weather_every_360),
                                    ),
                                    weatherMinutes.toString(),
                                ) { id ->
                                    weatherMinutes = id.toInt()
                                    Weather.setIntervalMinutes(context, weatherMinutes)
                                    if (WeatherWidget.hasWidgets(context)) Weather.schedule(context)
                                }
                            }
                        }
                        section(R.string.section_location, secLocation, indented = true, onToggle = { secLocation = !secLocation }) {
                            rows {
                                toggle(R.string.section_location, location, R.string.system_wide_subtitle, enabled = canChange) { want ->
                                    change("location") { SystemSettings.setLocationEnabled(context, want) }
                                }
                                toggle(R.string.advanced_mock_location, mockOn, R.string.mock_location_subtitle, enabled = shizukuReady || mockOn) { want ->
                                    scope.launch {
                                        val ok = onIo { MockLocation.setEnabled(context, want) }
                                        if (!ok) context.toast("Couldn't enable mock location")
                                        mockOn = MockLocation.isEnabled(context)
                                    }
                                }
                                choice(
                                    R.string.advanced_location_method,
                                    listOfNotNull(if (!mockOn || locationMode == 0) "0" to context.getString(R.string.option_off) else null, "1" to "GPS only", "2" to "Wi-Fi and network", "3" to "High accuracy"),
                                    locationMode.toString(), R.string.location_method_subtitle,
                                    enabled = canChange, focusDown = if (mockOn) latFocus else null,
                                ) { id ->
                                    if (id != "0" || !mockOn) change("location method") { SystemSettings.setLocationMode(context, id.toInt()) }
                                }
                                note(context.getString(R.string.subtitle_latlon))
                                coords(R.string.label_latlon, mockLat, mockLon, true, latFocus, lonFocus,
                                    onLat = { text ->
                                        val lat = text.toDoubleOrNull()
                                        if (lat == null || lat < -90 || lat > 90) {
                                            context.toast("Latitude must be -90 to 90")
                                        } else {
                                            MockLocation.setCoordinates(context, lat, MockLocation.coordinates(context).second)
                                            mockLat = MockLocation.latitude(context)
                                        }
                                    },
                                    onLon = { text ->
                                        val lon = text.toDoubleOrNull()
                                        if (lon == null || lon < -180 || lon > 180) {
                                            context.toast("Longitude must be -180 to 180")
                                        } else {
                                            MockLocation.setCoordinates(context, MockLocation.coordinates(context).first, lon)
                                            mockLon = MockLocation.longitude(context)
                                        }
                                    },
                                )
                                pickAndCopy(R.string.advanced_pick_on_map, currentFix, currentFix, pickFocus) {
                                    pickMap.launch(Intent(context, MapPickerActivity::class.java))
                                }
                                if (!locationGranted) action(R.string.advanced_grant_location_permission, Icons.Default.LocationOn, R.string.grant_location_permission_subtitle) {
                                    change("location permission") { MockLocation.grantLocation(context) }
                                }
                            }
                        }
                    }
                    section(R.string.section_privacy, secPrivacy, onToggle = { secPrivacy = !secPrivacy }) {
                        rows {
                            KeySettings.privacy.forEach { flag ->
                                toggle(
                                    flag.titleRes, privacyOn[flag.key] == true, enabled = canChange,
                                    hintText = flag.allKeys.joinToString("\n") { "$it = ${privacyRaw[it] ?: "unset"}" },
                                ) { want ->
                                    privacyOn = privacyOn + (flag.key to want)
                                    privacyRaw = privacyRaw + flag.allKeys.associateWith { flag.valueFor(want) }
                                    KeySettings.remember(context, flag, want)
                                    change(context.getString(flag.titleRes)) { flag.allKeys.all { KeySettings.write(context, it, flag.valueFor(want)) } }
                                }
                            }
                            action(R.string.advanced_reset_advertising_id, Icons.Default.Refresh, enabled = advertisingId != null && canChange) {
                                change("advertising ID") { SystemSettings.resetAdvertisingId(context) }
                            }
                        }
                    }
                    section(R.string.section_screensaver_appearance, secScreensaver, onToggle = { secScreensaver = !secScreensaver }) {
                        val animations = listOf("0" to context.getString(R.string.option_off), "0.5" to "0.5x", "1" to "1x", "1.5" to "1.5x", "2" to "2x")
                        val themes = listOf(
                            "system" to context.getString(R.string.option_system),
                            "light" to context.getString(R.string.option_light),
                            "dark" to context.getString(R.string.option_dark),
                        )
                        rows {
                            choice(R.string.advanced_window_animations, animations, windowAnim, enabled = canChange) { id ->
                                windowAnim = id
                                change("window animations") { Shell.settingsPut("global", "window_animation_scale", id).ok }
                            }
                            choice(R.string.advanced_transition_animations, animations, transAnim, enabled = canChange) { id ->
                                transAnim = id
                                change("transition animations") { Shell.settingsPut("global", "transition_animation_scale", id).ok }
                            }
                            choice(
                                R.string.advanced_font_size,
                                listOf("0.85" to context.getString(R.string.option_small), "1" to context.getString(R.string.option_default), "1.15" to context.getString(R.string.option_large), "1.3" to context.getString(R.string.option_largest)),
                                fontScale, enabled = canChange,
                            ) { id ->
                                fontScale = id
                                change("font size") { Shell.settingsPut("system", "font_scale", id).ok }
                            }
                            toggle(R.string.advanced_force_rotation, rotationForced, R.string.force_rotation_subtitle, enabled = shizukuReady) { want ->
                                change("rotation") { SystemSettings.setRotation(context, want, userRotation) }
                            }
                            choice(R.string.advanced_rotation, listOf("0" to "0°", "1" to "90°", "2" to "180°", "3" to "270°"), userRotation.toString(), enabled = shizukuReady) { id ->
                                change("rotation") { SystemSettings.setRotation(context, rotationForced, id.toInt()) }
                            }
                            choice(R.string.advanced_dark_mode, themes, nightMode, R.string.dark_mode_subtitle, enabled = canChange) { id ->
                                nightMode = id
                                change("dark mode") { AppTheme.setSystemNight(context, id) }
                            }
                            choice(R.string.advanced_app_theme, themes, appTheme, R.string.app_theme_subtitle) { id ->
                                AppTheme.setMode(context, id)
                                appTheme = id
                                activity.recreate()
                            }
                        }
                    }
                    section(R.string.section_screensaver_sleep, secSleep, onToggle = { secSleep = !secSleep }) {
                        rows {
                            action(R.string.label_screensaver_current, AppIcons.ExternalLink, hintText = screensaverLabel.ifEmpty { context.getString(R.string.screensaver_none) }) {
                                runCatching { activity.startActivity(Intent("android.settings.DREAM_SETTINGS")) }
                                    .onFailure { context.toast(context.getString(R.string.screensaver_unavailable)) }
                            }
                            choice(
                                R.string.advanced_screen_off_timeout, TIMEOUT_PRESETS + ("custom" to context.getString(R.string.timeout_custom)),
                                if (showCustom) "custom" else screenOff, R.string.timeout_presets_subtitle,
                                enabled = canChange, focusDown = if (showCustom) customFocus else null,
                            ) { id ->
                                customTimeout = id == "custom"
                                if (id != "custom") {
                                    screenOff = id
                                    if (ambientTo.isNotEmpty()) ambientTo = id
                                    change("screen off timeout") { KeySettings.writeTimeout(context, id) }
                                }
                            }
                            if (showCustom) field(
                                R.string.advanced_custom_timeout, screenOff, R.string.screen_timeout_subtitle,
                                enabled = true, focusRequester = customFocus, focusDown = ambientFocus,
                            ) { text ->
                                val ms = text.trim().toLongOrNull()
                                if (ms == null || ms < 1_000) {
                                    context.toast("Enter milliseconds, at least 1000")
                                } else {
                                    screenOff = ms.toString()
                                    if (ambientTo.isNotEmpty()) ambientTo = ms.toString()
                                    change("screen off timeout") { KeySettings.writeTimeout(context, ms.toString()) }
                                }
                            }
                            choice(R.string.advanced_sleep_timeout, TIMEOUT_PRESETS, sleepTimeout, R.string.sleep_timeout_subtitle, enabled = canChange) { id ->
                                sleepTimeout = id
                                change("sleep timeout") { KeySettings.write(context, "sleep_timeout", id) }
                            }
                            toggle(R.string.advanced_screen_dimming, screenDim, R.string.screen_dimming_subtitle, enabled = canChange) { want ->
                                screenDim = want
                                change("screen dimming") { KeySettings.write(context, "screen_dimming", if (want) "1" else "0") }
                            }
                            toggle(R.string.advanced_ambient_experience, ambientOn, R.string.ambient_experience_subtitle, enabled = canChange) { want ->
                                ambientOn = want
                                change("ambient experience") { KeySettings.write(context, "ambient_experience_enabled", if (want) "1" else "0") }
                            }
                            field(R.string.advanced_ambient_timeout, ambientTo, R.string.ambient_timeout_subtitle, enabled = true, focusRequester = ambientFocus) { text ->
                                val ms = text.trim().toLongOrNull()
                                if (ms == null || ms < 1_000) {
                                    context.toast("Enter milliseconds, at least 1000")
                                } else {
                                    ambientTo = ms.toString()
                                    change("ambient timeout") { KeySettings.write(context, "ambient_inactivity_to", ms.toString()) }
                                }
                            }
                        }
                    }
                    confirmWhat?.let { what ->
                        val (title, text, action) = when (what) {
                            "bluetooth" -> listOf(
                                context.getString(R.string.bluetooth_off_title),
                                context.getString(R.string.bluetooth_off_confirmation),
                                context.getString(R.string.bluetooth_off_action),
                            )
                            else -> listOf(
                                context.getString(R.string.clear_logs_title),
                                context.getString(R.string.clear_logs_confirmation),
                                context.getString(R.string.clear_logs_action),
                            )
                        }
                        ConfirmDialog(
                            title = title,
                            text = text,
                            confirmLabel = action,
                            onConfirm = {
                                confirmWhat = null
                                if (what == "bluetooth") {
                                    bluetoothOn = false
                                    scope.launch {
                                        if (!onIo { SystemSettings.setBluetooth(context, false) }) {
                                            bluetoothOn = true
                                            context.toast("Couldn't turn Bluetooth off")
                                        }
                                    }
                                } else {
                                    scope.launch {
                                        onIo { AppLog.clear() }
                                        logTail = emptyList()
                                        logStatus = context.getString(R.string.log_cleared)
                                    }
                                }
                            },
                            onDismiss = { confirmWhat = null },
                        )
                    }
                    val bootPick = remember { FocusRequester() }
                    section(R.string.section_remapper, secRemapper, onToggle = { secRemapper = !secRemapper }) {
                        rows {
                            toggle(R.string.advanced_show_touches, showTouches, R.string.show_touches_subtitle, enabled = canChange) { want ->
                                showTouches = want
                                change("show touches") { TableSettings.put(context, "system", "show_touches", if (want) "1" else "0") }
                            }
                            toggle(R.string.label_builtin_remapper, remapperOnSel, R.string.subtitle_builtin_remapper, enabled = shizukuReady) { want ->
                                remapperOnSel = want
                                scope.launch { onIo { MouseBackend.remapperChanged(context, want) } }
                            }
                            choice(R.string.label_double_delay, delayOptions(context, "150", "250", "400", "600"), doubleMsSel.toString()) { id ->
                                doubleMsSel = id.toInt()
                                scope.launch { onIo { RemapEngine.setTiming(context, doubleMsSel, RemapEngine.holdMs(context)) } }
                            }
                            choice(R.string.label_hold_delay, delayOptions(context, "300", "600", "900", "1200"), holdMsSel.toString()) { id ->
                                holdMsSel = id.toInt()
                                scope.launch { onIo { RemapEngine.setTiming(context, RemapEngine.doubleMs(context), holdMsSel) } }
                            }
                        }
                        section(R.string.section_mouse, secMouse, indented = true, onToggle = { secMouse = !secMouse }) {
                            rows(2) {
                                choice(R.string.label_mouse_backend, mouseOptions(context), if (mouseOn) mouseBackendSel else MouseBackend.OFF, R.string.subtitle_mouse_backend) { id ->
                                    scope.launch {
                                        if (id == MouseBackend.OFF) {
                                            onIo { MouseBackend.setEnabled(context, false) }
                                            mouseOn = false
                                        } else {
                                            mouseBackendSel = id
                                            val ok = onIo {
                                                MouseBackend.changeBackend(context, id) &&
                                                    (MouseBackend.enabled(context) || MouseBackend.setEnabled(context, true))
                                            }
                                            if (!ok) context.toast(MouseBackend.lastError)
                                            mouseOn = MouseBackend.enabled(context)
                                        }
                                    }
                                }
                                choice(
                                    R.string.label_mouse_speed,
                                    listOf(
                                        "slow" to context.getString(R.string.speed_slow),
                                        "medium" to context.getString(R.string.speed_medium),
                                        "fast" to context.getString(R.string.speed_fast),
                                        "faster" to context.getString(R.string.speed_faster),
                                    ),
                                    mouseSpeedSel, R.string.subtitle_mouse_speed,
                                ) { id ->
                                    mouseSpeedSel = id
                                    scope.launch { onIo { MouseBackend.setSpeed(context, id) } }
                                }
                            }
                        }
                        section(R.string.section_home, secHome, indented = true, onToggle = { secHome = !secHome }) {
                            rows(2) {
                                choice(R.string.label_home_backend, backendOptions(context), homeBackendSel, R.string.subtitle_home_backend, enabled = canChange) { id ->
                                    homeBackendSel = id
                                    homeOn = id != OverlayPrefs.HOME_OFF
                                    change("home backend") { OverlayPrefs.setHomeBackend(context, id) }
                                }
                                pair(
                                    R.string.home_targets_intercept,
                                    Pick(homeApps, homeIntercept.substringBefore('/'), canChange && homeOn) { pkg ->
                                        val first = AppActionController.homeActivitiesOf(context.packageManager, pkg).firstOrNull()?.first
                                        if (first != null) {
                                            homeIntercept = first
                                            change("home redirect") { OverlayPrefs.setHomeTargets(context, first, homeLaunch) }
                                        }
                                    },
                                    Pick(interceptActs, homeIntercept, canChange && homeOn) { comp ->
                                        homeIntercept = comp
                                        change("home redirect") { OverlayPrefs.setHomeTargets(context, comp, homeLaunch) }
                                    },
                                )
                                pair(
                                    R.string.home_targets_launch,
                                    Pick(launchApps, homeLaunch.substringBefore('/'), canChange && homeOn) { pkg ->
                                        val first = ActivityList.defaultTarget(context, pkg)
                                        if (first != null) {
                                            homeLaunch = first
                                            change("home redirect") { OverlayPrefs.setHomeTargets(context, homeIntercept, first) }
                                        }
                                    },
                                    Pick(launchActs, homeLaunch, canChange && homeOn) { comp ->
                                        homeLaunch = comp
                                        change("home redirect") { OverlayPrefs.setHomeTargets(context, homeIntercept, comp) }
                                    },
                                )
                            }
                        }
                        section(R.string.section_recents, secRecents, indented = true, onToggle = { secRecents = !secRecents }) {
                            rows(2) {
                                choice(R.string.label_recents_backend, backendOptions(context), recentsBackendSel, R.string.subtitle_recents_backend, enabled = canChange) { id ->
                                    recentsBackendSel = id
                                    scope.launch { onIo { RemapEngine.setRecentsBackend(context, id) } }
                                }
                                val recentsOn = recentsBackendSel != OverlayPrefs.HOME_OFF
                                val platformKey = "" to context.getString(R.string.recents_platform)
                                note(context.getString(R.string.recents_self_note))
                                appActivityPair(
                                    R.string.home_targets_intercept, context,
                                    listOf(platformKey) + launchApps, listOf(platformKey) + recentsInterceptActs,
                                    recentsIntercept, recentsOn,
                                ) { target ->
                                    scope.launch {
                                        if (onIo { RemapEngine.setRecentsIntercept(context, target) }) recentsIntercept = target
                                        else context.toast("Intercept and redirect must be different activities")
                                    }
                                }
                                appActivityPair(
                                    R.string.label_recents_redirect, context,
                                    listOf(platformKey) + launchApps, listOf(platformKey) + recentsActs,
                                    recentsTarget, recentsOn,
                                ) { target ->
                                    scope.launch {
                                        if (onIo { RemapEngine.setRecentsTarget(context, target) }) recentsTarget = target
                                        else context.toast("Intercept and redirect must be different activities")
                                    }
                                }
                            }
                        }
                        val wakePick = remember { FocusRequester() }
                        section(R.string.section_wake, secWake, indented = true, onToggle = { secWake = !secWake }) {
                            rows(2) {
                                choice(
                                    R.string.label_wake_handler,
                                    listOf(
                                                                    WakeAction.HANDLER_ACCESSIBILITY to context.getString(R.string.handler_accessibility),
                                                            ),
                                    wakeHandler, R.string.subtitle_wake_handler, enabled = wakeMode != WakeAction.MODE_OFF || wakeStatic,
                                ) { id ->
                                    wakeHandler = id
                                    WakeAction.setHandler(context, id)
                                }
                                choice(
                                    R.string.label_wake,
                                    listOf(
                                        WakeAction.MODE_OFF to context.getString(R.string.option_off),
                                        WakeAction.MODE_APP to context.getString(R.string.wake_app),
                WakeAction.MODE_HOME to context.getString(R.string.wake_home),
                                    ),
                                    wakeMode, R.string.subtitle_wake_effect,
                                    focusDown = if (wakeMode == WakeAction.MODE_APP) wakePick else null,
                                ) { id ->
                                    wakeMode = id
                                    WakeAction.setMode(context, id)
                                }
                                if (wakeMode == WakeAction.MODE_APP) appActivityPair(R.string.label_wake_app, context, launchApps, wakeActs, wakeTarget, true, wakePick) { target ->
                                    wakeTarget = target
                                    WakeAction.setTarget(context, target)
                                }
                                toggle(R.string.label_wake_static, wakeStatic, R.string.subtitle_wake_static) { want ->
                                    wakeStatic = want
                                    WakeAction.setStatic(context, want)
                                }
                                choice(
                                    R.string.label_wake_delay,
                                    listOf("0" to "0 ms", "300" to "300 ms", "600" to "600 ms", "1000" to "1 s", "2000" to "2 s"),
                                    wakeDelaySel.toString(), R.string.subtitle_wake_delay,
                                ) { id ->
                                    wakeDelaySel = id.toInt()
                                    OverlayPrefs.setWakeDelayMs(context, wakeDelaySel)
                                }
                                action(R.string.wake_preview, Icons.Default.PlayArrow, R.string.subtitle_wake_preview) { WakeAction.preview(context) }
                            }
                        }
                        section(R.string.section_boot_launch, secBoot, indented = true, onToggle = { secBoot = !secBoot }) {
                            rows {
                                choice(
                                    R.string.label_boot_handler,
                                    listOf(
                                        BootLaunch.ACCESSIBILITY to context.getString(R.string.handler_accessibility),
                                        BootLaunch.RECEIVER to context.getString(R.string.handler_receiver),
                                    ),
                                    bootHandler, R.string.subtitle_boot_handler,
                                ) { id ->
                                    bootHandler = id
                                    BootLaunch.setHandler(context, id)
                                    scope.launch { onIo { BootLaunch.undoSpeedup(context) } }
                                }
                                choice(
                                    R.string.label_launch_at_boot,
                                    listOf(
                                        OverlayPrefs.HOME_OFF to context.getString(R.string.option_off),
                                        BOOT_HOME to context.getString(R.string.boot_home),
                                        BOOT_CUSTOM to context.getString(R.string.boot_custom),
                                    ),
                                    bootMode, R.string.subtitle_launch_at_boot, enabled = canChange, focusDown = bootPick,
                                ) { id ->
                                    bootMode = id
                                    homeBoot = id == BOOT_HOME
                                    bootOn = id == BOOT_CUSTOM
                                    change("boot launch") {
                                        OverlayPrefs.setHomeOnBoot(context, id == BOOT_HOME).also {
                                            BootFlags.set(context, "launch_on", id == BOOT_CUSTOM)
                                        }
                                    }
                                }
                                pair(
                                    R.string.boot_targets,
                                    Pick(launchApps, bootLaunch.substringBefore('/'), canChange && bootOn) { pkg ->
                                        ActivityList.defaultTarget(context, pkg)?.let {
                                            bootLaunch = it
                                            BootFlags.setLaunchTarget(context, bootLaunch)
                                        }
                                    },
                                    Pick(bootActs, bootLaunch, canChange && bootOn) { comp ->
                                        bootLaunch = comp
                                        BootFlags.setLaunchTarget(context, comp)
                                    },
                                    focusRequester = bootPick,
                                )
                            }
                        }
                    }
                    section(R.string.section_logs, secLogs, onToggle = { secLogs = !secLogs }) {
                        rows {
                            toggle(R.string.label_logging, logOn, R.string.subtitle_logging) { want ->
                                logOn = want
                                AppLog.setEnabled(want)
                                if (!want) scope.launch { onIo { AppLog.clear() } }
                            }
                            action(
                                R.string.label_copy_logs, AppIcons.Copy, busy = copyingLogs,
                                hintText = logStatus.ifEmpty { context.getString(R.string.subtitle_copy_logs) },
                            ) {
                                if (!copyingLogs) {
                                    copyingLogs = true
                                    scope.launch {
                                        logStatus = runCatching {
                                            val text = onIo { AppLog.copyText() }
                                            context.getSystemService(ClipboardManager::class.java)
                                                .setPrimaryClip(ClipData.newPlainText("tvsettings log", text))
                                            context.getString(R.string.log_copied, (text.length + 1023) / 1024)
                                        }.getOrElse { context.getString(R.string.log_copy_failed, it.message ?: "") }
                                        copyingLogs = false
                                    }
                                }
                            }
                            custom("logPanel") { LogPanel(logTail, context.getString(R.string.log_empty)) }
                        }
                        section(R.string.section_diagnostics, secDiag, indented = true, onToggle = { secDiag = !secDiag }) {
                            rows(2) { custom("diagBox") { DiagBox(diagRows) } }
                        }
                    }
                    section(R.string.section_add_remove, secAddRemove, onToggle = { secAddRemove = !secAddRemove }) {
                        section(R.string.section_debloat, secDebloat, indented = true, onToggle = { secDebloat = !secDebloat }) {
                            val canFetch = when (debloatSource) {
                                Debloat.UAD, Debloat.CLEANYOURTV -> true
                                Debloat.CUSTOM -> debloatUrl.isNotBlank()
                                else -> false
                            }
                            rows {
                                note(context.getString(R.string.debloat_disclaimer))
                                note(Debloat.indexUpdatedAt(context).let { at ->
                                    if (at == 0L) context.getString(R.string.debloat_never_fetched)
                                    else context.getString(R.string.debloat_index_updated, java.text.DateFormat.getDateInstance().format(java.util.Date(at)))
                                })
                                custom("debloatList") {
                                    PickRow(
                                        label = context.getString(R.string.label_debloat_list),
                                        options = listOf(
                                            Debloat.NONE to context.getString(R.string.debloat_source_none),
                                            Debloat.UAD to context.getString(R.string.debloat_source_uad),
                                            Debloat.CLEANYOURTV to context.getString(R.string.debloat_source_cleanyourtv),
                                            Debloat.CUSTOM to context.getString(R.string.debloat_source_custom),
                                        ),
                                        selectedId = debloatSource,
                                        enabled = true,
                                        actionDescription = context.getString(R.string.debloat_fetch),
                                        actionEnabled = canFetch,
                                        actionBusy = listBusy,
                                        onSelect = { id ->
                                            debloatSource = id
                                            if (id == Debloat.NONE) {
                                                Debloat.clear(context)
                                                debloatStatus = context.getString(R.string.debloat_cleared)
                                            }
                                        },
                                        onAction = { fetchSelected() },
                                    )
                                }
                                if (debloatSource == Debloat.CLEANYOURTV) custom("yourTv") {
                                    val applied = Debloat.appliedDeviceId(context)
                                    val options = debloatDevices.map { it.id to Debloat.label(it) }.let { opts ->
                                        if (applied != null && opts.none { it.first == applied }) opts + (applied to (Debloat.loadedName(context) ?: applied)) else opts
                                    }
                                    DropdownRow(
                                        label = context.getString(R.string.label_your_tv),
                                        options = options,
                                        selectedId = debloatChoice.ifEmpty { applied ?: "" },
                                        enabled = debloatDevices.isNotEmpty(),
                                        onSelect = { debloatChoice = it },
                                    )
                                }
                                if (debloatSource == Debloat.CUSTOM) field(R.string.debloat_custom_url, debloatUrl, R.string.debloat_custom_subtitle) { url ->
                                    debloatUrl = url
                                    Debloat.setCustomUrl(context, url)
                                }
                                if (debloatStatus.isNotEmpty()) note(debloatStatus)
                                action(R.string.credit_cleanyourtv, AppIcons.ExternalLink, R.string.credit_cleanyourtv_subtitle) {
                                    openUrl(context, "https://github.com/Gathin23/cleanyourtv")
                                }
                                action(R.string.credit_uad, AppIcons.ExternalLink, R.string.credit_uad_subtitle) {
                                    openUrl(context, "https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation")
                                }
                                action(R.string.debloat_reenable_all, AppIcons.Undo, R.string.subtitle_reenable_all, enabled = shizukuReady) {
                                    confirmReenable = true
                                }
                            }
                        }
                        section(R.string.section_download_apk, secDownload, indented = true, onToggle = { secDownload = !secDownload }) {
                            rows {
                                custom("download") {
                                    DownloadRow(
                                        url = apkUrl,
                                        name = dlName.ifEmpty { ApkDownloads.defaultName(apkUrl) },
                                        folder = dlFolder ?: "/sdcard/Download",
                                        progress = dlText,
                                        running = dlRunning,
                                        onUrl = { apkUrl = it },
                                        onName = { dlName = it },
                                        onPickFolder = { pickingFolder = true },
                                        onToggle = {
                                            if (dlRunning) {
                                                ApkDownloads.cancel(context)
                                                lastDownload = -1L
                                                dlProgress = null
                                            } else {
                                                startDownload()
                                            }
                                        },
                                    )
                                }
                                if (pickingFolder) custom("folderPicker") {
                                    FileBrowser(
                                        title = context.getString(R.string.choose_folder_title),
                                        start = "/sdcard",
                                        dirMode = true,
                                        onPick = { dlFolder = it; pickingFolder = false },
                                        onDismiss = { pickingFolder = false },
                                    )
                                }
                            }
                            section(R.string.section_recommended, secRecommended, indented = true, onToggle = { secRecommended = !secRecommended }) {
                                rows(2) {
                                    note(context.getString(R.string.rec_disclaimer))
                                    Recommended.list.forEach { app ->
                                        custom(app.name) { CompactLink(app.name, stringResource(app.description), AppIcons.ExternalLink) { openUrl(context, app.url) } }
                                    }
                                }
                            }
                        }
                        section(R.string.section_install_apk, secInstall, indented = true, onToggle = { secInstall = !secInstall }) {
                            rows {
                                toggle(R.string.label_install_packages, unknownSources, R.string.subtitle_install_packages, enabled = shizukuReady) { want ->
                                    unknownSources = want
                                    change("installing apps") { SystemSettings.setUnknownSources(context, want) }
                                }
                                custom("browseApk") {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            ActionRow(stringResource(R.string.advanced_browse_apk), AppIcons.Folder, busy = installBusy) {
                                                // our browser lists folders through Shizuku; without it the system picker is the way
                                                if (shizukuReady) browsingApk = true else apkPicker.launch(arrayOf("application/vnd.android.package-archive"))
                                            }
                                        }
                                        CompactIconButton(AppIcons.ExternalLink, stringResource(R.string.label_open_folder)) { ApkDownloads.openFolder(context, dlFolder) }
                                    }
                                }
                                if (browsingApk) custom("apkBrowser") {
                                    FileBrowser(
                                        title = context.getString(R.string.choose_apk_title),
                                        start = "/sdcard/Download",
                                        dirMode = false,
                                        onPick = { path ->
                                            browsingApk = false
                                            installUri = Uri.fromFile(java.io.File(path))
                                        },
                                        onDismiss = { browsingApk = false },
                                    )
                                }
                            }
                        }
                    }
                    if (confirmReenable) ConfirmDialog(
                        title = context.getString(R.string.reenable_confirm_title),
                        text = context.getString(R.string.reenable_confirm_text),
                        confirmLabel = context.getString(R.string.reenable_confirm_action),
                        onConfirm = {
                            confirmReenable = false
                            scope.launch {
                                val n = onIo { Debloat.reenableAll(context) }
                                context.toast(context.getString(R.string.reenable_done, n))
                            }
                        },
                        onDismiss = { confirmReenable = false },
                    )
                    installUri?.let { uri ->
                        ConfirmDialog(
                            title = context.getString(R.string.install_apk_title),
                            text = ApkInstaller.displayName(context, uri),
                            confirmLabel = context.getString(R.string.install_apk_confirm),
                            onConfirm = {
                                scope.launch {
                                    installBusy = true
                                    val error = onIo { ApkInstaller.installFromUri(context, uri) }
                                    installBusy = false
                                    AppLog.d("install", uri.lastPathSegment + ": " + (error ?: "started"))
                                    if (error == null) installUri = null else context.toast("Install failed: $error")
                                }
                            },
                            onDismiss = { installUri = null },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun InfoRow(label: String, value: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .focusable() // no focus visuals on purpose: it's not an action, but D-pad scrolling needs focus
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(label, color = Oled.textSecondary, fontSize = 10.sp, lineHeight = 12.sp)
        Text(value, color = Oled.textPrimary, fontSize = 12.sp, lineHeight = 14.sp)
    }
}

// raw values on purpose: shows exactly what is stored
private fun collectDiagnostics(context: Context, state: ShizukuManager.State): List<Pair<String, String>> {
    val resolver = context.contentResolver
    fun secure(key: String, splitOnColon: Boolean = false): String {
        val raw = Settings.Secure.getString(resolver, key)?.takeIf { it.isNotBlank() } ?: return "(none)"
        return if (splitOnColon) raw.replace(":", "\n") else raw
    }

    val shellIdentity = if (state == ShizukuManager.State.READY) {
        Shell.id().output.trim().substringBefore(' ').ifEmpty { "unknown" }
    } else {
        "shell n/a (Shizuku not connected)"
    }
    // user-added entries only
    val idleWhitelisted = if (state == ShizukuManager.State.READY) {
        val packages = AppActionController.idleWhitelistEntries()?.filterValues { systemOnly -> !systemOnly }?.keys
        when {
            packages == null -> "(couldn't read)"
            packages.isEmpty() -> "(none)"
            else -> packages.sorted().joinToString("\n")
        }
    } else {
        "(Shizuku not connected)"
    }
    val device = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    val settingsTarget = context.packageManager.resolveActivity(Intent(Settings.ACTION_SETTINGS), 0)
        ?.activityInfo?.let { "${it.packageName}/${it.name}" } ?: "none"

    return listOf(
        "Device · shell identity" to "$device · $shellIdentity",
        "Settings opens" to settingsTarget,
        "HOME resolves to" to (AppActionController.currentHomeHolder(context.packageManager) ?: "none pinned"),
        "Active keyboard" to secure("default_input_method"),
        "Enabled keyboards" to secure("enabled_input_methods", splitOnColon = true),
        "Accessibility services" to secure("enabled_accessibility_services", splitOnColon = true),
        "Notification listeners" to secure("enabled_notification_listeners", splitOnColon = true),
        "Screensaver" to secure("screensaver_components"),
        "Always-on VPN" to secure("always_on_vpn_app"),
        "Advertising ID" to (SystemSettings.advertisingId(context) ?: "(none)"),
        "Ad ID app copy" to SystemSettings.advertisingDetails(context),
        "Idle whitelisted" to idleWhitelisted,
    )
}

// Collapsible section title with a chevron; OK or a click toggles it
@Composable
fun SectionHeader(
    title: String, open: Boolean, dot: Color? = null, trailing: String? = null,
    tag: (@Composable () -> Unit)? = null, onToggle: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (focused) Oled.rowFocused else Color.Transparent, RoundedCornerShape(8.dp))
            .focusable(interactionSource = interaction)
            .keyDownClick { onToggle() }
            .clickable(interactionSource = interaction, indication = null) { onToggle() }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title, color = Oled.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        // live text (e.g. CPU and RAM), a dot for live state (e.g. the app is running), then the tag, left of the chevron
        trailing?.let {
            Text(it, color = Oled.textSecondary, fontSize = 10.sp)
            Spacer(modifier = Modifier.width(8.dp))
        }
        dot?.let {
            Box(modifier = Modifier.size(7.dp).background(it, CircleShape))
            Spacer(modifier = Modifier.width(8.dp))
        }
        tag?.let {
            it()
            Spacer(modifier = Modifier.width(8.dp))
        }
        Icon(
            imageVector = if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
            contentDescription = if (open) "Collapse" else "Expand",
            tint = Oled.textSecondary,
            modifier = Modifier.size(18.dp),
        )
    }
}

private val TIMEOUT_PRESETS = listOf(
    "30000" to "30 seconds", "60000" to "1 minute", "120000" to "2 minutes", "300000" to "5 minutes",
    "600000" to "10 minutes", "900000" to "15 minutes", "1800000" to "30 minutes", "3600000" to "1 hour",
)


// The label of the screensaver that is selected: its service's label, which is the app's name when it has none of its own
fun currentScreensaver(context: Context): String {
    val raw = Settings.Secure.getString(context.contentResolver, "screensaver_components")?.split(',')?.firstOrNull()?.trim().orEmpty()
    if (raw.isEmpty()) return ""
    val component = ComponentName.unflattenFromString(raw) ?: return raw
    return runCatching { context.packageManager.getServiceInfo(component, 0).loadLabel(context.packageManager).toString() }
        .getOrDefault(component.packageName)
}
