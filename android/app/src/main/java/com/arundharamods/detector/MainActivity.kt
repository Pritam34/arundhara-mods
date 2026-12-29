package com.arundharamods.detector

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.core.view.WindowCompat
import com.arundharamods.detector.checks.BearMood
import com.arundharamods.detector.checks.CheckItem
import com.arundharamods.detector.checks.CheckStatus
import com.arundharamods.detector.checks.DeepScanProgress
import com.arundharamods.detector.checks.DesignStyle
import com.arundharamods.detector.checks.DownloadState
import com.arundharamods.detector.checks.LogStore
import com.arundharamods.detector.checks.LogSummary
import com.arundharamods.detector.checks.PalettePreset
import com.arundharamods.detector.checks.Phase1Checker
import com.arundharamods.detector.checks.Phase2Checker
import com.arundharamods.detector.checks.Phase3Attestation
import com.arundharamods.detector.checks.PhaseResult
import com.arundharamods.detector.checks.PhaseState
import com.arundharamods.detector.checks.PlayIntegrityApi
import com.arundharamods.detector.checks.PlayIntegrityResult
import com.arundharamods.detector.checks.UpdateChecker
import com.arundharamods.detector.checks.UpdateState
import com.arundharamods.detector.ui.AppColors
import com.arundharamods.detector.ui.AppTab
import com.arundharamods.detector.ui.BearDuoPeek
import com.arundharamods.detector.ui.BottomNavDock
import com.arundharamods.detector.ui.CursorSwarmOverlay
import com.arundharamods.detector.ui.bounceVerticalScroll
import com.arundharamods.detector.ui.rememberBounceScrollState
import com.arundharamods.detector.ui.DeviceSpecCard
import com.arundharamods.detector.ui.DiagnosticLogsCard
import com.arundharamods.detector.ui.GlassAmbientBackdrop
import com.arundharamods.detector.ui.PhiTokens
import com.arundharamods.detector.ui.PlayIntegrityTabContent
import com.arundharamods.detector.ui.ScanLoadingOverlay
import com.arundharamods.detector.ui.WelcomeIntroOverlay
import com.arundharamods.detector.ui.appAccentSurface
import com.arundharamods.detector.ui.appCardSurface
import com.arundharamods.detector.ui.onAccent
import com.arundharamods.detector.ui.rememberAppColors
import com.arundharamods.detector.ui.themedSwitchColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ArundharaModsApp()
        }
    }
}

private data class TierSpec(
    val id: Int,
    val tier: String,
    val title: String,
    val subtitle: String
)

private val TIERS = listOf(
    TierSpec(1, "EASY", "Apps & Package Leaks", "Managers, HMA-OSS UID sweep, su paths & ROM packages"),
    TierSpec(2, "MODERATE", "Kernel, Syscalls & Hooks", "Multi-syscall errno, mount chain, smaps, libc & Vector"),
    TierSpec(3, "ADVANCED", "Attestation & Live CRL", "Google Root SPKI, CRL, vbmeta hash & tag 709")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArundharaModsApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("arundhara_prefs", Context.MODE_PRIVATE) }

    val systemDark = isSystemInDarkTheme()
    var design by remember {
        mutableStateOf(
            runCatching { DesignStyle.valueOf(prefs.getString("design_style", DesignStyle.HYPEROS.name).orEmpty()) }
                .getOrDefault(DesignStyle.HYPEROS)
        )
    }
    var palette by remember {
        mutableStateOf(
            runCatching { PalettePreset.valueOf(prefs.getString("palette_preset", PalettePreset.ROSE.name).orEmpty()) }
                .getOrDefault(PalettePreset.ROSE)
        )
    }
    var themeMode by remember {
        mutableStateOf(
            prefs.getString("theme_mode", "system")
                ?.takeIf { it == "system" || it == "dark" || it == "light" }
                ?: "system"
        )
    }
    val dark = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }
    var useWallpaperDynamic by remember { mutableStateOf(prefs.getBoolean("use_wallpaper_dynamic", false)) }
    var showMascot by remember { mutableStateOf(prefs.getBoolean("show_mascot", true)) }
    var showPhiOverlay by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showIntro by remember { mutableStateOf(true) }
    var activeTabName by rememberSaveable { mutableStateOf(AppTab.HOME.name) }
    val activeTab = AppTab.entries.firstOrNull { it.name == activeTabName } ?: AppTab.HOME
    var introPlayId by remember { mutableIntStateOf(0) }
    var outroProgress by remember { mutableFloatStateOf(0f) }
    val wasStopped = remember { BooleanArray(1) }
    val suppressResumeIntro = remember { BooleanArray(1) }

    var serverUrl by remember { mutableStateOf(prefs.getString("server_url", "").orEmpty()) }
    var githubRepo by remember {
        mutableStateOf(prefs.getString("github_repo", UpdateChecker.DEFAULT_REPO).orEmpty().ifBlank { UpdateChecker.DEFAULT_REPO })
    }
    var logServerUrl by remember { mutableStateOf(prefs.getString("log_server_url", "").orEmpty()) }
    var autoUploadLogs by remember { mutableStateOf(prefs.getBoolean("auto_upload_logs", false)) }
    var logCount by remember { mutableIntStateOf(LogStore.count(context)) }
    var prunedCount by remember { mutableIntStateOf(LogStore.prunedCount(context)) }
    var logSummaries by remember { mutableStateOf<List<LogSummary>>(LogStore.listSummaries(context)) }
    var logUploadStatus by remember { mutableStateOf<String?>(null) }
    var logUploadError by remember { mutableStateOf(false) }
    var updateState by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }
    var downloadState by remember { mutableStateOf<DownloadState>(DownloadState.Idle) }
    var downloadCancelled by remember { mutableStateOf(false) }
    var pendingInstallFile by remember { mutableStateOf<java.io.File?>(null) }
    var needInstallPermNote by remember { mutableStateOf(false) }
    var showUpdatePopup by remember { mutableStateOf(false) }

    val installPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val f = pendingInstallFile
        if (f != null && UpdateChecker.canInstallPackages(context)) {
            needInstallPermNote = false
            UpdateChecker.installApk(context, f)
        } else {
            needInstallPermNote = true
        }
    }

    fun triggerInstallOrPerm(file: java.io.File) {
        pendingInstallFile = file
        if (UpdateChecker.canInstallPackages(context)) {
            needInstallPermNote = false
            val res = UpdateChecker.installApk(context, file)
            res.onFailure { err ->
                downloadState = DownloadState.Error(err.message ?: "Could not open installer")
            }
        } else {
            needInstallPermNote = true
            runCatching {
                suppressResumeIntro[0] = true
                val intent = Intent(
                    android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                )
                installPermLauncher.launch(intent)
            }.onFailure {
                suppressResumeIntro[0] = true
                UpdateChecker.openInstallPermissionSettings(context)
            }
        }
    }

    fun startApkDownload(avail: UpdateState.Available) {
        val url = avail.apkUrl
        if (url.isNullOrBlank()) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(avail.url))) }
            return
        }
        if (downloadState is DownloadState.Downloading) return
        downloadCancelled = false
        needInstallPermNote = false
        downloadState = DownloadState.Downloading(0L, avail.apkSizeBytes)
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                UpdateChecker.downloadApk(
                    context = context,
                    apkUrl = url,
                    expectedBytes = avail.apkSizeBytes,
                    isCancelled = { downloadCancelled },
                    onProgress = { read, total ->
                        downloadState = DownloadState.Downloading(read, total)
                    }
                )
            }
            res.onSuccess { file ->
                downloadState = DownloadState.Ready(file)
                triggerInstallOrPerm(file)
            }.onFailure { err ->
                downloadState = if (downloadCancelled) DownloadState.Idle
                else DownloadState.Error(err.message ?: "Download failed")
            }
        }
    }

    fun refreshLogs() {
        logCount = LogStore.count(context)
        prunedCount = LogStore.prunedCount(context)
        logSummaries = LogStore.listSummaries(context)
    }

    fun uploadLatestLog() {
        val target = logServerUrl.trim()
        if (target.isBlank()) {
            logUploadError = true
            logUploadStatus = "Enter an HTTPS log server URL first."
            return
        }
        logUploadError = false
        logUploadStatus = "Uploading latest log…"
        scope.launch {
            val res = withContext(Dispatchers.IO) { LogStore.uploadLatestToServer(context, target) }
            res.onSuccess { msg ->
                logUploadError = false
                logUploadStatus = msg
            }.onFailure { err ->
                logUploadError = true
                logUploadStatus = err.message ?: "Upload failed"
            }
        }
    }

    val saveLogsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val txt = LogStore.exportAllText(context)
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(txt.toByteArray(Charsets.UTF_8))
                        } ?: error("Cannot open destination file")
                    }.isSuccess
                }
                Toast.makeText(
                    context,
                    if (ok) "Saved $logCount active log(s)" else "Failed to save logs",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun shareLogs() {
        val text = LogStore.exportAllText(context)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Arundhara Mods Diagnostic Logs (${android.os.Build.DEVICE})")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            suppressResumeIntro[0] = true
            context.startActivity(Intent.createChooser(send, "Share Active Logs"))
        }
    }

    fun checkUpdates(showDialogOnAvailable: Boolean) {
        if (updateState is UpdateState.Checking) return
        updateState = UpdateState.Checking
        scope.launch {
            val res = withContext(Dispatchers.IO) { UpdateChecker.checkLatest(context, githubRepo) }
            updateState = res
            if (showDialogOnAvailable && res is UpdateState.Available) {
                showUpdatePopup = true
            }
        }
    }

    val states = remember { mutableStateMapOf(1 to PhaseState.IDLE, 2 to PhaseState.IDLE, 3 to PhaseState.IDLE) }
    val results = remember { mutableStateMapOf<Int, PhaseResult>() }
    val expandedCats = remember { mutableStateMapOf(1 to false, 2 to false, 3 to false) }
    var isScanningAll by remember { mutableStateOf(false) }
    var isDeepScanning by remember { mutableStateOf(false) }
    var scanOverlayVisible by remember { mutableStateOf(false) }
    var deepProgress by remember { mutableStateOf(DeepScanProgress()) }
    var lastDeepSummary by remember { mutableStateOf<String?>(null) }
    var activeScanLabel by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableIntStateOf(0) } // 0 = All, 1 = Easy, 2 = Moderate, 3 = Advanced
    var customPhoto by remember { mutableStateOf<Bitmap?>(null) }
    var swarmTrigger by remember { mutableIntStateOf(0) }
    var swarmActive by remember { mutableStateOf(false) }
    var swarmModeLabel by remember { mutableStateOf("PLAY INTEGRITY") }
    var swarmStep by remember { mutableIntStateOf(99) }
    var swarmTypingFrac by remember { mutableFloatStateOf(1f) }
    val swarmTargetRects = remember { mutableStateMapOf<String, Rect>() }
    var isCheckingIntegrity by remember { mutableStateOf(false) }
    // Keep Online Play Integrity backend wired in code; default to Offline until Play Console release.
    var isPlayOfflineMode by remember { mutableStateOf(true) }
    var playCloudProject by remember {
        mutableStateOf(prefs.getString("play_cloud_project", "").orEmpty().ifBlank { BuildConfig.PLAY_CLOUD_PROJECT })
    }
    var playVerifyUrl by remember {
        mutableStateOf(prefs.getString("play_verify_url", "").orEmpty().ifBlank { BuildConfig.PLAY_VERIFY_URL })
    }
    var playIntegrityResult by remember {
        mutableStateOf(
            if (isPlayOfflineMode) PlayIntegrityApi.offlineReadyStatus(context)
            else PlayIntegrityApi.initialStatus(context, playCloudProject, playVerifyUrl)
        )
    }

    fun runAllChecks(deep: Boolean = true) {
        if (isScanningAll) return
        isScanningAll = true
        isDeepScanning = deep
        if (deep) {
            deepProgress = DeepScanProgress(0.02f, 0, "Stage 1/6 · Full Package Audit", "Preparing full device scan…")
            lastDeepSummary = null
            // Enter the Hex Inspector in the same frame the scan begins, so the
            // dashboard never flashes a half-scanned state before the transition.
            scanOverlayVisible = true
        }
        val tScanStart = android.os.SystemClock.elapsedRealtime()
        results.clear()
        states[1] = PhaseState.IDLE
        states[2] = PhaseState.IDLE
        states[3] = PhaseState.IDLE
        expandedCats[1] = false
        expandedCats[2] = false
        expandedCats[3] = false

        val reportProgress: (DeepScanProgress) -> Unit = { p ->
            scope.launch(Dispatchers.Main.immediate) {
                // Drop late background progress emitted after the scan already
                // landed on its real 100% completion state.
                if (isScanningAll && isDeepScanning) {
                    deepProgress = p
                }
            }
        }

        scope.launch {
            // Tier 1: EASY
            activeScanLabel = if (deep) "Deep Easy · Pkgs, Libs & 10k UIDs" else "Easy · Apps & HMA-OSS"
            states[1] = PhaseState.SCANNING
            val r1 = withContext(Dispatchers.IO) {
                if (!deep) delay(180)
                Phase1Checker.run(context, deep = deep, onProgress = if (deep) reportProgress else null)
            }
            results[1] = r1
            states[1] = PhaseState.DONE
            if (!r1.clean || deep) expandedCats[1] = true

            // Tier 2: MODERATE
            activeScanLabel = if (deep) "Deep Moderate · Props, smaps & 12×200" else "Moderate · Kernel & Runtime"
            states[2] = PhaseState.SCANNING
            val r2 = withContext(Dispatchers.IO) {
                if (!deep) delay(180)
                Phase2Checker.run(context, deep = deep, onProgress = if (deep) reportProgress else null)
            }
            results[2] = r2
            states[2] = PhaseState.DONE
            if (!r2.clean || deep) expandedCats[2] = true

            // Tier 3: ADVANCED
            activeScanLabel = if (deep) "Deep Advanced · 3× EC, RSA & StrongBox" else "Advanced · KeyStore & CRL"
            states[3] = PhaseState.SCANNING
            val r3 = withContext(Dispatchers.IO) {
                if (!deep) delay(180)
                Phase3Attestation.run(context, serverUrl, deep = deep, onProgress = if (deep) reportProgress else null)
            }
            results[3] = r3
            states[3] = PhaseState.DONE
            if (!r3.clean || deep) expandedCats[3] = true

            if (r1.clean && r2.clean && r3.clean && !deep) {
                expandedCats[1] = true
            }

            if (deep) {
                val secs = (android.os.SystemClock.elapsedRealtime() - tScanStart) / 1000.0
                lastDeepSummary = "Full deep scan completed in ${"%.1f".format(secs)}s"
                deepProgress = DeepScanProgress(1f, 6, "Complete", lastDeepSummary.orEmpty())
            }

            isScanningAll = false
            isDeepScanning = false
            activeScanLabel = ""

            val snapshot = results.toMap()
            withContext(Dispatchers.IO) {
                LogStore.recordScan(context, if (deep) 4 else 3, snapshot)
            }
            refreshLogs()
            if (autoUploadLogs && logServerUrl.isNotBlank()) {
                uploadLatestLog()
            }
        }
    }

    fun runPlayIntegrityCheck() {
        if (isCheckingIntegrity || isScanningAll) return
        isCheckingIntegrity = true

        scope.launch {
            val res = withContext(Dispatchers.IO) {
                if (isPlayOfflineMode) {
                    PlayIntegrityApi.checkOffline(context)
                } else {
                    PlayIntegrityApi.check(context, playCloudProject, playVerifyUrl)
                }
            }
            playIntegrityResult = res
            isCheckingIntegrity = false
            delay(120)
            if (activeTab == AppTab.INTEGRITY) {
                swarmStep = 1
                swarmTypingFrac = 0f
                swarmModeLabel = "PLAY INTEGRITY"
                swarmTrigger++
                swarmActive = true
            }
        }
    }

    val scanOverlayActive = isScanningAll && isDeepScanning && !showIntro
    LaunchedEffect(scanOverlayActive) {
        if (scanOverlayActive) {
            scanOverlayVisible = true
        } else if (scanOverlayVisible) {
            // Home uses its own Hex Inspector only; no CursorSwarm on Home.
            delay(520)
            scanOverlayVisible = false
        }
    }

    LaunchedEffect(Unit) {
        checkUpdates(showDialogOnAvailable = true)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    wasStopped[0] = true
                }
                Lifecycle.Event.ON_START -> {
                    if (wasStopped[0]) {
                        wasStopped[0] = false
                        if (suppressResumeIntro[0]) {
                            suppressResumeIntro[0] = false
                        } else {
                            outroProgress = 0f
                            introPlayId++
                            showIntro = true
                        }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val colors = rememberAppColors(design, palette, dark, useWallpaperDynamic)
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            val raw = BitmapFactory.decodeStream(stream)
                            if (raw != null && (raw.width > 720 || raw.height > 720)) {
                                val scale = 720f / maxOf(raw.width, raw.height)
                                Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt(), (raw.height * scale).toInt(), true)
                            } else raw
                        }
                    }.getOrNull()
                }
                if (bmp != null) customPhoto = bmp
            }
        }
    }

    val completedList = listOfNotNull(results[1], results[2], results[3])
    val allDone = completedList.size == 3 && !isScanningAll
    val overallScore = if (completedList.isNotEmpty()) completedList.minOf { it.score } else 0
    val anyError = completedList.any { r -> r.items.any { it.status == CheckStatus.ERROR } }
    val allClean = allDone && completedList.all { it.clean } && !anyError
    val mood = when {
        isScanningAll -> BearMood.SCAN
        completedList.isEmpty() -> BearMood.IDLE
        allClean -> BearMood.OK
        anyError || overallScore < 55 -> BearMood.ERR
        else -> BearMood.WARN
    }

    val homeScrollState = rememberBounceScrollState()
    val integrityScrollState = rememberBounceScrollState()
    var dockVisible by remember { mutableStateOf(true) }
    val activeScrollState = if (activeTab == AppTab.HOME) homeScrollState else integrityScrollState
    LaunchedEffect(activeTab, activeScrollState) {
        // Each tab has its own scroll state; reset the dock to visible when
        // switching tabs, then track the active tab's scroll direction.
        dockVisible = true
        var lastOffset = activeScrollState.scrollOffset
        snapshotFlow { activeScrollState.scrollOffset }.collect { offset ->
            val delta = offset - lastOffset
            when {
                // At the top, or the moment the user scrolls up: show dock instantly.
                offset <= 0f || delta < 0f -> dockVisible = true
                // Scrolling down: auto-hide dock.
                delta > 0f -> dockVisible = false
            }
            lastOffset = offset
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
    ) {
        GlassAmbientBackdrop(colors = colors)

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val sc = if (showIntro) 0.95f + 0.05f * outroProgress else 1f
                    scaleX = sc
                    scaleY = sc
                }
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            val isTablet = maxWidth >= 680.dp
            val viewportH = with(LocalDensity.current) { maxHeight.toPx() }.coerceAtLeast(1f)
            val pagerState = rememberPagerState(
                initialPage = activeTab.ordinal,
                pageCount = { AppTab.entries.size }
            )
            LaunchedEffect(pagerState.currentPage) {
                val target = AppTab.entries.getOrElse(pagerState.currentPage) { AppTab.HOME }
                if (target != activeTab) {
                    swarmActive = false
                    swarmStep = 99
                    swarmTypingFrac = 1f
                    activeTabName = target.name
                }
                dockVisible = true
            }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { pageIdx ->
                val currentTab = AppTab.entries[pageIdx]
                val pageOffset = ((pagerState.currentPage - pageIdx) + pagerState.currentPageOffsetFraction)
                val absOff = kotlin.math.abs(pageOffset).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            // iOS push depth: incoming/outgoing page scales subtly & fades smoothly
                            val sc = 1f - 0.04f * absOff
                            scaleX = sc
                            scaleY = sc
                            alpha = 1f - 0.18f * absOff
                        }
                ) {
                when (currentTab) {
                AppTab.HOME -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .bounceVerticalScroll(homeScrollState)
                            .padding(horizontal = PhiTokens.s4, vertical = PhiTokens.s3),
                        verticalArrangement = Arrangement.spacedBy(PhiTokens.s3)
                    ) {
                        AppTopBar(colors = colors, onOpenSettings = { showSettings = true })

                        // Compact Device Header Strip
                        DeviceSpecCard(
                            colors = colors,
                            githubRepo = githubRepo,
                            customBitmap = customPhoto,
                            onPickPhoto = {
                                suppressResumeIntro[0] = true
                                photoPicker.launch("image/*")
                            }
                        )

                        val summaryBlock: @Composable () -> Unit = {
                            OverallSummaryCard(
                                score = overallScore,
                                isScanning = isScanningAll,
                                isIdle = completedList.isEmpty() && !isScanningAll,
                                isDeepScanning = isDeepScanning,
                                deepProgress = deepProgress,
                                lastDeepSummary = lastDeepSummary,
                                activeScanLabel = activeScanLabel,
                                completedCount = completedList.size,
                                mood = mood,
                                showMascot = showMascot,
                                colors = colors,
                                onRescan = { runAllChecks(deep = true) }
                            )
                        }

                        val categoriesBlock: @Composable () -> Unit = {
                            Column(verticalArrangement = Arrangement.spacedBy(PhiTokens.s3)) {
                                var findingsTopPx by remember { mutableFloatStateOf(0f) }
                                var findingsBotPx by remember { mutableFloatStateOf(viewportH) }
                                val fEnter = (1f - ((findingsTopPx - viewportH * 0.58f) / (viewportH * 0.42f)).coerceIn(0f, 1f))
                                val fExit = ((findingsBotPx - viewportH * 0.06f) / (viewportH * 0.20f)).coerceIn(0f, 1f)
                                FlaggedFindingsCard(
                                    results = results,
                                    visible = !isScanningAll,
                                    colors = colors,
                                    modifier = Modifier
                                        .onGloballyPositioned {
                                            val b = it.boundsInRoot()
                                            findingsTopPx = b.top
                                            findingsBotPx = b.bottom
                                        }
                                        .graphicsLayer {
                                            val focus = kotlin.math.min(fEnter, fExit)
                                            val sc = 0.86f + 0.14f * focus
                                            scaleX = sc
                                            scaleY = sc
                                            cameraDistance = 14f * density
                                            rotationX = (1f - fEnter) * -9f + (1f - fExit) * 7f
                                            translationY = (1f - fEnter) * 42f - (1f - fExit) * 18f
                                            alpha = 0.78f + 0.22f * focus
                                        }
                                )
                                // Difficulty filter / progress pills (All · Easy · Moderate · Advanced)
                                CategoryFilterBar(
                                    selected = selectedFilter,
                                    states = states,
                                    results = results,
                                    colors = colors,
                                    onSelect = { selectedFilter = it }
                                )

                                val visibleTiers = if (selectedFilter == 0) TIERS else TIERS.filter { it.id == selectedFilter }
                                visibleTiers.forEach { spec ->
                                    val st = states[spec.id] ?: PhaseState.IDLE
                                    val res = results[spec.id]
                                    val isOpen = if (selectedFilter == spec.id) true else (expandedCats[spec.id] == true)
                                    var cardTopPx by remember { mutableFloatStateOf(0f) }
                                    var cardBotPx by remember { mutableFloatStateOf(viewportH) }
                                    val enterFrac = (1f - ((cardTopPx - viewportH * 0.60f) / (viewportH * 0.40f)).coerceIn(0f, 1f))
                                    val exitFrac = ((cardBotPx - viewportH * 0.06f) / (viewportH * 0.20f)).coerceIn(0f, 1f)
                                    CategoryCard(
                                        spec = spec,
                                        state = st,
                                        result = res,
                                        expanded = isOpen,
                                        colors = colors,
                                        modifier = Modifier
                                            .onGloballyPositioned {
                                                val b = it.boundsInRoot()
                                                cardTopPx = b.top
                                                cardBotPx = b.bottom
                                            }
                                            .graphicsLayer {
                                                val focus = kotlin.math.min(enterFrac, exitFrac)
                                                val sc = 0.84f + 0.16f * focus
                                                scaleX = sc
                                                scaleY = sc
                                                cameraDistance = 14f * density
                                                rotationX = (1f - enterFrac) * -10f + (1f - exitFrac) * 8f
                                                translationY = (1f - enterFrac) * 48f - (1f - exitFrac) * 20f
                                                alpha = 0.78f + 0.22f * focus
                                            },
                                        onToggle = {
                                            if (selectedFilter == 0 && res != null) {
                                                expandedCats[spec.id] = !(expandedCats[spec.id] == true)
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        if (isTablet) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(PhiTokens.s4),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(Modifier.weight(0.95f)) { summaryBlock() }
                                Box(Modifier.weight(1.25f)) { categoriesBlock() }
                            }
                        } else {
                            summaryBlock()
                            categoriesBlock()
                        }

                        // Clearance so the last cards can scroll above the floating dock.
                        Spacer(Modifier.height(92.dp))
                    }
                }
                AppTab.INTEGRITY -> {
                    PlayIntegrityTabContent(
                        result = playIntegrityResult,
                        isScanning = isCheckingIntegrity,
                        isOfflineMode = isPlayOfflineMode,
                        onOfflineModeChange = { offline ->
                            if (isPlayOfflineMode != offline) {
                                isPlayOfflineMode = offline
                                playIntegrityResult = if (offline) {
                                    PlayIntegrityApi.offlineReadyStatus(context)
                                } else {
                                    PlayIntegrityApi.initialStatus(context, playCloudProject, playVerifyUrl)
                                }
                            }
                        },
                        swarmStep = swarmStep,
                        typingFraction = swarmTypingFrac,
                        onTargetBounds = { key, rect -> swarmTargetRects[key] = rect },
                        cloudProject = playCloudProject,
                        verifyUrl = playVerifyUrl,
                        onCloudProjectChange = {
                            playCloudProject = it
                            prefs.edit().putString("play_cloud_project", it).apply()
                        },
                        onVerifyUrlChange = {
                            playVerifyUrl = it
                            prefs.edit().putString("play_verify_url", it).apply()
                        },
                        colors = colors,
                        onCheckIntegrity = { runPlayIntegrityCheck() },
                        modifier = Modifier
                            .fillMaxSize()
                            .bounceVerticalScroll(integrityScrollState)
                            .padding(horizontal = PhiTokens.s4, vertical = PhiTokens.s3),
                        header = { AppTopBar(colors = colors, onOpenSettings = { showSettings = true }) }
                    )
                }
                }
                }
            }

            if (!showIntro) {
                BottomNavDock(
                    selectedTab = activeTab,
                    onSelect = { tab ->
                        if (tab != activeTab) {
                            swarmActive = false
                            swarmStep = 99
                            swarmTypingFrac = 1f
                        }
                        dockVisible = true
                        scope.launch {
                            pagerState.animateScrollToPage(
                                page = tab.ordinal,
                                animationSpec = tween(durationMillis = 240)
                            )
                        }
                    },
                    visible = dockVisible,
                    colors = colors,
                    pagerFraction = (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f),
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }

        if (showPhiOverlay) {
            PhiGridOverlay(colors = colors)
        }

        if (showSettings) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showSettings = false },
                sheetState = sheetState,
                containerColor = colors.surfaceSolid,
                dragHandle = { BottomSheetDefaults.DragHandle(color = colors.border) }
            ) {
                val fieldColors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = colors.text,
                    unfocusedTextColor = colors.text,
                    focusedLabelColor = colors.seed,
                    unfocusedLabelColor = colors.muted,
                    focusedBorderColor = colors.seed,
                    unfocusedBorderColor = colors.border,
                    cursorColor = colors.seed
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .bounceVerticalScroll(rememberBounceScrollState())
                        .padding(horizontal = PhiTokens.s4, vertical = PhiTokens.s2)
                        .navigationBarsPadding(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("Settings", color = colors.text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)

                    SettingsGroup(title = "APPEARANCE", colors = colors) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (colors.isGlass) colors.surfaceSoft else colors.bg)
                                .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            DesignStyle.entries.forEach { d ->
                                val selected = design == d
                                val segShape = RoundedCornerShape(if (colors.isGlass) 12.dp else 8.dp)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .then(
                                            if (selected) Modifier.appAccentSurface(colors, segShape)
                                            else Modifier.clip(segShape)
                                        )
                                        .clickable {
                                            design = d
                                            val edit = prefs.edit().putString("design_style", d.name)
                                            // Material You means wallpaper-derived dynamic colors:
                                            // automatically enable them when this style is selected.
                                            if (d == DesignStyle.MATERIAL && android.os.Build.VERSION.SDK_INT >= 31) {
                                                useWallpaperDynamic = true
                                                edit.putBoolean("use_wallpaper_dynamic", true)
                                            }
                                            edit.apply()
                                        }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = d.label,
                                        color = if (selected) onAccent(colors.seed) else colors.muted,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            PalettePreset.entries.forEach { p ->
                                val active = palette == p && !useWallpaperDynamic
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(Color(p.c1))
                                        .border(
                                            width = if (active) 2.dp else 1.dp,
                                            color = if (active) colors.text else colors.border,
                                            shape = CircleShape
                                        )
                                        .clickable {
                                            palette = p
                                            useWallpaperDynamic = false
                                            prefs.edit()
                                                .putString("palette_preset", p.name)
                                                .putBoolean("use_wallpaper_dynamic", false)
                                                .apply()
                                        }
                                )
                            }
                            if (design == DesignStyle.MATERIAL && android.os.Build.VERSION.SDK_INT >= 31) {
                                SmallToggleChip(
                                    label = "Wallpaper",
                                    selected = useWallpaperDynamic,
                                    colors = colors,
                                    onClick = {
                                        val next = !useWallpaperDynamic
                                        useWallpaperDynamic = next
                                        prefs.edit().putBoolean("use_wallpaper_dynamic", next).apply()
                                    }
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Appearance",
                                color = colors.muted,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surfaceSoft)
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                listOf("system" to "System", "dark" to "Dark", "light" to "Light").forEach { (mode, label) ->
                                    val selected = themeMode == mode
                                    val segShape = RoundedCornerShape(if (colors.isGlass) 12.dp else 8.dp)
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .then(
                                                if (selected) Modifier.appAccentSurface(colors, segShape)
                                                else Modifier.clip(segShape)
                                            )
                                            .clickable {
                                                themeMode = mode
                                                prefs.edit().putString("theme_mode", mode).apply()
                                            }
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            color = if (selected) onAccent(colors.seed) else colors.muted,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                        SettingSwitchRow("Mascot Reactions", showMascot, colors) {
                            showMascot = it
                            prefs.edit().putBoolean("show_mascot", it).apply()
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surfaceSoft)
                                    .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                                    .clickable {
                                        suppressResumeIntro[0] = true
                                        photoPicker.launch("image/*")
                                    }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Custom Device Photo", color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                            if (customPhoto != null) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.surfaceSoft)
                                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                                        .clickable { customPhoto = null }
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Reset", color = colors.muted, fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    SettingsGroup(
                        title = "GITHUB UPDATES",
                        trailing = "v${UpdateChecker.currentVersion(context)}",
                        colors = colors
                    ) {
                        OutlinedTextField(
                            value = githubRepo,
                            onValueChange = {
                                githubRepo = it
                                prefs.edit().putString("github_repo", it).apply()
                            },
                            label = { Text("owner/repo") },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                        val statusText = when (val u = updateState) {
                            UpdateState.Idle -> "Checks GitHub Releases on launch."
                            UpdateState.Checking -> "Checking GitHub Releases…"
                            is UpdateState.UpToDate -> "You are up to date (v${u.current})."
                            is UpdateState.Available -> "Update available: ${u.tag} — ${u.title}"
                            is UpdateState.NotFound -> "No public release at ${u.repo}."
                            is UpdateState.Error -> "Could not check: ${u.message}"
                        }
                        val statusCol = when (updateState) {
                            is UpdateState.Available, is UpdateState.UpToDate -> colors.pass
                            is UpdateState.Error -> colors.warn
                            else -> colors.muted
                        }
                        Text(statusText, color = statusCol, fontSize = 11.5.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .appAccentSurface(colors, if (colors.isGlass) CircleShape else RoundedCornerShape(10.dp))
                                    .clickable { checkUpdates(showDialogOnAvailable = true) }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Check Updates", color = onAccent(colors.seed), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surfaceSoft)
                                    .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                                    .clickable {
                                        suppressResumeIntro[0] = true
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.repoWebUrl(githubRepo))))
                                        }
                                    }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Open GitHub", color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }

                    SettingsGroup(title = "ABOUT", colors = colors) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(Color(0xFF1A0A10))
                                    .border(1.dp, colors.border, RoundedCornerShape(11.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_launcher_foreground),
                                    contentDescription = "Arundhara Mods Logo",
                                    modifier = Modifier.fillMaxSize().scale(1.42f)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Arundhara Mods", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text("By ArundharaMods (@Pritam34)", color = colors.muted, fontSize = 11.5.sp)
                            }
                            Text(
                                "v${UpdateChecker.currentVersion(context)}",
                                color = colors.muted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        AboutLinkRow(
                            label = "GitHub",
                            value = UpdateChecker.repoWebUrl(githubRepo).removePrefix("https://"),
                            colors = colors
                        ) {
                            suppressResumeIntro[0] = true
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.repoWebUrl(githubRepo))))
                            }
                        }

                        AboutLinkRow(
                            label = "Telegram · @arundhara",
                            value = "t.me/arundhara →",
                            colors = colors
                        ) {
                            suppressResumeIntro[0] = true
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/arundhara")))
                            }
                        }

                        AboutLinkRow(
                            label = "Donate · UPI",
                            value = "arundhara@upi →",
                            colors = colors
                        ) {
                            val upiId = "arundhara@upi"
                            val upiUri = Uri.parse("upi://pay?pa=$upiId&pn=Arundhara%20Mods&tn=Support%20Arundhara%20Mods&cu=INR")
                            suppressResumeIntro[0] = true
                            val launched = runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, upiUri))
                            }.isSuccess
                            if (!launched) {
                                suppressResumeIntro[0] = false
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("UPI ID", upiId))
                                Toast.makeText(context, "Copied UPI ID: $upiId", Toast.LENGTH_SHORT).show()
                            }
                        }

                        AboutLinkRow(
                            label = "Copy UPI ID",
                            value = "Copy",
                            colors = colors
                        ) {
                            val upiId = "arundhara@upi"
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("UPI ID", upiId))
                            Toast.makeText(context, "Copied: $upiId", Toast.LENGTH_SHORT).show()
                        }

                        AboutLinkRow(
                            label = "Submit This Device",
                            value = "GitHub Issue →",
                            colors = colors
                        ) {
                            val code = android.os.Build.DEVICE.orEmpty()
                            val model = android.os.Build.MODEL.orEmpty()
                            val brand = android.os.Build.BRAND.orEmpty()
                            val os = android.os.Build.VERSION.RELEASE.orEmpty()
                            val patch = android.os.Build.VERSION.SECURITY_PATCH.orEmpty()
                            val title = Uri.encode("Add device: $brand $model ($code)")
                            val body = Uri.encode(
                                "### Device Submission\n" +
                                    "- **Codename:** `$code`\n" +
                                    "- **Brand / Model:** `$brand` / `$model`\n" +
                                    "- **Hardware:** `${android.os.Build.HARDWARE}`\n" +
                                    "- **Android / Patch:** `Android $os` / `$patch`\n\n" +
                                    "Attach an official or CC-licensed `<codename>.png` photo if available."
                            )
                            val url = "${UpdateChecker.repoWebUrl(githubRepo)}/issues/new?title=$title&body=$body"
                            suppressResumeIntro[0] = true
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }
                        }
                    }

                    DiagnosticLogsCard(
                        colors = colors,
                        fieldColors = fieldColors,
                        logCount = logCount,
                        prunedCount = prunedCount,
                        summaries = logSummaries,
                        fullLogTextProvider = { LogStore.exportAllText(context) },
                        logServerUrl = logServerUrl,
                        autoUploadLogs = autoUploadLogs,
                        uploadStatus = logUploadStatus,
                        uploadError = logUploadError,
                        onLogServerUrlChange = {
                            logServerUrl = it
                            prefs.edit().putString("log_server_url", it).apply()
                        },
                        onAutoUploadChange = {
                            autoUploadLogs = it
                            prefs.edit().putBoolean("auto_upload_logs", it).apply()
                        },
                        onSaveTxt = {
                            suppressResumeIntro[0] = true
                            saveLogsLauncher.launch(LogStore.suggestedFileName())
                        },
                        onShare = { shareLogs() },
                        onUploadLatest = { uploadLatestLog() },
                        onClear = {
                            LogStore.clear(context)
                            refreshLogs()
                            logUploadError = false
                            logUploadStatus = "Local queue cleared."
                        }
                    )

                    Spacer(Modifier.height(PhiTokens.s3))
                }
            }
        }

        val available = updateState as? UpdateState.Available
        if (!showIntro && showUpdatePopup && available != null) {
            val dl = downloadState
            val isDownloading = dl is DownloadState.Downloading
            val isReady = dl is DownloadState.Ready
            val dlErr = (dl as? DownloadState.Error)?.message

            AlertDialog(
                onDismissRequest = {
                    if (!isDownloading) showUpdatePopup = false
                },
                containerColor = colors.surfaceSolid,
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Update Available · ${available.tag}",
                            color = colors.text,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (available.apkSizeBytes > 0L) {
                            Text(
                                text = "${available.apkName ?: "ArundharaMods.apk"} · ${UpdateChecker.formatBytes(available.apkSizeBytes)}",
                                color = colors.muted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = available.notes,
                            color = colors.muted,
                            fontSize = 12.5.sp,
                            lineHeight = 17.5.sp,
                            modifier = Modifier.bounceVerticalScroll(rememberBounceScrollState()).weight(1f, fill = false)
                        )

                        if (isDownloading) {
                            val d = dl as DownloadState.Downloading
                            val frac = if (d.totalBytes > 0L) (d.bytesRead.toFloat() / d.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                            val pct = (frac * 100f).toInt()
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(7.dp)
                                        .clip(CircleShape)
                                        .background(colors.surfaceSoft)
                                        .border(1.dp, colors.border, CircleShape)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(if (frac < 0.02f) 0.02f else frac)
                                            .height(7.dp)
                                            .clip(CircleShape)
                                            .background(colors.seed)
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${UpdateChecker.formatBytes(d.bytesRead)} / ${UpdateChecker.formatBytes(d.totalBytes)}",
                                        color = colors.muted,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Text(
                                        text = "$pct%",
                                        color = colors.seed,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        } else if (isReady) {
                            Text(
                                text = if (needInstallPermNote) {
                                    "Allow \"Install unknown apps\" for Arundhara Mods, then tap Install Now."
                                } else {
                                    "Download complete & verified. Tap Install Now if the installer didn't open."
                                },
                                color = if (needInstallPermNote) colors.warn else colors.pass,
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        } else if (!dlErr.isNullOrBlank()) {
                            Text(
                                text = dlErr,
                                color = colors.err,
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                },
                confirmButton = {
                    when {
                        isDownloading -> {
                            TextButton(onClick = { downloadCancelled = true }) {
                                Text("Cancel", color = colors.err, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        isReady -> {
                            val readyFile = (dl as DownloadState.Ready).apkFile
                            TextButton(onClick = { triggerInstallOrPerm(readyFile) }) {
                                Text("Install Now", color = colors.seed, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        else -> {
                            TextButton(onClick = { startApkDownload(available) }) {
                                Text(
                                    if (!available.apkUrl.isNullOrBlank()) "Download & Install" else "View Release",
                                    color = colors.seed,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                },
                dismissButton = {
                    if (!isDownloading) {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (!available.apkUrl.isNullOrBlank()) {
                                TextButton(onClick = {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(available.url))) }
                                }) {
                                    Text("Web", color = colors.muted)
                                }
                            }
                            TextButton(onClick = {
                                showUpdatePopup = false
                                if (dl is DownloadState.Error) downloadState = DownloadState.Idle
                            }) {
                                Text("Later", color = colors.muted)
                            }
                        }
                    }
                }
            )
        }

        if (showIntro) {
            WelcomeIntroOverlay(
                colors = colors,
                scanFinishedClean = allDone && allClean,
                scanFinishedFlagged = allDone && !allClean,
                scanPending = completedList.isEmpty() && !isScanningAll,
                onOutroProgress = { outroProgress = it },
                onFinished = {
                    outroProgress = 1f
                    showIntro = false
                },
                replayKey = introPlayId
            )
        }

        if (activeTab == AppTab.INTEGRITY && swarmActive) {
            CursorSwarmOverlay(
                playTrigger = swarmTrigger,
                modeLabel = swarmModeLabel,
                targetRects = swarmTargetRects,
                colors = colors,
                onStepChange = { swarmStep = it },
                onTypingFraction = { swarmTypingFrac = it },
                onFinished = { swarmActive = false }
            )
        }

        ScanLoadingOverlay(
            visible = scanOverlayVisible,
            colors = colors,
            progress = deepProgress
        )
    }
}

@Composable
private fun AppTopBar(colors: AppColors, onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Arundhara",
                color = colors.text,
                fontSize = 21.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp
            )
            Text(
                text = "MODS",
                color = colors.seed,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.1.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(colors.seed.copy(alpha = 0.14f))
                    .border(1.dp, colors.seed.copy(alpha = 0.35f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        Box(
            modifier = Modifier
                .size(36.dp)
                .appCardSurface(colors = colors, shape = RoundedCornerShape(10.dp))
                .clickable { onOpenSettings() },
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_settings),
                contentDescription = "Settings",
                colorFilter = ColorFilter.tint(colors.muted),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun OverallSummaryCard(
    score: Int,
    isScanning: Boolean,
    isIdle: Boolean,
    isDeepScanning: Boolean,
    deepProgress: DeepScanProgress,
    lastDeepSummary: String?,
    activeScanLabel: String,
    completedCount: Int,
    mood: BearMood,
    showMascot: Boolean,
    colors: AppColors,
    onRescan: () -> Unit
) {
    val accentCol = when (mood) {
        BearMood.OK -> colors.pass
        BearMood.WARN -> colors.warn
        BearMood.ERR -> colors.err
        else -> colors.seed
    }

    val spinInf = rememberInfiniteTransition(label = "autoSpin")
    val spinAngle by spinInf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
        label = "spin"
    )
    val animScore by animateFloatAsState(
        targetValue = if (!isScanning) score.toFloat() else 0f,
        animationSpec = tween(650),
        label = "overallScore"
    )
    val stageShort = listOf("PKGS", "UIDS", "PROPS", "SMAPS", "SYSCALL", "TEE")
        .getOrElse(deepProgress.stageIndex) { "SCAN" }
    val animDeepFrac by animateFloatAsState(
        targetValue = deepProgress.fraction.coerceIn(0.02f, 1f),
        animationSpec = tween(260),
        label = "deepFrac"
    )

    val title = when {
        isDeepScanning -> deepProgress.stageLabel.ifBlank { "Running Full Device Scan…" }
        isScanning -> "Scanning this device…"
        isIdle -> "Ready to test this device"
        mood == BearMood.OK -> "Environment looks clean"
        mood == BearMood.WARN -> "Review recommended"
        else -> "Modifications detected"
    }
    val sub = when {
        isDeepScanning -> deepProgress.detail.ifBlank { "Inspecting packages, UIDs, props, libs & TEE…" }
        isScanning -> if (activeScanLabel.isNotBlank()) "Running $activeScanLabel ($completedCount/3 complete)" else "Starting Easy → Moderate → Advanced checks"
        isIdle -> "Tap “Run the Test” to start the full 6-stage deep scan: packages, UIDs, properties, libraries, syscalls & TEE attestation."
        mood == BearMood.OK -> lastDeepSummary?.let { "$it · All 3 tiers passed cleanly." }
            ?: "All 3 difficulty tiers (Easy, Moderate, Advanced) passed cleanly."
        mood == BearMood.WARN -> lastDeepSummary?.let { "$it · Expand flagged groups below." }
            ?: "Warnings detected across difficulty tiers — expand flagged groups below."
        else -> lastDeepSummary?.let { "$it · Anomalies detected below." }
            ?: "One or more root, hook, mount, or attestation anomalies were detected."
    }

    val shape = RoundedCornerShape(colors.cardRadiusDp.dp)
    Box(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = if (showMascot) 30.dp else 0.dp)
                .appCardSurface(colors = colors, shape = shape)
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier.size(116.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeW = 5.dp.toPx()
                    val pad = strokeW / 2f + 2.dp.toPx()
                    val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
                    drawArc(
                        color = colors.border,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(pad, pad),
                        size = arcSize,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                    if (isDeepScanning) {
                        drawArc(
                            color = colors.seed,
                            startAngle = -90f,
                            sweepAngle = animDeepFrac * 360f,
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round)
                        )
                    } else if (isScanning) {
                        drawArc(
                            color = colors.seed,
                            startAngle = spinAngle - 90f,
                            sweepAngle = 96f,
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round)
                        )
                    } else if (!isIdle) {
                        drawArc(
                            color = accentCol,
                            startAngle = -90f,
                            sweepAngle = (animScore / 100f) * 360f,
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round)
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (isIdle) {
                        Text(
                            text = "—",
                            color = colors.muted,
                            fontSize = 30.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "READY",
                            color = colors.seed,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.sp
                        )
                    } else if (isDeepScanning) {
                        Text(
                            text = stageShort,
                            color = colors.text,
                            fontSize = 18.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        Text(
                            text = "STAGE ${(deepProgress.stageIndex + 1).coerceIn(1, 6)}/6",
                            color = colors.seed,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.9.sp
                        )
                    } else if (isScanning) {
                        Text(
                            text = "$completedCount/3",
                            color = colors.text,
                            fontSize = 24.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "SCANNING",
                            color = colors.seed,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.sp
                        )
                    } else {
                        Text(
                            text = "${animScore.roundToInt()}",
                            color = colors.text,
                            fontSize = 34.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = when (mood) {
                                BearMood.OK -> "PASSED"
                                BearMood.WARN -> "REVIEW"
                                else -> "FLAGGED"
                            },
                            color = accentCol,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.sp
                        )
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(title, color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                Text(sub, color = colors.muted, fontSize = 12.sp, textAlign = TextAlign.Center, lineHeight = 17.sp)
            }

            if (isDeepScanning) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceSoft)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animDeepFrac)
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(colors.seed)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val stages = listOf("PKGS", "UIDS", "PROPS", "SMAPS", "SYSCALL", "TEE")
                        stages.forEachIndexed { idx, label ->
                            val stCol = when {
                                idx < deepProgress.stageIndex -> colors.pass
                                idx == deepProgress.stageIndex -> colors.seed
                                else -> colors.muted.copy(alpha = 0.55f)
                            }
                            val prefix = when {
                                idx < deepProgress.stageIndex -> "✓"
                                idx == deepProgress.stageIndex -> "●"
                                else -> "○"
                            }
                            Text(
                                text = "$prefix $label",
                                color = stCol,
                                fontSize = 8.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (!isScanning) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .appAccentSurface(colors, if (colors.isGlass) CircleShape else RoundedCornerShape(10.dp))
                        .clickable(onClick = onRescan),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isIdle) "Run the Test" else "Run the Test Again",
                        color = onAccent(colors.seed),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        if (showMascot) {
            BearDuoPeek(mood = mood, modifier = Modifier.align(Alignment.TopCenter))
        }
    }
}

private data class FlaggedFinding(
    val tier: TierSpec,
    val item: CheckItem
)

@Composable
private fun FlaggedFindingsCard(
    results: Map<Int, PhaseResult>,
    visible: Boolean,
    colors: AppColors,
    modifier: Modifier = Modifier
) {
    if (!visible) return
    val findings = remember(results) {
        buildList {
            TIERS.forEach { tier ->
                val res = results[tier.id] ?: return@forEach
                val flagged = res.items.filter { it.status == CheckStatus.ERROR || it.status == CheckStatus.WARN }
                flagged.forEach { add(FlaggedFinding(tier, it)) }
                if (flagged.isEmpty() && !res.clean) {
                    add(
                        FlaggedFinding(
                            tier,
                            CheckItem(
                                title = "Tier flagged",
                                status = CheckStatus.WARN,
                                value = "${res.score}/100",
                                detail = "This tier scored below the clean threshold. Expand the tier below for the complete check log."
                            )
                        )
                    )
                }
            }
        }
    }
    if (findings.isEmpty()) return

    val errCount = findings.count { it.item.status == CheckStatus.ERROR }
    val warnCount = findings.count { it.item.status == CheckStatus.WARN }
    val accent = if (errCount > 0) colors.err else colors.warn

    val shape = RoundedCornerShape(colors.cardRadiusDp.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .appCardSurface(
                colors = colors,
                shape = shape,
                borderColor = accent.copy(alpha = 0.55f)
            )
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.18f))
                    )
                    Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
                }
                Column {
                    Text(
                        text = "DIAGNOSTIC FINDINGS",
                        color = accent,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp
                    )
                    Text(
                        text = "Highlighted checks that need your attention",
                        color = colors.muted,
                        fontSize = 11.sp
                    )
                }
            }
            val badgeShape = RoundedCornerShape(7.dp)
            Text(
                text = buildString {
                    if (errCount > 0) append("$errCount ERR")
                    if (errCount > 0 && warnCount > 0) append(" · ")
                    if (warnCount > 0) append("$warnCount WARN")
                },
                color = accent,
                fontSize = 9.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(badgeShape)
                    .background(accent.copy(alpha = 0.12f))
                    .border(1.dp, accent.copy(alpha = 0.50f), badgeShape)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        findings.forEach { finding ->
            val item = finding.item
            val statusCol = if (item.status == CheckStatus.ERROR) colors.err else colors.warn
            val rowShape = RoundedCornerShape(if (colors.isGlass) 14.dp else 10.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(rowShape)
                    .background(statusCol.copy(alpha = 0.09f))
                    .border(1.dp, statusCol.copy(alpha = 0.42f), rowShape)
                    .padding(horizontal = 11.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        text = finding.tier.tier,
                        color = colors.seed,
                        fontSize = 8.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(colors.seed.copy(alpha = 0.13f))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                    Text(
                        text = item.title,
                        color = colors.text,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = item.value,
                        color = statusCol,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val tagShape = RoundedCornerShape(4.dp)
                    Text(
                        text = if (item.status == CheckStatus.ERROR) "ERROR" else "WARN",
                        color = statusCol,
                        fontSize = 8.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(tagShape)
                            .background(statusCol.copy(alpha = 0.14f))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                    Text(
                        text = item.detail,
                        color = colors.muted,
                        fontSize = 10.5.sp,
                        lineHeight = 14.5.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Text(
            text = "Full tier-by-tier breakdown is expanded below.",
            color = colors.muted.copy(alpha = 0.8f),
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun CategoryFilterBar(
    selected: Int,
    states: Map<Int, PhaseState>,
    results: Map<Int, PhaseResult>,
    colors: AppColors,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(11.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .appCardSurface(colors = colors, shape = shape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        val tabs = listOf(0 to "All", 1 to "Easy", 2 to "Moderate", 3 to "Advanced")
        tabs.forEach { (id, label) ->
            val active = selected == id
            val st = if (id > 0) states[id] else null
            val res = if (id > 0) results[id] else null
            val hasErr = res?.items?.any { it.status == CheckStatus.ERROR } == true
            val dotCol = when {
                id == 0 -> null
                st == PhaseState.SCANNING -> colors.seed
                res == null -> colors.muted.copy(alpha = 0.4f)
                res.clean && !hasErr -> colors.pass
                !hasErr && res.score >= 55 -> colors.warn
                else -> colors.err
            }
            val tabShape = RoundedCornerShape(if (colors.isGlass) 14.dp else 8.dp)
            Row(
                modifier = Modifier
                    .weight(if (id == 0) 0.72f else 1f)
                    .then(
                        when {
                            colors.isGlass && active -> Modifier.appCardSurface(colors, tabShape)
                            active -> Modifier
                                .clip(tabShape)
                                .background(colors.surfaceSoft)
                                .border(1.dp, colors.seed.copy(alpha = 0.45f), tabShape)
                            else -> Modifier.clip(tabShape)
                        }
                    )
                    .clickable { onSelect(id) }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (dotCol != null) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(dotCol))
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = label,
                    color = if (active) colors.text else colors.muted,
                    fontSize = 11.5.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun CategoryCard(
    spec: TierSpec,
    state: PhaseState,
    result: PhaseResult?,
    expanded: Boolean,
    colors: AppColors,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val hasErr = result?.items?.any { it.status == CheckStatus.ERROR } == true
    val badgeColor = when {
        state == PhaseState.SCANNING -> colors.seed
        result == null -> colors.muted
        result.clean && !hasErr -> colors.pass
        !hasErr && result.score >= 55 -> colors.warn
        else -> colors.err
    }
    val badgeText = when {
        state == PhaseState.SCANNING -> "SCANNING"
        result == null -> "WAITING"
        result.clean && !hasErr -> "${result.score} · PASS"
        !hasErr && result.score >= 55 -> "${result.score} · REVIEW"
        else -> "${result.score} · FLAG"
    }

    val shape = RoundedCornerShape(colors.cardRadiusDp.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .appCardSurface(
                colors = colors,
                shape = shape,
                borderColor = if (hasErr) colors.err.copy(alpha = 0.40f) else colors.border
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = result != null) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggle()
                }
                .padding(horizontal = 16.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        text = spec.tier,
                        color = colors.seed,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.9.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(colors.seed.copy(alpha = 0.13f))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                    Text(spec.title, color = colors.text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Text(spec.subtitle, color = colors.muted, fontSize = 11.sp, maxLines = 1)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    text = badgeText,
                    color = badgeColor,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold
                )
                if (result != null) {
                    Text(if (expanded) "−" else "+", color = colors.muted, fontSize = 13.sp)
                }
            }
        }

        AnimatedVisibility(
            visible = expanded && result != null,
            enter = expandVertically(spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(200)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(150))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                result?.items?.forEach { item ->
                    val flagged = item.status == CheckStatus.ERROR || item.status == CheckStatus.WARN
                    var itemOpen by remember(item) { mutableStateOf(flagged) }
                    val statusCol = when (item.status) {
                        CheckStatus.OK -> colors.pass
                        CheckStatus.WARN -> colors.warn
                        CheckStatus.ERROR -> colors.err
                        CheckStatus.INFO -> colors.muted
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .height(1.dp)
                            .background(colors.border.copy(alpha = 0.55f))
                    )
                    val rowShape = RoundedCornerShape(if (colors.isGlass) 12.dp else 8.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (flagged) {
                                    Modifier
                                        .padding(horizontal = 9.dp, vertical = 5.dp)
                                        .clip(rowShape)
                                        .background(statusCol.copy(alpha = 0.09f))
                                        .border(1.dp, statusCol.copy(alpha = 0.42f), rowShape)
                                } else Modifier
                            )
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                itemOpen = !itemOpen
                            }
                            .padding(horizontal = if (flagged) 8.dp else 16.dp, vertical = if (flagged) 7.dp else 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                if (flagged) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Box(
                                            modifier = Modifier
                                                .size(13.dp)
                                                .clip(CircleShape)
                                                .background(statusCol.copy(alpha = 0.18f))
                                        )
                                        Box(Modifier.size(6.5.dp).clip(CircleShape).background(statusCol))
                                    }
                                    Text(
                                        text = if (item.status == CheckStatus.ERROR) "ERR" else "WARN",
                                        color = statusCol,
                                        fontSize = 7.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(statusCol.copy(alpha = 0.14f))
                                            .padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                } else {
                                    Box(Modifier.size(6.5.dp).clip(CircleShape).background(statusCol))
                                }
                                Text(
                                    item.title,
                                    color = if (flagged) colors.text else colors.text,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (flagged) FontWeight.SemiBold else FontWeight.Medium
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = item.value,
                                    color = statusCol,
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = if (flagged) FontWeight.Bold else FontWeight.Medium
                                )
                                Text(if (itemOpen) "−" else "+", color = colors.muted, fontSize = 12.sp)
                            }
                        }
                        AnimatedVisibility(
                            visible = itemOpen,
                            enter = expandVertically(spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(180)),
                            exit = shrinkVertically(tween(160)) + fadeOut(tween(140))
                        ) {
                            Text(
                                text = item.detail,
                                color = if (flagged) colors.text.copy(alpha = 0.78f) else colors.muted,
                                fontSize = 11.sp,
                                lineHeight = 15.5.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = if (flagged) 0.dp else 15.dp, top = 6.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    trailing: String? = null,
    colors: AppColors,
    content: @Composable () -> Unit
) {
    val groupShape = RoundedCornerShape(if (colors.isGlass) 22.dp else 14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .appCardSurface(colors = colors, shape = groupShape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, color = colors.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
            if (trailing != null) {
                Text(trailing, color = colors.muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }
        content()
    }
}

@Composable
private fun SettingSwitchRow(label: String, checked: Boolean, colors: AppColors, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = colors.text, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
        Switch(checked = checked, onCheckedChange = onChange, colors = themedSwitchColors(colors))
    }
}

@Composable
private fun AboutLinkRow(label: String, value: String, colors: AppColors, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceSoft)
            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Text(value, color = colors.seed, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
    }
}

@Composable
private fun SmallToggleChip(
    label: String,
    selected: Boolean,
    colors: AppColors,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(if (colors.isGlass) 13.dp else 8.dp)
    Box(
        modifier = Modifier
            .then(
                if (selected) {
                    Modifier.appAccentSurface(colors, shape)
                } else {
                    Modifier
                        .clip(shape)
                        .background(colors.surfaceSoft)
                        .border(1.dp, colors.border, shape)
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(
            label,
            color = if (selected) onAccent(colors.seed) else colors.text,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun PhiGridOverlay(colors: AppColors) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
        val y1 = size.height * 0.382f
        val y2 = size.height * 0.618f
        val x1 = size.width * 0.382f
        val x2 = size.width * 0.618f
        drawLine(colors.seed.copy(alpha = 0.45f), Offset(0f, y1), Offset(size.width, y1), 1.5f, pathEffect = dash)
        drawLine(colors.seed.copy(alpha = 0.45f), Offset(0f, y2), Offset(size.width, y2), 1.5f, pathEffect = dash)
        drawLine(colors.seed.copy(alpha = 0.45f), Offset(x1, 0f), Offset(x1, size.height), 1.5f, pathEffect = dash)
        drawLine(colors.seed.copy(alpha = 0.45f), Offset(x2, 0f), Offset(x2, size.height), 1.5f, pathEffect = dash)
    }
}
