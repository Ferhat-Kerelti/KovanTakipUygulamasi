package com.ferhat.kovantakip.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * İnternetsiz (GPS uydusu) ve ağ tabanlı konum edinme yardımcısı.
 * Harici Google Play Services bağımlılığı olmadan tüm Android cihazlarda çalışır.
 */
object LocationHelper {

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun formatCoordinates(lat: Double, lng: Double): String {
        return String.format(Locale.US, "%.5f, %.5f", lat, lng)
    }

    @SuppressLint("MissingPermission")
    fun fetchCurrentLocation(
        context: Context,
        timeoutMs: Long = 10_000L,
        onResult: (Location?) -> Unit
    ) {
        if (!hasLocationPermission(context)) {
            onResult(null)
            return
        }

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (lm == null) {
            onResult(null)
            return
        }

        val bestLast = getBestLastKnownLocation(lm)
        val now = System.currentTimeMillis()
        // Son 2 dakika içinde alınmış taze bir konum varsa anında döndür
        if (bestLast != null && (now - bestLast.time) < 2 * 60 * 1000L) {
            onResult(bestLast)
            return
        }

        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER
        ).filter { provider ->
            runCatching { lm.isProviderEnabled(provider) }.getOrDefault(false)
        }

        if (providers.isEmpty()) {
            onResult(bestLast)
            return
        }

        var completed = false
        val mainHandler = Handler(Looper.getMainLooper())
        val listeners = mutableListOf<LocationListener>()

        fun finishWith(loc: Location?) {
            if (completed) return
            completed = true
            mainHandler.removeCallbacksAndMessages(null)
            listeners.forEach { listener ->
                runCatching { lm.removeUpdates(listener) }
            }
            listeners.clear()
            mainHandler.post { onResult(loc ?: bestLast) }
        }

        mainHandler.postDelayed({ finishWith(bestLast) }, timeoutMs)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val primaryProvider = providers.first()
            try {
                lm.getCurrentLocation(
                    primaryProvider,
                    null,
                    ContextCompat.getMainExecutor(context)
                ) { loc ->
                    if (loc != null) {
                        finishWith(loc)
                    } else if (providers.size > 1) {
                        runCatching {
                            lm.getCurrentLocation(
                                providers[1],
                                null,
                                ContextCompat.getMainExecutor(context)
                            ) { fallbackLoc -> finishWith(fallbackLoc ?: bestLast) }
                        }.onFailure { finishWith(bestLast) }
                    } else {
                        finishWith(bestLast)
                    }
                }
                return
            } catch (_: Exception) {
                // Eski listener akışına düş
            }
        }

        for (provider in providers) {
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    finishWith(location)
                }

                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {
                }

                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
            }
            listeners.add(listener)
            runCatching {
                @Suppress("DEPRECATION")
                lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun getBestLastKnownLocation(lm: LocationManager): Location? {
        val candidates = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        ).mapNotNull { provider ->
            runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
        }
        return candidates.maxByOrNull { it.time }
    }
}
