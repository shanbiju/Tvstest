package com.rtrconnect.app

import android.Manifest
import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Writer

internal sealed interface Action {
    data object Scan : Action
    data class Connect(val address: String, val remember: Boolean = false) : Action
    data class Record(val automatic: Boolean = false) : Action
}

internal data class Export(val name: String, val write: (Writer) -> Unit)

internal class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as RtrApplication
    val bluetooth = app.bluetooth
    val settings = app.settings
    val rideStatus = app.rides.status
    val rides = app.database.rides().observe()
    val feedback = MutableStateFlow<String?>(null)
    var pending: Action? = null
    var export: Export? = null
    var autoConnectChecked = false
    var blockAutoConnect = false
    var autoRideHandled = false
    val selectedRide = MutableStateFlow<Long?>(null)

    fun ridePoints(id: Long) = app.database.rides().observePoints(id)

    fun <T> setting(key: Preferences.Key<T>, value: T) = change { app.preferences.set(key, value) }
    fun setSpeedUnits(imperial: Boolean) = change { app.preferences.setSpeedUnits(imperial) }
    fun forget() = change {
        blockAutoConnect = true
        app.preferences.forget()
    }

    fun deleteRide(id: Long) = change {
        app.database.rides().delete(id)
        selectedRide.value = null
    }

    fun clearLocalData() = change {
        check(!rideStatus.value.recording && !rideStatus.value.saving) { "Stop the ride before clearing data." }
        blockAutoConnect = true
        app.stopService(Intent(app, BluetoothSession::class.java))
        bluetooth.resetDiagnostics()
        app.database.rides().deleteAll()
        app.preferences.clear()
        feedback.value = "Local data cleared"
    }

    fun change(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                feedback.value = e.message ?: "Action failed"
            }
        }
    }

    fun writeExport(uri: Uri?, requested: Export?) {
        if (uri == null || requested == null) return
        change {
            withContext(Dispatchers.IO) {
                val output = checkNotNull(app.contentResolver.openOutputStream(uri)) { "Cannot open export destination" }
                output.bufferedWriter(Charsets.UTF_8).use(requested.write)
            }
            feedback.value = "Export saved"
        }
    }

    fun diagnosticExport(packetsOnly: Boolean): Export {
        val state = bluetooth.state.value
        return Export(if (packetsOnly) "rtr-packets.txt" else "rtr-bluetooth.txt") { writer ->
            writer.appendLine("RTR Connect passive Bluetooth diagnostics (UTC)")
            writer.appendLine("State: ${state.stage.label}")
            writer.appendLine("RSSI: ${state.rssi ?: "unavailable"} dBm")
            writer.appendLine("ATT MTU: ${state.mtu ?: "unavailable"}")
            if (!packetsOnly) state.services.forEach { service ->
                writer.appendLine("Service ${service.uuid}")
                service.characteristics.forEach { writer.appendLine("  ${it.uuid} ${it.properties}") }
            }
            state.entries.filter { !packetsOnly || it.hex != null }.forEach {
                writer.appendLine(listOfNotNull(it.time.toString(), it.message, it.characteristic?.toString(), it.hex)
                    .joinToString("  "))
            }
        }
    }
}

internal class MainActivity : ComponentActivity() {
    private val model by viewModels<MainViewModel>()
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val action = model.pending ?: return@registerForActivityResult
        model.pending = null
        if (hasPermissions(permissionsFor(action))) {
            perform(action)
        } else if (action is Action.Record) {
            model.feedback.value = "Precise location is required for GPS rides. You can grant it in system settings."
        } else {
            model.bluetooth.unavailable(LinkStage.PERMISSION, "Allow Bluetooth access in system settings.")
        }
    }
    private val enableBluetooth = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val action = model.pending ?: return@registerForActivityResult
        model.pending = null
        if (model.bluetooth.enabled()) request(action)
        else model.bluetooth.unavailable(LinkStage.DISABLED, "Turn on Bluetooth to start.")
    }
    private val textExport = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain"), ::finishExport)
    private val csvExport = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv"), ::finishExport)
    private val gpxExport = registerForActivityResult(ActivityResultContracts.CreateDocument("application/gpx+xml"), ::finishExport)
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        model.feedback.value = if (granted) "Session notifications enabled" else "Session notifications are disabled"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RtrApp(
                model = model,
                request = ::request,
                disconnect = {
                    model.blockAutoConnect = true
                    stopService(Intent(this, BluetoothSession::class.java))
                    model.bluetooth.stopSession()
                },
                stopRide = { stopService(Intent(this, RideSession::class.java)) },
                save = ::export,
                enableNotifications = {
                    if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else model.feedback.value = "Manage session notifications in Android settings."
                },
                openMaps = ::openMaps
            )
        }
    }

    private fun permissionsFor(action: Action) = when (action) {
        Action.Scan -> bluetoothPermissions(Build.VERSION.SDK_INT, true)
        is Action.Connect -> bluetoothPermissions(Build.VERSION.SDK_INT, false)
        is Action.Record -> listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    private fun request(action: Action) {
        if (model.pending != null) return
        val required = permissionsFor(action)
        if (!hasPermissions(required)) {
            if (action is Action.Record && action.automatic) return
            model.pending = action
            val toRequest = if (action is Action.Record || (action == Action.Scan && Build.VERSION.SDK_INT <= 30)) {
                required + Manifest.permission.ACCESS_COARSE_LOCATION
            } else required
            permissions.launch(toRequest.toTypedArray())
        } else perform(action)
    }

    private fun perform(action: Action) {
        try {
            if (action !is Action.Record && !model.bluetooth.enabled()) {
                model.pending = action
                enableBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                return
            }
            when (action) {
                Action.Scan -> model.bluetooth.scan()
                is Action.Connect -> {
                    ContextCompat.startForegroundService(
                        this, Intent(this, BluetoothSession::class.java).putExtra(BluetoothSession.ADDRESS, action.address)
                    )
                    if (action.remember) model.setting(Options.preferred, action.address)
                }
                is Action.Record -> ContextCompat.startForegroundService(
                    this, Intent(this, RideSession::class.java).putExtra(RideSession.AUTOMATIC, action.automatic)
                )
            }
        } catch (e: RuntimeException) {
            model.pending = null
            model.feedback.value = e.message ?: "The requested session could not start."
        }
    }

    private fun export(export: Export) {
        model.export = export
        when {
            export.name.endsWith(".csv") -> csvExport.launch(export.name)
            export.name.endsWith(".gpx") -> gpxExport.launch(export.name)
            else -> textExport.launch(export.name)
        }
    }

    private fun finishExport(uri: Uri?) {
        val requested = model.export
        model.export = null
        model.writeExport(uri, requested)
    }

    private fun openMaps(destination: String) {
        val intent = Intent(Intent.ACTION_VIEW, "geo:0,0?q=${Uri.encode(destination.trim())}".toUri())
        try {
            startActivity(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            model.feedback.value = "Install a map app to search for destinations."
        }
    }
}
