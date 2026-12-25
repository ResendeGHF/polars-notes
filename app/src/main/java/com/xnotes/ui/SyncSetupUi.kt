package com.xnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.platform.sync.SyncEngine
import com.xnotes.platform.sync.SyncProvider
import com.xnotes.sync.dropbox.DropboxApi
import com.xnotes.sync.dropbox.DropboxService
import com.xnotes.sync.filen.FilenService
import com.xnotes.sync.nextcloud.NextcloudService
import com.xnotes.sync.webdav.WebDavService
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.launch

/** A provider's monochrome logo, or a globe for WebDAV. */
@Composable
internal fun SyncServiceLogo(provider: SyncProvider, size: Dp) {
    val logo = when (provider) {
        SyncProvider.GDRIVE -> R.drawable.logo_gdrive
        SyncProvider.DROPBOX -> R.drawable.logo_dropbox
        SyncProvider.FILEN -> R.drawable.logo_filen
        SyncProvider.NEXTCLOUD -> R.drawable.logo_nextcloud
        SyncProvider.WEBDAV -> null
    }
    val tint = LocalPalette.current.text.toComposeColor()
    if (logo != null) Icon(painterResource(logo), null, tint = tint, modifier = Modifier.size(size))
    else Icon(XnotesIcons.globe, null, tint = tint, modifier = Modifier.size(size))
}

/** The five services as selectable logo cards; choosing one makes it the preferred sync provider. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SyncServiceChooser(selected: SyncProvider, onSelect: (SyncProvider) -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (provider in SyncProvider.entries) {
            val active = provider == selected
            val shape = MaterialTheme.shapes.medium
            Column(
                Modifier
                    .clip(shape)
                    .background((if (active) palette.selectionBackground else palette.menuBg).toComposeColor())
                    .border(1.dp, (if (active) palette.accent else palette.border).toComposeColor(), shape)
                    .clickable { onSelect(provider) }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SyncServiceLogo(provider, 22.dp)
                Text(
                    stringResource(provider.labelRes),
                    color = (if (active) palette.selectionForeground else palette.text).toComposeColor(),
                    fontSize = 11.5.sp,
                    lineHeight = 13.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

/** The sign-in form for the active non-Drive service, shown inline on the Sync page or inside a dialog. */
@Composable
internal fun SyncSignInPanel(editor: Editor, state: SyncEngine.State, modifier: Modifier = Modifier, onSignedIn: () -> Unit = {}) {
    val provider = SyncProvider.fromId(state.serviceId)
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 460.dp).verticalScroll(rememberScrollState()).padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (provider.isDrive) DriveSignIn(editor, state)
            else {
                Text(stringResource(provider.labelRes), color = LocalPalette.current.text.toComposeColor(), fontSize = 18.sp, fontWeight = FontWeight.Medium)
                when (provider) {
                    SyncProvider.NEXTCLOUD -> DavSignIn(
                        passwordLabel = R.string.sync_app_password,
                        hint = R.string.sync_nextcloud_app_password_hint,
                        signIn = { context, server, user, password, httpsOnly -> NextcloudService.signIn(context, server, user, password, httpsOnly) },
                        onSignedIn = onSignedIn,
                    )
                    SyncProvider.WEBDAV -> DavSignIn(
                        passwordLabel = R.string.sync_password,
                        hint = R.string.sync_webdav_hint,
                        signIn = { context, url, user, password, httpsOnly -> WebDavService.signIn(context, url, user, password, httpsOnly) },
                        onSignedIn = onSignedIn,
                    )
                    SyncProvider.DROPBOX -> DropboxSignIn(onSignedIn)
                    SyncProvider.FILEN -> FilenSignIn(onSignedIn)
                    SyncProvider.GDRIVE -> Unit
                }
            }
        }
    }
}

@Composable
private fun DriveSignIn(editor: Editor, state: SyncEngine.State) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(XnotesIcons.sync, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(40.dp))
        Text(stringResource(R.string.sync_lead), color = palette.text.toComposeColor(), fontSize = 16.sp, textAlign = TextAlign.Center)
        if (state.status == SyncEngine.Status.SIGNING_IN) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.accent.toComposeColor())
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.sync_signing_in), color = palette.text.toComposeColor(), fontSize = 14.sp)
                Spacer(Modifier.width(4.dp))
                SheetButton(stringResource(R.string.cancel), onClick = { SyncEngine.cancelSignIn() })
            }
        } else {
            SheetButton(
                stringResource(R.string.sync_connect_drive),
                Modifier.fillMaxWidth(),
                kind = ButtonKind.CONFIRM,
                enabled = SyncEngine.configured,
            ) {
                SyncEngine.connect { url -> if (!openSignIn(context, url)) SyncEngine.cancelSignIn() }
            }
        }
        if (!SyncEngine.configured) {
            Text(stringResource(R.string.sync_no_client), color = palette.textDim.toComposeColor(), fontSize = 13.sp, textAlign = TextAlign.Center)
        }
        state.trouble?.takeIf { it == SyncEngine.Trouble.NOT_GRANTED || it == SyncEngine.Trouble.FAILED }?.let {
            Text(troubleText(it), color = palette.danger.toComposeColor(), fontSize = 13.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun SignInFoot(error: String?, busy: Boolean, enabled: Boolean, onSignIn: () -> Unit) {
    val palette = LocalPalette.current
    error?.let { Text(it, color = palette.danger.toComposeColor(), fontSize = 12.sp) }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = palette.accent.toComposeColor(), trackColor = palette.border.toComposeColor())
    SheetButton(
        stringResource(R.string.sync_sign_in),
        Modifier.fillMaxWidth(),
        kind = ButtonKind.CONFIRM,
        enabled = enabled && !busy,
        onClick = onSignIn,
    )
}

@Composable
private fun DropboxSignIn(onSignedIn: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val fallback = stringResource(R.string.sync_sign_in_failed)
    val verifier = rememberSaveable { DropboxApi.newVerifier() }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Text(stringResource(R.string.sync_dropbox_hint), color = palette.textDim.toComposeColor(), fontSize = 13.sp, textAlign = TextAlign.Center)
    SheetButton(stringResource(R.string.sync_dropbox_open), Modifier.fillMaxWidth()) {
        if (!openSignIn(context, DropboxApi.authorizeUrl(verifier))) error = fallback
    }
    DialogField(code, { code = it }, label = stringResource(R.string.sync_dropbox_code), keyboardType = KeyboardType.Text)
    SignInFoot(error, busy, code.isNotBlank()) {
        error = null
        busy = true
        scope.launch {
            val result = DropboxService.signIn(context, code, verifier)
            busy = false
            result.fold({ SyncEngine.serviceSignedIn(); onSignedIn() }, { error = it.message ?: fallback })
        }
    }
}

@Composable
private fun DavSignIn(
    passwordLabel: Int,
    hint: Int,
    signIn: suspend (android.content.Context, String, String, String, Boolean) -> Result<Unit>,
    onSignedIn: () -> Unit = {},
) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val fallback = stringResource(R.string.sync_sign_in_failed)
    var server by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var httpsOnly by remember { mutableStateOf(true) }
    var confirmHttp by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    DialogField(server, { server = it }, label = stringResource(R.string.sync_server_address), keyboardType = KeyboardType.Uri)
    DialogField(user, { user = it }, label = stringResource(R.string.sync_user_name))
    DialogField(password, { password = it }, label = stringResource(passwordLabel), keyboardType = KeyboardType.Password, visualTransformation = PasswordVisualTransformation())
    Text(stringResource(hint), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
    Row(Modifier.fillMaxWidth().clickable { if (httpsOnly) confirmHttp = true else httpsOnly = true }, verticalAlignment = Alignment.CenterVertically) {
        Switch(checked = httpsOnly, onCheckedChange = { if (it) httpsOnly = true else confirmHttp = true })
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.sync_https_only), color = palette.text.toComposeColor(), fontSize = 13.sp)
    }
    SignInFoot(error, busy, server.isNotBlank() && user.isNotBlank() && password.isNotBlank()) {
        error = null
        busy = true
        scope.launch {
            val result = signIn(context, server, user, password, httpsOnly)
            busy = false
            result.fold({ SyncEngine.serviceSignedIn(); onSignedIn() }, { error = it.message ?: fallback })
        }
    }
    if (confirmHttp) SheetDialog(
        title = stringResource(R.string.sync_https_off_title),
        onDismiss = { confirmHttp = false },
        text = stringResource(R.string.sync_https_off_text),
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.sync_turn_off)) { httpsOnly = false; confirmHttp = false }
                DialogButton(stringResource(R.string.sync_turn_back_on), ButtonKind.CONFIRM) { confirmHttp = false }
            }
        },
    )
}

@Composable
private fun FilenSignIn(onSignedIn: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fallback = stringResource(R.string.sync_sign_in_failed)
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var twoFactor by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    DialogField(email, { email = it }, label = stringResource(R.string.sync_email), keyboardType = KeyboardType.Email)
    DialogField(password, { password = it }, label = stringResource(R.string.sync_password), keyboardType = KeyboardType.Password, visualTransformation = PasswordVisualTransformation())
    DialogField(twoFactor, { twoFactor = it }, label = stringResource(R.string.sync_two_factor_code), keyboardType = KeyboardType.Number)
    SignInFoot(error, busy, email.isNotBlank() && password.isNotBlank()) {
        error = null
        busy = true
        scope.launch {
            val result = FilenService.signIn(context, email, password, twoFactor)
            busy = false
            result.fold({ SyncEngine.serviceSignedIn(); onSignedIn() }, { error = it.message ?: fallback })
        }
    }
}

/** A dialog wrapper around [SyncSignInPanel] for the Preferences account row. */
@Composable
internal fun SyncSignInDialog(editor: Editor, state: SyncEngine.State, onDismiss: () -> Unit) {
    val provider = SyncProvider.fromId(state.serviceId)
    val openedConnected = remember { state.connected }
    LaunchedEffect(state.connected) { if (!openedConnected && state.connected) onDismiss() }
    SheetDialog(
        title = stringResource(provider.labelRes),
        onDismiss = onDismiss,
        width = 420.dp,
        content = {
            SyncSignInPanel(editor, state, Modifier.heightIn(max = 560.dp), onSignedIn = onDismiss)
        },
    )
}
