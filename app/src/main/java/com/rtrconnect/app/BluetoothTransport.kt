package com.rtrconnect.app

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.util.UUID

internal enum class LinkStage(val label: String) {
    DISCONNECTED("Disconnected"), DISABLED("Bluetooth off"), PERMISSION("Permission required"),
    SCANNING("Scanning"), DEVICE_FOUND("Device discovered"), CONNECTING("Connecting"),
    BONDING("Bonding"), DISCOVERING("Discovering services"), SUBSCRIBING("Configuring GATT"),
    TRANSPORT("BLE connected · protocol unverified"), RECONNECTING("Reconnecting"), ERROR("Error")
}

internal fun LinkStage.inSession() = when (this) {
    LinkStage.CONNECTING, LinkStage.BONDING, LinkStage.DISCOVERING, LinkStage.SUBSCRIBING,
    LinkStage.TRANSPORT, LinkStage.RECONNECTING -> true
    else -> false
}

internal data class Motorcycle(val address: String, val name: String, val bonded: Boolean, val rssi: Int?)
internal data class ServiceInfo(val uuid: UUID, val characteristics: List<CharacteristicInfo>)
internal data class CharacteristicInfo(val uuid: UUID, val properties: String)
internal data class LogEntry(
    val time: Instant = Instant.now(), val message: String, val characteristic: UUID? = null, val hex: String? = null
)
internal data class BluetoothState(
    val stage: LinkStage = LinkStage.DISCONNECTED,
    val devices: List<Motorcycle> = emptyList(),
    val motorcycle: String? = null,
    val services: List<ServiceInfo> = emptyList(),
    val rssi: Int? = null,
    val mtu: Int? = null,
    val detail: String? = null,
    val entries: List<LogEntry> = emptyList()
)

@SuppressLint("MissingPermission")
internal class BluetoothTransport(private val app: RtrApplication, private val scope: CoroutineScope) {
    private val adapter: BluetoothAdapter? get() = app.getSystemService(BluetoothManager::class.java)?.adapter
    private val handler = Handler(Looper.getMainLooper())
    private val mutable = MutableStateFlow(BluetoothState())
    val state = mutable.asStateFlow()
    private var scan: ScanCallback? = null
    private var scanTimer: Job? = null
    private var link: Job? = null
    private var generation = 0L
    private var activeGatt: BluetoothGatt? = null
    private val queue = GattOperationQueue()
    private var lost: CompletableDeferred<String>? = null

    init {
        ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    BluetoothAdapter.ACTION_STATE_CHANGED -> when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                        BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> {
                            stopScan()
                            stopSession(markDisconnected = false)
                            stage(LinkStage.DISABLED)
                            app.stopService(Intent(app, BluetoothSession::class.java))
                        }
                        BluetoothAdapter.STATE_ON -> if (state.value.stage == LinkStage.DISABLED) {
                            stage(LinkStage.DISCONNECTED)
                        }
                    }
                    BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                        @Suppress("DEPRECATION")
                        val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                        if (device == activeGatt?.device &&
                            intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1) == BluetoothDevice.BOND_BONDING
                        ) stage(LinkStage.BONDING)
                    }
                }
            }
        }, IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        }, ContextCompat.RECEIVER_EXPORTED)
    }

    fun unavailable(stage: LinkStage, detail: String) {
        stage(stage, detail)
    }

    fun enabled() = runCatching { adapter?.isEnabled == true }.getOrDefault(false)

    fun scan() {
        if (link?.isActive == true) return
        if (!app.hasPermissions(bluetoothPermissions(Build.VERSION.SDK_INT, true))) {
            stage(LinkStage.PERMISSION)
            return
        }
        stopScan()
        if (!enabled()) {
            stage(LinkStage.DISABLED)
            return
        }
        try {
            val bluetooth = checkNotNull(adapter)
            val scanner = checkNotNull(bluetooth.bluetoothLeScanner) { "BLE scanning is unavailable" }
            val bonded = bluetooth.bondedDevices.filter {
                it.name.equals(ApachePassiveProfile.advertisedName, ignoreCase = true) ||
                    it.address == app.settings.value.preferred
            }.map { Motorcycle(it.address, it.name ?: "Remembered motorcycle", true, null) }
            mutable.update { it.copy(devices = bonded) }
            val callback = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    handler.post {
                        if (scan !== this || !app.canConnect()) return@post
                        try {
                            val device = result.device
                            val found = Motorcycle(
                                device.address,
                                result.scanRecord?.deviceName ?: device.name ?: "SmartXonnect",
                                device.bondState == BluetoothDevice.BOND_BONDED, result.rssi
                            )
                            mutable.update { previous ->
                                previous.copy(devices = (previous.devices.filter { it.address != found.address } + found)
                                    .sortedByDescending { it.rssi ?: Int.MIN_VALUE })
                            }
                        } catch (_: SecurityException) {
                            stopScan()
                            stage(LinkStage.PERMISSION)
                        }
                    }
                }

                override fun onScanFailed(errorCode: Int) {
                    handler.post {
                        if (scan !== this) return@post
                        stopScan()
                        stage(LinkStage.ERROR, "Scan failed (Android code $errorCode)")
                    }
                }
            }
            val filters = listOf(
                ScanFilter.Builder().setDeviceName(ApachePassiveProfile.advertisedName).build(),
                ScanFilter.Builder().setServiceUuid(ParcelUuid(ApachePassiveProfile.service)).build()
            )
            scan = callback
            stage(LinkStage.SCANNING)
            scanner.startScan(filters, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
            scanTimer = scope.launch {
                delay(12_000)
                finishScan()
            }
        } catch (e: RuntimeException) {
            stopScan()
            stage(LinkStage.ERROR, e.message ?: "Scan unavailable")
        }
    }

    fun finishScan() {
        if (scan == null) return
        stopScan()
        if (state.value.devices.isEmpty()) stage(LinkStage.DISCONNECTED, "No match found. Check ignition and try again.")
        else stage(LinkStage.DEVICE_FOUND)
    }

    private fun stopScan() {
        scan?.let { callback -> runCatching { adapter?.bluetoothLeScanner?.stopScan(callback) } }
        scan = null
        scanTimer?.cancel()
        scanTimer = null
    }

    fun connect(address: String, onEnded: () -> Unit) {
        stopScan()
        stopSession()
        val session = generation
        link = scope.launch {
            var attempt = 0
            try {
                while (isActive) {
                    var ready = false
                    val failure = try {
                        check(app.canConnect()) { "Nearby devices permission required" }
                        check(enabled()) { "Enable Bluetooth to connect" }
                        val bluetooth = checkNotNull(adapter)
                        val device = bluetooth.getRemoteDevice(address)
                        mutable.update { it.copy(motorcycle = device.name ?: "Selected motorcycle", services = emptyList(), mtu = null, rssi = null) }
                        val disconnected = CompletableDeferred<String>()
                        lost = disconnected
                        stage(LinkStage.CONNECTING)
                        queue.perform("connect", 18_000) {
                            activeGatt = device.connectGatt(app, false, callback, BluetoothDevice.TRANSPORT_LE)
                            activeGatt != null
                        }
                        val gatt = checkNotNull(activeGatt)
                        check(gatt.device.address == address)
                        mutable.update { it.copy(mtu = 23) }
                        stage(LinkStage.DISCOVERING)
                        queue.perform("services", start = gatt::discoverServices)
                        mutable.update { it.copy(services = describe(gatt)) }
                        val service = checkNotNull(gatt.getService(ApachePassiveProfile.service)) {
                            "Observed Apache service 5500 is missing"
                        }
                        stage(LinkStage.SUBSCRIBING)
                        runGattQueue(ApachePassiveProfile.steps) { step ->
                            val characteristic = checkNotNull(service.getCharacteristic(step.characteristic)) {
                                "Expected characteristic ${step.characteristic} is missing"
                            }
                            when (step.action) {
                                GattAction.READ -> {
                                    check(characteristic.properties and BluetoothGattCharacteristic.PROPERTY_READ != 0)
                                    queue.perform("read:${characteristic.uuid}") { gatt.readCharacteristic(characteristic) }
                                }
                                GattAction.NOTIFY, GattAction.INDICATE -> subscribe(gatt, characteristic, step.action)
                            }
                        }
                        stage(LinkStage.TRANSPORT)
                        ready = true
                        while (!disconnected.isCompleted) {
                            queue.perform("rssi", start = gatt::readRemoteRssi)
                            withTimeoutOrNull(5_000) { disconnected.await() }
                        }
                        disconnected.await()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: RuntimeException) {
                        e.message ?: "Bluetooth operation failed"
                    } finally {
                        if (session == generation) releaseGatt()
                    }
                    if (!app.canConnect()) {
                        stage(LinkStage.PERMISSION, "Nearby devices permission required")
                        break
                    }
                    if (!enabled()) {
                        stage(LinkStage.DISABLED)
                        break
                    }
                    if (ready) attempt = 0
                    val wait = reconnectDelay(attempt++)
                    if (wait == null || !app.settings.value.reconnect) {
                        stage(LinkStage.ERROR, failure)
                        break
                    }
                    stage(LinkStage.RECONNECTING, "$failure. Retrying in ${wait / 1000.0} s.")
                    delay(wait)
                }
            } finally {
                if (isActive && session == generation) onEnded()
            }
        }
    }

    fun stopSession(markDisconnected: Boolean = true) {
        generation++
        link?.cancel()
        link = null
        releaseGatt()
        if (markDisconnected) stage(LinkStage.DISCONNECTED)
    }

    private fun releaseGatt() {
        queue.reset()
        lost = null
        val gatt = activeGatt
        activeGatt = null
        gatt?.let {
            runCatching { it.disconnect() }
            runCatching { it.close() }
        }
        mutable.update { it.copy(rssi = null, mtu = null) }
    }

    private suspend fun subscribe(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, action: GattAction) {
        val indicate = action == GattAction.INDICATE
        val property = if (indicate) BluetoothGattCharacteristic.PROPERTY_INDICATE else BluetoothGattCharacteristic.PROPERTY_NOTIFY
        check(characteristic.properties and property != 0) { "Unexpected properties on ${characteristic.uuid}" }
        val descriptor = checkNotNull(characteristic.getDescriptor(ApachePassiveProfile.cccd)) { "CCCD is missing" }
        val value = if (indicate) BluetoothGattDescriptor.ENABLE_INDICATION_VALUE else BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        check(gatt.setCharacteristicNotification(characteristic, true)) { "Android rejected subscription" }
        queue.perform("cccd:${characteristic.uuid}") {
            if (Build.VERSION.SDK_INT >= 33) {
                gatt.writeDescriptor(descriptor, value) == android.bluetooth.BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                descriptor.setValue(value) && gatt.writeDescriptor(descriptor)
            }
        }
        record("$action enabled", characteristic.uuid)
    }

    private fun stage(stage: LinkStage, detail: String? = null) {
        mutable.update { it.copy(stage = stage, detail = detail) }
        record(if (detail == null) stage.label else "${stage.label} — $detail")
    }

    fun resetDiagnostics() {
        stopScan()
        stopSession()
        mutable.value = BluetoothState()
    }

    fun clearLog() { mutable.update { it.copy(entries = emptyList()) } }

    private fun record(message: String, uuid: UUID? = null, bytes: ByteArray? = null) {
        val sanitized = message.replace(Regex("(?i)([0-9a-f]{2}:){5}[0-9a-f]{2}"), "[device]")
        if (app.settings.value.logging) mutable.update {
            it.copy(entries = (it.entries + LogEntry(message = sanitized, characteristic = uuid, hex = bytes?.toHex())).takeLast(500))
        }
    }

    private fun dispatch(gatt: BluetoothGatt, action: () -> Unit) {
        handler.post { if (gatt === activeGatt) action() }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) = dispatch(gatt) {
            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                queue.complete("connect", status)
            } else if (status != BluetoothGatt.GATT_SUCCESS || newState == BluetoothProfile.STATE_DISCONNECTED) {
                val detail = "GATT disconnected (status $status)"
                lost?.complete(detail)
                queue.fail(detail)
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) =
            dispatch(gatt) { queue.complete("services", status) }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) =
            dispatch(gatt) {
                if (descriptor.uuid == ApachePassiveProfile.cccd) queue.complete("cccd:${descriptor.characteristic.uuid}", status)
            }

        override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
            val bytes = value.copyOf()
            dispatch(gatt) { queue.complete("read:${characteristic.uuid}", status) { record("Read", characteristic.uuid, bytes) } }
        }

        @Deprecated("Callback for Android 12 and earlier")
        override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            @Suppress("DEPRECATION")
            onCharacteristicRead(gatt, characteristic, characteristic.value ?: byteArrayOf(), status)
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            val bytes = value.copyOf()
            dispatch(gatt) {
                val step = ApachePassiveProfile.steps.firstOrNull { it.characteristic == characteristic.uuid }
                if (step != null && step.action != GattAction.READ && characteristic.service.uuid == ApachePassiveProfile.service) {
                    record(step.action.name, characteristic.uuid, bytes)
                }
            }
        }

        @Deprecated("Callback for Android 12 and earlier")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            onCharacteristicChanged(gatt, characteristic, characteristic.value ?: byteArrayOf())
        }

        override fun onReadRemoteRssi(gatt: BluetoothGatt, rssi: Int, status: Int) = dispatch(gatt) {
            queue.complete("rssi", status) { mutable.update { it.copy(rssi = rssi) } }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) = dispatch(gatt) {
            if (status == BluetoothGatt.GATT_SUCCESS) mutable.update { it.copy(mtu = mtu) }
        }
    }
}

private fun describe(gatt: BluetoothGatt) = gatt.services.map { service ->
    ServiceInfo(service.uuid, service.characteristics.map { characteristic ->
        val properties = listOf(
            BluetoothGattCharacteristic.PROPERTY_BROADCAST to "BROADCAST",
            BluetoothGattCharacteristic.PROPERTY_READ to "READ",
            BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE to "WRITE WITHOUT RESPONSE",
            BluetoothGattCharacteristic.PROPERTY_WRITE to "WRITE",
            BluetoothGattCharacteristic.PROPERTY_NOTIFY to "NOTIFY",
            BluetoothGattCharacteristic.PROPERTY_INDICATE to "INDICATE",
            BluetoothGattCharacteristic.PROPERTY_SIGNED_WRITE to "SIGNED WRITE",
            BluetoothGattCharacteristic.PROPERTY_EXTENDED_PROPS to "EXTENDED"
        )
        CharacteristicInfo(characteristic.uuid, properties.filter {
            characteristic.properties and it.first != 0
        }.joinToString { it.second }.ifEmpty { "No advertised properties" })
    })
}
