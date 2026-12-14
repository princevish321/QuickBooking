package com.quickbooking.app.ui.library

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quickbooking.app.data.local.PassengerLibraryStore
import com.quickbooking.app.data.model.BookingOptions
import com.quickbooking.app.data.model.MasterPassenger
import com.quickbooking.app.ui.theme.Glass
import com.quickbooking.app.ui.theme.GlassAmbientBackground
import com.quickbooking.app.ui.theme.GlassAppEmblem
import com.quickbooking.app.ui.theme.GlassBanner
import com.quickbooking.app.ui.theme.GlassCard
import com.quickbooking.app.ui.theme.GlassDropdown
import com.quickbooking.app.ui.theme.GlassIconButton
import com.quickbooking.app.ui.theme.GlassInfoPill
import com.quickbooking.app.ui.theme.GlassPillButton
import com.quickbooking.app.ui.theme.GlassPillRow
import com.quickbooking.app.ui.theme.GlassSectionHeader
import com.quickbooking.app.ui.theme.GlassTextField
import com.quickbooking.app.ui.theme.GlassToggleChip
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class PassengerLibraryViewModel(
    private val store: PassengerLibraryStore
) : ViewModel() {

    val passengers: StateFlow<List<MasterPassenger>> = store.passengers
    val isLoaded: StateFlow<Boolean> = store.isLoaded
    val storageError: StateFlow<String?> = store.storageError

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    fun save(master: MasterPassenger) {
        viewModelScope.launch {
            val saved = store.upsert(master)
            _notice.value = if (saved != null) {
                "Saved '${saved.displayLabel()}' to library"
            } else {
                "Could not save passenger"
            }
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            _notice.value = if (store.delete(id)) "Deleted passenger" else "Delete failed"
        }
    }

    fun consumeNotice() {
        _notice.value = null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PassengerLibraryScreen(
    viewModel: PassengerLibraryViewModel,
    onBack: (() -> Unit)? = null
) {
    val passengers by viewModel.passengers.collectAsState()
    val loaded by viewModel.isLoaded.collectAsState()
    val storageError by viewModel.storageError.collectAsState()
    val notice by viewModel.notice.collectAsState()

    var draft by remember { mutableStateOf<MasterPassenger?>(null) }
    var draftIsNew by remember { mutableStateOf(false) }
    var dialogSession by remember { mutableIntStateOf(0) }
    var pendingDelete by remember { mutableStateOf<MasterPassenger?>(null) }
    var showGroups by remember { mutableStateOf(false) }
    val groupsContext = androidx.compose.ui.platform.LocalContext.current
    val groupStore = remember(groupsContext) {
        (groupsContext.applicationContext as? com.quickbooking.app.QuickBookingApp)
            ?.container?.passengerGroups
    }
    val savedGroups by groupStore?.groups?.collectAsState()
        ?: remember { mutableStateOf(emptyList<com.quickbooking.app.data.model.PassengerGroup>()) }
    val groupsScope = androidx.compose.runtime.rememberCoroutineScope()

    fun openEditor(master: MasterPassenger, isNew: Boolean = false) {
        draft = master
        draftIsNew = isNew
        dialogSession++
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
                            Spacer(modifier = Modifier.size(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Passenger Library",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Glass.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Reusable passengers for faster form filling",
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
                            text = "Groups",
                            onClick = { showGroups = true },
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        GlassPillButton(
                            text = "Add",
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            primary = true,
                            onClick = { openEditor(MasterPassenger(), isNew = true) },
                            modifier = Modifier.padding(end = 12.dp)
                        )
                    }
                )
            }
        ) { padding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                storageError?.let { err ->
                    item(key = "storageError") {
                        GlassBanner(text = err, tone = Glass.Error, title = "Storage Notice")
                    }
                }
                notice?.let { msg ->
                    item(key = "notice") {
                        GlassBanner(text = msg, tone = Glass.Cyan)
                    }
                }

                item(key = "header") {
                    GlassSectionHeader(
                        title = "Saved Passengers",
                        subtitle = if (passengers.isEmpty()) {
                            "No masters saved yet"
                        } else {
                            "${passengers.size} saved • tap a card to edit"
                        },
                        trailing = {
                            if (passengers.isNotEmpty()) {
                                GlassInfoPill(text = "${passengers.size}", tone = Glass.Cyan)
                            }
                        }
                    )
                }

                if (!loaded) {
                    item(key = "loading") {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Loading passenger library\u2026",
                                color = Glass.TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }
                } else if (passengers.isEmpty()) {
                    item(key = "empty") {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "No saved passengers yet",
                                color = Glass.TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Save passengers you travel with often — name, age, berth, meal and ID — then pick them into a form in one tap.",
                                color = Glass.TextSecondary,
                                fontSize = 12.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            GlassPillButton(
                                text = "Add Passenger",
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                },
                                primary = true,
                                onClick = { openEditor(MasterPassenger(), isNew = true) }
                            )
                        }
                    }
                } else {
                    items(passengers, key = { it.id }, contentType = { "master" }) { master ->
                        MasterPassengerCard(
                            master = master,
                            onEdit = { openEditor(master) },
                            onDelete = { pendingDelete = master }
                        )
                    }
                }

                item(key = "spacer") { Spacer(modifier = Modifier.height(8.dp)) }
            }
        }
    }

    draft?.let { initial ->
        PassengerFormDialog(
            key = dialogSession,
            initial = initial,
            isNew = draftIsNew,
            onDismiss = { draft = null },
            onSave = { master ->
                viewModel.save(master)
                draft = null
            }
        )
    }

    if (showGroups && groupStore != null) {
        PassengerGroupManagerDialog(
            groups = savedGroups,
            library = passengers.map { it.toPassenger() },
            onDismiss = { showGroups = false },
            onSaveGroup = { group ->
                groupsScope.launch { groupStore.save(group) }
            },
            onDeleteGroup = { id ->
                groupsScope.launch { groupStore.delete(id) }
            }
        )
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = Glass.CanvasElevated,
            title = { Text("Delete Passenger?", color = Glass.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Delete '${target.displayLabel()}' from the library? This action cannot be undone.",
                    color = Glass.TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(target.id)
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
}

@Composable
private fun MasterPassengerCard(
    master: MasterPassenger,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onEdit
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = master.displayLabel().ifBlank { "Unnamed passenger" },
                    color = Glass.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (master.name.isNotBlank() && !master.name.equals(master.label, ignoreCase = true)) {
                    Text(
                        text = master.name,
                        color = Glass.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassIconButton(
                    icon = Icons.Default.Edit,
                    contentDescription = "Edit passenger",
                    tint = Glass.TextSecondary,
                    onClick = onEdit
                )
                GlassIconButton(
                    icon = Icons.Default.Delete,
                    contentDescription = "Delete passenger",
                    tint = Glass.Error,
                    onClick = onDelete
                )
            }
        }

        GlassPillRow {
            master.age?.let { age ->
                GlassInfoPill(text = "$age yrs", tone = Glass.Cyan, icon = Icons.Default.Person)
            }
            GlassInfoPill(text = master.gender, tone = Glass.TextPrimary)
            GlassInfoPill(text = master.berth, tone = Glass.PrimaryVariant)
            GlassInfoPill(text = master.meal, tone = Glass.TextSecondary)
            if (master.idType.isNotBlank()) {
                GlassInfoPill(text = master.idType, tone = Glass.TextMuted)
            }
            if (master.nationality.isNotBlank() && !master.nationality.equals("India", ignoreCase = true)) {
                GlassInfoPill(text = master.nationality, tone = Glass.TextMuted)
            }
        }
    }
}

@Composable
private fun PassengerFormDialog(
    key: Int,
    initial: MasterPassenger,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (MasterPassenger) -> Unit
) {
    var label by remember(key) { mutableStateOf(initial.label) }
    var name by remember(key) { mutableStateOf(initial.name) }
    var ageText by remember(key) { mutableStateOf(initial.age?.toString().orEmpty()) }
    var gender by remember(key) { mutableStateOf(initial.gender.ifBlank { "Male" }) }
    var berth by remember(key) { mutableStateOf(initial.berth.ifBlank { "No Preference" }) }
    var meal by remember(key) { mutableStateOf(initial.meal.ifBlank { "No Food" }) }
    var nationality by remember(key) { mutableStateOf(initial.nationality.ifBlank { "India" }) }
    var idType by remember(key) { mutableStateOf(initial.idType.ifBlank { BookingOptions.ID_TYPES.first() }) }
    var idNumber by remember(key) { mutableStateOf(initial.idNumber) }
    var concession by remember(key) { mutableStateOf(initial.concession) }
    var optBerth by remember(key) { mutableStateOf(initial.optBerth) }
    var bedRoll by remember(key) { mutableStateOf(initial.bedRoll) }

    val concessionOptions = remember {
        listOf("", "No Concession") + BookingOptions.SENIOR_CONCESSIONS + BookingOptions.HP_CONCESSIONS
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Glass.CanvasElevated,
        title = {
            Text(
                text = if (isNew) "Add Passenger" else "Edit Passenger",
                color = Glass.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = "Label (e.g. Mom)",
                    pillLabel = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = "Name",
                        modifier = Modifier.weight(1.55f),
                        pillLabel = true
                    )
                    GlassTextField(
                        value = ageText,
                        onValueChange = { ageText = it.filter { c -> c.isDigit() }.take(3) },
                        label = "Age",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(0.55f),
                        pillLabel = true
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassDropdown(
                        label = "Gender",
                        options = BookingOptions.GENDERS,
                        selected = gender,
                        onSelected = { gender = it },
                        modifier = Modifier.weight(1f),
                        pillLabel = true
                    )
                    GlassDropdown(
                        label = "Berth",
                        options = BookingOptions.BERTHS,
                        selected = berth,
                        onSelected = { berth = it },
                        modifier = Modifier.weight(1f),
                        pillLabel = true
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassDropdown(
                        label = "Meal",
                        options = BookingOptions.MEALS,
                        selected = meal,
                        onSelected = { meal = it },
                        modifier = Modifier.weight(1f),
                        pillLabel = true
                    )
                    GlassDropdown(
                        label = "Nationality",
                        options = BookingOptions.NATIONALITIES,
                        selected = nationality,
                        onSelected = { nationality = it },
                        modifier = Modifier.weight(1f),
                        pillLabel = true
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassDropdown(
                        label = "ID Type",
                        options = BookingOptions.ID_TYPES,
                        selected = idType,
                        onSelected = { idType = it },
                        modifier = Modifier.weight(1f),
                        pillLabel = true
                    )
                    GlassTextField(
                        value = idNumber,
                        onValueChange = { idNumber = it },
                        label = "ID Number",
                        modifier = Modifier.weight(1f),
                        pillLabel = true
                    )
                }
                GlassDropdown(
                    label = "Concession",
                    options = concessionOptions,
                    selected = concession,
                    onSelected = { concession = it },
                    labelMapper = { it.ifBlank { "None" } },
                    modifier = Modifier.fillMaxWidth(),
                    pillLabel = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassToggleChip(
                        label = "Opt Berth",
                        checked = optBerth,
                        onCheckedChange = { optBerth = it },
                        modifier = Modifier.weight(1f)
                    )
                    GlassToggleChip(
                        label = "Bed Roll",
                        checked = bedRoll,
                        onCheckedChange = { bedRoll = it },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(
                        initial.copy(
                            label = label.trim().ifBlank { name.trim() },
                            name = name.trim(),
                            age = ageText.toIntOrNull(),
                            gender = gender,
                            berth = berth,
                            meal = meal,
                            nationality = nationality,
                            idType = idType,
                            idNumber = idNumber.trim(),
                            concession = concession,
                            optBerth = optBerth,
                            bedRoll = bedRoll
                        )
                    )
                }
            ) {
                Text("Save", color = Glass.Cyan, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Glass.TextSecondary)
            }
        }
    )
}
