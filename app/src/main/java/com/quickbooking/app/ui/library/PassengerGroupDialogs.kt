package com.quickbooking.app.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.data.model.PassengerGroup
import com.quickbooking.app.ui.theme.Glass
import com.quickbooking.app.ui.theme.GlassPillButton
import com.quickbooking.app.ui.theme.GlassTextField
import java.util.UUID

/**
 * Create/delete passenger groups over the saved passenger [library].
 *
 * Groups are listed first (with a Delete text button each); below them is the
 * inline create flow: a name field plus a checkbox list of library passengers.
 * At most 6 adult-ish passengers can be selected -- once 6 are checked, every
 * further unchecked adult checkbox is disabled. Saving builds a
 * [PassengerGroup] with `children = emptyList()` and hands it to [onSaveGroup];
 * the caller owns persisting it (and dismissing this dialog if desired).
 */
@Composable
fun PassengerGroupManagerDialog(
    groups: List<PassengerGroup>,
    library: List<Passenger>,
    onDismiss: () -> Unit,
    onSaveGroup: (PassengerGroup) -> Unit,
    onDeleteGroup: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }

    val selectedPassengers = library.filterIndexed { index, _ -> index in selectedIndices }
    val adultSelectedCount = selectedPassengers.count { it.isAdultish() }
    val canSave = name.isNotBlank() && adultSelectedCount > 0

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Glass.CanvasElevated,
        title = {
            Text(
                text = "Passenger Groups",
                color = Glass.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Saved groups",
                    color = Glass.Cyan,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (groups.isEmpty()) {
                    Text(
                        text = "No groups yet.",
                        color = Glass.TextMuted,
                        fontSize = 12.sp
                    )
                }
                groups.forEach { group ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = group.name.ifBlank { "Unnamed group" },
                                color = Glass.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = group.summaryText(),
                                color = Glass.TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        TextButton(onClick = { onDeleteGroup(group.id) }) {
                            Text("Delete", color = Glass.Error, fontSize = 12.sp)
                        }
                    }
                }

                HorizontalDivider(color = Glass.GlassStroke)

                Text(
                    text = "New group",
                    color = Glass.Cyan,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                GlassTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = "Group name"
                )
                Text(
                    text = "$adultSelectedCount/6 adults selected",
                    color = Glass.TextMuted,
                    fontSize = 11.sp
                )

                if (library.isEmpty()) {
                    Text(
                        text = "No passengers in library yet.",
                        color = Glass.TextMuted,
                        fontSize = 12.sp
                    )
                }
                library.forEachIndexed { index, passenger ->
                    val checked = index in selectedIndices
                    val enabled = checked || !passenger.isAdultish() || adultSelectedCount < 6
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = enabled) {
                                selectedIndices = if (checked) {
                                    selectedIndices - index
                                } else {
                                    selectedIndices + index
                                }
                            }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { newChecked ->
                                if (enabled) {
                                    selectedIndices = if (newChecked) {
                                        selectedIndices + index
                                    } else {
                                        selectedIndices - index
                                    }
                                }
                            },
                            enabled = enabled,
                            colors = CheckboxDefaults.colors(
                                checkedColor = Glass.Cyan,
                                uncheckedColor = Glass.TextMuted,
                                checkmarkColor = Glass.Canvas
                            )
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = passenger.name.ifBlank { "Unnamed passenger" },
                                color = if (enabled) Glass.TextPrimary else Glass.TextMuted,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subtitle = passenger.subtitleText()
                            if (subtitle.isNotBlank()) {
                                Text(
                                    text = subtitle,
                                    color = Glass.TextMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                if (library.any { !it.isAdultish() }) {
                    Text(
                        text = "Passengers under 5 aren't included in a group yet.",
                        color = Glass.TextMuted,
                        fontSize = 11.sp
                    )
                }

                GlassPillButton(
                    text = "Save Group",
                    onClick = {
                        onSaveGroup(
                            PassengerGroup(
                                id = UUID.randomUUID().toString(),
                                name = name.trim(),
                                passengers = selectedPassengers.filter { it.isAdultish() },
                                children = emptyList()
                            )
                        )
                        name = ""
                        selectedIndices = emptySet()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = canSave,
                    primary = true
                )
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

/**
 * Pick a saved passenger group to apply to the current form.
 * "Replace" calls `onPick(group, true)`, "Append" calls `onPick(group, false)`;
 * the caller owns applying the group (and dismissing this dialog if desired).
 */
@Composable
fun PassengerGroupPickerDialog(
    groups: List<PassengerGroup>,
    onDismiss: () -> Unit,
    onPick: (PassengerGroup, Boolean) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Glass.CanvasElevated,
        title = {
            Text(
                text = "Pick Passenger Group",
                color = Glass.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (groups.isEmpty()) {
                    Text(
                        text = "No passenger groups yet. Create one from the library first.",
                        color = Glass.TextSecondary,
                        fontSize = 13.sp
                    )
                }
                groups.forEach { group ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = group.name.ifBlank { "Unnamed group" },
                            color = Glass.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = group.summaryText(),
                            color = Glass.TextSecondary,
                            fontSize = 11.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassPillButton(
                                text = "Replace",
                                onClick = { onPick(group, true) },
                                primary = true
                            )
                            GlassPillButton(
                                text = "Append",
                                onClick = { onPick(group, false) }
                            )
                        }
                    }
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

/** "N pax", plus " (+M infants)" when the group carries any children/infants. */
private fun PassengerGroup.summaryText(): String = buildString {
    append("${passengers.size} pax")
    if (children.isNotEmpty()) {
        append(" (+${children.size} infants)")
    }
}

/** Adult-ish for grouping purposes: age unknown, or aged 5 and up (not an infant). */
private fun Passenger.isAdultish(): Boolean = (age ?: Int.MAX_VALUE) >= 5

private fun Passenger.subtitleText(): String =
    listOfNotNull(
        age?.let { "$it yrs" },
        gender.takeIf { it.isNotBlank() }
    ).joinToString(" \u00B7 ")
