package at.designer2k2.nearscan.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Acquires a single location fix then immediately stops listening — the whole point of NearScan
 * is that the GPS radio does NOT stay on during scanning. This is only used to prefill the
 * "Set Location" dialog with the user's current position, so a fast, rough network-based fix
 * is preferred over GPS: GPS can take 30+ seconds for a cold fix (especially indoors), while
 * network location (cell/WiFi-based) resolves almost instantly and is accurate enough for
 * a manually-set base location.
 */
@Singleton
class LocationHelper @Inject constructor() {

    @Suppress("MissingPermission")
    suspend fun getSingleFix(context: Context): Location? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null

        // A provider that is enabled but has no fix (indoors, no network) never calls back; without
        // a timeout the dialog's "Get GPS fix" spinner would run forever.
        return withTimeoutOrNull(FIX_TIMEOUT_MS) { awaitFix(lm) }
    }

    @Suppress("MissingPermission")
    private suspend fun awaitFix(lm: LocationManager): Location? =
        suspendCancellableCoroutine { cont ->
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    lm.removeUpdates(this)
                    if (cont.isActive) cont.resume(location)
                }

                @Deprecated("Deprecated in API 29")
                override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {
                }

                override fun onProviderDisabled(provider: String) {}
                override fun onProviderEnabled(provider: String) {}
            }

            // Network first: much faster than GPS, and plenty accurate for a manually-set location.
            val providers = listOfNotNull(
                LocationManager.NETWORK_PROVIDER.takeIf { lm.isProviderEnabled(it) },
                LocationManager.GPS_PROVIDER.takeIf { lm.isProviderEnabled(it) },
            )

            if (providers.isEmpty()) {
                cont.resume(null)
                return@suspendCancellableCoroutine
            }

            // Return a recent cached fix immediately (a days-old one could be a different city
            // and would silently become the logged base location); otherwise wait for one live update
            // from the fastest available provider.
            val nowNanos = SystemClock.elapsedRealtimeNanos()
            val lastKnown = providers.firstNotNullOfOrNull { provider ->
                lm.getLastKnownLocation(provider)?.takeIf { isFresh(it.elapsedRealtimeNanos, nowNanos) }
            }
            if (lastKnown != null) {
                cont.resume(lastKnown)
                return@suspendCancellableCoroutine
            }

            lm.requestSingleUpdate(providers.first(), listener, Looper.getMainLooper())
            cont.invokeOnCancellation { lm.removeUpdates(listener) }
        }

    companion object {
        const val FIX_TIMEOUT_MS = 20_000L
        const val MAX_LAST_KNOWN_AGE_MS = 2 * 60_000L

        /** True when a fix taken at [fixElapsedNanos] is recent enough to reuse at [nowNanos]. */
        fun isFresh(fixElapsedNanos: Long, nowNanos: Long): Boolean {
            val ageMs = (nowNanos - fixElapsedNanos) / 1_000_000L
            return ageMs in 0..MAX_LAST_KNOWN_AGE_MS
        }
    }
}
