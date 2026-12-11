package dev.basalt.nearchat.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import dev.basalt.ui.theme.Basalt
import dev.basalt.ui.theme.BasaltType
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

val AvatarColors = listOf(
    Color(0xFF10B981), Color(0xFF0EA5E9), Color(0xFF8B5CF6), Color(0xFFF59E0B),
    Color(0xFFEF4444), Color(0xFFEC4899), Color(0xFF14B8A6), Color(0xFF64748B),
)
val AvatarEmojis = listOf("", "🙂", "😎", "🌿", "⚡", "🐬", "🔥", "🌙", "🎧", "🏕️")

fun colorFor(seed: String, index: Int? = null): Color =
    AvatarColors[(index ?: (seed.hashCode() and 0x7FFFFFFF)).mod(AvatarColors.size)]

@Composable
fun Avatar(name: String, seed: String, size: Dp = 44.dp, colorIndex: Int? = null, emoji: String = "", group: Boolean = false) {
    val c = colorFor(seed, colorIndex)
    Box(Modifier.size(size).clip(CircleShape).background(c.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
        when {
            group -> Icon(Icons.Rounded.Groups, null, tint = c, modifier = Modifier.size(size * 0.5f))
            emoji.isNotEmpty() -> Text(emoji, fontSize = (size.value * 0.45f).sp)
            else -> Text(
                name.trim().split(Regex("\\s+")).take(2).mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("").ifEmpty { "?" },
                style = BasaltType.bodyStrong.copy(fontSize = (size.value * 0.36f).sp),
                color = c,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackBar(title: String, onBack: () -> Unit, subtitle: String? = null, actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}) {
    val p = Basalt.colors
    TopAppBar(
        title = {
            androidx.compose.foundation.layout.Column {
                Text(title, style = BasaltType.heading.copy(fontSize = 17.sp), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, style = BasaltType.caption, color = p.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = p.text) } },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = p.bg, scrolledContainerColor = p.bg),
    )
}

fun timeLabel(ms: Long, now: Long = System.currentTimeMillis()): String {
    if (ms <= 0) return ""
    val a = Calendar.getInstance().apply { timeInMillis = ms }
    val b = Calendar.getInstance().apply { timeInMillis = now }
    val y = Calendar.getInstance().apply { timeInMillis = now; add(Calendar.DAY_OF_YEAR, -1) }
    fun same(x: Calendar, z: Calendar) = x.get(Calendar.YEAR) == z.get(Calendar.YEAR) && x.get(Calendar.DAY_OF_YEAR) == z.get(Calendar.DAY_OF_YEAR)
    return when {
        same(a, b) -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))
        same(a, y) -> "Yesterday"
        now - ms < 6L * 86_400_000 -> SimpleDateFormat("EEE", Locale.getDefault()).format(Date(ms))
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(ms))
        else -> SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(ms))
    }
}

fun clockLabel(ms: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))

fun qrBitmap(text: String, size: Int = 720): Bitmap {
    val matrix = QRCodeWriter().encode(
        text, BarcodeFormat.QR_CODE, size, size,
        mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M),
    )
    val pixels = IntArray(size * size) { i -> if (matrix.get(i % size, i / size)) 0xFF0C0D10.toInt() else 0xFFFFFFFF.toInt() }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}

/** Decode a downscaled preview of an image file. */
fun thumbnail(path: String, maxSide: Int = 720): Bitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (bounds.outWidth / sample > maxSide || bounds.outHeight / sample > maxSide) sample *= 2
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
} catch (_: Exception) {
    null
}

fun sizeLabel(bytes: Long): String = dev.basalt.ui.updater.GitHub.formatBytes(bytes)
