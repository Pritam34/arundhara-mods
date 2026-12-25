package com.arundharamods.detector.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arundharamods.detector.checks.LogStore
import com.arundharamods.detector.checks.LogSummary

@Composable
fun DiagnosticLogsCard(
    colors: AppColors,
    fieldColors: TextFieldColors,
    logCount: Int,
    prunedCount: Int,
    summaries: List<LogSummary>,
    fullLogTextProvider: () -> String,
    logServerUrl: String,
    autoUploadLogs: Boolean,
    uploadStatus: String?,
    uploadError: Boolean,
    onLogServerUrlChange: (String) -> Unit,
    onAutoUploadChange: (Boolean) -> Unit,
    onSaveTxt: () -> Unit,
    onShare: () -> Unit,
    onUploadLatest: () -> Unit,
    onClear: () -> Unit
) {
    var showPreview by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.bg)
            .border(1.dp, colors.border, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("DIAGNOSTIC LOGS", color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.seed.copy(alpha = 0.16f))
                    .border(1.dp, colors.seed.copy(alpha = 0.38f), CircleShape)
                    .padding(horizontal = 9.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "$logCount / ${LogStore.MAX_LOGS}",
                    color = colors.seed2,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        // Visual FIFO capacity bar (fills toward 30; #31 auto-evicts #1)
        val fillFrac = (logCount.toFloat() / LogStore.MAX_LOGS.toFloat()).coerceIn(0f, 1f)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(colors.surfaceSolid)
                .border(1.dp, colors.border, CircleShape)
                .padding(2.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(if (fillFrac == 0f) 0.02f else fillFrac)
                    .clip(CircleShape)
                    .background(
                        Brush.horizontalGradient(
                            if (logCount >= LogStore.MAX_LOGS) listOf(colors.warn, colors.seed)
                            else listOf(colors.seed2, colors.seed)
                        )
                    )
                    .padding(vertical = 3.dp)
            )
        }

        Text(
            text = if (prunedCount > 0) {
                "Rolling FIFO queue keeps the last ${LogStore.MAX_LOGS} active logs ($prunedCount oldest auto-deleted)."
            } else {
                "Rolling FIFO queue keeps the last ${LogStore.MAX_LOGS} active logs. Saving #31 deletes #1 automatically."
            },
            color = colors.muted,
            fontSize = 11.sp,
            lineHeight = 15.sp
        )

        // Last 3 active log entries peek
        if (summaries.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceSolid)
                    .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                summaries.take(3).forEach { s ->
                    val dot = if (s.overallClean) colors.pass else colors.err
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
                            Text(
                                text = "#${s.id} · P${s.phaseTriggered} · ${s.timestampLocal}",
                                color = colors.text,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = "${s.overallScore} ${if (s.overallClean) "CLEAN" else "FLAG"}",
                            color = dot,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }

        // Save (.txt) + Share Active Logs buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(colors.seed2, colors.seed)))
                    .clickable(onClick = onSaveTxt)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Save Logs (.txt)", color = Color(0xFFFFF7FA), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(colors.surface)
                    .border(1.dp, colors.border, CircleShape)
                    .clickable(onClick = onShare)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Share Active Logs", color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(colors.surface)
                    .border(1.dp, colors.border, CircleShape)
                    .clickable { showPreview = true }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Preview Logs", color = colors.text, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(colors.err.copy(alpha = 0.12f))
                    .border(1.dp, colors.err.copy(alpha = 0.35f), CircleShape)
                    .clickable(enabled = logCount > 0, onClick = onClear)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Clear Queue",
                    color = if (logCount > 0) colors.err else colors.muted,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Optional server-based HTTPS upload relay (safe — NO GitHub write token in APK)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceSolid)
                .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "OPTIONAL SERVER SYNC (FIFO 30)",
                color = colors.text,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.ExtraBold
            )
            OutlinedTextField(
                value = logServerUrl,
                onValueChange = onLogServerUrlChange,
                label = { Text("Log Server URL (HTTPS POST)") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Auto-POST after each scan", color = colors.muted, fontSize = 11.5.sp)
                Switch(checked = autoUploadLogs, onCheckedChange = onAutoUploadChange)
            }
            Text(
                text = "Posts JSON with maxLogs=30 to your own HTTPS relay/backend. No GitHub write token is stored inside this public APK.",
                color = colors.muted,
                fontSize = 10.5.sp,
                lineHeight = 14.sp
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(colors.seed.copy(alpha = 0.16f))
                    .border(1.dp, colors.seed.copy(alpha = 0.36f), CircleShape)
                    .clickable(enabled = logServerUrl.isNotBlank() && logCount > 0, onClick = onUploadLatest)
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Upload Latest Log to Server",
                    color = if (logServerUrl.isNotBlank() && logCount > 0) colors.text else colors.muted,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (!uploadStatus.isNullOrBlank()) {
                Text(
                    text = uploadStatus,
                    color = if (uploadError) colors.warn else colors.pass,
                    fontSize = 11.sp
                )
            }
        }
    }

    if (showPreview) {
        val previewText = remember(logCount, summaries) { fullLogTextProvider() }
        AlertDialog(
            onDismissRequest = { showPreview = false },
            containerColor = colors.surfaceSolid,
            title = {
                Text(
                    "Active Logs ($logCount / ${LogStore.MAX_LOGS})",
                    color = colors.text,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp
                )
            },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.bg)
                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    Text(
                        text = previewText,
                        color = colors.text,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 14.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showPreview = false }) {
                    Text("Close", color = colors.seed, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}
