package dev.basalt.nearchat.core

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Keeps the mesh running in the background while "Stay reachable" is on. */
class MeshService : Service() {
    companion object {
        const val ACTION_STOP = "dev.basalt.nearchat.STOP_REACHABLE"
        private const val TAG = "NearchatService"

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, MeshService::class.java))
            } catch (e: Exception) {
                // Android may refuse to start a foreground service from the background; the app starts it on next open.
                Log.w(TAG, "could not start", e)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MeshService::class.java))
        }

        /** Start or stop to match the setting. */
        fun sync(context: Context) {
            Prefs.init(context)
            if (Prefs.stayReachable.value && Prefs.profile.value != null) start(context) else stop(context)
        }
    }

    private var watcher: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Mesh.init(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Prefs.setStayReachable(false)
            stopSelf()
            requestTileUpdate()
            return START_NOT_STICKY
        }
        val base = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        // While live location sharing runs, also declare the location type so GPS keeps working in the background.
        val withLocation = if (Build.VERSION.SDK_INT >= 29 && LiveShare.isActive() && Locator.hasPermission(this)) {
            base or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        } else base
        try {
            ServiceCompat.startForeground(this, Notifier.SERVICE_ID, Notifier.serviceNotification(this, Mesh.connectedCount.value), withLocation)
        } catch (e: Exception) {
            try {
                ServiceCompat.startForeground(this, Notifier.SERVICE_ID, Notifier.serviceNotification(this, Mesh.connectedCount.value), base)
            } catch (e2: Exception) {
                Log.w(TAG, "startForeground failed", e2)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        Mesh.acquire("service")
        if (watcher == null) {
            watcher = Mesh.scope.launch {
                Mesh.connectedCount.combine(Mesh.running) { n, _ -> n }.collect { n ->
                    try {
                        androidx.core.app.NotificationManagerCompat.from(this@MeshService)
                            .notify(Notifier.SERVICE_ID, Notifier.serviceNotification(this@MeshService, n))
                    } catch (_: SecurityException) {
                    }
                }
            }
        }
        requestTileUpdate()
        return START_STICKY
    }

    override fun onDestroy() {
        watcher?.cancel()
        watcher = null
        Mesh.release("service")
        Mesh.flush()
        requestTileUpdate()
        super.onDestroy()
    }

    private fun requestTileUpdate() {
        try {
            TileService.requestListeningState(this, ComponentName(this, ReachableTileService::class.java))
        } catch (_: Exception) {
        }
    }
}

/** Quick Settings tile: "Nearchat reachable" on/off. */
class ReachableTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        Prefs.init(this)
        update()
    }

    override fun onClick() {
        super.onClick()
        Prefs.init(this)
        if (Prefs.profile.value == null) {
            update()
            return
        }
        val on = !Prefs.stayReachable.value
        Prefs.setStayReachable(on)
        if (on) MeshService.start(this) else MeshService.stop(this)
        update()
    }

    private fun update() {
        val tile = qsTile ?: return
        val on = Prefs.stayReachable.value && Prefs.profile.value != null
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Nearchat reachable"
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = if (on) "On" else "Off"
        tile.updateTile()
    }
}
