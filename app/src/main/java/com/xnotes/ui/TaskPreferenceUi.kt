package com.xnotes.ui

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.xnotes.R
import com.xnotes.core.tasks.TaskBackupCrypto
import com.xnotes.tasks.GoogleCalendarSync
import com.xnotes.tasks.TaskScheduler
import com.xnotes.tasks.TaskStore
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Preferences rows for tasks: background alarms, sound, Google Calendar and task backup/restore. */
@Composable
internal fun taskSettingsItems(s: PrefsState): List<PrefItem> {
    val p = s.prefs
    val context = LocalContext.current
    val editor = s.editor
    val scope = rememberCoroutineScope()
    val gs by GoogleCalendarSync.state.collectAsState()
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) editor.message = context.getString(R.string.task_notification_permission_needed)
    }
    val soundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri = result.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            s.update(s.prefs.copy(taskAlarmSound = uri?.toString()))
        }
    }
    val soundLabel = p.taskAlarmSound?.takeIf { it.isNotBlank() }?.let { uri ->
        runCatching { RingtoneManager.getRingtone(context, Uri.parse(uri))?.getTitle(context) }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: stringResource(R.string.task_alarm_sound_choose)
    } ?: stringResource(R.string.task_alarm_sound_default)
    val exactAllowed = Build.VERSION.SDK_INT < 31 ||
        runCatching { context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true }.getOrDefault(false)
    return buildList {
        add(
            switchItem(
                stringResource(R.string.task_background_sync),
                p.taskBackgroundSync,
                stringResource(R.string.task_background_sync_desc),
                onChange = { on ->
                    if (on && Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                    ) {
                        runCatching { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                    }
                    s.update(s.prefs.copy(taskBackgroundSync = on))
                },
            ),
        )
        if (p.taskBackgroundSync && !exactAllowed) {
            add(
                controlItem(
                    stringResource(R.string.task_exact_alarm_permission_needed),
                ) {
                    PrefTextButton(stringResource(R.string.settings)) {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")),
                            )
                        }
                    }
                },
            )
        }
        add(
            controlItem(
                stringResource(R.string.task_alarm_sound),
                desc = soundLabel,
            ) {
                PrefTextButton(stringResource(R.string.task_alarm_sound_choose)) {
                    val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, context.getString(R.string.task_alarm_sound))
                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                        p.taskAlarmSound?.takeIf { it.isNotBlank() }?.let { putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(it)) }
                    }
                    runCatching { soundLauncher.launch(intent) }
                }
                if (p.taskAlarmSound != null) {
                    PrefTextButton(stringResource(R.string.task_alarm_sound_clear)) {
                        s.update(s.prefs.copy(taskAlarmSound = null))
                    }
                }
            },
        )
        add(
            switchItem(
                stringResource(R.string.task_google_calendar),
                p.taskCalendarSync,
                stringResource(R.string.task_google_calendar_help),
                onChange = { on -> s.update(s.prefs.copy(taskCalendarSync = on)) },
            ),
        )
        add(
            controlItem(
                stringResource(R.string.task_settings_google),
                desc = when {
                    !gs.configured -> stringResource(R.string.task_google_not_configured)
                    !gs.connected -> if (p.taskCalendarSync) stringResource(R.string.task_google_calendar_help) else stringResource(R.string.task_google_enable_first)
                    gs.status == GoogleCalendarSync.Status.SIGNING_IN -> stringResource(R.string.task_google_signin_pending)
                    gs.status == GoogleCalendarSync.Status.SYNCING -> stringResource(R.string.task_google_status_syncing)
                    gs.status == GoogleCalendarSync.Status.ERROR -> stringResource(R.string.task_google_status_error, gs.error ?: "")
                    else -> buildString {
                        append(stringResource(R.string.task_google_connected))
                        if (gs.lastSync > 0L) {
                            val fmt = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
                            append(" · ")
                            append(stringResource(R.string.task_google_status_idle, fmt.format(java.util.Date(gs.lastSync))))
                        }
                        if (gs.pendingDeletes > 0) {
                            append(" · ")
                            append(stringResource(R.string.task_google_pending_deletes, gs.pendingDeletes))
                        }
                    }
                },
            ) {
                if (!gs.connected) {
                    if (gs.configured && p.taskCalendarSync) {
                        TextButton(onClick = {
                            GoogleCalendarSync.init(context)
                            GoogleCalendarSync.connect { url -> if (!openSignIn(context, url)) GoogleCalendarSync.cancelSignIn() }
                        }) { Text(stringResource(R.string.task_google_connect), fontSize = 13.sp) }
                    } else if (!gs.configured) {
                        TextButton(onClick = { editor.message = context.getString(R.string.task_google_not_configured) }, enabled = false) {
                            Text(stringResource(R.string.task_google_connect), fontSize = 13.sp)
                        }
                    }
                } else {
                    TextButton(onClick = {
                        scope.launch { withContext(Dispatchers.IO) { GoogleCalendarSync.syncNow() } }
                    }, enabled = !gs.busy && p.taskCalendarSync) { Text(stringResource(R.string.task_google_sync_now), fontSize = 13.sp) }
                    TextButton(onClick = { GoogleCalendarSync.disconnect() }) {
                        Text(stringResource(R.string.task_google_disconnect), fontSize = 13.sp)
                    }
                }
            },
        )
    }
}

/** Export Tasks / Import Tasks rows shown directly beside Export/Import settings in Preferences → Device. */
@Composable
internal fun taskBackupItems(editor: Editor): List<PrefItem> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current
    var showExportChoice by remember { mutableStateOf(false) }
    var showExportPassword by remember { mutableStateOf(false) }
    var exportPassword by remember { mutableStateOf("") }
    var exportPassword2 by remember { mutableStateOf("") }
    var exportError by remember { mutableStateOf<String?>(null) }
    var pendingExportPassword by remember { mutableStateOf<String?>(null) }
    var pendingEncryptedRaw by remember { mutableStateOf<String?>(null) }
    var pendingImportRaw by remember { mutableStateOf<String?>(null) }
    var showImportPassword by remember { mutableStateOf(false) }
    var importPassword by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri == null) { pendingExportPassword = null; return@rememberLauncherForActivityResult }
        val password = pendingExportPassword
        pendingExportPassword = null
        busy = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val json = TaskStore.exportJson()
                    val text = if (password != null) TaskBackupCrypto.encrypt(json, password.toCharArray()) else json
                    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
                }.getOrDefault(false)
            }
            busy = false
            editor.message = context.getString(if (ok) R.string.task_tasks_exported else R.string.task_err_export)
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val buf = ByteArray(64 * 1024)
                        val out = java.io.ByteArrayOutputStream()
                        var total = 0
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > 64 * 1024 * 1024) return@runCatching null
                            out.write(buf, 0, n)
                        }
                        out.toByteArray().toString(Charsets.UTF_8)
                    }
                }.getOrNull()
            }
            busy = false
            if (raw.isNullOrBlank()) {
                editor.message = context.getString(R.string.task_err_import)
            } else if (TaskBackupCrypto.isEncrypted(raw)) {
                pendingEncryptedRaw = raw
                importPassword = ""
                importError = null
                showImportPassword = true
            } else {
                pendingImportRaw = raw
            }
        }
    }
    fun doImport(raw: String) {
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { TaskStore.importJson(raw) }.getOrNull()
            }
            busy = false
            if (result == null) {
                editor.message = context.getString(R.string.task_err_import)
            } else {
                editor.message = context.getString(R.string.task_tasks_imported, result.added, result.updated, result.keptLocal)
            }
        }
    }
    val rows = buildList {
        add(
            navItem(
                stringResource(R.string.task_export_tasks),
                stringResource(R.string.task_export_tasks_desc),
                XnotesIcons.exportDoc,
                onClick = { if (!busy) { showExportChoice = true; exportError = null } },
            ),
        )
        add(
            navItem(
                stringResource(R.string.task_import_tasks),
                stringResource(R.string.task_import_tasks_desc),
                XnotesIcons.importDoc,
                onClick = { if (!busy) importLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain", "*/*")) },
            ),
        )
    }

    if (showExportChoice) {
        AlertDialog(
            onDismissRequest = { showExportChoice = false },
            title = { Text(stringResource(R.string.task_export_tasks)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        showExportChoice = false
                        pendingExportPassword = null
                        exportLauncher.launch("polars-tasks-${LocalDate.now()}.json")
                    }) { Text(stringResource(R.string.task_export_json)) }
                    TextButton(onClick = {
                        showExportChoice = false
                        exportPassword = ""
                        exportPassword2 = ""
                        exportError = null
                        showExportPassword = true
                    }) { Text(stringResource(R.string.task_export_encrypted)) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showExportChoice = false }) { Text(stringResource(R.string.task_cancel)) } },
        )
    }
    if (showExportPassword) {
        AlertDialog(
            onDismissRequest = { showExportPassword = false },
            title = { Text(stringResource(R.string.task_export_encrypt_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = exportPassword,
                        onValueChange = { exportPassword = it; exportError = null },
                        label = { Text(stringResource(R.string.task_export_password)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = exportPassword2,
                        onValueChange = { exportPassword2 = it; exportError = null },
                        label = { Text(stringResource(R.string.task_export_password_confirm)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    exportError?.let { Text(it, color = palette.danger.toComposeColor(), fontSize = 12.sp) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    when {
                        exportPassword.isBlank() -> exportError = context.getString(R.string.task_export_password)
                        exportPassword != exportPassword2 -> exportError = context.getString(R.string.task_export_password_mismatch)
                        else -> {
                            pendingExportPassword = exportPassword
                            showExportPassword = false
                            exportLauncher.launch("polars-tasks-${LocalDate.now()}.polars-tasks")
                        }
                    }
                }) { Text(stringResource(R.string.task_export_encrypted)) }
            },
            dismissButton = { TextButton(onClick = { showExportPassword = false }) { Text(stringResource(R.string.task_cancel)) } },
        )
    }
    if (showImportPassword) {
        AlertDialog(
            onDismissRequest = { showImportPassword = false; pendingEncryptedRaw = null },
            title = { Text(stringResource(R.string.task_import_password_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.task_import_password_hint))
                    OutlinedTextField(
                        value = importPassword,
                        onValueChange = { importPassword = it; importError = null },
                        label = { Text(stringResource(R.string.task_import_password_title)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    importError?.let { Text(it, color = palette.danger.toComposeColor(), fontSize = 12.sp) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val raw = pendingEncryptedRaw
                    if (raw == null) { showImportPassword = false; return@TextButton }
                    val decrypted = TaskBackupCrypto.decrypt(raw, importPassword.toCharArray())
                    if (decrypted == null) {
                        importError = context.getString(R.string.task_err_password)
                    } else {
                        showImportPassword = false
                        pendingEncryptedRaw = null
                        pendingImportRaw = decrypted
                    }
                }) { Text(stringResource(R.string.task_import_tasks)) }
            },
            dismissButton = { TextButton(onClick = { showImportPassword = false; pendingEncryptedRaw = null }) { Text(stringResource(R.string.task_cancel)) } },
        )
    }
    pendingImportRaw?.let { raw ->
        AlertDialog(
            onDismissRequest = { pendingImportRaw = null },
            title = { Text(stringResource(R.string.task_import_tasks)) },
            text = { Text(stringResource(R.string.task_import_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingImportRaw = null
                    doImport(raw)
                }) { Text(stringResource(R.string.task_import_tasks)) }
            },
            dismissButton = { TextButton(onClick = { pendingImportRaw = null }) { Text(stringResource(R.string.task_cancel)) } },
        )
    }
    return rows
}
