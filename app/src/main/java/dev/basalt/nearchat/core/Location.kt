package dev.basalt.nearchat.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** A position fix: plain values so it can be stored and sent. */
data class Fix(val lat: Double, val lon: Double, val accuracy: Double, val at: Long)

/**
 * GPS without Google Play location services: LocationManager's GPS provider works with no
 * internet. Indoors a first fix can take long or never come.
 */
object Locator {
    private val ctx: Context get() = Mesh.ctx

    fun hasPermission(context: Context = ctx) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun manager() = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    fun gpsEnabled(): Boolean = try { manager().isProviderEnabled(LocationManager.GPS_PROVIDER) } catch (_: Exception) { false }

    private fun Location.toFix() = Fix(latitude, longitude, accuracy.toDouble(), time.takeIf { it > 0 } ?: System.currentTimeMillis())

    /** One fresh fix, or null after [timeoutMs]. A last known GPS fix under a minute old is used straight away. */
    @SuppressLint("MissingPermission")
    suspend fun currentFix(timeoutMs: Long = Sos.GPS_TIMEOUT_MS): Fix? {
        if (!hasPermission()) return null
        val lm = manager()
        try {
            lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let {
                if (System.currentTimeMillis() - it.time < 60_000) return it.toFix()
            }
        } catch (_: Exception) {
        }
        if (!gpsEnabled()) return null
        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        try { lm.removeUpdates(this) } catch (_: Exception) {}
                        if (cont.isActive) cont.resume(location.toFix())
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }
                try {
                    lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0L, 0f, listener, Looper.getMainLooper())
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
                cont.invokeOnCancellation { try { lm.removeUpdates(listener) } catch (_: Exception) {} }
            }
        }
    }

    /** Continuous own position while a Find screen or SOS card is visible. */
    @SuppressLint("MissingPermission")
    fun updates(intervalMs: Long = 2_000): Flow<Fix> = callbackFlow {
        if (!hasPermission()) { close(); return@callbackFlow }
        val lm = manager()
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) { trySend(location.toFix()) }

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        try {
            lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { trySend(it.toFix()) }
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, intervalMs, 0f, listener, Looper.getMainLooper())
            if (lm.allProviders.contains(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, intervalMs, 0f, listener, Looper.getMainLooper())
            }
        } catch (_: Exception) {
        }
        awaitClose { try { lm.removeUpdates(listener) } catch (_: Exception) {} }
    }

    /** Correct a magnetic heading to true north at this place. */
    fun declination(fix: Fix?): Float =
        if (fix == null) 0f else GeomagneticField(fix.lat.toFloat(), fix.lon.toFloat(), 0f, fix.at).declination
}

/** Phone heading in degrees from magnetic north: rotation vector, else accelerometer + magnetometer. */
object Compass {
    fun available(context: Context): Boolean {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        return sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null ||
            (sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null && sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null)
    }

    fun headings(context: Context): Flow<Float> = callbackFlow {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val rotation = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val magnet = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        val r = FloatArray(9)
        val o = FloatArray(3)
        val gravity = FloatArray(3)
        val geomagnetic = FloatArray(3)
        var hasG = false
        var hasM = false
        var smoothed = Float.NaN
        fun emit(azimuthRad: Float) {
            val deg = ((Math.toDegrees(azimuthRad.toDouble()) + 360) % 360).toFloat()
            smoothed = if (smoothed.isNaN()) deg else {
                var d = deg - smoothed
                if (d > 180) d -= 360
                if (d < -180) d += 360
                (smoothed + d * 0.2f + 360) % 360
            }
            trySend(smoothed)
        }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                when (e.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(r, e.values)
                        SensorManager.getOrientation(r, o)
                        emit(o[0])
                    }
                    Sensor.TYPE_ACCELEROMETER -> { e.values.copyInto(gravity, 0, 0, 3); hasG = true }
                    Sensor.TYPE_MAGNETIC_FIELD -> { e.values.copyInto(geomagnetic, 0, 0, 3); hasM = true }
                }
                if (rotation == null && hasG && hasM && SensorManager.getRotationMatrix(r, null, gravity, geomagnetic)) {
                    SensorManager.getOrientation(r, o)
                    emit(o[0])
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        if (rotation != null) sm.registerListener(listener, rotation, SensorManager.SENSOR_DELAY_UI)
        else {
            accel?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
            magnet?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        }
        awaitClose { sm.unregisterListener(listener) }
    }
}

/** Live location shares this phone is sending: chat id -> end time. */
object LiveShare {
    const val MIN_INTERVAL_MS = 30_000L

    val active = MutableStateFlow<Map<String, Long>>(emptyMap())
    private var job: Job? = null

    fun isActive() = active.value.any { it.value > System.currentTimeMillis() }

    fun start(chatId: String, minutes: Int) {
        active.value = active.value + (chatId to System.currentTimeMillis() + minutes * 60_000L)
        ensureLoop()
        if (Prefs.stayReachable.value) MeshService.start(Mesh.ctx) // adds the location type while sharing
    }

    fun stop(chatId: String) {
        if (active.value[chatId] == null) return
        active.value = active.value - chatId
        Mesh.scope.launch { Mesh.sendLocationStop(chatId) }
    }

    private fun ensureLoop() {
        if (job?.isActive == true) return
        job = Mesh.scope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                val (live, ended) = active.value.entries.partition { it.value > now }
                ended.forEach { stop(it.key) }
                if (live.isEmpty()) break
                val fix = Locator.currentFix(25_000)
                if (fix != null) live.forEach { Mesh.sendLocation(it.key, fix, it.value) }
                delay(MIN_INTERVAL_MS)
            }
        }
    }
}
