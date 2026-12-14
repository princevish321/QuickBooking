package com.quickbooking.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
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
import com.quickbooking.app.QuickBookingApp
import com.quickbooking.app.data.model.BookingOptions
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.domain.Validation
import com.quickbooking.app.ui.slots.SlotPickerDialog
import kotlinx.coroutines.delay
import com.quickbooking.app.ui.theme.Glass
import com.quickbooking.app.ui.theme.GlassAmbientBackground
import com.quickbooking.app.ui.theme.GlassAppEmblem
import com.quickbooking.app.ui.theme.GlassBanner
import com.quickbooking.app.ui.theme.GlassCard
import com.quickbooking.app.ui.theme.GlassInfoPill
import com.quickbooking.app.ui.theme.GlassPillButton
import com.quickbooking.app.ui.theme.GlassSectionHeader
import com.quickbooking.app.ui.theme.GlassTextField

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormsListScreen(
    viewModel: HomeViewModel,
    onBack: (() -> Unit)? = null,
    onEdit: (String) -> Unit,
    onSearch: (String) -> Unit,
    onBook: (String) -> Unit
) {
    val forms by viewModel.savedForms.collectAsState()
    val formsLoaded by viewModel.isLoaded.collectAsState()
    val storageError by viewModel.storageError.collectAsState()
    val createdId by viewModel.createdFormId.collectAsState()
    val notice by viewModel.notice.collectAsState()

    var showCreateDialog by remember { mutableStateOf(false) }
    var newFormName by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<BookingProfile?>(null) }
    var validationAlert by remember { mutableStateOf<Pair<BookingProfile, List<String>>?>(null) }
    var tatkalWaitPrompt by remember { mutableStateOf<Pair<BookingProfile, String>?>(null) }
    var slotPickerFor by remember { mutableStateOf<BookingProfile?>(null) }
    val context = LocalContext.current
    val container = (context.applicationContext as QuickBookingApp).container

    LaunchedEffect(createdId) {
        val id = createdId ?: return@LaunchedEffect
        viewModel.consumeCreatedForm()
        onEdit(id)
    }

    LaunchedEffect(notice) {
        if (notice != null) {
            delay(3000)
            viewModel.consumeNotice()
        }
    }

    GlassAmbientBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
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
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Saved Booking Forms",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Glass.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Pick a form, edit details, or launch booking",
                                    fontSize = 11.sp,
                                    color = Glass.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    actions = {
                        GlassPillButton(
                            text = "New",
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            primary = true,
                            onClick = {
                                newFormName = ""
                                showCreateDialog = true
                            },
                            modifier = Modifier.padding(end = 12.dp)
                        )
                    }
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                storageError?.let { err ->
                    GlassBanner(text = err, tone = Glass.Error, title = "Storage Notice")
                }

                notice?.let { msg ->
                    GlassBanner(text = msg, tone = Glass.Cyan)
                }

                GlassSectionHeader(
                    title = "Your Forms",
                    subtitle = if (forms.isEmpty()) {
                        "No forms stored yet"
                    } else {
                        "Tap a card to edit • Book Now starts IRCTC auto-fill"
                    },
                    trailing = {
                        if (forms.isNotEmpty()) {
                            GlassInfoPill(text = "${forms.size}", tone = Glass.Cyan)
                        }
                    }
                )

                if (!formsLoaded) {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Loading saved forms…",
                            color = Glass.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                } else if (forms.isEmpty()) {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "No saved forms yet",
                            color = Glass.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Create a booking form to store stations, train, quota, passengers, and GST details locally.",
                            color = Glass.TextSecondary,
                            fontSize = 12.sp
                        )
                        GlassPillButton(
                            text = "Create New Form",
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            primary = true,
                            onClick = {
                                newFormName = ""
                                showCreateDialog = true
                            }
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(forms, key = { it.id }, contentType = { "form" }) { profile ->
                            SavedFormCard(
                                profile = profile,
                                onEdit = { onEdit(profile.id) },
                                onSearch = { onSearch(profile.id) },
                                onBook = {
                                    when (val decision = evaluateBookGate(profile)) {
                                        BookGateDecision.Proceed -> onBook(profile.id)
                                        is BookGateDecision.Invalid -> validationAlert = profile to decision.errors
                                        is BookGateDecision.TatkalWait -> tatkalWaitPrompt = profile to decision.message
                                    }
                                },
                                onDuplicate = { viewModel.duplicateForm(profile.id) },
                                onDelete = { pendingDelete = profile },
                                onSlot = { slotPickerFor = profile }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = Glass.CanvasElevated,
            title = { Text("New Booking Form", color = Glass.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Give your booking form a memorable name:", color = Glass.TextSecondary, fontSize = 12.sp)
                    GlassTextField(
                        value = newFormName,
                        onValueChange = { newFormName = it },
                        label = "Form Name (e.g. TEST_FORM)"
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showCreateDialog = false
                    viewModel.createForm(newFormName)
                }) {
                    Text("Create", color = Glass.Cyan, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Cancel", color = Glass.TextSecondary)
                }
            }
        )
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = Glass.CanvasElevated,
            title = { Text("Delete Saved Form?", color = Glass.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Delete '${target.name}'? This action cannot be undone.",
                    color = Glass.TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteForm(target.id)
                    pendingDelete = null
                }) {
                    Text("Delete", color = Glass.Error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel", color = Glass.TextSecondary)
                }
            }
        )
    }

    validationAlert?.let { (target, errs) ->
        val onlyTrainMissing = Validation.validate(target).isEmpty()
        AlertDialog(
            onDismissRequest = { validationAlert = null },
            containerColor = Glass.CanvasElevated,
            title = { Text("Complete Form Before Booking", color = Glass.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    errs.joinToString("\n• ", prefix = "• "),
                    color = Glass.TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    validationAlert = null
                    if (onlyTrainMissing) onSearch(target.id) else onEdit(target.id)
                }) {
                    Text(
                        text = if (onlyTrainMissing) "Search Trains" else "Open Form",
                        color = Glass.Cyan,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { validationAlert = null }) {
                    Text("Close", color = Glass.TextSecondary)
                }
            }
        )
    }

    tatkalWaitPrompt?.let { (target, message) ->
        AlertDialog(
            onDismissRequest = { tatkalWaitPrompt = null },
            containerColor = Glass.CanvasElevated,
            title = { Text("Tatkal Booking Notice", color = Glass.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    message,
                    color = Glass.TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    tatkalWaitPrompt = null
                    onBook(target.id)
                }) {
                    Text("Continue", color = Glass.Cyan, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { tatkalWaitPrompt = null }) {
                    Text("Cancel", color = Glass.TextSecondary)
                }
            }
        )
    }

    slotPickerFor?.let { target ->
        SlotPickerDialog(
            store = container.slotConfigs,
            profiles = container.profiles,
            formId = target.id,
            formName = target.name,
            onDismiss = { slotPickerFor = null },
            onLaunched = { slotPickerFor = null }
        )
    }
}
