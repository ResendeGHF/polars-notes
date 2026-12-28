package com.xnotes.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.xnotes.R
import com.xnotes.crypto.PgpKeyStore
import com.xnotes.crypto.VaultCrypto
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings block: create, import and remove OpenPGP keys used to move notes. */
@Composable
fun EncryptionSettings(editor: Editor) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current
    var keys by remember { mutableStateOf(editor.pgp.list()) }
    fun reload() { keys = editor.pgp.list() }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var generating by remember { mutableStateOf(false) }
    var identity by remember { mutableStateOf("") }
    var passphrase by remember { mutableStateOf("") }
    var importingSecret by remember { mutableStateOf<ByteArray?>(null) }
    var secretPass by remember { mutableStateOf("") }
    var pendingPublicExport by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingSecretExport by rememberSaveable { mutableStateOf<String?>(null) }

    val importPublic = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) { readUri(context, uri) } ?: return@launch
            val result = withContext(Dispatchers.IO) { runCatching { editor.pgp.importPublic(bytes) } }
            bytes.fill(0)
            error = result.exceptionOrNull()?.message
            reload()
        }
    }
    val importSecret = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            importingSecret = withContext(Dispatchers.IO) { readUri(context, uri) }
            secretPass = ""
        }
    }
    val exportPublic = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pgp-keys")) { uri ->
        val pending = pendingPublicExport
        pendingPublicExport = null
        if (uri == null || pending == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(pending.toByteArray()) }
            }
        }
    }
    val exportSecret = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pgp-keys")) { uri ->
        val pending = pendingSecretExport
        pendingSecretExport = null
        if (uri == null || pending == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(pending.toByteArray()) }
            }
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
        context.getString(R.string.pref_encryption_help),
        color = palette.textDim.toComposeColor(),
        fontSize = 12.sp,
    )
    if (keys.isEmpty()) {
        Text(context.getString(R.string.pgp_no_keys), color = palette.textDim.toComposeColor(), fontSize = 13.sp)
    }
    keys.forEach { key ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(key.userId, color = palette.text.toComposeColor(), fontSize = 14.sp)
                Text(
                    (if (key.secret) context.getString(R.string.pgp_secret) else context.getString(R.string.pgp_public)) +
                        "  " + key.fingerprint.take(16),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 11.sp,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                TextButton(onClick = {
                    pendingPublicExport = editor.pgp.exportPublic(key.fingerprint)
                    exportPublic.launch("${key.userId.substringBefore(' ').ifBlank { "key" }}.asc")
                }) { Text(context.getString(R.string.pgp_export_public)) }
                if (key.secret) {
                    TextButton(onClick = {
                        // The stored secret key is still wrapped by its passphrase; exporting the
                        // wrapped form is what lets the user back it up without revealing it here.
                        val armored = editor.pgp.exportSecret(key.fingerprint) ?: return@TextButton
                        pendingSecretExport = armored
                        exportSecret.launch("${key.userId.substringBefore(' ').ifBlank { "key" }}-private.asc")
                    }) { Text(context.getString(R.string.pgp_export_secret)) }
                }
                TextButton(onClick = { editor.pgp.delete(key.fingerprint); reload() }) {
                    Text(context.getString(R.string.delete))
                }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { generating = true; error = null }) { Text(context.getString(R.string.pgp_generate)) }
        TextButton(onClick = { importPublic.launch(arrayOf("*/*")) }) { Text(context.getString(R.string.pgp_import_public)) }
        TextButton(onClick = { importSecret.launch(arrayOf("*/*")) }) { Text(context.getString(R.string.pgp_import_secret)) }
    }
    error?.let { Text(it, color = palette.danger.toComposeColor(), fontSize = 12.sp) }

    if (generating) {
        AlertDialog(
            onDismissRequest = { if (!busy) generating = false },
            title = { Text(context.getString(R.string.pgp_generate)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(context.getString(R.string.pgp_generate_help), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                    OutlinedTextField(identity, { identity = it }, singleLine = true, label = { Text(context.getString(R.string.pgp_identity)) })
                    OutlinedTextField(
                        passphrase, { passphrase = it }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        label = { Text(context.getString(R.string.password)) },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy && identity.isNotBlank() && passphrase.length >= 8,
                    onClick = {
                        busy = true
                        val id = identity.trim()
                        val pass = passphrase.toCharArray()
                        passphrase = ""
                        scope.launch {
                            val result = withContext(Dispatchers.IO) { runCatching { editor.pgp.generate(id, pass) } }
                            pass.fill('\u0000')
                            busy = false
                            error = result.exceptionOrNull()?.message
                            if (result.isSuccess) { generating = false; identity = ""; reload() }
                        }
                    },
                ) { Text(context.getString(R.string.create)) }
            },
            dismissButton = { TextButton(onClick = { if (!busy) generating = false }) { Text(context.getString(R.string.cancel)) } },
        )
    }

    importingSecret?.let { bytes ->
        AlertDialog(
            onDismissRequest = { bytes.fill(0); importingSecret = null },
            title = { Text(context.getString(R.string.pgp_import_secret)) },
            text = {
                OutlinedTextField(
                    secretPass, { secretPass = it }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    label = { Text(context.getString(R.string.password)) },
                )
                Text(
                    context.getString(R.string.pgp_key_passphrase_help),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 12.sp,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        val pass = secretPass.toCharArray()
                        secretPass = ""
                        scope.launch {
                            val result = withContext(Dispatchers.IO) { runCatching { editor.pgp.importSecret(bytes, pass) } }
                            pass.fill('\u0000')
                            bytes.fill(0)
                            busy = false
                            importingSecret = null
                            error = result.exceptionOrNull()?.message
                            reload()
                        }
                    },
                ) { Text(context.getString(R.string.import_title)) }
            },
            dismissButton = {
                TextButton(onClick = { bytes.fill(0); importingSecret = null }) { Text(context.getString(R.string.cancel)) }
            },
        )
    }
    }
}

@Composable
internal fun PasswordDialogField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String? = null,
    error: String? = null,
    enabled: Boolean = true,
    autoFocus: Boolean = false,
    onDone: (() -> Unit)? = null,
    onEscape: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    var visible by remember { mutableStateOf(false) }
    DialogField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        error = error,
        enabled = enabled,
        autoFocus = autoFocus,
        onDone = onDone,
        onEscape = onEscape,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardType = KeyboardType.Password,
        modifier = modifier,
        trailing = {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .clickable(enabled = enabled, role = Role.Button) { visible = !visible },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (visible) XnotesIcons.eyeOff else XnotesIcons.eye,
                    contentDescription = stringResource(if (visible) R.string.hide_password else R.string.show_password),
                    tint = palette.textDim.toComposeColor(),
                    modifier = Modifier.size(18.dp),
                )
            }
        },
    )
}

@Composable
internal fun EncryptedFolderDialog(
    error: String?,
    busy: Boolean,
    onConfirm: (name: String, password: CharArray, params: VaultCrypto.Params) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    val tutorial = LocalTutorialEditor.current
    val tutorialDialog = tutorial != null && tutorial.tutorialOpen && tutorial.tutorialStep == TutorialStep.HOME_ENCRYPTED_FOLDER_DIALOG
    val editable = !busy && !tutorialDialog
    var name by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    val quick = VaultCrypto.Params.sanitize(32 * 1024, 2, 1)
    val default = VaultCrypto.Params.DEFAULT
    val strong = VaultCrypto.Params.sanitize(128 * 1024, 4, 2)
    var memory by remember { mutableStateOf(default.memoryKiB.toString()) }
    var iterations by remember { mutableStateOf(default.iterations.toString()) }
    var lanes by remember { mutableStateOf(default.parallelism.toString()) }
    val params = VaultCrypto.Params.sanitize(
        memory.toIntOrNull() ?: default.memoryKiB,
        iterations.toIntOrNull() ?: default.iterations,
        lanes.toIntOrNull() ?: default.parallelism,
    )
    val preset = when (params) {
        quick -> 0
        default -> 1
        strong -> 2
        else -> -1
    }
    val mismatch = again.isNotEmpty() && again != password
    val ready = editable && name.isNotBlank() && password.length >= 8 && password == again
    val dismiss = { if (!busy && !tutorialDialog) onDismiss() }
    fun applyPreset(p: VaultCrypto.Params) {
        memory = p.memoryKiB.toString()
        iterations = p.iterations.toString()
        lanes = p.parallelism.toString()
    }
    fun submit() {
        if (!ready) return
        val pass = password.toCharArray()
        password = ""
        again = ""
        onConfirm(name.trim(), pass, params)
    }
    SheetDialog(
        title = stringResource(R.string.new_encrypted_folder),
        text = stringResource(R.string.encrypted_folder_intro),
        onDismiss = dismiss,
        width = 360.dp,
        gap = 10.dp,
        properties = if (tutorialDialog) {
            DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
        } else DialogProperties(),
        foot = if (tutorialDialog) {
            { TutorialVaultDialogActions(tutorial!!) }
        } else {
            {
                DialogButtons {
                    DialogButton(stringResource(R.string.cancel), enabled = !busy, onClick = onDismiss)
                    DialogButton(stringResource(R.string.create), kind = ButtonKind.CONFIRM, enabled = ready) { submit() }
                }
            }
        },
    ) {
        if (tutorialDialog && tutorial != null) TutorialVaultDialogBanner(tutorial)
        Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DialogField(
                name,
                { name = it.take(120) },
                label = stringResource(R.string.folder_name),
                error = error,
                enabled = editable,
                autoFocus = !tutorialDialog,
                onEscape = dismiss,
            )
            PasswordDialogField(
                password,
                { password = it },
                label = stringResource(R.string.password),
                enabled = editable,
                onEscape = dismiss,
            )
            PasswordDialogField(
                again,
                { again = it },
                label = stringResource(R.string.password_again),
                error = if (mismatch) stringResource(R.string.err_passwords_differ) else null,
                enabled = editable,
                onDone = { submit() },
                onEscape = dismiss,
            )
            Text(
                stringResource(R.string.encrypted_folder_password_help),
                color = palette.textDim.toComposeColor(),
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 10.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(XnotesIcons.lock, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(16.dp))
                    Text(
                        stringResource(R.string.argon2_params),
                        color = palette.text.toComposeColor(),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PanelChip(stringResource(R.string.argon2_preset_quick), selected = preset == 0, enabled = editable) { if (editable) applyPreset(quick) }
                    PanelChip(stringResource(R.string.argon2_preset_default), selected = preset == 1, enabled = editable) { if (editable) applyPreset(default) }
                    PanelChip(stringResource(R.string.argon2_preset_strong), selected = preset == 2, enabled = editable) { if (editable) applyPreset(strong) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DialogField(
                        memory,
                        { memory = it.filter(Char::isDigit).take(6) },
                        label = stringResource(R.string.argon2_memory),
                        enabled = editable,
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                    DialogField(
                        iterations,
                        { iterations = it.filter(Char::isDigit).take(2) },
                        label = stringResource(R.string.argon2_iterations),
                        enabled = editable,
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                    DialogField(
                        lanes,
                        { lanes = it.filter(Char::isDigit).take(1) },
                        label = stringResource(R.string.argon2_lanes),
                        enabled = editable,
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    stringResource(R.string.argon2_cipher_note),
                    color = palette.textDim.toComposeColor(),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                Text(
                    "8 192 – 262 144 KiB · 1 – 16 passes · 1 – 4 lanes",
                    color = palette.textDim.toComposeColor(),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
internal fun UnlockVaultDialog(
    error: String?,
    busy: Boolean,
    folderName: String? = null,
    onConfirm: (CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    val dismiss = { if (!busy) onDismiss() }
    fun submit() {
        if (busy || password.isEmpty()) return
        val pass = password.toCharArray()
        password = ""
        onConfirm(pass)
    }
    SheetDialog(
        title = stringResource(R.string.unlock_folder_title),
        text = if (folderName.isNullOrBlank()) {
            stringResource(R.string.unlock_folder_help)
        } else {
            stringResource(R.string.unlock_folder_named_help, folderName)
        },
        onDismiss = dismiss,
        width = 340.dp,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.cancel), enabled = !busy, onClick = onDismiss)
                DialogButton(
                    stringResource(R.string.unlock_folder),
                    kind = ButtonKind.CONFIRM,
                    enabled = !busy && password.isNotEmpty(),
                ) { submit() }
            }
        },
    ) {
        Column(Modifier.padding(horizontal = 4.dp)) {
            PasswordDialogField(
                password,
                { password = it },
                label = stringResource(R.string.password),
                error = error,
                enabled = !busy,
                autoFocus = true,
                onDone = { submit() },
                onEscape = dismiss,
            )
        }
    }
}

@Composable
internal fun LockVaultDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    SheetDialog(
        title = stringResource(R.string.lock_folder_title),
        text = stringResource(R.string.lock_folder_body),
        onDismiss = onDismiss,
        width = 340.dp,
        foot = {
            ConfirmButtons(
                confirm = stringResource(R.string.lock_folder),
                onCancel = onDismiss,
                kind = ButtonKind.CONFIRM,
                onConfirm = onConfirm,
            )
        },
    )
}

@Composable
internal fun PgpExportDialog(
    editor: Editor,
    fileName: String,
    busy: Boolean,
    error: String?,
    onConfirm: (recipient: String, signer: String, passphrase: CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    val keys = remember { editor.pgp.list() }
    val secrets = keys.filter { it.secret }
    val recipients = keys
    var recipient by remember { mutableStateOf(recipients.firstOrNull()?.fingerprint.orEmpty()) }
    var signer by remember { mutableStateOf(secrets.firstOrNull()?.fingerprint.orEmpty()) }
    var pass by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(androidx.compose.ui.res.stringResource(R.string.export_pgp)) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(androidx.compose.ui.res.stringResource(R.string.export_pgp_help, fileName), fontSize = 12.sp, color = LocalPalette.current.textDim.toComposeColor())
                if (recipients.isEmpty() || secrets.isEmpty()) {
                    Text(androidx.compose.ui.res.stringResource(R.string.pgp_need_keys), color = LocalPalette.current.danger.toComposeColor(), fontSize = 13.sp)
                } else {
                    Text(androidx.compose.ui.res.stringResource(R.string.pgp_recipient), fontSize = 13.sp)
                    recipients.forEach { key ->
                        TextButton(onClick = { recipient = key.fingerprint }) {
                            Text((if (recipient == key.fingerprint) "● " else "") + key.userId)
                        }
                    }
                    Text(androidx.compose.ui.res.stringResource(R.string.pgp_signer), fontSize = 13.sp)
                    secrets.forEach { key ->
                        TextButton(onClick = { signer = key.fingerprint }) {
                            Text((if (signer == key.fingerprint) "● " else "") + key.userId)
                        }
                    }
                    OutlinedTextField(
                        pass, { pass = it }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        label = { Text(androidx.compose.ui.res.stringResource(R.string.password)) },
                    )
                }
                error?.let { Text(it, color = LocalPalette.current.danger.toComposeColor(), fontSize = 12.sp) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && recipient.isNotEmpty() && signer.isNotEmpty(),
                onClick = {
                    val chars = pass.toCharArray()
                    pass = ""
                    onConfirm(recipient, signer, chars)
                },
            ) { Text(androidx.compose.ui.res.stringResource(R.string.export_pgp)) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(androidx.compose.ui.res.stringResource(R.string.cancel)) } },
    )
}

@Composable
internal fun PgpImportDialog(
    editor: Editor,
    busy: Boolean,
    error: String?,
    onConfirm: (secretFingerprint: String, passphrase: CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    val secrets = remember { editor.pgp.list().filter { it.secret } }
    var signer by remember { mutableStateOf(secrets.firstOrNull()?.fingerprint.orEmpty()) }
    var pass by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(androidx.compose.ui.res.stringResource(R.string.import_pgp)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (secrets.isEmpty()) {
                    Text(androidx.compose.ui.res.stringResource(R.string.pgp_need_secret), color = LocalPalette.current.danger.toComposeColor(), fontSize = 13.sp)
                } else {
                    secrets.forEach { key ->
                        TextButton(onClick = { signer = key.fingerprint }) {
                            Text((if (signer == key.fingerprint) "● " else "") + key.userId)
                        }
                    }
                    OutlinedTextField(
                        pass, { pass = it }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        label = { Text(androidx.compose.ui.res.stringResource(R.string.password)) },
                    )
                }
                error?.let { Text(it, color = LocalPalette.current.danger.toComposeColor(), fontSize = 12.sp) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && signer.isNotEmpty(),
                onClick = {
                    val chars = pass.toCharArray()
                    pass = ""
                    onConfirm(signer, chars)
                },
            ) { Text(androidx.compose.ui.res.stringResource(R.string.import_title)) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(androidx.compose.ui.res.stringResource(R.string.cancel)) } },
    )
}

private fun readUri(context: android.content.Context, uri: Uri): ByteArray? =
    runCatching {
        context.contentResolver.openInputStream(uri)?.use {
            com.xnotes.format.BoundedInput.readAtMost(it, 1L shl 20)
        }
    }.getOrNull()

/** Which imported key can receive or sign. Exposed for the export dialog's empty state. */
internal fun PgpKeyStore.Identity.label(): String = userId
