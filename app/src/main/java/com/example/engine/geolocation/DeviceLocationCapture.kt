package com.example.engine.geolocation

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

data class CapturedCoordinates(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val providerName: String = "",
)

object DeviceLocationCapture {
    private const val CAPTURE_TIMEOUT_MS = 5_000L

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    suspend fun captureSingleFix(context: Context): Result<CapturedCoordinates> {
        if (!hasLocationPermission(context)) {
            return Result.failure(
                SecurityException("Location permission is required to capture coordinates.")
            )
        }
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return Result.failure(
                IllegalStateException("Location service unavailable on this device.")
            )

        val candidateProviders = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
        }

        val enabledProviders = candidateProviders.filter { provider ->
            runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
        }

        // Also check passive last-known even if active providers are disabled or slow
        val lastKnownProviders = buildList {
            addAll(candidateProviders)
            add(LocationManager.PASSIVE_PROVIDER)
        }.distinct()

        val freshFix: Location? = if (enabledProviders.isNotEmpty()) {
            withTimeoutOrNull(CAPTURE_TIMEOUT_MS) {
                requestFirstAvailableLocation(manager, enabledProviders)
            }
        } else {
            null
        }

        val fallbackLastKnown = pickFreshestValidLocation(
            lastKnownProviders.mapNotNull { provider ->
                runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
            }
        )

        val resolved = freshFix ?: fallbackLastKnown
        return if (resolved != null && isValidFix(resolved)) {
            Result.success(
                CapturedCoordinates(
                    latitude = resolved.latitude,
                    longitude = resolved.longitude,
                    accuracyMeters = resolved.accuracy.takeIf { it.isFinite() && it >= 1f } ?: 15f,
                    providerName = resolved.provider.orEmpty(),
                )
            )
        } else if (enabledProviders.isEmpty()) {
            Result.failure(
                IllegalStateException("Turn on device location (GPS or Network) or use map/pin-code search below.")
            )
        } else {
            Result.failure(
                IllegalStateException("Unable to acquire a location fix right now. Try map or pin-code search below.")
            )
        }
    }

    internal fun pickFreshestValidLocation(locations: List<Location>): Location? {
        return locations
            .filter { isValidFix(it) }
            .maxWithOrNull(
                compareBy<Location> { it.time }
                    .thenByDescending { -(it.accuracy.takeIf { a -> a.isFinite() && a > 0f } ?: Float.MAX_VALUE) }
            )
    }

    private fun isValidFix(location: Location): Boolean {
        return location.latitude.isFinite() &&
            location.latitude in -90.0..90.0 &&
            location.longitude.isFinite() &&
            location.longitude in -180.0..180.0
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestFirstAvailableLocation(
        manager: LocationManager,
        providers: List<String>,
    ): Location? = suspendCancellableCoroutine { cont ->
        val settled = AtomicBoolean(false)
        val remaining = AtomicInteger(providers.size)
        val mainHandler = Handler(Looper.getMainLooper())
        val mainExecutor = Executor { runnable -> mainHandler.post(runnable) }
        val cancellers = mutableListOf<() -> Unit>()

        fun cancelAll() {
            cancellers.forEach { cancel -> runCatching { cancel() } }
        }

        fun finishWith(location: Location?) {
            if (location != null && isValidFix(location)) {
                if (settled.compareAndSet(false, true)) {
                    cancelAll()
                    if (cont.isActive) cont.resume(location)
                }
            } else {
                if (remaining.decrementAndGet() <= 0 && settled.compareAndSet(false, true)) {
                    cancelAll()
                    if (cont.isActive) cont.resume(null)
                }
            }
        }

        cont.invokeOnCancellation {
            settled.set(true)
            cancelAll()
        }

        for (provider in providers) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val signal = CancellationSignal()
                cancellers.add { signal.cancel() }
                runCatching {
                    manager.getCurrentLocation(
                        provider,
                        signal,
                        mainExecutor,
                    ) { location ->
                        finishWith(location)
                    }
                }.onFailure {
                    finishWith(null)
                }
            } else {
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        runCatching { manager.removeUpdates(this) }
                        finishWith(location)
                    }
                }
                cancellers.add {
                    runCatching { manager.removeUpdates(listener) }
                }
                runCatching {
                    @Suppress("DEPRECATION")
                    manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                }.onFailure {
                    finishWith(null)
                }
            }
        }
    }
}
