package com.quickbooking.app.ui.rehearsal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quickbooking.app.ui.theme.Glass
import com.quickbooking.app.ui.webview.NtpClockSync
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val IST_ZONE: ZoneId = ZoneId.of("Asia/Kolkata")

private data class RehearsalPreset(
    val label: String,
    val hour: Int,
    val minute: Int,
    val second: Int
)

private val REHEARSAL_PRESETS = listOf(
    RehearsalPreset("09:59:50 AC", 9, 59, 50),
    RehearsalPreset("10:59:50 Non-AC", 10, 59, 50),
    RehearsalPreset("07:59:50 GN", 7, 59, 50)
)

/**
 * Next epoch-ms at which the IST wall clock reads [hour]:[minute]:[second]
 * (pure; unit-tested). Today's occurrence is used only when it is at least
 * 60s ahead of [nowEpochMs]; otherwise (already past, or inside the 60s
 * guard) tomorrow's occurrence is used, so a rehearsal always has a real
 * lead-in before the simulated trigger instead of firing instantly.
 */
internal fun nextOccurrenceEpochMs(
    nowEpochMs: Long,
    hour: Int,
    minute: Int,
    second: Int,
    zoneId: ZoneId = IST_ZONE
): Long {
    require(hour in 0..23) { "hour out of range: $hour" }
    require(minute in 0..59) { "minute out of range: $minute" }
    require(second in 0..59) { "second out of range: $second" }
    val now = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId)
    var candidate = ZonedDateTime.of(now.toLocalDate(), LocalTime.of(hour, minute, second), zoneId)
    if (candidate.toInstant().toEpochMilli() < nowEpochMs + 60_000L) {
        candidate = candidate.plusDays(1)
    }
    return candidate.toInstant().toEpochMilli()
}

/**
 * Small rehearsal-mode button: opens a dialog to simulate the clock at a
 * preset or custom IST time (wired through [NtpClockSync.simulateClockTo]),
 * or clear the simulation back to real time. Shows an active state while a
 * simulated offset is in effect.
 */
@Composable
fun RehearsalClockButton() {
    val simulatedOffsetMs by NtpClockSync.simulatedOffsetMs.collectAsState()
    var showDialog by remember { mutableStateOf(false) }

    TextButton(onClick = { showDialog = true }) {
        Text(
            text = if (simulatedOffsetMs != null) "⏱ Rehearsal ON" else "Rehearsal Clock",
            color = if (simulatedOffsetMs != null) Glass.Lightning else Glass.Cyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }

    if (showDialog) {
        RehearsalClockDialog(
            active = simulatedOffsetMs != null,
            onDismiss = { showDialog = false },
            onActivate = { hour, minute, second ->
                NtpClockSync.simulateClockTo(
                    nextOccurrenceEpochMs(System.currentTimeMillis(), hour, minute, second)
                )
                showDialog = false
            },
            onClear = {
                NtpClockSync.setSimulatedOffsetMs(null)
                showDialog = false
            }
        )
    }
}

@Composable
private fun RehearsalClockDialog(
    active: Boolean,
    onDismiss: () -> Unit,
    onActivate: (hour: Int, minute: Int, second: Int) -> Unit,
    onClear: () -> Unit
) {
    var selectedPreset by remember { mutableStateOf<Int?>(0) }
    var hourText by remember { mutableStateOf(REHEARSAL_PRESETS[0].hour.toString().padStart(2, '0')) }
    var minuteText by remember {
        mutableStateOf(REHEARSAL_PRESETS[0].minute.toString().padStart(2, '0'))
    }
    var secondText by remember {
        mutableStateOf(REHEARSAL_PRESETS[0].second.toString().padStart(2, '0'))
    }

    val hour = hourText.toIntOrNull()
    val minute = minuteText.toIntOrNull()
    val second = secondText.toIntOrNull()
    val valid = hour != null && hour in 0..23 &&
        minute != null && minute in 0..59 &&
        second != null && second in 0..59

    var activeClockText by remember { mutableStateOf("") }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        val fmt = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ENGLISH).withZone(IST_ZONE)
        while (true) {
            activeClockText = fmt.format(Instant.ofEpochMilli(NtpClockSync.correctedNowMs()))
            delay(1_000L)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Glass.CanvasElevated,
        title = {
            Text(
                text = "Rehearsal Clock",
                color = Glass.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Simulate the IST clock at a booking-window time, " +
                        "then watch the real trigger fire against it. The real " +
                        "clock offset is untouched and resumes on Clear.",
                    color = Glass.TextSecondary,
                    fontSize = 13.sp
                )
                if (active) {
                    Text(
                        text = "Rehearsal ACTIVE — simulated time $activeClockText IST",
                        color = Glass.Lightning,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                REHEARSAL_PRESETS.forEachIndexed { index, preset ->
                    val selected = selectedPreset == index
                    OutlinedButton(
                        onClick = {
                            selectedPreset = index
                            hourText = preset.hour.toString().padStart(2, '0')
                            minuteText = preset.minute.toString().padStart(2, '0')
                            secondText = preset.second.toString().padStart(2, '0')
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "${if (selected) "● " else "○ "}${preset.label}",
                            color = if (selected) Glass.Lightning else Glass.TextPrimary,
                            fontSize = 13.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Custom IST time",
                    color = Glass.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeField(
                        label = "HH",
                        value = hourText,
                        isError = hour == null || hour !in 0..23,
                        onValueChange = { hourText = it; selectedPreset = null }
                    )
                    TimeField(
                        label = "MM",
                        value = minuteText,
                        isError = minute == null || minute !in 0..59,
                        onValueChange = { minuteText = it; selectedPreset = null }
                    )
                    TimeField(
                        label = "SS",
                        value = secondText,
                        isError = second == null || second !in 0..59,
                        onValueChange = { secondText = it; selectedPreset = null }
                    )
                }
                if (!valid) {
                    Text(
                        text = "Enter HH 00-23, MM/SS 00-59.",
                        color = Glass.Error,
                        fontSize = 12.sp
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = { onActivate(hour ?: 0, minute ?: 0, second ?: 0) }
            ) {
                Text("Activate", color = Glass.Cyan, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row {
                if (active) {
                    TextButton(onClick = onClear) {
                        Text("Clear", color = Glass.Error, fontWeight = FontWeight.SemiBold)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = Glass.TextSecondary)
                }
            }
        }
    )
}

@Composable
private fun TimeField(
    label: String,
    value: String,
    isError: Boolean,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            onValueChange(raw.filter { it.isDigit() }.take(2))
        },
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.width(76.dp)
    )
}
