package com.rtrconnect.app

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos

private enum class Tab(val label: String, val glyph: String) {
    DASHBOARD("Dashboard", "◴"), NAVIGATION("Navigation", "↱"), RIDES("Rides", "◎"),
    BLUETOOTH("Bluetooth", "◇"), SETTINGS("Settings", "⚙")
}

private val dark = darkColorScheme(
    primary = Color(0xFFFFB4AA), onPrimary = Color(0xFF690006),
    primaryContainer = Color(0xFF8C1B17), onPrimaryContainer = Color(0xFFFFDAD4),
    background = Color(0xFF101318), surface = Color(0xFF1D222B),
    surfaceContainer = Color(0xFF1D222B), surfaceContainerLow = Color(0xFF1D222B),
    onSurface = Color(0xFFF5F7FA), onSurfaceVariant = Color(0xFFB2BAC5)
)
private val light = lightColorScheme(
    primary = Color(0xFFAC2420), onPrimary = Color.White, primaryContainer = Color(0xFFFFDAD4),
    onPrimaryContainer = Color(0xFF410002), background = Color(0xFFF6F7FA), surface = Color.White,
    surfaceContainer = Color(0xFFEFF1F5), surfaceContainerLow = Color.White,
    onSurface = Color(0xFF161A21), onSurfaceVariant = Color(0xFF4B5563)
)
private val dialRed = Color(0xFFE53935)
private val localTime = DateTimeFormatter.ofPattern("MMM d, yyyy · HH:mm").withZone(ZoneId.systemDefault())

@Composable
internal fun RtrApp(
    model: MainViewModel, request: (Action) -> Unit, disconnect: () -> Unit, stopRide: () -> Unit,
    save: (Export) -> Unit, enableNotifications: () -> Unit, openMaps: (String) -> Unit
) {
    val settings by model.settings.collectAsStateWithLifecycle()
    val bluetooth by model.bluetooth.state.collectAsStateWithLifecycle()
    val feedback by model.feedback.collectAsStateWithLifecycle()
    val rideStatus by model.rideStatus.collectAsStateWithLifecycle()
    val rides by model.rides.collectAsStateWithLifecycle(emptyList())
    val rideId by model.selectedRide.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val useDark = when (settings.theme) {
        "Dark" -> true
        "Light" -> false
        else -> isSystemInDarkTheme()
    }
    val snackbar = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableStateOf(Tab.DASHBOARD) }
    var packetViewer by rememberSaveable { mutableStateOf(false) }
    var settingsPage by rememberSaveable { mutableStateOf<String?>(null) }
    val select: (Tab) -> Unit = {
        tab = it
        packetViewer = false
        settingsPage = null
        model.selectedRide.value = null
    }

    LaunchedEffect(feedback) {
        val message = feedback ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        if (model.feedback.value == message) model.feedback.value = null
    }
    LaunchedEffect(settings) {
        if (!model.autoConnectChecked && settings.onboarded) {
            model.autoConnectChecked = true
            val preferred = settings.preferred
            if (settings.autoConnect && !model.blockAutoConnect && preferred != null &&
                context.canConnect() && model.bluetooth.enabled() && bluetooth.stage == LinkStage.DISCONNECTED
            ) request(Action.Connect(preferred))
        }
    }

    LaunchedEffect(settings.autoRide, bluetooth.stage, rideStatus, settings.onboarded) {
        if (!bluetooth.stage.inSession()) model.autoRideHandled = false
        if (bluetooth.stage == LinkStage.TRANSPORT && settings.onboarded && settings.autoRide &&
            !model.autoRideHandled && !rideStatus.recording && !rideStatus.saving &&
            context.hasPermissions(listOf(Manifest.permission.ACCESS_FINE_LOCATION))
        ) {
            model.autoRideHandled = true
            request(Action.Record(automatic = true))
        } else if (bluetooth.stage == LinkStage.TRANSPORT && rideStatus.recording) {
            model.autoRideHandled = true
        }
    }

    val onboarding = !settings.onboarded
    BackHandler(!onboarding && (packetViewer || settingsPage != null || rideId != null || tab != Tab.DASHBOARD)) {
        when {
            packetViewer -> packetViewer = false
            settingsPage != null -> settingsPage = null
            rideId != null -> model.selectedRide.value = null
            else -> select(Tab.DASHBOARD)
        }
    }

    MaterialTheme(colorScheme = if (useDark) dark else light) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (!onboarding) NavigationBar {
                    Tab.entries.forEach { item ->
                        NavigationBarItem(
                            selected = item == tab, onClick = { select(item) },
                            icon = { Text(item.glyph, style = MaterialTheme.typography.titleLarge) },
                            label = { Text(item.label, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        ) { padding ->
            val body = Modifier.fillMaxSize().padding(padding)
            when {
                !settings.loaded -> Box(body, contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                onboarding -> Page(body, "RTR Connect", "Apache RTR 200 4V · 2023") {
                    item {
                        Panel("Get started") {
                            Text("Connect to your SmartXonnect cluster for passive Bluetooth diagnostics and record rides with your phone GPS.")
                            Text(
                                if (Build.VERSION.SDK_INT >= 31) "Nearby devices access is requested when you scan or connect."
                                else "Android requires precise location to scan for nearby Bluetooth devices."
                            )
                            Text("Ride recording requests precise location separately. Pair and set up while stationary.")
                            Button({ model.setting(Options.onboarded, true) }) { Text("Continue") }
                        }
                    }
                }
                tab == Tab.DASHBOARD -> Dashboard(body, bluetooth, settings) { select(Tab.BLUETOOTH) }
                tab == Tab.BLUETOOTH -> BluetoothPage(
                    body, bluetooth, settings, packetViewer,
                    request, model.bluetooth::finishScan, disconnect, model.bluetooth::clearLog,
                    { save(model.diagnosticExport(packetViewer)) }, { packetViewer = !packetViewer }
                )
                tab == Tab.NAVIGATION -> NavigationPage(body, openMaps)
                tab == Tab.RIDES -> {
                    val ride = rides.firstOrNull { it.id == rideId }
                    if (ride == null) RideList(body, rides, rideStatus, { request(Action.Record()) }, stopRide) {
                        model.selectedRide.value = it
                    } else RideDetails(body, model, ride, settings, rideStatus, save)
                }
                tab == Tab.SETTINGS -> SettingsPage(
                    body, model, settings, settingsPage, { settingsPage = it }, enableNotifications, rideStatus,
                    bluetooth.entries.isNotEmpty(), save
                )
            }
        }
    }
}

@Composable
private fun Page(modifier: Modifier, title: String, subtitle: String? = null, content: LazyListScope.() -> Unit) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                subtitle?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        content()
    }
}

@Composable
private fun Panel(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun Dashboard(modifier: Modifier, bluetooth: BluetoothState, settings: Settings, connect: () -> Unit) {
    Page(modifier, "Cockpit", bluetooth.motorcycle ?: "Apache RTR 200 4V") {
        item {
            Panel(if (settings.demo) "Demo mode · sample readings" else bluetooth.stage.label) {
                if (!settings.demo) {
                    Text("Cluster telemetry is unavailable until the protocol is verified.")
                    OutlinedButton(connect) { Text("Open Bluetooth diagnostics") }
                }
            }
        }
        item {
            Panel {
                val speed = if (settings.demo) if (settings.imperial) "45" else "72" else "—"
                val arc by animateFloatAsState(if (settings.demo) 0.45f else 0f, label = "Speed gauge")
                val track = MaterialTheme.colorScheme.outlineVariant
                Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(218.dp)) {
                        val inset = 9.dp.toPx()
                        val diameter = size.width - 2 * inset
                        val stroke = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round)
                        drawArc(track, 145f, 250f, false, Offset(inset, inset), Size(diameter, diameter), style = stroke)
                        if (arc > 0f) drawArc(
                            dialRed, 145f, 250f * arc, false, Offset(inset, inset),
                            Size(diameter, diameter), style = stroke
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(speed, style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Bold)
                        Text(if (settings.imperial) "mph" else "km/h", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                val rpm = if (settings.demo) "5,400" else "—"
                val gear = if (settings.demo) "4" else "—"
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Metric("RPM", rpm)
                    Metric("Gear", gear)
                    Metric("Fuel", if (settings.demo) "64%" else "—")
                }
                if (settings.demo) LinearProgressIndicator(progress = { 0.64f }, modifier = Modifier.fillMaxWidth())
            }
        }
        item {
            Panel("Motorcycle data") {
                val distance = if (settings.imperialDistance) "mi" else "km"
                val readings = if (settings.imperialDistance) {
                    listOf("113 mi", "2,615 mi", "15 mi", "87 mpg", "Up to date")
                } else listOf("182 km", "4,208 km", "24 km", "37 km/L", "Up to date")
                listOf("Range ($distance)", "Odometer ($distance)", "Trip ($distance)", "Mileage", "Service")
                    .zip(readings).forEach { (label, reading) ->
                        DataRow(label, if (settings.demo) reading else "Unavailable")
                    }
            }
        }
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DataRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, Modifier.weight(1f))
        Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
    }
}

@Composable
private fun BluetoothPage(
    modifier: Modifier, state: BluetoothState, settings: Settings, packets: Boolean,
    request: (Action) -> Unit, stopScan: () -> Unit, disconnect: () -> Unit, clear: () -> Unit,
    export: () -> Unit, togglePackets: () -> Unit
) {
    val active = state.stage.inSession()
    val scanning = state.stage == LinkStage.SCANNING
    val entries = state.entries.asReversed().filter { !packets || it.hex != null }

    Page(modifier, if (packets) "Raw packets" else "Bluetooth diagnostics", state.stage.label) {
        item {
            Panel {
                state.detail?.let { Text(it) }
                if (scanning || (active && state.stage != LinkStage.TRANSPORT)) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                if (!packets) {
                    DataRow("RSSI", state.rssi?.let { "$it dBm" } ?: "—")
                    DataRow("ATT MTU", state.mtu?.toString() ?: "—")
                    if (active) Button(disconnect) { Text("Disconnect") }
                    else if (scanning) OutlinedButton(stopScan) { Text("Stop scanning") }
                    else {
                        Text(
                            if (Build.VERSION.SDK_INT >= 31) "Scanning uses Nearby devices access."
                            else "Android requires location access for BLE scans on this version."
                        )
                        Button({ request(Action.Scan) }) { Text("Scan for TI05BL06") }
                        settings.preferred?.let { address ->
                            OutlinedButton({ request(Action.Connect(address)) }) { Text("Connect to remembered device") }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(togglePackets) { Text(if (packets) "Diagnostics" else "Raw packets") }
                    TextButton(export) { Text("Export") }
                    TextButton(clear, enabled = state.entries.isNotEmpty()) { Text("Clear log") }
                }
                if (!settings.logging) Text("Diagnostic logging is off. Enable it in Settings to capture bytes.")
            }
        }
        if (!packets && !active) {
            items(state.devices, key = { it.address }) { device ->
                Panel(device.name) {
                    Text(if (device.bonded) "Bonded device" else "Discovered device")
                    Text("Address ending ${device.address.takeLast(5)}${device.rssi?.let { " · $it dBm" } ?: ""}")
                    OutlinedButton({ request(Action.Connect(device.address, remember = true)) }) {
                        Text(if (device.address == settings.preferred) "Connect" else "Connect and remember")
                    }
                }
            }
        }
        if (!packets) {
            items(state.services) { service ->
                Panel("GATT service") {
                    Mono(service.uuid.toString())
                    service.characteristics.forEach { characteristic ->
                        Column {
                            Mono(characteristic.uuid.toString())
                            Text(characteristic.properties, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
        if (entries.isEmpty()) item {
            Panel(if (packets) "No packets captured" else "No diagnostic events") {
                Text(if (packets) "Reads, notifications, and indications will appear here." else "Scan or connect to start a session.")
            }
        }
        items(entries) { event ->
            Panel(event.message) {
                Text(event.time.toString(), style = MaterialTheme.typography.labelMedium)
                event.characteristic?.let { Mono(it.toString()) }
                event.hex?.let { Mono(it.ifEmpty { "(empty value)" }) }
            }
        }
    }
}

@Composable
private fun Mono(value: String) {
    Text(value, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun NavigationPage(modifier: Modifier, openMaps: (String) -> Unit) {
    var destination by rememberSaveable { mutableStateOf("") }
    Page(modifier, "Navigation") {
        item {
            Panel("Open a map app") {
                Text("Search for a destination before you ride. Cluster turn-by-turn guidance is unavailable.")
                OutlinedTextField(
                    destination, { destination = it }, Modifier.fillMaxWidth(), label = { Text("Destination") },
                    singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { if (destination.isNotBlank()) openMaps(destination) })
                )
                Button({ openMaps(destination) }, enabled = destination.isNotBlank()) { Text("Search in maps") }
            }
        }
    }
}

@Composable
private fun RideList(
    modifier: Modifier, rides: List<RideEntity>, status: RideStatus,
    start: () -> Unit, stop: () -> Unit, details: (Long) -> Unit
) {
    Page(modifier, "Rides", "Phone GPS · stored on this device") {
        item {
            Panel("GPS recording") {
                Text(status.detail ?: "Start while stationary. Precise location is requested to record the route.")
                Button(if (status.recording) stop else start, enabled = !status.saving) {
                    Text(if (status.recording) "Stop ride" else "Start ride")
                }
            }
        }
        if (rides.isEmpty()) item {
            Panel("No rides yet") { Text("Saved rides and their routes appear here.") }
        }
        items(rides, key = { it.id }) {
            Panel(localTime.format(Instant.ofEpochMilli(it.startedAt))) {
                if (it.endedAt == null) Text(if (status.recording && it.id == rides.first().id) "Recording" else "Recovered ride")
                OutlinedButton({ details(it.id) }) { Text("Ride details") }
            }
        }
    }
}

@Composable
private fun RideDetails(
    modifier: Modifier, model: MainViewModel, ride: RideEntity, settings: Settings, status: RideStatus,
    save: (Export) -> Unit
) {
    val source = remember(ride.id) { model.ridePoints(ride.id) }
    val points by source.collectAsStateWithLifecycle(emptyList())
    val summary = remember(ride, points) { summarize(ride, points) }
    var confirmation by rememberSaveable { mutableStateOf(false) }
    val active = ride.endedAt == null && (status.recording || status.saving)
    Page(modifier, "Ride details", localTime.format(Instant.ofEpochMilli(ride.startedAt))) {
        item {
            Panel("Phone GPS") {
                DataRow("Duration", "${summary.durationSeconds / 60} min ${summary.durationSeconds % 60} sec")
                val unit = if (settings.imperialDistance) "mi" else "km"
                val metersPerUnit = if (settings.imperialDistance) 1609.344 else 1000.0
                val speedFactor = if (settings.imperial) 3600 / 1609.344 else 3.6
                val speedUnit = if (settings.imperial) "mph" else "km/h"
                DataRow("Distance", "${decimal(summary.meters / metersPerUnit)} $unit")
                DataRow("Average speed", "${decimal(summary.averageMps * speedFactor)} $speedUnit")
                DataRow("Maximum speed", if (points.any { it.speedMps != null }) {
                    "${decimal(summary.topMps * speedFactor)} $speedUnit"
                } else "Unavailable")
                if (points.size >= 2) Route(points)
                Text("${points.size} GPS points")
                if (ride.endedAt == null && !active) Text("Duration is based on the last saved GPS point.")
            }
        }
        item {
            Panel("Manage ride") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({
                        save(Export("rtr-ride-${ride.id}.csv") { writeRideCsv(it, points) })
                    }, enabled = points.isNotEmpty()) { Text("CSV") }
                    OutlinedButton({
                        save(Export("rtr-ride-${ride.id}.gpx") { writeRideGpx(it, points) })
                    }, enabled = points.isNotEmpty()) { Text("GPX") }
                }
                TextButton({ confirmation = true }, enabled = !active) { Text("Delete ride") }
            }
        }
    }
    if (confirmation) Confirm("Delete this ride?", "Its saved GPS route will be deleted.", { confirmation = false }) {
        confirmation = false
        model.deleteRide(ride.id)
    }
}

private fun decimal(value: Double) = String.format(Locale.getDefault(), "%.1f", value)

@Composable
private fun Route(points: List<RidePoint>) {
    val route = remember(points) {
        val origin = points.first()
        val correction = cos(Math.toRadians(origin.latitude))
        points.map { point ->
            val longitude = (point.longitude - origin.longitude + 540.0) % 360.0 - 180.0
            Offset((longitude * correction).toFloat(), (origin.latitude - point.latitude).toFloat())
        }
    }
    val lineColor = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().height(150.dp).padding(8.dp)) {
        val minX = route.minOf { it.x }
        val minY = route.minOf { it.y }
        val width = route.maxOf { it.x } - minX
        val height = route.maxOf { it.y } - minY
        val scale = minOf(size.width / width.coerceAtLeast(0.00001f), size.height / height.coerceAtLeast(0.00001f))
        val marginX = (size.width - width * scale) / 2
        val marginY = (size.height - height * scale) / 2
        fun project(point: Offset) = Offset((point.x - minX) * scale + marginX, (point.y - minY) * scale + marginY)
        val path = androidx.compose.ui.graphics.Path().apply {
            val start = project(route.first())
            moveTo(start.x, start.y)
            for (index in 1 until route.size) {
                val point = project(route[index])
                lineTo(point.x, point.y)
            }
        }
        drawPath(path, lineColor, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(lineColor, 4.dp.toPx(), project(route.last()))
    }
}

@Composable
private fun SettingsPage(
    modifier: Modifier, model: MainViewModel, settings: Settings, page: String?,
    select: (String?) -> Unit, enableNotifications: () -> Unit, status: RideStatus,
    hasLogs: Boolean, save: (Export) -> Unit
) {
    var confirmation by rememberSaveable { mutableStateOf(false) }
    Page(modifier, page ?: "Settings") {
        when (page) {
            "About" -> item {
                Panel("RTR Connect · 0.1.0") {
                    Text("Independent Android app for the 2023 Apache RTR 200 4V. Compatibility is pending physical testing.")
                    Text("Bluetooth diagnostics use the GATT profile observed on TI05BL06.")
                    TextButton({ select(null) }) { Text("Back to settings") }
                }
            }
            "Privacy" -> item {
                Panel("Data on your device") {
                    Text("Ride locations and speed are stored locally. Diagnostic logs are kept in memory until cleared or the process exits.")
                    Text("The remembered Bluetooth device and preferences stay in app storage. Exports are saved to the destination you select.")
                    Text("Destination search passes the entered text to your chosen map app. RTR Connect has no internet permission.")
                    TextButton({ select(null) }) { Text("Back to settings") }
                }
            }
            else -> {
                item {
                    Panel("Motorcycle") {
                        val preferred = settings.preferred
                        Text(preferred?.let { "Remembered device ending ${it.takeLast(5)}" } ?: "No device remembered")
                        Toggle("Connect on app launch", settings.autoConnect, preferred != null) { model.setting(Options.autoConnect, it) }
                        Toggle("Retry disconnected sessions", settings.reconnect) { model.setting(Options.reconnect, it) }
                        if (preferred != null) TextButton({ model.forget() }) { Text("Forget device") }
                    }
                }
                item {
                    Panel("Ride recording") {
                        Toggle("Start rides on BLE connection", settings.autoRide) { model.setting(Options.autoRide, it) }
                        Text("Starts when RTR Connect is open and precise location has already been granted. Ends when the Bluetooth session ends.")
                    }
                }
                item {
                    Panel("Display") {
                        listOf("System", "Dark", "Light").forEach { theme ->
                            Row(
                                Modifier.fillMaxWidth().selectable(
                                    selected = settings.theme == theme, role = Role.RadioButton,
                                    onClick = { model.setting(Options.theme, theme) }
                                ).padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(settings.theme == theme, onClick = null)
                                Text(theme, Modifier.padding(start = 12.dp))
                            }
                        }
                        Toggle("Speed in miles per hour", settings.imperial, switch = model::setSpeedUnits)
                        Toggle("Distance in miles", settings.imperialDistance) { model.setting(Options.imperialDistance, it) }
                        Toggle("Dashboard demo mode", settings.demo) { model.setting(Options.demo, it) }
                    }
                }
                item {
                    Panel("Diagnostics and privacy") {
                        Toggle("Capture diagnostic logs", settings.logging) { model.setting(Options.logging, it) }
                        TextButton({ save(model.diagnosticExport(false)) }) { Text("Export diagnostic log") }
                        TextButton(model.bluetooth::clearLog, enabled = hasLogs) { Text("Clear diagnostic log") }
                        Text("For active ride and Bluetooth sessions, allow notifications in Android.")
                        TextButton(enableNotifications) { Text("Session notifications") }
                        Text("If Android ends active sessions, review RTR Connect’s battery usage settings.")
                        TextButton({ select("Privacy") }) { Text("Privacy information") }
                        TextButton({ confirmation = true }, enabled = !status.recording && !status.saving) { Text("Delete local data") }
                        TextButton({ select("About") }) { Text("About") }
                    }
                }
            }
        }
    }
    if (confirmation) Confirm(
        "Delete local data?", "This clears ride history, diagnostic logs and app preferences.", { confirmation = false }
    ) {
        confirmation = false
        model.clearLocalData()
    }
}

@Composable
private fun Toggle(label: String, checked: Boolean, enabled: Boolean = true, switch: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, switch, enabled = enabled)
    }
}

@Composable
private fun Confirm(title: String, description: String, cancel: () -> Unit, confirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = cancel, title = { Text(title) }, text = { Text(description) },
        dismissButton = { TextButton(cancel) { Text("Cancel") } },
        confirmButton = { TextButton(confirm) { Text("Delete") } }
    )
}
