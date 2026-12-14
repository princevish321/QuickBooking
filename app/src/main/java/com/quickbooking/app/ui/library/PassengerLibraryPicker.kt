package com.quickbooking.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quickbooking.app.data.local.PassengerLibraryStore
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.ui.theme.Glass
import com.quickbooking.app.ui.theme.GlassCard
import com.quickbooking.app.ui.theme.GlassInfoPill
import com.quickbooking.app.ui.theme.GlassPillRow

/**
 * Picker dialog over the master-passenger library. Tapping a row delivers
 * `master.toPassenger()` via [onPick]; the caller owns dismissing/updating its form
 * (lead wiring: FormEditor "insert from library" inserts at the chosen passenger slot).
 */
@Composable
fun PassengerLibraryPicker(
    library: PassengerLibraryStore,
    onDismiss: () -> Unit,
    onPick: (Passenger) -> Unit
) {
    val passengers by library.passengers.collectAsState()
    val loaded by library.isLoaded.collectAsState()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Glass.CanvasElevated,
        title = {
            Text("Pick Passenger", color = Glass.TextPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!loaded) {
                    Text(
                        text = "Loading passenger library\u2026",
                        color = Glass.TextSecondary,
                        fontSize = 13.sp
                    )
                } else if (passengers.isEmpty()) {
                    Text(
                        text = "No saved passengers yet. Open Home \u2192 Passenger Library to add new passengers, then pick them here in one tap.",
                        color = Glass.TextSecondary,
                        fontSize = 13.sp
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        items(passengers, key = { it.id }, contentType = { "master" }) { master ->
                            GlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { onPick(master.toPassenger()) }
                            ) {
                                Text(
                                    text = master.displayLabel().ifBlank { "Unnamed passenger" },
                                    color = Glass.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (master.name.isNotBlank() &&
                                    !master.name.equals(master.label, ignoreCase = true)
                                ) {
                                    Text(
                                        text = master.name,
                                        color = Glass.TextMuted,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                GlassPillRow {
                                    master.age?.let { age ->
                                        GlassInfoPill(
                                            text = "$age yrs",
                                            tone = Glass.Cyan,
                                            icon = Icons.Default.Person
                                        )
                                    }
                                    GlassInfoPill(text = master.gender, tone = Glass.TextPrimary)
                                    GlassInfoPill(text = master.berth, tone = Glass.PrimaryVariant)
                                    GlassInfoPill(text = master.meal, tone = Glass.TextSecondary)
                                }
                            }
                        }
                    }
                    Text(
                        text = "Tap a passenger to insert. Add new masters from Passenger Library on Home.",
                        color = Glass.TextMuted,
                        fontSize = 11.sp
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = Glass.TextSecondary)
            }
        }
    )
}
