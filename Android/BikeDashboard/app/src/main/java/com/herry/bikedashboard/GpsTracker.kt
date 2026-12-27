package com.herry.bikedashboard

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.hardware.GeomagneticField
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import kotlin.math.roundToInt
import com.herry.bikedashboard.v3.NavigationFixPolicy

// Single-threaded: all methods and GNSS callbacks run on Android's main looper.
class GpsTracker(private val context: Context) : LocationListener {
    private val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var start = SystemClock.elapsedRealtime()
    private var latest: Location? = null
    // Raw real GNSS is separate from the stricter speed/trip quality filter.
    private var raw: Location? = null
    private var rawMock = false
    private var lastInputLog = ""
    private var lastInputLogAt = 0L
    private var previous: Location? = null
    private var meters = 0.0
    private var maxSpeed: Int? = null
    private var seenSpeed = false
    private var registered = false
    private var message = "Waiting for GPS"
    @SuppressLint("MissingPermission")
    fun start() {
        if (registered) return
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            message = "Precise location permission required"
            return
        }
        try {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper())
            registered = true
            NavDiagnostics.log("GPS_INPUT registered=true provider=gps")
        } catch (e: Exception) {
            message = "GPS unavailable: ${e.javaClass.simpleName}"
            NavDiagnostics.log("GPS_INPUT registration failed: ${e.javaClass.simpleName}")
        }
    }

    fun stop() {
        runCatching { manager.removeUpdates(this) }
        registered = false
        raw = null; rawMock = false
        latest = null
        previous = null
    }

    fun reset() {
        start = SystemClock.elapsedRealtime()
        meters = 0.0
        maxSpeed = null
        seenSpeed = false
        previous = null
        latest = null
    }

    private fun fresh(l: Location): Boolean {
        val age = SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos
        return age in 0L..6_000_000_000L && l.hasAccuracy() && l.accuracy in 0f..30f
    }

    private fun speed(l: Location): Int? {
        if (!l.hasSpeed() || !l.speed.isFinite() || l.speed !in 0f..70f) return null
        if (Build.VERSION.SDK_INT >= 26 && l.hasSpeedAccuracy() && l.speedAccuracyMetersPerSecond > 2.5f) return null
        return (l.speed * 3.6f).roundToInt().coerceIn(0, 250)
    }

    override fun onLocationChanged(location: Location) {
        val l = Location(location)
        @Suppress("DEPRECATION")
        val mock=if(Build.VERSION.SDK_INT>=31) l.isMock else l.isFromMockProvider
        // Don't replace a newer sample with a delayed callback.
        val priorRaw=raw
        if(priorRaw!=null && l.elapsedRealtimeNanos<=priorRaw.elapsedRealtimeNanos) return
        raw=l; rawMock=mock
        if(mock){latest=null;previous=null;message="Mock GPS ignored";return}
        if (!fresh(l)) { latest = null; previous = null; message = "Weak or stale GPS fix"; return }
        val old = previous
        if (old != null && l.elapsedRealtimeNanos <= old.elapsedRealtimeNanos) return
        latest = l
        message = "GPS fix"
        val kph = speed(l)
        if (kph != null) { seenSpeed = true; maxSpeed = maxOf(maxSpeed ?: 0, kph) }
        if (old != null) {
            val dt = (l.elapsedRealtimeNanos - old.elapsedRealtimeNanos) / 1e9
            val distance = old.distanceTo(l).toDouble()
            // Integrate only plausible moving segments, never bridge a long outage.
            val oldSpeed = speed(old)
            if (dt in 0.2..6.0 && kph != null && oldSpeed != null &&
                maxOf(kph, oldSpeed) >= 5 && distance in 0.0..(70.0 * dt) &&
                distance <= (maxOf(kph,oldSpeed) / 3.6 + 8.0) * dt) {
                meters += distance
            }
        }
        previous = l
    }

    override fun onProviderDisabled(provider: String) { raw=null; rawMock=false; latest = null; previous = null; message = "Phone GPS is off" }
    override fun onProviderEnabled(provider: String) { message = "Waiting for GPS" }
    @Deprecated("Legacy callback")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    data class RouteFix(val location: Location?, val reason: String, val detail: String)

    // Uses Android monotonic timestamp; never supplies cached/mock/weak fixes to routing.
    fun routeFix(): RouteFix {
        val precise=context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED
        val enabled=runCatching { manager.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
        val l=raw
        val ns=if(l!=null) SystemClock.elapsedRealtimeNanos()-l.elapsedRealtimeNanos else -1L
        val age=if(ns>=0) ns/1_000_000L else -1L
        val reason=NavigationFixPolicy.rejection(precise,enabled,l!=null,l?.provider,
            false,rawMock,l?.hasAccuracy()==true,l?.accuracy ?: Float.NaN,age)
        val detail="registered=$registered permission=$precise gpsEnabled=$enabled reason=$reason provider=${l?.provider ?: "-"} accuracy=${l?.let { if(it.hasAccuracy() && it.accuracy.isFinite()) it.accuracy.roundToInt().toString() else "-" } ?: "-"} ageMs=$age"
        val key="$registered/$precise/$enabled/$reason/${l?.provider}"
        val now=SystemClock.elapsedRealtime()
        if(key!=lastInputLog || now-lastInputLogAt>=10000L) {
            NavDiagnostics.log("GPS_INPUT $detail")
            lastInputLog=key;lastInputLogAt=now
        }
        return RouteFix(if(reason=="OK") l?.let { Location(it) } else null,reason,detail)
    }

    fun declination():Float? {
        val l=latest?.takeIf { fresh(it) } ?: return null
        return runCatching { GeomagneticField(l.latitude.toFloat(),l.longitude.toFloat(),l.altitude.toFloat(),System.currentTimeMillis()).declination }
            .getOrNull()?.takeIf { it.isFinite() }
    }

    fun reading(): RideReading {
        val navFix=routeFix() // Preflight diagnostics also run before a route starts.
        val elapsed = ((SystemClock.elapsedRealtime() - start) / 1000).coerceIn(0L, 999999L).toInt()
        val providerOn = registered && runCatching { manager.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
        val l = latest?.takeIf { providerOn && fresh(it) }
        val kph = l?.let { speed(it) }
        val heading = if (l != null && kph != null && kph >= 7 && l.hasBearing() && l.bearing.isFinite() &&
            !(Build.VERSION.SDK_INT >= 26 && l.hasBearingAccuracy() && l.bearingAccuracyDegrees > 45f))
            ((l.bearing.roundToInt() % 360) + 360) % 360 else null
        if (l == null) previous = null
        return RideReading(
            kph, heading, meters.roundToInt().coerceIn(0,9999999), elapsed,
            if (seenSpeed && elapsed > 0) (meters * 3.6 / elapsed).roundToInt().coerceIn(0,250) else null,
            maxSpeed,
            if (!registered) message else if (!providerOn) "Phone GPS is off"
            else if (l == null) when(navFix.reason) {
                "OK" -> "GPS ready for navigation; waiting for higher-quality ride fix"
                "ACCURACY" -> "GPS weak: need accuracy under 50 m"
                "STALE" -> "GPS last fix expired"
                "NOT_REAL" -> "Mock GPS ignored"
                "PROVIDER" -> "Waiting for phone GNSS signal"
                "PERMISSION" -> "Precise location permission required"
                else -> "Waiting for phone GPS fix (${navFix.reason})"
            } else if (kph == null) "GPS fix ready; speed unavailable" else "GPS fix (estimated)"
        )
    }
}
