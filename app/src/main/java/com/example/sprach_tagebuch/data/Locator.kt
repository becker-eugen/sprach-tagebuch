package com.example.sprach_tagebuch.data

import android.annotation.SuppressLint
import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.Locale
import kotlin.coroutines.resume

/** Fragt den Standort genau einmal ab, wenn man ihn hinzufügt. Im Hintergrund passiert nichts. */
class Locator(private val context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)

    val isEnabled get() = LocationManagerCompat.isLocationEnabled(manager)

    /** null, wenn sich der Standort nicht bestimmen lässt, etwa ohne Empfang. */
    suspend fun find(locale: Locale): Place? {
        val location = providers().firstNotNullOfOrNull { withTimeoutOrNull(SEARCH_TIME) { current(it) } } ?: return null
        val address = withTimeoutOrNull(NAME_TIME) { address(location, locale) }
        // Ohne Ortsnamen, etwa ohne Internet, stehen dort die Koordinaten.
        val name = address?.let(::placeName)
            ?: "%.4f, %.4f".format(Locale.ROOT, location.latitude, location.longitude)
        return Place(name, location.latitude, location.longitude)
    }

    private fun providers() = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
        add(LocationManager.NETWORK_PROVIDER)
        add(LocationManager.GPS_PROVIDER)
    }.filter { it in manager.allProviders && manager.isProviderEnabled(it) }

    // Die Oberfläche fragt vorher nach der Erlaubnis. GPS ist bei „ungefährem Standort“ trotzdem gesperrt.
    @SuppressLint("MissingPermission")
    private suspend fun current(provider: String): Location? = suspendCancellableCoroutine { waiting ->
        val signal = CancellationSignal()
        waiting.invokeOnCancellation { signal.cancel() }
        try {
            LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(context)) {
                if (waiting.isActive) waiting.resume(it)
            }
        } catch (_: SecurityException) {
            waiting.resume(null)
        }
    }

    /** Den Namen liefert der Kartendienst des Handys, meist von Google. Er bekommt dafür die Koordinaten. */
    private suspend fun address(location: Location, locale: Locale): Address? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context, locale)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return withContext(Dispatchers.IO) {
                try {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocation(location.latitude, location.longitude, 1)?.firstOrNull()
                } catch (_: IOException) {
                    null
                }
            }
        }
        return suspendCancellableCoroutine { waiting ->
            geocoder.getFromLocation(
                location.latitude,
                location.longitude,
                1,
                object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) = answer(addresses.firstOrNull())

                    override fun onError(errorMessage: String?) = answer(null)

                    private fun answer(address: Address?) {
                        if (waiting.isActive) waiting.resume(address)
                    }
                },
            )
        }
    }

    private companion object {
        const val SEARCH_TIME = 20_000L
        const val NAME_TIME = 8_000L
    }
}

/** Ortsteil und Ort, absichtlich ohne Straße, weil der Name auch in Export und PDF steht. */
fun placeName(address: Address): String? =
    listOfNotNull(address.subLocality, address.locality ?: address.subAdminArea ?: address.adminArea)
        .distinct().joinToString(", ").ifEmpty { address.countryName }
