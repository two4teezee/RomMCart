package dev.rommcart.desktop.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
private enum class WizardStep { STORAGE, CONNECT, SYNC }

@Composable
fun FirstRunScreen(app: AppState) {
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

    // Advance to the sync step automatically once a connection is established.
    LaunchedEffect(conn) {
        if (conn is ConnectionState.Connected && step == WizardStep.CONNECT) step = WizardStep.SYNC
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
                    WizardStep.SYNC -> SyncCard(app, onBack = { step = WizardStep.CONNECT }, onCancel = onCancel)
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
        WizardStep.CONNECT -> Triple(2, "Connect to RomM", "Sign in to your RomM server, or continue in offline mode.")
        WizardStep.SYNC -> Triple(3, "Choose what to sync", "Select the platforms and collections to keep in sync.")
    }
    Column {
        Text("STEP $index OF 3", color = colors.primary, fontSize = Tokens.FontXs, fontWeight = FontWeight.SemiBold)
        Text(title, color = colors.onBase, fontSize = Tokens.Font3xl, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        Text(subtitle, color = colors.onMuted, fontSize = Tokens.FontSm, modifier = Modifier.padding(top = 6.dp))
        StepDots(index)
    }
}

@Composable
private fun StepDots(active: Int) {
    val colors = LocalRomMCartColors.current
    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (1..3).forEach { i ->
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
 * code without repeating storage setup and platform selection.
 */
@Composable
fun ConnectCard(app: AppState, onBack: () -> Unit, showOfflineOption: Boolean = true, onCancel: (() -> Unit)? = null) {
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
            GhostButton(if (showOfflineOption) "Back" else "Close", Modifier.weight(1f)) { onBack() }
            if (onCancel != null) {
                GhostButton("Cancel", Modifier.weight(1f)) { onCancel() }
            }
            if (showOfflineOption) {
                GhostButton("Use offline (local only)", Modifier.weight(2f)) { app.completeFirstRun() }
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
                ConnectCard(app, onBack = onDismiss, showOfflineOption = false)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Step 3: Sync selection
// ---------------------------------------------------------------------------

@Composable
private fun SyncCard(app: AppState, onBack: () -> Unit, onCancel: (() -> Unit)? = null) {
    val colors = LocalRomMCartColors.current
    var loading by remember { mutableStateOf(true) }
    var collections by remember { mutableStateOf<List<dev.rommcart.core.api.RomMCollection>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        app.fetchServerCatalog()
            .onSuccess { collections = it.collections; loading = false }
            .onFailure { error = it.message; loading = false }
    }

    Column {
        when {
            loading -> Text("Loading library from server...", color = colors.onMuted)
            error != null -> Text("Couldn't load catalog: $error", color = Tokens.Danger)
            else -> {
                Box(Modifier.height(320.dp)) { SyncSelectionPanel(app, collections) }
                Spacer(Modifier.height(16.dp))
                PrimaryButton("Sync selected & finish") {
                    app.markSyncSelectionMade()
                    app.completeFirstRun()
                    app.syncLibrary()
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (onCancel != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GhostButton("Back", Modifier.weight(1f)) { onBack() }
                GhostButton("Cancel", Modifier.weight(1f)) { onCancel() }
            }
        } else {
            GhostButton("Back", Modifier.fillMaxWidth()) { onBack() }
        }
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
