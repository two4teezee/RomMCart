package dev.rommcart.desktop.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.rommcart.core.api.ConnectionState
import dev.rommcart.core.api.DeviceAuthChallenge
import dev.rommcart.core.storage.StorageDir
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.app.Screen
import dev.rommcart.desktop.theme.GlassCard
import dev.rommcart.desktop.theme.GlassPanel
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.ui.focusItem
import dev.rommcart.desktop.ui.highlightBorder
import dev.rommcart.desktop.ui.isFocused
import dev.rommcart.desktop.ui.rememberInteraction
import dev.rommcart.desktop.util.DirectoryPicker
import dev.rommcart.desktop.util.QrCodes
import kotlinx.coroutines.launch

private enum class AuthMethod { PASSWORD, PAIRING, DEVICE }
private enum class WizardStep { STORAGE, CONNECT, PLATFORMS, COLLECTIONS, EMULATORS }

private const val STEP_COUNT = 5

/**
 * [onOpenSettings] navigates to a specific Settings tab — used by the last step's finish buttons, which
 * complete setup and drop the user straight into emulator or platform configuration.
 */
@Composable
fun FirstRunScreen(app: AppState, onOpenSettings: (SettingsSection) -> Unit = {}) {
    // "Reconfigure" (Settings > Server) reuses this wizard once the app is already set up, so offer a way
    // back out. A genuine first run (firstRunComplete == false) has nowhere to return to — no cancel then.
    // Stable for this screen's lifetime: completeFirstRun() flips the flag and navigates away.
    val canCancel = remember { app.settingsFlow.value.firstRunComplete }
    val cancel = { if (!app.back()) app.goTop(Screen.Settings) }
    dev.rommcart.desktop.ui.hints.ScreenHints(
        *buildList {
            add(dev.rommcart.desktop.input.InputButton.DPAD to "Navigate")
            if (canCancel) add(dev.rommcart.desktop.input.InputButton.B to "Cancel")
            add(dev.rommcart.desktop.input.InputButton.A to "Select")
        }.toTypedArray(),
    )
    val colors = LocalRomMCartColors.current
    val conn by app.connectionState.collectAsState()
    var step by remember { mutableStateOf(WizardStep.STORAGE) }

    // Advance to the sync steps automatically once a connection is established.
    LaunchedEffect(conn) {
        if (conn is ConnectionState.Connected && step == WizardStep.CONNECT) step = WizardStep.PLATFORMS
    }

    // The server catalog feeds both selection steps (platforms land in the library via
    // fetchServerCatalog; collections come back in the result), so fetch it once when the platform
    // step is first reached and hold it for the collection step.
    var collections by remember { mutableStateOf<List<dev.rommcart.core.api.RomMCollection>>(emptyList()) }
    var catalogLoaded by remember { mutableStateOf(false) }
    var catalogError by remember { mutableStateOf<String?>(null) }
    var catalogAttempt by remember { mutableStateOf(0) }
    LaunchedEffect(step, catalogAttempt) {
        if (step != WizardStep.PLATFORMS || catalogLoaded) return@LaunchedEffect
        catalogError = null
        app.fetchServerCatalog()
            .onSuccess { collections = it.collections; catalogLoaded = true }
            .onFailure { catalogError = it.message }
    }

    // Reconfigure-only escape hatch back to Settings (mouse); controller B already backs out. Passed into
    // each step so its Cancel sits on the bottom button row alongside Back/Next rather than floating above
    // the header. Null on a genuine first run, where there's nowhere to cancel to.
    val onCancel: (() -> Unit)? = if (canCancel) cancel else null

    Box(Modifier.fillMaxSize().background(colors.base), contentAlignment = Alignment.Center) {
        GlassPanel(Modifier.width(620.dp)) {
            Column(Modifier.padding(32.dp)) {
                StepHeader(step)
                Spacer(Modifier.height(20.dp))
                when (step) {
                    WizardStep.STORAGE -> StorageCard(app, onNext = { step = WizardStep.CONNECT }, onCancel = onCancel)
                    WizardStep.CONNECT -> ConnectCard(app, onBack = { step = WizardStep.STORAGE }, onCancel = onCancel)
                    WizardStep.PLATFORMS -> PlatformsCard(
                        app,
                        loading = !catalogLoaded && catalogError == null,
                        error = catalogError,
                        onRetry = { catalogAttempt++ },
                        onNext = { step = WizardStep.COLLECTIONS },
                        onBack = { step = WizardStep.CONNECT },
                        onCancel = onCancel,
                    )
                    WizardStep.COLLECTIONS -> CollectionsCard(
                        app,
                        collections = collections,
                        onNext = { step = WizardStep.EMULATORS },
                        onBack = { step = WizardStep.PLATFORMS },
                        onCancel = onCancel,
                    )
                    WizardStep.EMULATORS -> EmulatorsCard(
                        app,
                        onOpenSettings = onOpenSettings,
                        onBack = { step = WizardStep.COLLECTIONS },
                        onCancel = onCancel,
                    )
                }
            }
        }
    }
}

@Composable
private fun StepHeader(step: WizardStep) {
    val colors = LocalRomMCartColors.current
    val (index, title, subtitle) = when (step) {
        WizardStep.STORAGE -> Triple(1, "Storage locations", "Choose where downloaded games, BIOS files, and cached art are kept.")
        WizardStep.CONNECT -> Triple(2, "Connect to RomM", "Sign in to your RomM server.")
        WizardStep.PLATFORMS -> Triple(3, "Choose platforms to sync", "Select the platforms to keep in sync.")
        WizardStep.COLLECTIONS -> Triple(4, "Choose collections to sync", "Follow the collections to keep in sync, then pull your library down.")
        WizardStep.EMULATORS -> Triple(5, "Find your emulators", "Scan this PC for installed emulators. You can add more later in Settings.")
    }
    Column {
        Text("STEP $index OF $STEP_COUNT", color = colors.primary, fontSize = Tokens.FontXs, fontWeight = FontWeight.SemiBold)
        Text(title, color = colors.onBase, fontSize = Tokens.Font3xl, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        Text(subtitle, color = colors.onMuted, fontSize = Tokens.FontSm, modifier = Modifier.padding(top = 6.dp))
        StepDots(index)
    }
}

@Composable
private fun StepDots(active: Int) {
    val colors = LocalRomMCartColors.current
    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (1..STEP_COUNT).forEach { i ->
            Box(
                Modifier.height(4.dp).width(if (i == active) 28.dp else 14.dp)
                    .clip(RoundedCornerShape(Tokens.RadiusPill))
                    .background(if (i <= active) colors.primary else colors.surfaceStrong),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Step 1: Storage
// ---------------------------------------------------------------------------

@Composable
private fun StorageCard(app: AppState, onNext: () -> Unit, onCancel: (() -> Unit)? = null) {
    val settings by app.settingsFlow.collectAsState()
    Column {
        StorageRow("ROMs", settings.effectiveRomsDir) { app.changeStorageDirectory(StorageDir.ROMS, it, moveContents = false) }
        StorageRow("BIOS", settings.effectiveBiosDir) { app.changeStorageDirectory(StorageDir.BIOS, it, moveContents = false) }
        StorageRow("Image cache", settings.effectiveImageCacheDir) { app.changeStorageDirectory(StorageDir.IMAGES, it, moveContents = false) }
        Spacer(Modifier.height(24.dp))
        if (onCancel != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GhostButton("Cancel", Modifier.weight(1f)) { onCancel() }
                PrimaryButton("Next", Modifier.weight(2f)) { onNext() }
            }
        } else {
            PrimaryButton("Next") { onNext() }
        }
    }
}

@Composable
private fun StorageRow(label: String, value: String, onPick: (String) -> Unit) {
    val colors = LocalRomMCartColors.current
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = colors.onFaint, fontSize = Tokens.FontXs)
            Text(value, color = colors.onBase, fontSize = Tokens.FontSm)
        }
        FilterChip("Change", false) {
            DirectoryPicker.pick("Select $label folder", value)?.let(onPick)
        }
    }
}

// ---------------------------------------------------------------------------
// Step 2: Connect
// ---------------------------------------------------------------------------

/**
 * Also reused standalone (outside the first-run wizard) as "Re-Enter Credentials" from
 * Settings > Server — see [ReEnterCredentialsDialog] — so a user can fix a bad password/pairing
 * code without repeating storage setup and platform selection. [backLabel] names the leading ghost
 * button, which steps back in the wizard but dismisses the standalone dialog.
 */
@Composable
fun ConnectCard(app: AppState, onBack: () -> Unit, backLabel: String = "Back", onCancel: (() -> Unit)? = null) {
    val colors = LocalRomMCartColors.current
    val conn by app.connectionState.collectAsState()

    var url by remember { mutableStateOf(app.settingsFlow.value.serverUrl ?: "") }
    var method by remember { mutableStateOf(AuthMethod.PASSWORD) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var pairingCode by remember { mutableStateOf("") }
    var challenge by remember { mutableStateOf<DeviceAuthChallenge?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    Column {
        LabeledField("Server URL", url, "https://romm.example.com") { url = it }
        Spacer(Modifier.height(16.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip("Password", method == AuthMethod.PASSWORD) { method = AuthMethod.PASSWORD }
            FilterChip("Pairing Code", method == AuthMethod.PAIRING) { method = AuthMethod.PAIRING }
            FilterChip("QR / Device", method == AuthMethod.DEVICE) { method = AuthMethod.DEVICE }
        }
        Spacer(Modifier.height(16.dp))

        when (method) {
            AuthMethod.PASSWORD -> {
                LabeledField("Username", username, "username") { username = it }
                Spacer(Modifier.height(8.dp))
                LabeledField("Password", password, "password", isPassword = true) { password = it }
                Spacer(Modifier.height(16.dp))
                PrimaryButton("Connect") {
                    error = null
                    app.scope.launch { app.connection.loginWithPassword(url, username, password).onFailure { error = it.message } }
                }
            }
            AuthMethod.PAIRING -> {
                Text("Generate a client pairing code in RomM (User Settings), then enter it here.", color = colors.onMuted, fontSize = Tokens.FontSm)
                Spacer(Modifier.height(8.dp))
                LabeledField("Pairing code", pairingCode, "XXXX-XXXX") { pairingCode = it }
                Spacer(Modifier.height(16.dp))
                PrimaryButton("Connect") {
                    error = null
                    app.scope.launch { app.connection.loginWithPairingCode(url, pairingCode).onFailure { error = it.message } }
                }
            }
            AuthMethod.DEVICE -> {
                val ch = challenge
                if (ch == null) {
                    Text("Requires RomM 5.0+. Scan a QR code with your phone to authorize.", color = colors.onMuted, fontSize = Tokens.FontSm)
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton("Start device authorization") {
                        error = null
                        app.scope.launch {
                            app.connection.beginDeviceAuth(url).onSuccess { c ->
                                challenge = c
                                app.connection.pollDeviceAuth(url, c, app.scope).onFailure { error = it.message; challenge = null }
                            }.onFailure { error = it.message }
                        }
                    }
                } else {
                    DeviceAuthPanel(ch)
                }
            }
        }

        error?.let { Text(it, color = Tokens.Danger, modifier = Modifier.padding(top = 12.dp)) }

        if (conn is ConnectionState.Connected) {
            Spacer(Modifier.height(16.dp))
            Text("Connected!", color = Tokens.Success)
        }

        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            GhostButton(backLabel, Modifier.weight(1f)) { onBack() }
            if (onCancel != null) {
                GhostButton("Cancel", Modifier.weight(1f)) { onCancel() }
            }
        }
    }
}

/** Standalone "Re-Enter Credentials" dialog — the wizard's connect step, without repeating storage/sync setup. */
@Composable
fun ReEnterCredentialsDialog(app: AppState, onDismiss: () -> Unit) {
    val colors = LocalRomMCartColors.current
    Box(Modifier.fillMaxSize().background(colors.scrim), contentAlignment = Alignment.Center) {
        GlassPanel(Modifier.width(620.dp)) {
            Column(Modifier.padding(32.dp)) {
                Text("Re-Enter Credentials", color = colors.onBase, fontSize = Tokens.Font3xl, fontWeight = FontWeight.Bold)
                Text(
                    "Sign in again to your RomM server.",
                    color = colors.onMuted,
                    fontSize = Tokens.FontSm,
                    modifier = Modifier.padding(top = 6.dp, bottom = 20.dp),
                )
                ConnectCard(app, onBack = onDismiss, backLabel = "Close")
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Step 3: Platform selection
// ---------------------------------------------------------------------------

/**
 * Platform half of the selective-sync picker. The catalog fetch lives in [FirstRunScreen] because the
 * collection step reuses its result, so this step only renders the loading/error/ready states of it.
 * Toggles persist immediately (as they do in the standalone panel); nothing syncs until step 4.
 */
@Composable
private fun PlatformsCard(
    app: AppState,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onCancel: (() -> Unit)? = null,
) {
    val colors = LocalRomMCartColors.current
    Column {
        when {
            loading -> Text("Loading library from server...", color = colors.onMuted)
            error != null -> {
                Text("Couldn't load catalog: $error", color = Tokens.Danger)
                Spacer(Modifier.height(12.dp))
                PrimaryButton("Retry") { onRetry() }
            }
            else -> {
                Box(Modifier.height(320.dp)) {
                    SyncSelectionPanel(app, collections = emptyList(), showCollections = false)
                }
                Spacer(Modifier.height(16.dp))
                PrimaryButton("Next") { onNext() }
            }
        }
        Spacer(Modifier.height(12.dp))
        WizardBackRow(onBack, onCancel)
    }
}

// ---------------------------------------------------------------------------
// Step 4: Collection selection + sync
// ---------------------------------------------------------------------------

/**
 * Collection half of the picker. Kicking the sync off here (rather than on step 3) keeps it to a
 * single pass — [AppState.syncLibrary] pulls the enabled platforms *and* the followed collections —
 * and it runs in the background while the emulator scan on step 5 finishes.
 */
@Composable
private fun CollectionsCard(
    app: AppState,
    collections: List<dev.rommcart.core.api.RomMCollection>,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onCancel: (() -> Unit)? = null,
) {
    val colors = LocalRomMCartColors.current
    Column {
        Box(Modifier.height(320.dp)) {
            if (collections.none { it.id != null && it.romCount > 0 }) {
                Text("No collections on the server — nothing to follow.", color = colors.onMuted)
            } else {
                SyncSelectionPanel(app, collections = collections, showPlatforms = false)
            }
        }
        Spacer(Modifier.height(16.dp))
        PrimaryButton("Sync selected & continue") {
            app.markSyncSelectionMade()
            app.syncLibrary()
            onNext()
        }
        Spacer(Modifier.height(12.dp))
        WizardBackRow(onBack, onCancel)
    }
}

// ---------------------------------------------------------------------------
// Step 5: Emulator scan
// ---------------------------------------------------------------------------

/** Scans for installed emulators on arrival, lists what turned up, and finishes the wizard. */
@Composable
private fun EmulatorsCard(
    app: AppState,
    onOpenSettings: (SettingsSection) -> Unit,
    onBack: () -> Unit,
    onCancel: (() -> Unit)? = null,
) {
    val colors = LocalRomMCartColors.current
    val library by app.library.collectAsState()
    val progress by app.syncProgress.collectAsState()
    var scanning by remember { mutableStateOf(true) }
    var scanCount by remember { mutableStateOf(0) }

    LaunchedEffect(scanCount) {
        scanning = true
        app.scanEmulators()
        scanning = false
    }

    // Every exit from the wizard completes setup first; the settings options then deep-link into the
    // tab the user asked for instead of dumping them on Home to find it themselves.
    fun finish(section: SettingsSection?) {
        app.completeFirstRun()
        section?.let(onOpenSettings)
    }

    val emulators = library.emulators
    val listState = rememberLazyListState()
    Column {
        Box(Modifier.height(280.dp).fillMaxWidth()) {
            when {
                scanning -> Text("Scanning for installed emulators...", color = colors.onMuted)
                emulators.isEmpty() -> Text(
                    "No emulators found. Add them by hand any time from Settings > Emulators.",
                    color = colors.onMuted,
                )
                else -> {
                    LazyColumn(
                        Modifier.fillMaxSize().padding(end = 14.dp),
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(emulators, key = { it.id }) { emu ->
                            GlassCard(Modifier.fillMaxWidth()) {
                                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                                    Text(emu.name, color = colors.onBase, fontSize = Tokens.FontMd, fontWeight = FontWeight.SemiBold)
                                    Text(emu.executablePath, color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.padding(top = 3.dp))
                                }
                            }
                        }
                    }
                    VerticalScrollbar(
                        adapter = rememberScrollbarAdapter(listState),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        // The three ways out of setup, all of which complete the first run.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GhostButton("Open Emulator Settings", Modifier.weight(1f)) { finish(SettingsSection.EMULATORS) }
            GhostButton("Open Platform Settings", Modifier.weight(1f)) { finish(SettingsSection.PLATFORM) }
            PrimaryButton("Close & Continue", Modifier.weight(1f)) { finish(null) }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GhostButton(if (scanning) "Scanning..." else "Rescan", Modifier.weight(1f)) { if (!scanning) scanCount++ }
            GhostButton("Back", Modifier.weight(1f)) { onBack() }
            if (onCancel != null) GhostButton("Cancel", Modifier.weight(1f)) { onCancel() }
        }
        // The library sync kicked off on step 4 keeps running behind this step; say so rather than
        // dropping the user into a half-populated library with no explanation.
        if (progress.running) {
            Text(
                progress.message.ifBlank { "Syncing your library..." },
                color = colors.onFaint,
                fontSize = Tokens.FontXs,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

/** The Back (+ optional Cancel) ghost row shared by the wizard's later steps. */
@Composable
private fun WizardBackRow(onBack: () -> Unit, onCancel: (() -> Unit)?) {
    if (onCancel != null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GhostButton("Back", Modifier.weight(1f)) { onBack() }
            GhostButton("Cancel", Modifier.weight(1f)) { onCancel() }
        }
    } else {
        GhostButton("Back", Modifier.fillMaxWidth()) { onBack() }
    }
}

// ---------------------------------------------------------------------------
// Shared inputs / buttons
// ---------------------------------------------------------------------------

@Composable
private fun DeviceAuthPanel(ch: DeviceAuthChallenge) {
    val colors = LocalRomMCartColors.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        val qr = remember(ch.verificationUrlComplete ?: ch.verificationUrl) {
            QrCodes.generate(ch.verificationUrlComplete ?: ch.verificationUrl, 220)
        }
        if (qr != null) {
            Image(qr, contentDescription = "QR code", modifier = Modifier.size(180.dp).clip(RoundedCornerShape(8.dp)).background(Color.White).padding(8.dp))
        }
        Column {
            Text("Scan to authorize", color = colors.onBase, fontWeight = FontWeight.SemiBold)
            Text("Or visit:", color = colors.onMuted, fontSize = Tokens.FontSm, modifier = Modifier.padding(top = 8.dp))
            Text(ch.verificationUrl, color = colors.primary, fontSize = Tokens.FontSm)
            Text("Code: ${ch.userCode}", color = colors.onBase, fontSize = Tokens.FontXl, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
            Text("Waiting for approval...", color = colors.onFaint, fontSize = Tokens.FontSm, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun LabeledField(label: String, value: String, placeholder: String, isPassword: Boolean = false, onChange: (String) -> Unit) {
    val colors = LocalRomMCartColors.current
    val focusActions = dev.rommcart.desktop.input.LocalFocusActions.current
    Column {
        Text(label, color = colors.onMuted, fontSize = Tokens.FontXs, modifier = Modifier.padding(bottom = 4.dp))
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.RadiusCard)).background(colors.surface).padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            if (value.isEmpty()) Text(placeholder, color = colors.onFaint, fontSize = Tokens.FontMd)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                visualTransformation = if (isPassword) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                textStyle = TextStyle(color = colors.onBase, fontSize = Tokens.FontMd),
                cursorBrush = SolidColor(colors.primary),
                modifier = Modifier.fillMaxWidth()
                    .onFocusChanged { fs -> focusActions.textInputFocused = fs.isFocused },
            )
        }
    }
}

@Composable
private fun PrimaryButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    Box(
        modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.RadiusPill))
            .background(if (focused) colors.primaryHover else colors.primary)
            .focusItem(interaction, onConfirm = onClick)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun GhostButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    Box(
        modifier.clip(RoundedCornerShape(Tokens.RadiusPill))
            .background(if (focused) colors.surfaceStrong else colors.surface)
            // Standard resting hairline border (accent border on focus) — matches every other pill button.
            .highlightBorder(focused, RoundedCornerShape(Tokens.RadiusPill), colors.outline)
            .focusItem(interaction, onConfirm = onClick)
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = colors.onMuted, fontSize = Tokens.FontSm)
    }
}
