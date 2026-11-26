package dev.basalt.nearchat.core

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import dev.basalt.nearchat.MainActivity
import dev.basalt.nearchat.R
import kotlinx.coroutines.launch

object Notifier {
    const val CH_MESSAGES = "messages"
    const val CH_SERVICE = "reachable"
    const val CH_CALLS = "calls"
    const val CH_SOS = "sos"
    const val SERVICE_ID = 1
    const val CALL_ID = 2
    const val REQUEST_ID = 3
    const val KEY_REPLY = "reply"
    const val ACTION_REPLY = "dev.basalt.nearchat.REPLY"
    const val ACTION_READ = "dev.basalt.nearchat.MARK_READ"
    const val EXTRA_CHAT = "chat"

    private lateinit var ctx: Context

    fun init(context: Context) {
        ctx = context.applicationContext
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CH_MESSAGES, "Messages", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "New messages and contact requests"
            })
            nm.createNotificationChannel(NotificationChannel(CH_SERVICE, "Stay reachable", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Quiet ongoing notification while Nearchat keeps the mesh running"
                setShowBadge(false)
            })
            nm.createNotificationChannel(NotificationChannel(CH_CALLS, "Calls", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Incoming voice calls"
            })
            nm.createNotificationChannel(NotificationChannel(CH_SOS, "SOS alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Emergency alerts from people nearby. Loud, and shown full screen."
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 600, 300, 600, 300, 600)
                setBypassDnd(true)
                setSound(
                    android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM),
                    android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM).build(),
                )
            })
        }
    }

    private fun canPost() = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun openIntent(context: Context, uri: String?, code: Int): PendingIntent {
        val i = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (uri != null) i.data = Uri.parse(uri)
        return PendingIntent.getActivity(context, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun code(chatId: String) = chatId.hashCode() and 0x0FFFFFFF

    fun message(chatId: String, title: String, text: String) {
        if (!canPost()) return
        val c = code(chatId)
        val replyIntent = PendingIntent.getBroadcast(
            ctx, c,
            Intent(ctx, NotificationActionReceiver::class.java).setAction(ACTION_REPLY).putExtra(EXTRA_CHAT, chatId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        val readIntent = PendingIntent.getBroadcast(
            ctx, c + 1,
            Intent(ctx, NotificationActionReceiver::class.java).setAction(ACTION_READ).putExtra(EXTRA_CHAT, chatId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val reply = NotificationCompat.Action.Builder(R.drawable.ic_stat_nearchat, "Reply", replyIntent)
            .addRemoteInput(RemoteInput.Builder(KEY_REPLY).setLabel("Reply").build())
            .setAllowGeneratedReplies(true)
            .build()
        val n = NotificationCompat.Builder(ctx, CH_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_nearchat)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openIntent(ctx, "nearchat://chat/$chatId", c + 2))
            .addAction(reply)
            .addAction(R.drawable.ic_stat_nearchat, "Mark read", readIntent)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(chatId, 0, n)
        } catch (_: SecurityException) {
        }
    }

    fun request(name: String) {
        if (!canPost()) return
        val n = NotificationCompat.Builder(ctx, CH_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_nearchat)
            .setContentTitle("Contact request")
            .setContentText("$name wants to add you. Open the Nearby tab to accept.")
            .setAutoCancel(true)
            .setContentIntent(openIntent(ctx, "nearchat://nearby", REQUEST_ID))
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(REQUEST_ID, n)
        } catch (_: SecurityException) {
        }
    }

    fun incomingCall(name: String) {
        if (!canPost()) return
        val open = openIntent(ctx, "nearchat://call", CALL_ID)
        val n = NotificationCompat.Builder(ctx, CH_CALLS)
            .setSmallIcon(R.drawable.ic_stat_nearchat)
            .setContentTitle("Incoming call")
            .setContentText("$name is calling over Nearchat")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(CALL_ID, n)
        } catch (_: SecurityException) {
        }
    }

    /** Loud, full-screen alert for an incoming SOS. */
    fun sos(chatId: String, name: String, note: String, hasLocation: Boolean) {
        if (!canPost()) return
        val open = openIntent(ctx, "nearchat://chat/$chatId", code(chatId) + 7)
        val text = buildString {
            append(if (note.isNotEmpty()) note else "$name needs help.")
            append(if (hasLocation) " Open to see the direction and distance." else " No location was included.")
        }
        val n = NotificationCompat.Builder(ctx, CH_SOS)
            .setSmallIcon(R.drawable.ic_stat_nearchat)
            .setContentTitle("SOS from $name")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setColor(0xFFDC2626.toInt())
            .setAutoCancel(true)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify("sos-$chatId-${System.currentTimeMillis()}", 0, n)
        } catch (_: SecurityException) {
        }
    }

    fun cancelCall() = NotificationManagerCompat.from(ctx).cancel(CALL_ID)

    fun cancel(chatId: String) = NotificationManagerCompat.from(ctx).cancel(chatId, 0)

    fun serviceNotification(context: Context, peers: Int): android.app.Notification {
        val stop = PendingIntent.getService(
            context, 10, Intent(context, MeshService::class.java).setAction(MeshService.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = when (peers) {
            0 -> "Reachable · looking for Nearchat phones nearby"
            1 -> "Reachable · 1 phone in range"
            else -> "Reachable · $peers phones in range"
        }
        return NotificationCompat.Builder(context, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_nearchat)
            .setContentTitle("Nearchat")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openIntent(context, null, 11))
            .addAction(R.drawable.ic_stat_nearchat, "Turn off", stop)
            .build()
    }
}

/** Reply and Mark read straight from a message notification. */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val chatId = intent.getStringExtra(Notifier.EXTRA_CHAT) ?: return
        Mesh.init(context)
        val pending = goAsync()
        Mesh.scope.launch {
            try {
                when (intent.action) {
                    Notifier.ACTION_REPLY -> {
                        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Notifier.KEY_REPLY)?.toString()
                        if (!text.isNullOrBlank()) Mesh.sendText(chatId, text)
                        Mesh.markRead(chatId)
                    }
                    Notifier.ACTION_READ -> Mesh.markRead(chatId)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
