package dev.basalt.nearchat.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import dev.basalt.nearchat.core.Backup
import dev.basalt.nearchat.core.BackupFormat
import dev.basalt.ui.components.basaltFieldColors
import dev.basalt.ui.theme.Basalt
import dev.basalt.ui.theme.BasaltType
import dev.basalt.ui.theme.Gap
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** What the backup screens show: idle, or which job is running. */
enum class BackupBusy { None, Saving, Restoring }

private sealed interface Step {
    data class AskNewPassword(val uri: Uri) : Step
    data class AskPassword(val uri: Uri, val error: String?) : Step
    data class Confirm(val uri: Uri, val password: String, val inspected: Backup.Inspected) : Step
    data class Saved(val result: Backup.Saved) : Step
    data class Restored(val result: Backup.Restored) : Step
    data class Problem(val title: String, val message: String) : Step
}

/**
 * Hosts the save and restore flows: Android's "Save to" and file picker screens, the password
 * dialogs and the result dialogs. `content` gets the two actions and the busy state.
 */
@Composable
fun BackupHost(content: @Composable (save: () -> Unit, restore: () -> Unit, busy: BackupBusy) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(BackupBusy.None) }
    var step by remember { mutableStateOf<Step?>(null) }

    val createDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) step = Step.AskNewPassword(uri)
    }
    val openDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) step = Step.AskPassword(uri, null)
    }

    content(
        { if (busy == BackupBusy.None) createDoc.launch(BackupFormat.fileName()) },
        { if (busy == BackupBusy.None) openDoc.launch(arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed")) },
        busy,
    )

    when (val s = step) {
        null -> Unit
        is Step.AskNewPassword -> PasswordDialog(
            title = "Protect this backup",
            message = "The backup holds your chats and the private keys that prove who you are, so it needs a password " +
                "(at least ${BackupFormat.MIN_PASSWORD} characters). You will need it to restore. There is no way to recover a forgotten password.",
            confirmTwice = true,
            confirmLabel = "Save backup",
            busy = busy != BackupBusy.None,
            error = null,
            onCancel = {
                step = null
                runCatching { android.provider.DocumentsContract.deleteDocument(ctx.contentResolver, s.uri) }
            },
            onSubmit = { password ->
                busy = BackupBusy.Saving
                scope.launch {
                    step = try {
                        Step.Saved(Backup.save(ctx, s.uri, password))
                    } catch (e: Exception) {
                        Step.Problem("Could not save the backup", e.message ?: "Something went wrong.")
                    }
                    busy = BackupBusy.None
                }
            },
        )
        is Step.AskPassword -> PasswordDialog(
            title = "Backup password",
            message = "Enter the password you chose when you made this backup.",
            confirmTwice = false,
            confirmLabel = "Open backup",
            busy = busy != BackupBusy.None,
            error = s.error,
            onCancel = { step = null },
            onSubmit = { password ->
                busy = BackupBusy.Restoring
                scope.launch {
                    step = try {
                        Step.Confirm(s.uri, password, Backup.inspect(ctx, s.uri, password))
                    } catch (e: BackupFormat.WrongPassword) {
                        Step.AskPassword(s.uri, "That password is not right for this backup.")
                    } catch (e: Exception) {
                        Step.Problem("Could not open the backup", e.message ?: "This is not a Nearchat backup file.")
                    }
                    busy = BackupBusy.None
                }
            },
        )
        is Step.Confirm -> {
            val d = s.inspected.data
            val chats = d.chats.count { it.type != 2 }
            val made = if (d.exportedAt > 0) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(d.exportedAt)) else "an unknown date"
            val who = d.profile?.name ?: "this person"
            val identity = if (s.inspected.takesIdentity) {
                "This phone becomes $who again: same keys and fingerprint, so your contacts keep recognising you and messages waiting for you can arrive here."
            } else {
                "This phone already has its own keys and chats, so it keeps them. The chats are added, but contacts will see this phone as a different person until you scan QR codes again."
            }
            AlertDialog(
                onDismissRequest = { if (busy == BackupBusy.None) step = null },
                title = { Text("Restore this backup?") },
                text = {
                    Text(
                        "Made $made by $who, with $chats chats, ${d.contacts.size} contacts and ${d.messages.size} messages " +
                            "(${s.inspected.newMessages} not on this phone yet).\n\n$identity\n\nNothing already on this phone is deleted.",
                    )
                },
                confirmButton = {
                    TextButton(enabled = busy == BackupBusy.None, onClick = {
                        busy = BackupBusy.Restoring
                        scope.launch {
                            step = try {
                                Step.Restored(Backup.restore(ctx, s.uri, s.password))
                            } catch (e: Exception) {
                                Step.Problem("Could not restore the backup", e.message ?: "Something went wrong.")
                            }
                            busy = BackupBusy.None
                        }
                    }) { Text(if (busy == BackupBusy.Restoring) "Restoring…" else "Restore") }
                },
                dismissButton = { TextButton(enabled = busy == BackupBusy.None, onClick = { step = null }) { Text("Cancel") } },
            )
        }
        is Step.Saved -> AlertDialog(
            onDismissRequest = { step = null },
            title = { Text("Backup saved") },
            text = {
                val r = s.result
                Text(
                    "${r.chats} chats, ${r.messages} messages, ${r.contacts} contacts and ${r.media} photos or files are in the file, " +
                        "with your profile and keys, protected by your password. On a new phone, install Nearchat and choose Restore from a backup.",
                )
            },
            confirmButton = { TextButton(onClick = { step = null }) { Text("OK") } },
        )
        is Step.Restored -> {
            val r = s.result
            val close = {
                step = null
                Backup.finish(ctx, r)
            }
            AlertDialog(
                onDismissRequest = close,
                title = { Text("Restore finished") },
                text = {
                    val parts = buildList {
                        add("${r.messages} messages added")
                        if (r.skipped > 0) add("${r.skipped} were already here")
                        add("${r.chats} chats and ${r.contacts} contacts added")
                        if (r.media > 0) add("${r.media} photos or files")
                    }
                    Text(parts.joinToString(", ") + "." + if (r.identityRestored) "\n\nYour profile and keys are back: this phone is you again." else "")
                },
                confirmButton = { TextButton(onClick = close) { Text("OK") } },
            )
        }
        is Step.Problem -> AlertDialog(
            onDismissRequest = { step = null },
            title = { Text(s.title) },
            text = { Text(s.message) },
            confirmButton = { TextButton(onClick = { step = null }) { Text("OK") } },
        )
    }
}

@Composable
private fun PasswordDialog(
    title: String,
    message: String,
    confirmTwice: Boolean,
    confirmLabel: String,
    busy: Boolean,
    error: String?,
    onCancel: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    val p = Basalt.colors
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var local by remember { mutableStateOf<String?>(null) }
    fun submit() {
        when {
            password.length < BackupFormat.MIN_PASSWORD && confirmTwice -> local = "Use at least ${BackupFormat.MIN_PASSWORD} characters."
            password.isEmpty() -> local = "Enter the password."
            confirmTwice && password != repeat -> local = "The two passwords do not match."
            else -> onSubmit(password)
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onCancel() },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Gap.sm)) {
                Text(message, style = BasaltType.body, color = p.textMuted)
                TextField(
                    value = password,
                    onValueChange = { password = it; local = null },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    colors = basaltFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (confirmTwice) {
                    TextField(
                        value = repeat,
                        onValueChange = { repeat = it; local = null },
                        label = { Text("Repeat password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        colors = basaltFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                val shown = local ?: error
                if (shown != null) Text(shown, style = BasaltType.caption, color = p.danger)
                if (busy) Text("Working… this can take a few seconds.", style = BasaltType.caption, color = p.textMuted)
            }
        },
        confirmButton = { TextButton(enabled = !busy, onClick = { submit() }) { Text(confirmLabel) } },
        dismissButton = { TextButton(enabled = !busy, onClick = onCancel) { Text("Cancel") } },
    )
}
