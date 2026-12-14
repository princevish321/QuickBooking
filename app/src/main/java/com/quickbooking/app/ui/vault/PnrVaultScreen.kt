package com.quickbooking.app.ui.vault

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quickbooking.app.data.model.PnrRecord
import com.quickbooking.app.ui.theme.Glass
import com.quickbooking.app.ui.theme.GlassAmbientBackground
import com.quickbooking.app.ui.theme.GlassAppEmblem
import com.quickbooking.app.ui.theme.GlassBanner
import com.quickbooking.app.ui.theme.GlassCard
import com.quickbooking.app.ui.theme.GlassIconButton
import com.quickbooking.app.ui.theme.GlassInfoPill
import com.quickbooking.app.ui.theme.GlassPillButton
import com.quickbooking.app.ui.theme.GlassPillRow
import com.quickbooking.app.ui.theme.GlassSectionHeader
import com.quickbooking.app.ui.theme.QbIcons
import com.quickbooking.app.ui.theme.rememberResponsiveMetrics
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.material.icons.filled.Delete

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PnrVaultScreen(
    viewModel: PnrVaultViewModel,
    onBack: (() -> Unit)? = null
) {
    val records by viewModel.records.collectAsState()
    val loaded by viewModel.isLoaded.collectAsState()
    val storageError by viewModel.storageError.collectAsState()
    val refreshing by viewModel.refreshingPnrs.collectAsState()
    val notice by viewModel.notice.collectAsState()
    val noticeIsError by viewModel.noticeIsError.collectAsState()
    val metrics = rememberResponsiveMetrics()
    val context = LocalContext.current

    var pendingDelete by remember { mutableStateOf<PnrRecord?>(null) }

    LaunchedEffect(notice) {
        if (notice != null) {
            delay(3500)
            viewModel.consumeNotice()
        }
    }

    fun copyPnr(pnr: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("PNR", pnr))
        Toast.makeText(context, "PNR $pnr copied", Toast.LENGTH_SHORT).show()
    }

    GlassAmbientBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    // Outer shell already applies statusBarsPadding once
                    // (AppNavHost header Box); zero the bar's own insets so
                    // the strip is not paid twice (audit P1-3).
                    windowInsets = androidx.compose.foundation.layout.WindowInsets(
                        0.dp, 0.dp, 0.dp, 0.dp
                    ),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = Glass.TextPrimary,
                        scrolledContainerColor = Glass.Canvas.copy(alpha = 0.92f)
                    ),
                    navigationIcon = {
                        if (onBack != null) {
                            IconButton(onClick = onBack) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = Glass.TextPrimary
                                )
                            }
                        }
                    },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GlassAppEmblem(size = 36.dp, corner = 10.dp)
                            Spacer(modifier = Modifier.size(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "PNR Vault",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Glass.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Booked tickets • refresh live",
                                    fontSize = 11.sp,
                                    color = Glass.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    actions = {
                        com.quickbooking.app.navigation.HeaderClockCluster()
                    }
                )
            }
        ) { padding ->
            if (metrics.isExpandedWidth) {
                // Expanded width: same PnrRecordCard content/keying in a
                // 2-column grid; banners/header/empty states span full width.
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentPadding = PaddingValues(
                        horizontal = metrics.horizontalMargin,
                        vertical = 10.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(metrics.cardSpacing),
                    verticalArrangement = Arrangement.spacedBy(metrics.cardSpacing)
                ) {
                    storageError?.let { err ->
                        item(key = "storageError", span = { GridItemSpan(maxLineSpan) }) {
                            GlassBanner(text = err, tone = Glass.Error, title = "Storage Notice")
                        }
                    }
                    notice?.let { msg ->
                        item(key = "notice", span = { GridItemSpan(maxLineSpan) }) {
                            GlassBanner(
                                text = msg,
                                tone = if (noticeIsError) Glass.Error else Glass.Cyan
                            )
                        }
                    }

                    item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
                        GlassSectionHeader(
                            title = "Saved PNRs",
                            subtitle = if (records.isEmpty()) {
                                "Tickets you book will appear here"
                            } else {
                                "${records.size} PNR${if (records.size == 1) "" else "s"} • newest first"
                            },
                            trailing = {
                                if (records.isNotEmpty()) {
                                    GlassInfoPill(text = "${records.size}", tone = Glass.Cyan)
                                }
                            }
                        )
                    }

                    if (!loaded) {
                        item(key = "loading", span = { GridItemSpan(maxLineSpan) }) {
                            VaultLoadingCard()
                        }
                    } else if (records.isEmpty()) {
                        item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                            VaultEmptyCard()
                        }
                    } else {
                        items(records, key = { it.pnr }, contentType = { "pnr" }) { record ->
                            PnrRecordCard(
                                record = record,
                                refreshing = record.pnr.filter { it.isDigit() } in refreshing,
                                onCopyPnr = { copyPnr(record.pnr) },
                                onRefresh = { viewModel.refresh(record) },
                                onDelete = { pendingDelete = record }
                            )
                        }
                    }

                    item(key = "spacer", span = { GridItemSpan(maxLineSpan) }) {
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentPadding = PaddingValues(
                        horizontal = metrics.horizontalMargin,
                        vertical = 10.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(metrics.cardSpacing)
                ) {
                    storageError?.let { err ->
                        item(key = "storageError") {
                            GlassBanner(text = err, tone = Glass.Error, title = "Storage Notice")
                        }
                    }
                    notice?.let { msg ->
                        item(key = "notice") {
                            GlassBanner(
                                text = msg,
                                tone = if (noticeIsError) Glass.Error else Glass.Cyan
                            )
                        }
                    }

                    item(key = "header") {
                        GlassSectionHeader(
                            title = "Saved PNRs",
                            subtitle = if (records.isEmpty()) {
                                "Tickets you book will appear here"
                            } else {
                                "${records.size} PNR${if (records.size == 1) "" else "s"} • newest first"
                            },
                            trailing = {
                                if (records.isNotEmpty()) {
                                    GlassInfoPill(text = "${records.size}", tone = Glass.Cyan)
                                }
                            }
                        )
                    }

                    if (!loaded) {
                        item(key = "loading") {
                            VaultLoadingCard()
                        }
                    } else if (records.isEmpty()) {
                        item(key = "empty") {
                            VaultEmptyCard()
                        }
                    } else {
                        items(records, key = { it.pnr }, contentType = { "pnr" }) { record ->
                            PnrRecordCard(
                                record = record,
                                refreshing = record.pnr.filter { it.isDigit() } in refreshing,
                                onCopyPnr = { copyPnr(record.pnr) },
                                onRefresh = { viewModel.refresh(record) },
                                onDelete = { pendingDelete = record }
                            )
                        }
                    }

                    item(key = "spacer") { Spacer(modifier = Modifier.height(8.dp)) }
                }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = Glass.CanvasElevated,
            title = { Text("Remove PNR?", color = Glass.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Remove PNR ${target.pnr} from the vault? This action cannot be undone.",
                    color = Glass.TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(target.pnr)
                    pendingDelete = null
                }) {
                    Text("Remove", color = Glass.Error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel", color = Glass.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun VaultLoadingCard() {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Loading PNR vault\u2026",
            color = Glass.TextSecondary,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun VaultEmptyCard() {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "No PNRs saved yet",
            color = Glass.TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "PNRs from your bookings are saved here automatically, so you can re-check status, copy the number, and track chart preparation in one tap.",
            color = Glass.TextSecondary,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun PnrRecordCard(
    record: PnrRecord,
    refreshing: Boolean,
    onCopyPnr: () -> Unit,
    onRefresh: () -> Unit,
    onDelete: () -> Unit
) {
    val statusTone = statusTone(record.status)
    val trainLabel = listOf(record.trainNumber, record.trainName)
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .joinToString(" - ")
    val fromLabel = stationLabel(record.fromName, record.fromCode)
    val toLabel = stationLabel(record.toName, record.toCode)
    val route = when {
        fromLabel.isNotBlank() && toLabel.isNotBlank() -> "$fromLabel \u2192 $toLabel"
        fromLabel.isNotBlank() -> fromLabel
        else -> toLabel
    }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Tap-to-copy PNR (also announced via Toast in the screen).
                Text(
                    text = record.pnr,
                    color = Glass.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clickable(onClick = onCopyPnr)
                        .padding(vertical = 2.dp)
                )
                Text(
                    text = "Tap PNR to copy",
                    color = Glass.TextMuted,
                    fontSize = 10.sp
                )
            }
            GlassInfoPill(text = record.status.ifBlank { "Booked" }, tone = statusTone)
        }

        Spacer(modifier = Modifier.height(2.dp))

        GlassPillRow {
            if (trainLabel.isNotBlank()) {
                GlassInfoPill(text = trainLabel, tone = Glass.TextPrimary, icon = QbIcons.Train)
            }
            if (route.isNotBlank()) {
                GlassInfoPill(text = route, tone = Glass.Cyan)
            }
            if (record.date.isNotBlank()) {
                GlassInfoPill(text = record.date, tone = Glass.TextSecondary)
            }
            if (record.fare.isNotBlank()) {
                GlassInfoPill(text = record.fare, tone = Glass.Emerald)
            }
            if (record.chartStatus.isNotBlank()) {
                GlassInfoPill(text = record.chartStatus, tone = Glass.Amber)
            }
        }

        if (record.passengerSummary.isNotBlank()) {
            Text(
                text = record.passengerSummary,
                color = Glass.TextMuted,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Text(
            text = lastCheckedLabel(record.lastCheckedAt),
            color = Glass.TextMuted,
            fontSize = 11.sp
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassPillButton(
                text = if (refreshing) "Refreshing\u2026" else "Refresh",
                enabled = !refreshing,
                primary = true,
                leadingIcon = {
                    if (refreshing) {
                        // No color override: inherits GlassPillButton's
                        // palette-correct content ink via LocalContentColor
                        // (hardcoded dark ink was wrong-polarity in Light).
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                },
                onClick = onRefresh,
                modifier = Modifier.weight(1f)
            )
            GlassPillButton(
                text = "Copy PNR",
                onClick = onCopyPnr,
                modifier = Modifier.weight(1f)
            )
            GlassIconButton(
                icon = Icons.Default.Delete,
                contentDescription = "Delete PNR",
                tint = Glass.Error,
                onClick = onDelete
            )
        }
    }
}

private fun stationLabel(name: String, code: String): String {
    val n = name.trim()
    val c = code.trim()
    return when {
        n.isNotBlank() && c.isNotBlank() -> "$n - $c"
        n.isNotBlank() -> n
        else -> c
    }
}

private fun statusTone(status: String): Color {
    val s = status.trim().uppercase(Locale.ROOT)
    return when {
        s == "CNF" || s.startsWith("CONFIRMED") || s.contains("CNF") -> Glass.Emerald
        s.startsWith("WL") -> Glass.Amber
        s == "CAN" || s.startsWith("CANCEL") -> Glass.Error
        s.startsWith("RAC") -> Glass.Cyan
        else -> Glass.PrimaryVariant
    }
}

private fun lastCheckedLabel(lastCheckedAt: Long): String {
    if (lastCheckedAt <= 0L) return "Not checked yet — tap Refresh for live status"
    val formatted = SimpleDateFormat("dd MMM, hh:mm a", Locale.ENGLISH)
        .format(Date(lastCheckedAt))
    return "Checked $formatted"
}
