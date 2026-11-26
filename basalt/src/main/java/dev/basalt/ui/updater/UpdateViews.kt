package dev.basalt.ui.updater

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.basalt.ui.components.BButton
import dev.basalt.ui.components.BButtonVariant
import dev.basalt.ui.components.BCard
import dev.basalt.ui.components.BDivider
import dev.basalt.ui.components.BGroup
import dev.basalt.ui.components.BListRow
import dev.basalt.ui.components.BProgressBar
import dev.basalt.ui.theme.Basalt
import dev.basalt.ui.theme.BasaltType
import dev.basalt.ui.theme.Gap

/** Shows nothing unless there is something to say about an update. Put it at the top of the first tab. */
@Composable
fun UpdateCard(showUpToDate: Boolean = false, modifier: Modifier = Modifier.padding(bottom = Gap.md)) {
    val s by BasaltUpdater.state.collectAsState()
    val p = Basalt.colors
    val ctx = LocalContext.current
    var border: Color? = null
    val body: (@Composable () -> Unit)? = when (s.phase) {
        UpdatePhase.Idle -> null
        UpdatePhase.Checking -> if (showUpToDate) ({ StatusRow(null, "Checking for updates…", p.textMuted, busy = true) }) else null
        UpdatePhase.UpToDate -> if (showUpToDate) ({
            StatusRow(Icons.Rounded.CheckCircle, "You're on the latest version (${BasaltUpdater.currentVersion})", p.success)
        }) else null
        UpdatePhase.Error -> ({
            Column {
                StatusRow(Icons.Rounded.ErrorOutline, "Update problem", p.danger)
                Spacer(Modifier.height(Gap.sm))
                Text(s.message ?: "Something went wrong.", style = BasaltType.body.copy(fontSize = 14.sp), color = p.textMuted)
                Spacer(Modifier.height(Gap.md))
                Row(horizontalArrangement = Arrangement.spacedBy(Gap.sm)) {
                    if (s.update != null) BButton("Retry", { BasaltUpdater.download() }, Modifier.weight(1f))
                    BButton("Dismiss", { BasaltUpdater.dismiss() }, Modifier.weight(1f), variant = BButtonVariant.Secondary)
                }
            }
        })
        UpdatePhase.Available, UpdatePhase.Downloading, UpdatePhase.Ready -> {
            border = p.accent
            val u = s.update!!
            ({
                Column {
                    StatusRow(Icons.Rounded.AutoAwesome, "Version ${u.version} is available", p.accent)
                    Spacer(Modifier.height(Gap.xs))
                    Text("You have ${BasaltUpdater.currentVersion} · ${GitHub.formatBytes(u.sizeBytes)}", style = BasaltType.caption, color = p.textMuted)
                    val notes = u.notes.replace(Regex("\\*\\*Full Changelog\\*\\*.*", RegexOption.DOT_MATCHES_ALL), "")
                        .replace(Regex("^#+\\s*", RegexOption.MULTILINE), "").trim()
                    if (notes.isNotEmpty()) {
                        Spacer(Modifier.height(Gap.sm))
                        Text(notes, maxLines = 6, overflow = TextOverflow.Ellipsis, style = BasaltType.body.copy(fontSize = 14.sp), color = p.textMuted)
                    }
                    Spacer(Modifier.height(Gap.md))
                    when (s.phase) {
                        UpdatePhase.Downloading -> {
                            BProgressBar(s.progress)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Downloading… ${(s.progress * 100).toInt()}%", style = BasaltType.caption, color = p.textMuted, modifier = Modifier.weight(1f))
                                BButton("Cancel", { BasaltUpdater.cancel() }, variant = BButtonVariant.Ghost)
                            }
                        }
                        UpdatePhase.Ready -> {
                            if (s.needsPermission) {
                                Text(
                                    "Allow this app to install updates in the screen that opened, then come back and tap Install.",
                                    style = BasaltType.caption, color = p.warning, modifier = Modifier.padding(bottom = Gap.sm),
                                )
                            }
                            BButton("Install update", { BasaltUpdater.install(ctx) }, icon = Icons.Rounded.Download, expand = true)
                        }
                        else -> Row(horizontalArrangement = Arrangement.spacedBy(Gap.sm)) {
                            BButton("Update", { BasaltUpdater.download() }, Modifier.weight(1f), icon = Icons.Rounded.Download)
                            BButton("Skip", { BasaltUpdater.skip() }, Modifier.weight(1f), variant = BButtonVariant.Secondary)
                        }
                    }
                }
            })
        }
    }
    if (body != null) {
        BCard(modifier = modifier, borderColor = border) { body() }
    }
}

@Composable
private fun StatusRow(icon: ImageVector?, text: String, color: Color, busy: Boolean = false) {
    val p = Basalt.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = color)
        else if (icon != null) Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(Gap.sm))
        Text(text, style = BasaltType.bodyStrong, color = p.text)
    }
}

/** Settings block: a "Check for updates" row, release notes and the status card. */
@Composable
fun UpdatesSection(title: String = "Updates") {
    val s by BasaltUpdater.state.collectAsState()
    val p = Basalt.colors
    val ctx = LocalContext.current
    val checking = s.phase == UpdatePhase.Checking
    Column {
        BGroup(title = title) {
            BListRow(
                title = "Check for updates",
                subtitle = "Version ${BasaltUpdater.currentVersion.ifEmpty { "—" }} · checks each time the app opens (needs internet)",
                icon = Icons.Rounded.SystemUpdate,
                trailing = {
                    if (checking) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = p.accent)
                    else Text("Check", style = BasaltType.label, color = p.accent)
                },
                onClick = if (checking) null else ({ BasaltUpdater.check() }),
            )
            BDivider()
            BListRow(
                title = "Release notes",
                subtitle = "All versions on GitHub",
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                chevron = true,
                onClick = { BasaltUpdater.openReleases(ctx) },
            )
        }
        Spacer(Modifier.height(Gap.md))
        UpdateCard(showUpToDate = true, modifier = Modifier)
    }
}
