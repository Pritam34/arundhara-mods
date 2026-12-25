package com.arundharamods.detector

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.core.view.WindowCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arundharamods.detector.checks.BearMood
import com.arundharamods.detector.checks.CheckItem
import com.arundharamods.detector.checks.CheckStatus
import com.arundharamods.detector.checks.DesignStyle
import com.arundharamods.detector.checks.LogStore
import com.arundharamods.detector.checks.LogSummary
import com.arundharamods.detector.checks.PalettePreset
import com.arundharamods.detector.checks.Phase1Checker
import com.arundharamods.detector.checks.Phase2Checker
import com.arundharamods.detector.checks.Phase3Attestation
import com.arundharamods.detector.checks.PhaseResult
import com.arundharamods.detector.checks.PhaseState
import com.arundharamods.detector.checks.UpdateChecker
import com.arundharamods.detector.checks.UpdateState
import com.arundharamods.detector.ui.AppColors
import com.arundharamods.detector.ui.BearDuoPeek
import com.arundharamods.detector.ui.DeviceSpecCard
import com.arundharamods.detector.ui.DiagnosticLogsCard
import com.arundharamods.detector.ui.PhiTokens
import com.arundharamods.detector.ui.rememberAppColors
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArundharaModsApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var design by remember { mutableStateOf(DesignStyle.HYPEROS) }
    var palette by remember { mutableStateOf(PalettePreset.ROSE) }
    var dark by remember { mutableStateOf(true) }
    var useWallpaperDynamic by remember { mutableStateOf(false) }
    var showPhiOverlay by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    val prefs = remember { context.getSharedPreferences("arundhara_prefs", Context.MODE_PRIVATE) }
    var serverUrl by remember { mutableStateOf(prefs.getString("server_url", "").orEmpty()) }
    var githubRepo by remember { mutableStateOf(prefs.getString("github_repo", UpdateChecker.DEFAULT_REPO).orEmpty().ifBlank { UpdateChecker.DEFAULT_REPO }) }
    var logServerUrl by remember { mutableStateOf(prefs.getString("log_server_url", "").orEmpty()) }
    var autoUploadLogs by remember { mutableStateOf(prefs.getBoolean("auto_upload_logs", false)) }
    var logCount by remember { mutableIntStateOf(LogStore.count(context)) }
    var prunedCount by remember { mutableIntStateOf(LogStore.prunedCount(context)) }
    var logSummaries by remember { mutableStateOf<List<LogSummary>>(LogStore.listSummaries(context)) }
    var logUploadStatus by remember { mutableStateOf<String?>(null) }
    var logUploadError by remember { mutableStateOf(false) }
    var updateState by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }
    var showUpdatePopup by remember { mutableStateOf(false) }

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

    LaunchedEffect(Unit) {
        checkUpdates(showDialogOnAvailable = true)
    }

    var activePhase by remember { mutableIntStateOf(1) }
    val states = remember { mutableStateMapOf(1 to PhaseState.IDLE, 2 to PhaseState.IDLE, 3 to PhaseState.IDLE) }
    val results = remember { mutableStateMapOf<Int, PhaseResult>() }
    var expandedSummary by remember { mutableStateOf<Int?>(null) }
    var customPhoto by remember { mutableStateOf<Bitmap?>(null) }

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

    fun runPhase(n: Int) {
        if (states[n] == PhaseState.SCANNING) return
        states[n] = PhaseState.SCANNING
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                delay(420)
                when (n) {
                    1 -> Phase1Checker.run(context)
                    2 -> Phase2Checker.run(context)
                    else -> Phase3Attestation.run(serverUrl)
                }
            }
            results[n] = res
            states[n] = PhaseState.DONE
            val snapshot = results.toMap()
            withContext(Dispatchers.IO) {
                LogStore.recordScan(context, n, snapshot)
            }
            refreshLogs()
            if (autoUploadLogs && logServerUrl.isNotBlank()) {
                uploadLatestLog()
            }
        }
    }

    fun resetAll() {
        activePhase = 1
        states[1] = PhaseState.IDLE
        states[2] = PhaseState.IDLE
        states[3] = PhaseState.IDLE
        results.clear()
        expandedSummary = null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(colors.seed.copy(alpha = 0.22f), colors.bg),
                    center = Offset(120f, 120f),
                    radius = 900f
                )
            )
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            val isTablet = maxWidth >= 680.dp
            val scrollState = rememberScrollState()
            LaunchedEffect(activePhase) {
                scrollState.animateScrollTo(0)
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = PhiTokens.s4, vertical = PhiTokens.s3),
                verticalArrangement = Arrangement.spacedBy(PhiTokens.s3)
            ) {
                // Header: Funky Arundhara Mods branding + Settings button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "${design.label} · ${if (design == DesignStyle.MATERIAL && useWallpaperDynamic) "Wallpaper" else palette.displayName}",
                            color = colors.muted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "ARUNDHARA",
                                style = TextStyle(
                                    brush = Brush.verticalGradient(listOf(colors.seed2, colors.seed)),
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 0.6.sp
                                )
                            )
                            Box(
                                modifier = Modifier
                                    .rotate(-5f)
                                    .shadow(8.dp, CircleShape, ambientColor = colors.seed, spotColor = colors.seed)
                                    .clip(CircleShape)
                                    .background(Brush.verticalGradient(listOf(colors.seed2, colors.seed)))
                                    .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                    .padding(horizontal = 9.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "MODS",
                                    color = Color(0xFFFFF7FA),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.sp
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colors.surface)
                            .border(1.dp, colors.border, CircleShape)
                            .clickable { showSettings = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_settings),
                            contentDescription = "Settings",
                            colorFilter = ColorFilter.tint(colors.text),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Clover-inspired Dot-Matrix Device Specification Card
                DeviceSpecCard(
                    colors = colors,
                    githubRepo = githubRepo,
                    customBitmap = customPhoto,
                    onPickPhoto = { photoPicker.launch("image/*") }
                )

                // Sequential Phase Stepper (1 -> 2 -> 3) — clickable step-by-step
                PhaseStepper(
                    colors = colors,
                    activePhase = activePhase,
                    states = states,
                    results = results,
                    onSelectPhase = { target ->
                        val unlocked = target == 1 || states[target - 1] == PhaseState.DONE || results.containsKey(target)
                        if (unlocked && target != activePhase) {
                            expandedSummary = null
                            activePhase = target
                        }
                    }
                )

                // Phase Content (Single-column Phone / Dual-pane Tablet)
                val heroContent: @Composable () -> Unit = {
                    val st = states[activePhase] ?: PhaseState.IDLE
                    val res = results[activePhase]
                    val completedSoFar = (1..activePhase).mapNotNull { results[it] }
                    val goNext: (() -> Unit)? = when {
                        st == PhaseState.DONE && activePhase == 1 -> ({
                            expandedSummary = null
                            activePhase = 2
                            if (!results.containsKey(2)) states[2] = PhaseState.IDLE
                        })
                        st == PhaseState.DONE && activePhase == 2 -> ({
                            expandedSummary = null
                            activePhase = 3
                            if (!results.containsKey(3)) states[3] = PhaseState.IDLE
                        })
                        else -> null
                    }
                    val nextLabel = when {
                        st == PhaseState.DONE && activePhase == 1 ->
                            if (res?.clean == true) "CONTINUE TO PHASE 2 →" else "RUN PHASE 2 ANYWAY →"
                        st == PhaseState.DONE && activePhase == 2 ->
                            if (res?.clean == true) "ENABLE PHASE 3 (SERVER) →" else "RUN PHASE 3 ANYWAY →"
                        else -> null
                    }
                    PhaseHeroCard(
                        phase = activePhase,
                        state = st,
                        result = res,
                        completedResults = completedSoFar,
                        colors = colors,
                        nextPhaseLabel = nextLabel,
                        nextPhaseClean = res?.clean ?: true,
                        onNextPhase = goNext,
                        onPrimaryAction = {
                            if (activePhase == 3 && st == PhaseState.DONE) resetAll() else runPhase(activePhase)
                        },
                        onRerunAction = if (activePhase == 3 && st == PhaseState.DONE) ({ runPhase(3) }) else null
                    )
                }

                val sideContent: @Composable () -> Unit = {
                    Column(verticalArrangement = Arrangement.spacedBy(PhiTokens.s3)) {
                        if (activePhase > 1) {
                            results[1]?.let { r1 ->
                                PhaseSummaryChip(
                                    phase = 1,
                                    label = "Basic & Hiders",
                                    result = r1,
                                    expanded = expandedSummary == 1,
                                    colors = colors,
                                    onToggle = { expandedSummary = if (expandedSummary == 1) null else 1 }
                                )
                            }
                        }
                        if (activePhase > 2) {
                            results[2]?.let { r2 ->
                                PhaseSummaryChip(
                                    phase = 2,
                                    label = "Native & Kernel",
                                    result = r2,
                                    expanded = expandedSummary == 2,
                                    colors = colors,
                                    onToggle = { expandedSummary = if (expandedSummary == 2) null else 2 }
                                )
                            }
                        }

                        val st = states[activePhase] ?: PhaseState.IDLE
                        val res = results[activePhase]
                        if (st != PhaseState.DONE || res == null) {
                            ScopeGridCard(phase = activePhase, colors = colors)
                        } else {
                            ResultsListCard(items = res.items, colors = colors)
                            if (activePhase == 1) {
                                NextPhasePrompt(
                                    clean = res.clean,
                                    title = "Phase 1 is clean",
                                    body = "Proceed to Phase 2 for direct ARM64 syscalls, isolatedProcess mounts, Zygisk, and SuSFS checks?",
                                    cta = "Start Phase 2",
                                    overrideText = "Inspect Phase 2 anyway →",
                                    colors = colors,
                                    onProceed = {
                                        expandedSummary = null
                                        activePhase = 2
                                        states[2] = PhaseState.IDLE
                                    }
                                )
                            } else if (activePhase == 2) {
                                NextPhasePrompt(
                                    clean = res.clean,
                                    title = "Enable Phase 3 (Server)?",
                                    body = "Both local phases are clean. Enable Phase 3 for Key Attestation & bootloader exploit checks?",
                                    cta = "Enable Phase 3",
                                    overrideText = "Enable Phase 3 anyway →",
                                    colors = colors,
                                    onProceed = {
                                        expandedSummary = null
                                        activePhase = 3
                                        states[3] = PhaseState.IDLE
                                    }
                                )
                            }
                        }
                    }
                }

                if (isTablet) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(PhiTokens.s4),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(Modifier.weight(1f)) { heroContent() }
                        Box(Modifier.weight(1.15f)) { sideContent() }
                    }
                } else {
                    heroContent()
                    sideContent()
                }

                Spacer(Modifier.height(PhiTokens.s4))
            }
        }

        // Optional Golden Ratio (phi = 1.618) guide overlay
        if (showPhiOverlay) {
            PhiGridOverlay(colors = colors)
        }

        // Settings Bottom Sheet (HyperOS / Hybrid / Material You + Dynamic + Server URL)
        if (showSettings) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showSettings = false },
                sheetState = sheetState,
                containerColor = colors.surfaceSolid
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = PhiTokens.s4, vertical = PhiTokens.s2)
                        .navigationBarsPadding(),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = "THEME & VERIFICATION",
                        color = colors.text,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold
                    )

                    // Style Segmented Picker
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .background(colors.bg)
                            .border(1.dp, colors.border, CircleShape)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        DesignStyle.entries.forEach { d ->
                            val selected = design == d
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) Brush.horizontalGradient(listOf(colors.seed2, colors.seed))
                                        else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                                    )
                                    .clickable { design = d }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = d.label,
                                    color = if (selected) Color(0xFFFFF7FA) else colors.muted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    Text(text = design.desc, color = colors.muted, fontSize = 12.sp)

                    // Palette Swatches
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        PalettePreset.entries.forEach { p ->
                            val active = palette == p && !useWallpaperDynamic
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(Color(p.c2), Color(p.c1))))
                                    .border(
                                        width = if (active) 2.5.dp else 0.dp,
                                        color = if (active) colors.text else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        palette = p
                                        useWallpaperDynamic = false
                                    }
                            )
                        }
                        if (design == DesignStyle.MATERIAL) {
                            SmallToggleChip(
                                label = "Wallpaper",
                                selected = useWallpaperDynamic,
                                colors = colors,
                                onClick = { useWallpaperDynamic = !useWallpaperDynamic }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Dark Mode", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Switch(checked = dark, onCheckedChange = { dark = it })
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Golden Ratio (φ) Grid", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Switch(checked = showPhiOverlay, onCheckedChange = { showPhiOverlay = it })
                    }

                    val fieldColors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.text,
                        unfocusedTextColor = colors.text,
                        focusedLabelColor = colors.seed2,
                        unfocusedLabelColor = colors.muted,
                        focusedBorderColor = colors.seed,
                        unfocusedBorderColor = colors.border,
                        cursorColor = colors.seed2
                    )
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = {
                            serverUrl = it
                            prefs.edit().putString("server_url", it).apply()
                        },
                        label = { Text("Phase 3 Attestation Server (optional HTTPS)") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // GitHub Source & Release Update Checker
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.bg)
                            .border(1.dp, colors.border, RoundedCornerShape(16.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("GITHUB SOURCE & UPDATES", color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                            Text("v${UpdateChecker.currentVersion(context)}", color = colors.seed2, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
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
                            UpdateState.Idle -> "Checks GitHub Releases automatically on launch."
                            UpdateState.Checking -> "Checking GitHub Releases…"
                            is UpdateState.UpToDate -> "You are up to date (v${u.current})."
                            is UpdateState.Available -> "Update available: ${u.tag} — ${u.title}"
                            is UpdateState.NotFound -> "No public release published yet at ${u.repo}."
                            is UpdateState.Error -> "Could not check: ${u.message}"
                        }
                        val statusCol = when (updateState) {
                            is UpdateState.Available -> colors.pass
                            is UpdateState.UpToDate -> colors.pass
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
                                    .clip(CircleShape)
                                    .background(Brush.horizontalGradient(listOf(colors.seed2, colors.seed)))
                                    .clickable { checkUpdates(showDialogOnAvailable = true) }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Check Updates", color = Color(0xFFFFF7FA), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .background(colors.surface)
                                    .border(1.dp, colors.border, CircleShape)
                                    .clickable {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.repoWebUrl(githubRepo))))
                                        }
                                    }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Open GitHub", color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    // About Section (Creator & Repository)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.bg)
                            .border(1.dp, colors.border, RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("ABOUT", color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(Brush.verticalGradient(listOf(Color(0xFF260913), Color(0xFF14040A))))
                                    .border(1.dp, colors.seed.copy(alpha = 0.35f), RoundedCornerShape(13.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_launcher_foreground),
                                    contentDescription = "Arundhara Mods Logo",
                                    modifier = Modifier.fillMaxSize().scale(1.42f)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Arundhara Mods", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                                Text(
                                    "Created by ArundharaMods (@Pritam34)",
                                    color = colors.muted,
                                    fontSize = 11.5.sp
                                )
                            }
                            Text(
                                "v${UpdateChecker.currentVersion(context)}",
                                color = colors.seed2,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape)
                                .background(colors.surface)
                                .border(1.dp, colors.border, CircleShape)
                                .clickable {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.repoWebUrl(githubRepo)))
                                        )
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "Repository · ${UpdateChecker.repoWebUrl(githubRepo).removePrefix("https://")}",
                                color = colors.seed,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape)
                                .background(colors.seed.copy(alpha = 0.14f))
                                .border(1.dp, colors.seed.copy(alpha = 0.35f), CircleShape)
                                .clickable {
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
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Submit This Device to GitHub (No Token Needed)",
                                color = colors.text,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Diagnostic Logs (Very bottom of Settings — Rolling FIFO 30 + Save/Share + Optional HTTPS Server)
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
                        onSaveTxt = { saveLogsLauncher.launch(LogStore.suggestedFileName()) },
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
        if (showUpdatePopup && available != null) {
            AlertDialog(
                onDismissRequest = { showUpdatePopup = false },
                containerColor = colors.surfaceSolid,
                title = { Text("Update Available · ${available.tag}", color = colors.text, fontWeight = FontWeight.ExtraBold) },
                text = { Text(available.notes, color = colors.muted, fontSize = 13.sp, lineHeight = 18.sp) },
                confirmButton = {
                    TextButton(onClick = {
                        showUpdatePopup = false
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(available.url))) }
                    }) {
                        Text("View Release", color = colors.seed, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showUpdatePopup = false }) {
                        Text("Later", color = colors.muted)
                    }
                }
            )
        }
    }
}

@Composable
private fun PhaseStepper(
    colors: AppColors,
    activePhase: Int,
    states: Map<Int, PhaseState>,
    results: Map<Int, PhaseResult>,
    onSelectPhase: (Int) -> Unit
) {
    val shape = CircleShape
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.border, shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        val labels = listOf(1 to "BASIC", 2 to "DEEP", 3 to "SERVER")
        labels.forEachIndexed { idx, (n, label) ->
            val st = states[n] ?: PhaseState.IDLE
            val res = results[n]
            val active = activePhase == n
            val unlocked = n == 1 || states[n - 1] == PhaseState.DONE || results.containsKey(n)
            val readyNext = !active && n == activePhase + 1 && states[activePhase] == PhaseState.DONE
            val bg = when {
                st == PhaseState.DONE && res != null -> if (res.clean) colors.pass else colors.err
                active -> colors.seed
                readyNext -> colors.seed.copy(alpha = 0.20f)
                else -> Color.Transparent
            }
            val fg = when {
                st == PhaseState.DONE && res != null -> if (res.clean) colors.passOnSolid else Color.White
                active -> Color.White
                readyNext -> colors.seed2
                else -> colors.muted
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (readyNext) colors.seed.copy(alpha = 0.14f) else Color.Transparent)
                    .border(
                        width = if (readyNext || active) 1.dp else 0.dp,
                        color = if (readyNext) colors.seed else if (active) colors.seed.copy(alpha = 0.55f) else Color.Transparent,
                        shape = CircleShape
                    )
                    .clickable(enabled = unlocked) { onSelectPhase(n) }
                    .padding(horizontal = 7.dp, vertical = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(bg)
                        .border(
                            1.dp,
                            if (bg == Color.Transparent) colors.border else if (readyNext) colors.seed else Color.Transparent,
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (st == PhaseState.DONE && res != null) (if (res.clean) "✓" else "!") else if (readyNext) "→" else "$n",
                        color = fg,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black
                    )
                }
                Text(
                    text = label,
                    color = if (active || st == PhaseState.DONE || readyNext) colors.text else colors.muted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            if (idx < 2) {
                val lineCol = when {
                    states[n] == PhaseState.DONE && res != null -> if (res.clean) colors.pass else colors.seed
                    else -> colors.border
                }
                Box(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                        .height(2.dp)
                        .clip(CircleShape)
                        .background(lineCol)
                )
            }
        }
    }
}

@Composable
private fun PhaseHeroCard(
    phase: Int,
    state: PhaseState,
    result: PhaseResult?,
    completedResults: List<PhaseResult>,
    colors: AppColors,
    nextPhaseLabel: String? = null,
    nextPhaseClean: Boolean = true,
    onNextPhase: (() -> Unit)? = null,
    onPrimaryAction: () -> Unit,
    onRerunAction: (() -> Unit)? = null
) {
    val unifiedScore = if (state == PhaseState.DONE && completedResults.isNotEmpty()) {
        completedResults.minOf { it.score }
    } else {
        result?.score
    }
    val unifiedClean = state == PhaseState.DONE && completedResults.isNotEmpty() && completedResults.all { it.clean }
    val hasPriorFailure = state == PhaseState.DONE && completedResults.size > 1 && completedResults.dropLast(1).any { !it.clean }
    val anyErrorItem = completedResults.any { r -> r.items.any { it.status == CheckStatus.ERROR } }

    val mood = when {
        state == PhaseState.SCANNING -> BearMood.SCAN
        state == PhaseState.DONE && unifiedScore != null -> when {
            unifiedClean && unifiedScore >= 85 -> BearMood.OK
            unifiedScore < 55 || anyErrorItem -> BearMood.ERR
            else -> BearMood.WARN
        }
        else -> BearMood.IDLE
    }
    val g1 = when (mood) {
        BearMood.OK -> colors.pass
        BearMood.WARN -> colors.warn
        BearMood.ERR -> colors.err
        else -> colors.seed2
    }
    val g2 = when (mood) {
        BearMood.OK -> colors.passHi
        BearMood.WARN -> colors.warnHi
        BearMood.ERR -> colors.errHi
        else -> colors.seed
    }
    val txtAccent = if (mood == BearMood.OK) colors.pass else g2
    val targetScore = when {
        state == PhaseState.SCANNING -> if (phase == 1) 52f else if (phase == 2) 60f else 75f
        state == PhaseState.DONE && unifiedScore != null -> unifiedScore.toFloat()
        else -> 100f
    }
    val animScore by animateFloatAsState(
        targetValue = targetScore,
        animationSpec = tween(durationMillis = 560),
        label = "ringScore"
    )
    val popScale by animateFloatAsState(
        targetValue = if (mood == BearMood.OK && state == PhaseState.DONE) 1.03f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "passPop"
    )

    val scopeName = when {
        phase == 3 && state == PhaseState.DONE -> "OVERALL"
        phase == 1 -> "LOCAL"
        phase == 2 -> "NATIVE / NDK"
        else -> "SERVER"
    }
    val title = when (phase) {
        1 -> when {
            state == PhaseState.SCANNING -> "SCANNING BASIC…"
            state == PhaseState.DONE && unifiedClean -> "PHASE 1 PASSED"
            state == PhaseState.DONE -> "ISSUES FOUND"
            else -> "BASIC INTEGRITY CHECK"
        }
        2 -> when {
            state == PhaseState.SCANNING -> "SCANNING KERNEL…"
            state == PhaseState.DONE && unifiedClean -> "PHASE 2 PASSED"
            state == PhaseState.DONE -> "DEEP ANOMALIES"
            else -> "DEEP NATIVE & KERNEL"
        }
        else -> when {
            state == PhaseState.SCANNING -> "VERIFYING TEE…"
            state == PhaseState.DONE && unifiedClean -> "ALL PHASES PASSED"
            state == PhaseState.DONE && mood == BearMood.ERR -> "OVERALL: FLAGGED"
            state == PhaseState.DONE -> "OVERALL: REVIEW"
            else -> "BOOTLOADER EXPLOIT CHECK"
        }
    }
    val sub = when (phase) {
        1 -> if (state == PhaseState.DONE) {
            if (unifiedClean) "No basic root or HMA leaks detected. Ready for Phase 2 deep checks."
            else "Issues flagged in Phase 1. Continue to Phase 2 below or tap 2 DEEP above to inspect kernel & native checks."
        } else "Fast local verification for root managers, app-list hiders, and package consistency — no server call."
        2 -> if (state == PhaseState.DONE) {
            if (unifiedClean) "All local native & kernel checks look clean. Ready for Phase 3 attestation."
            else "Combined score reflects Phases 1–2. Continue to Phase 3 above for KeyStore attestation."
        } else "Direct ARM64 syscalls, isolatedProcess mountinfo, maps, LSPosed, SuSFS & vbmeta hash."
        else -> if (state == PhaseState.DONE) {
            when {
                unifiedClean -> "All 3 verification phases passed cleanly."
                hasPriorFailure -> "Earlier phase(s) detected issues. Phase 3 attestation alone scored ${result?.score ?: 0}/100."
                else -> "Review RootOfTrust or server CA/CRL findings below."
            }
        } else "Genuine KeyStore attestation chain + RootOfTrust vs ro.boot.* (optional HTTPS server for CRL)."
    }

    val shape = RoundedCornerShape((colors.cardRadiusDp + 6f).coerceAtMost(34f).dp)
    Box(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 34.dp)
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.border, shape)
                .padding(horizontal = PhiTokens.s4, vertical = PhiTokens.s4)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(144.dp)
                        .scale(popScale),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        // Celebratory radial glow
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(g2.copy(alpha = if (mood == BearMood.OK) 0.36f else 0.24f), Color.Transparent)
                            ),
                            radius = size.minDimension * 0.50f
                        )
                        val strokeW = 10.dp.toPx()
                        val pad = strokeW / 2f + 4.dp.toPx()
                        val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
                        drawArc(
                            color = (if (mood == BearMood.OK) colors.pass else colors.seed).copy(alpha = 0.22f),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round)
                        )
                        drawArc(
                            brush = Brush.sweepGradient(listOf(g1, g2, g1)),
                            startAngle = -90f,
                            sweepAngle = (animScore / 100f) * 360f,
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (state == PhaseState.IDLE) {
                            Image(
                                painter = painterResource(
                                    id = when (phase) {
                                        1 -> R.drawable.ic_phase1
                                        2 -> R.drawable.ic_phase2
                                        else -> R.drawable.ic_phase3
                                    }
                                ),
                                contentDescription = "Phase $phase icon",
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "PHASE $phase",
                                color = colors.muted,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        } else {
                            Text(
                                text = "${unifiedScore ?: animScore.toInt()}",
                                color = if (mood == BearMood.OK) colors.pass else colors.text,
                                fontSize = 38.sp,
                                fontWeight = FontWeight.Black
                            )
                            Text(
                                text = when {
                                    state == PhaseState.SCANNING -> "SCANNING…"
                                    mood == BearMood.OK -> "PASSED"
                                    mood == BearMood.WARN -> "REVIEW"
                                    else -> "FLAGGED"
                                },
                                color = txtAccent,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.surfaceSoft)
                        .border(1.dp, colors.border, CircleShape)
                        .padding(horizontal = 13.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(txtAccent))
                    Text(
                        text = "PHASE $phase OF 3 · $scopeName",
                        color = colors.text,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Text(
                    text = title,
                    color = colors.text,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = sub,
                    color = colors.muted,
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 18.sp
                )

                // Prominent above-the-fold Next Phase CTA right inside the Hero Card
                if (state == PhaseState.DONE && onNextPhase != null && nextPhaseLabel != null) {
                    val nextBrush = if (nextPhaseClean) {
                        Brush.verticalGradient(listOf(colors.passHi, colors.pass))
                    } else {
                        Brush.verticalGradient(listOf(colors.seed2, colors.seed))
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clip(CircleShape)
                            .background(nextBrush)
                            .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                            .clickable(onClick = onNextPhase),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = nextPhaseLabel,
                            color = if (nextPhaseClean) colors.passOnSolid else Color(0xFFFFF7FA),
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.5.sp
                        )
                    }
                }

                val btnText = when {
                    state == PhaseState.SCANNING -> "RUNNING PHASE $phase…"
                    state == PhaseState.DONE && phase == 3 -> "Start New Scan (Phase 1)"
                    state == PhaseState.DONE -> "Re-run Phase $phase"
                    phase == 1 -> "START PHASE 1 CHECK →"
                    phase == 2 -> "RUN PHASE 2 CHECKS →"
                    else -> "RUN SERVER CHECK →"
                }
                val isPrimary = state != PhaseState.DONE || (phase == 3 && onNextPhase == null)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isPrimary) 54.dp else 44.dp)
                        .clip(CircleShape)
                        .background(
                            if (isPrimary) Brush.verticalGradient(listOf(colors.seed2, colors.seed))
                            else Brush.verticalGradient(listOf(colors.seed.copy(alpha = 0.14f), colors.seed.copy(alpha = 0.14f)))
                        )
                        .border(
                            1.dp,
                            if (isPrimary) Color.White.copy(alpha = 0.28f) else colors.seed.copy(alpha = 0.32f),
                            CircleShape
                        )
                        .clickable(enabled = state != PhaseState.SCANNING, onClick = onPrimaryAction),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = btnText,
                        color = if (isPrimary) Color(0xFFFFF7FA) else colors.text,
                        fontSize = if (isPrimary) 14.5.sp else 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.5.sp
                    )
                }

                if (onRerunAction != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(CircleShape)
                            .background(colors.seed.copy(alpha = 0.12f))
                            .border(1.dp, colors.seed.copy(alpha = 0.28f), CircleShape)
                            .clickable(onClick = onRerunAction),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Re-run Phase 3",
                            color = colors.text,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Minimalist interactive bear duo peeking calmly over the top edge
        BearDuoPeek(
            mood = mood,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 0.dp)
        )
    }
}

@Composable
private fun ScopeGridCard(phase: Int, colors: AppColors) {
    val isMtk = remember { Phase3Attestation.isMediaTekDevice() }
    val socLabel = remember { Phase3Attestation.detectedSocLabel() }
    val tiles = when (phase) {
        1 -> listOf(
            Triple("R", "Root Managers", "Magisk, KSU & APatch traces"),
            Triple("H", "App Hiders", "HMA / HMA-OSS filtering"),
            Triple("A", "Cross-API Sanity", "PackageManager consistency"),
            Triple("✓", "Low-FP Guard", "Dev Options treated benign")
        )
        2 -> listOf(
            Triple("S", "Direct Syscalls", "ARM64 svc #0 vs libc"),
            Triple("M", "Mount Namespace", "isolatedProcess leaks"),
            Triple("Z", "Zygisk & Maps", "Anonymous rwxp & memfd"),
            Triple("K", "Kernel & vbmeta", "SuSFS & boot hash check")
        )
        else -> if (isMtk) {
            listOf(
                Triple("C", "Root CA Chain", "KeyStore X.509 + Nonce"),
                Triple("L", "Live CRL Check", "Optional server verification"),
                Triple("T", "RootOfTrust", "Compare vs ro.boot.*"),
                Triple("E", "MTK EL3 Risk", "fenrir / lkpatcher range")
            )
        } else {
            listOf(
                Triple("C", "Root CA Chain", "KeyStore X.509 + Nonce"),
                Triple("L", "Live CRL Check", "Optional server verification"),
                Triple("T", "RootOfTrust", "Compare vs ro.boot.*"),
                Triple("S", "SoC Verified", "$socLabel HW attestation")
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "WHAT PHASE $phase VERIFIES",
                color = colors.muted,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "${tiles.size} checks",
                color = colors.seed2,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
        val shape = RoundedCornerShape(colors.cardRadiusDp.dp)
        for (row in tiles.chunked(2)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                for ((icon, t, s) in row) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(colors.surface)
                            .border(1.dp, colors.border, shape)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(colors.seed.copy(alpha = 0.16f))
                                .border(1.dp, colors.seed.copy(alpha = 0.34f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(icon, color = colors.seed, fontWeight = FontWeight.Black, fontSize = 14.sp)
                        }
                        Text(t.uppercase(), color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                        Text(s, color = colors.muted, fontSize = 11.sp, lineHeight = 15.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultsListCard(items: List<CheckItem>, colors: AppColors) {
    val shape = RoundedCornerShape(colors.cardRadiusDp.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.border, shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { item ->
            var open by remember(item) { mutableStateOf(false) }
            val dotCol = when (item.status) {
                CheckStatus.OK -> colors.pass
                CheckStatus.WARN -> colors.warn
                CheckStatus.ERROR -> colors.err
                CheckStatus.INFO -> colors.seed
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .background(colors.surfaceSoft)
                    .border(1.dp, colors.border, RoundedCornerShape(13.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { open = !open }
                        .padding(horizontal = 13.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(dotCol))
                        Text(item.title, color = colors.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.surfaceSolid)
                                .border(1.dp, colors.border, CircleShape)
                                .padding(horizontal = 9.dp, vertical = 2.dp)
                        ) {
                            Text(item.value, color = dotCol, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(if (open) "▲" else "▼", color = colors.muted, fontSize = 10.sp)
                    }
                }
                AnimatedVisibility(visible = open) {
                    Text(
                        text = item.detail,
                        color = colors.muted,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 13.dp, end = 13.dp, bottom = 11.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PhaseSummaryChip(
    phase: Int,
    label: String,
    result: PhaseResult,
    expanded: Boolean,
    colors: AppColors,
    onToggle: () -> Unit
) {
    val c = if (result.clean) colors.pass else colors.err
    val shape = RoundedCornerShape(colors.cardRadiusDp.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.border, shape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 15.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(c))
                Text("PHASE $phase · $label".uppercase(), color = colors.text, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
            }
            Text(if (result.clean) "CLEAN" else "FLAGGED", color = c, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        AnimatedVisibility(visible = expanded) {
            Box(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                ResultsListCard(items = result.items, colors = colors)
            }
        }
    }
}

@Composable
private fun NextPhasePrompt(
    clean: Boolean,
    title: String,
    body: String,
    cta: String,
    overrideText: String,
    colors: AppColors,
    onProceed: () -> Unit
) {
    val shape = RoundedCornerShape(colors.cardRadiusDp.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, if (clean) colors.pass.copy(alpha = 0.35f) else colors.seed.copy(alpha = 0.40f), shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = if (clean) title.uppercase() else "CONTINUE TO NEXT STEP",
            color = colors.text,
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = if (clean) body else "Even with earlier flags, you can proceed to the next phase to inspect deeper signals.",
            color = colors.muted,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(CircleShape)
                .background(
                    if (clean) Brush.verticalGradient(listOf(colors.passHi, colors.pass))
                    else Brush.verticalGradient(listOf(colors.seed2, colors.seed))
                )
                .clickable(onClick = onProceed),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = (if (clean) cta else overrideText).uppercase(),
                color = if (clean) colors.passOnSolid else Color(0xFFFFF7FA),
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
private fun SmallToggleChip(
    label: String,
    selected: Boolean,
    colors: AppColors,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) colors.seed.copy(alpha = 0.24f) else colors.bg)
            .border(1.dp, if (selected) colors.seed else colors.border, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(label, color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PhiGridOverlay(colors: AppColors) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))
        val y1 = size.height * 0.382f
        val y2 = size.height * 0.618f
        val x1 = size.width * 0.382f
        val x2 = size.width * 0.618f
        drawLine(colors.seed2.copy(alpha = 0.65f), Offset(0f, y1), Offset(size.width, y1), 2f, pathEffect = dash)
        drawLine(colors.seed2.copy(alpha = 0.65f), Offset(0f, y2), Offset(size.width, y2), 2f, pathEffect = dash)
        drawLine(colors.seed2.copy(alpha = 0.65f), Offset(x1, 0f), Offset(x1, size.height), 2f, pathEffect = dash)
        drawLine(colors.seed2.copy(alpha = 0.65f), Offset(x2, 0f), Offset(x2, size.height), 2f, pathEffect = dash)
    }
}
