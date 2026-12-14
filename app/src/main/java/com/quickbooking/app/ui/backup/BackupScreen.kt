package com.quickbooking.app.ui.backup

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quickbooking.app.data.local.AppLockStore
import com.quickbooking.app.data.local.BackupCodec
import com.quickbooking.app.data.local.BackupManager
import com.quickbooking.app.data.local.ImportResult
import com.quickbooking.app.ui.theme.AnimatedTabs
import com.quickbooking.app.ui.theme.Glass
import com.quickbooking.app.ui.theme.GlassAmbientBackground
import com.quickbooking.app.ui.theme.GlassAppEmblem
import com.quickbooking.app.ui.theme.GlassBanner
import com.quickbooking.app.ui.theme.GlassCard
import com.quickbooking.app.ui.theme.GlassPillButton
import com.quickbooking.app.ui.theme.GlassSectionHeader
import com.quickbooking.app.ui.theme.GlassTextField
import com.quickbooking.app.ui.theme.GlassToggleChip
import com.quickbooking.app.ui.theme.LayoutPrefs
import com.quickbooking.app.ui.theme.LayoutStyle
import com.quickbooking.app.ui.theme.ShapeTokens
import com.quickbooking.app.ui.theme.ThemeMode
import com.quickbooking.app.ui.theme.ThemePrefs
import com.quickbooking.app.ui.theme.rememberResponsiveMetrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BackupViewModel(
    private val manager: BackupManager,
    private val appLock: AppLockStore
) : ViewModel() {

    val appLockEnabled: StateFlow<Boolean> = appLock.enabled

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _messageIsError = MutableStateFlow(false)
    val messageIsError: StateFlow<Boolean> = _messageIsError.asStateFlow()

    fun setAppLockEnabled(value: Boolean) {
        viewModelScope.launch {
            appLock.setEnabled(value)
        }
    }

    /** Builds the password-encrypted backup envelope (all heavy work on IO). */
    suspend fun buildEncryptedBackup(password: String): String = withContext(Dispatchers.IO) {
        _busy.value = true
        try {
            BackupCodec.encrypt(manager.exportBackupJson(), password)
        } finally {
            _busy.value = false
        }
    }

    /**
     * Decrypts [fileText] (IO) and merges it via [BackupManager]. Wrong-password /
     * corruption surfaces as [BackupCodec.WRONG_PASSWORD_MESSAGE] in [message].
     */
    suspend fun importEncryptedBackup(fileText: String, password: String): Result<ImportResult> =
        withContext(Dispatchers.IO) {
            _busy.value = true
            try {
                val plain = BackupCodec.decrypt(fileText, password)
                val result = manager.importBackupJson(plain)
                result.fold(
                    onSuccess = { counts ->
                        _messageIsError.value = false
                        _message.value = "Imported ${counts.profileCount} form(s), " +
                            "${counts.idCount} IRCTC ID(s), ${counts.passengerCount} passenger(s)"
                    },
                    onFailure = { ex ->
                        _messageIsError.value = true
                        _message.value = ex.message ?: "Import failed"
                    }
                )
                result
            } catch (ex: IllegalArgumentException) {
                _messageIsError.value = true
                _message.value = ex.message ?: BackupCodec.WRONG_PASSWORD_MESSAGE
                Result.failure(ex)
            } finally {
                _busy.value = false
            }
        }

    fun showMessage(text: String, isError: Boolean = false) {
        _messageIsError.value = isError
        _message.value = text
    }

    fun consumeMessage() {
        _message.value = null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(
    viewModel: BackupViewModel,
    onBack: (() -> Unit)? = null,
    // Theme selector wiring: AppNavHost passes its hoisted [themeMode] +
    // setter so this row, the header toggle and the applied palette all
    // share one state. When [themeMode] is null (standalone callers) the
    // selector self-manages from ThemePrefs instead — same persistence,
    // no host callback needed. Defaults keep the old signature compatible.
    themeMode: ThemeMode? = null,
    onThemeModeChange: (ThemeMode) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val busy by viewModel.busy.collectAsState()
    val message by viewModel.message.collectAsState()
    val messageIsError by viewModel.messageIsError.collectAsState()
    val appLockEnabled by viewModel.appLockEnabled.collectAsState()
    val metrics = rememberResponsiveMetrics()

    // Self-managed fallback for the theme selector when the host does not
    // hoist the mode (themeMode == null); initialised from ThemePrefs.
    var localThemeMode by remember { mutableStateOf(ThemePrefs.load(context)) }
    val effectiveThemeMode = themeMode ?: localThemeMode
    fun selectThemeMode(mode: ThemeMode) {
        localThemeMode = mode
        ThemePrefs.save(context, mode)
        onThemeModeChange(mode)
    }

    // Layout selector state: shared LayoutPrefs flow (seeded by
    // LayoutPrefs.initFromPrefs in QuickBookingApp/AppNavHost); save()
    // updates the flow so the hoisted QuickBookingTheme recomposes.
    val layoutStyle by LayoutPrefs.layoutFlow.collectAsState()

    var exportPassword by remember { mutableStateOf("") }
    var exportConfirm by remember { mutableStateOf("") }
    var exportError by remember { mutableStateOf<String?>(null) }
    var exportPwVisible by remember { mutableStateOf(false) }
    var pendingExportPassword by remember { mutableStateOf<String?>(null) }

    var importPassword by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }
    var importPwVisible by remember { mutableStateOf(false) }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        val password = pendingExportPassword
        pendingExportPassword = null
        if (uri == null) return@rememberLauncherForActivityResult
        if (password.isNullOrBlank()) {
            viewModel.showMessage("Export cancelled", isError = true)
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            try {
                val encrypted = viewModel.buildEncryptedBackup(password)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(encrypted.toByteArray(Charsets.UTF_8))
                    } ?: throw IllegalStateException("Could not open the chosen file for writing")
                }
                viewModel.showMessage("Encrypted backup saved")
            } catch (ex: Exception) {
                viewModel.showMessage(ex.message ?: "Export failed", isError = true)
            }
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (importPassword.isBlank()) {
            importError = "Enter the backup password before importing"
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                        ?: throw IllegalStateException("Could not open the chosen file")
                }
                if (!BackupCodec.isBackupEnvelope(text)) {
                    viewModel.showMessage(
                        "Not a QuickBooking encrypted backup file",
                        isError = true
                    )
                    return@launch
                }
                viewModel.importEncryptedBackup(text, importPassword)
            } catch (ex: Exception) {
                viewModel.showMessage(ex.message ?: "Import failed", isError = true)
            }
        }
    }

    LaunchedEffect(message) {
        if (message != null) {
            kotlinx.coroutines.delay(6000)
            viewModel.consumeMessage()
        }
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
                                    text = "Backup & Security",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Glass.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Encrypted backup • app lock",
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
                message?.let { msg ->
                    item(key = "message") {
                        GlassBanner(
                            text = msg,
                            tone = if (messageIsError) Glass.Error else Glass.Emerald
                        )
                    }
                }

                item(key = "theme") {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        GlassSectionHeader(
                            title = "Appearance",
                            subtitle = "Theme applies instantly, app-wide"
                        )
                        AnimatedTabs(
                            tabs = listOf("System", "Light", "Dark"),
                            selectedIndex = effectiveThemeMode.ordinal,
                            onSelect = { index -> selectThemeMode(ThemeMode.entries[index]) }
                        )
                        Text(
                            text = "System follows your Android day/night setting. The sun/moon pill in the top bar toggles Light/Dark in one tap.",
                            color = Glass.TextSecondary,
                            fontSize = 12.sp
                        )
                        Text(
                            text = "Layout Style",
                            color = Glass.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        LayoutStyle.entries.forEach { style ->
                            val selectedStyle = style == layoutStyle
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(ShapeTokens.card)
                                    .background(
                                        if (selectedStyle) Glass.Primary.copy(alpha = 0.28f)
                                        else Glass.GlassTop.copy(alpha = 0.45f),
                                        ShapeTokens.card
                                    )
                                    .border(
                                        1.dp,
                                        if (selectedStyle) Glass.Cyan.copy(alpha = 0.55f)
                                        else Glass.GlassStroke,
                                        ShapeTokens.card
                                    )
                                    .clickable { LayoutPrefs.save(context, style) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = style.label,
                                        color = if (selectedStyle) Glass.TextPrimary else Glass.TextSecondary,
                                        fontSize = 13.sp,
                                        fontWeight = if (selectedStyle) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = style.subtitle,
                                        color = Glass.TextSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (selectedStyle) {
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text(
                                        text = "On",
                                        color = Glass.Cyan,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "appLock") {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        GlassSectionHeader(
                            title = "App Lock",
                            subtitle = "Require fingerprint / face / device PIN on launch"
                        )
                        Text(
                            text = "When on, QuickBooking locks after being backgrounded for over 2 minutes. Unlocking uses your device biometrics or screen lock — no separate app PIN is stored.",
                            color = Glass.TextSecondary,
                            fontSize = 12.sp
                        )
                        GlassToggleChip(
                            label = "Require unlock on launch",
                            checked = appLockEnabled,
                            onCheckedChange = { viewModel.setAppLockEnabled(it) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                item(key = "paymentPermissions") {
                    val settingsOtp by com.quickbooking.app.ui.payment.PaymentAssistPrefs.otpFlow.collectAsState()
                    com.quickbooking.app.ui.payment.PaymentPermissionsSection(
                        otpChecked = settingsOtp,
                        onOtpCheckedChange = { on ->
                            com.quickbooking.app.ui.payment.PaymentAssistPrefs.setOtpEnabled(
                                context, on
                            )
                        }
                    )
                }

                item(key = "export") {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        GlassSectionHeader(
                            title = "Export Backup",
                            subtitle = "Forms, IRCTC IDs & passenger library — password encrypted"
                        )
                        Text(
                            text = "The file is encrypted with your password (PBKDF2 + AES-GCM). Keep the password safe — it cannot be recovered.",
                            color = Glass.TextSecondary,
                            fontSize = 12.sp
                        )
                        PasswordField(
                            value = exportPassword,
                            onValueChange = {
                                exportPassword = it
                                exportError = null
                            },
                            label = "Backup Password",
                            visible = exportPwVisible,
                            onToggleVisible = { exportPwVisible = !exportPwVisible }
                        )
                        PasswordField(
                            value = exportConfirm,
                            onValueChange = {
                                exportConfirm = it
                                exportError = null
                            },
                            label = "Confirm Password",
                            visible = exportPwVisible,
                            onToggleVisible = { exportPwVisible = !exportPwVisible }
                        )
                        exportError?.let { err ->
                            Text(text = err, color = Glass.Error, fontSize = 12.sp)
                        }
                        GlassPillButton(
                            text = if (busy) "Working\u2026" else "Export Encrypted Backup",
                            enabled = !busy,
                            primary = true,
                            leadingIcon = {
                                if (busy) {
                                    // Inherits GlassPillButton content ink
                                    // (LocalContentColor); no hardcoded color.
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            },
                            onClick = {
                                when {
                                    exportPassword.length < 6 -> {
                                        exportError = "Use at least 6 characters"
                                    }
                                    exportPassword != exportConfirm -> {
                                        exportError = "Passwords do not match"
                                    }
                                    else -> {
                                        exportError = null
                                        pendingExportPassword = exportPassword
                                        createDocumentLauncher.launch("quickbooking-backup.json")
                                    }
                                }
                            }
                        )
                    }
                }

                item(key = "import") {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        GlassSectionHeader(
                            title = "Import Backup",
                            subtitle = "Merges into your data — nothing is deleted"
                        )
                        Text(
                            text = "Pick a QuickBooking backup file and enter its password. Forms merge by ID, IRCTC IDs by username, passengers by ID — importing twice is safe.",
                            color = Glass.TextSecondary,
                            fontSize = 12.sp
                        )
                        PasswordField(
                            value = importPassword,
                            onValueChange = {
                                importPassword = it
                                importError = null
                            },
                            label = "Backup Password",
                            visible = importPwVisible,
                            onToggleVisible = { importPwVisible = !importPwVisible }
                        )
                        importError?.let { err ->
                            Text(text = err, color = Glass.Error, fontSize = 12.sp)
                        }
                        GlassPillButton(
                            text = if (busy) "Working\u2026" else "Choose Backup File",
                            enabled = !busy,
                            primary = true,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            onClick = {
                                if (importPassword.isBlank()) {
                                    importError = "Enter the backup password first"
                                } else {
                                    importError = null
                                    openDocumentLauncher.launch(
                                        arrayOf("application/json", "text/*", "*/*")
                                    )
                                }
                            }
                        )
                    }
                }

                item(key = "spacer") { Spacer(modifier = Modifier.height(8.dp)) }
            }
        }
    }
}

@Composable
private fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    visible: Boolean,
    onToggleVisible: () -> Unit
) {
    GlassTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        visualTransformation = if (visible) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        trailingIcon = {
            IconButton(onClick = onToggleVisible) {
                Text(
                    text = if (visible) "Hide" else "Show",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Glass.TextSecondary
                )
            }
        },
        modifier = Modifier.fillMaxWidth()
    )
}
