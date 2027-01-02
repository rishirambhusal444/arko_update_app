package com.arkoupdate.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.round

internal data class EventLocation(val lat: Double, val lon: Double, val area: String) {
    fun coordinates() = JSONObject().put("lat", lat).put("lon", lon)
    companion object {
        fun from(data: JSONObject): EventLocation {
            val area = listOf("municipality", "district", "province").map { data.optString(it) }
                .filter { it.isNotBlank() }.distinct().joinToString(" · ")
            return EventLocation(data.getDouble("lat"), data.getDouble("lon"), area)
        }
    }
}

@SuppressLint("MissingPermission") // Permission is checked for each request before accessing a provider.
@Composable
internal fun EventLocationPicker(api: NewsApi, value: EventLocation?, notice: Boolean,
                                enabled: Boolean, change: (EventLocation?) -> Unit) {
    val context = LocalContext.current
    val manager = remember { context.getSystemService(Context.LOCATION_SERVICE) as LocationManager }
    val fine = Manifest.permission.ACCESS_FINE_LOCATION
    val coarse = Manifest.permission.ACCESS_COARSE_LOCATION
    fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    var status by remember { mutableStateOf("") }
    var locating by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (granted(coarse) || granted(fine)) locating = true
        else status = "Location permission denied. Allow location and try again."
    }
    DisposableEffect(locating) {
        val signal = CancellationSignal()
        val unavailable = "Location unavailable. Turn on device location and try again at the event."
        if (locating) {
            status = "Finding your area…"
            val timeout = scope.launch {
                delay(25000)
                signal.cancel()
                locating = false
                status = unavailable
            }
            try {
                val provider = when {
                    granted(fine) && manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                    granted(coarse) && manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                    else -> error(unavailable)
                }
                @Suppress("DEPRECATION")
                LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(context)) { fix ->
                    if (!signal.isCanceled) {
                        timeout.cancel()
                        scope.launch {
                            try {
                                require(fix != null) { unavailable }
                                val point = JSONObject().put("lat", round(fix.latitude * 1000) / 1000)
                                    .put("lon", round(fix.longitude * 1000) / 1000)
                                val area = JSONObject(api.request("/newsroom/location", "POST", point))
                                change(EventLocation.from(area))
                                status = ""
                            } catch (e: CancellationException) { throw e }
                            catch (e: Exception) { status = e.message ?: unavailable }
                            finally { locating = false }
                        }
                    }
                }
            } catch (_: Exception) {
                timeout.cancel()
                status = unavailable
                locating = false
            }
        }
        onDispose { signal.cancel() }
    }
    Text("Event location", style = MaterialTheme.typography.titleMedium)
    Text(if (notice) "Use your location at the event. Only the area is published."
        else "Use your location at a public event. The approximate point will be visible to readers.",
        style = MaterialTheme.typography.bodySmall)
    value?.let { Text(it.area, color = MaterialTheme.colorScheme.primary) }
    if (status.isNotEmpty()) Text(status)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(enabled = enabled && !locating, onClick = {
            change(null)
            if (granted(fine) || granted(coarse)) locating = true
            else permission.launch(arrayOf(fine, coarse))
        }) { Text(if (value == null) "Use current location" else "Update location") }
        if (value != null) TextButton(enabled = enabled && !locating, onClick = { change(null); status = "" }) { Text("Remove") }
    }
}
