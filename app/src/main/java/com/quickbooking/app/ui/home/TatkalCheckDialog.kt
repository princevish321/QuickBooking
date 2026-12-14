package com.quickbooking.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quickbooking.app.ui.theme.Glass
import com.quickbooking.app.ui.theme.GlassPillButton

/**
 * Tatkal pre-flight checklist dialog.
 *
 * [TatkalCheckItem] / [TatkalFix] are defined alongside this dialog in
 * `ui/home/TatkalCheck.kt` (same package) and are used as-is here.
 * Tapping a row's fix pill forwards the item's [TatkalFix] via [onFix];
 * the caller owns performing the fix and dismissing/updating the dialog.
 */
@Composable
fun TatkalCheckDialog(
    items: List<TatkalCheckItem>,
    loading: Boolean,
    onDismiss: () -> Unit,
    onFix: (TatkalFix) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Glass.CanvasElevated,
        title = {
            Text(
                text = "Tatkal Check",
                color = Glass.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            if (loading) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
                ) {
                    CircularProgressIndicator(color = Glass.Cyan)
                    Text(
                        text = "Running Tatkal checks\u2026",
                        color = Glass.TextSecondary,
                        fontSize = 13.sp
                    )
                }
            } else if (items.isEmpty()) {
                Text(
                    text = "No Tatkal checks to show.",
                    color = Glass.TextMuted,
                    fontSize = 13.sp
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 440.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items.forEach { item ->
                        val (icon, iconColor) = when (item.ok) {
                            true -> "\u2713" to Glass.Emerald
                            false -> "\u26A0" to Glass.Amber
                            null -> "\u2022" to Glass.TextMuted
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = icon,
                                color = iconColor,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(28.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.label,
                                    color = Glass.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (item.detail.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = item.detail,
                                        color = if (item.ok == false) Glass.Error else Glass.TextMuted,
                                        fontSize = 11.sp
                                    )
                                }
                                if (item.fix != TatkalFix.NONE) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    GlassPillButton(
                                        text = tatkalFixLabel(item.fix),
                                        onClick = { onFix(item.fix) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = Glass.Cyan)
            }
        }
    )
}

private fun tatkalFixLabel(fix: TatkalFix): String = when (fix) {
    TatkalFix.ASSIGN_PROXIES -> "Auto-Assign Proxies"
    TatkalFix.OPEN_LAUNCHER_STAGGER -> "Open Launcher"
    TatkalFix.SYNC_CLOCK -> "Sync Clock"
    TatkalFix.OPEN_BATTERY_SETTINGS -> "Fix Battery"
    TatkalFix.NONE -> ""
}
