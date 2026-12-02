package com.rtrconnect.app

import android.app.Service
import android.content.Intent
import android.os.IBinder

internal class BluetoothSession : Service() {
    private val transport get() = (application as RtrApplication).bluetooth

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val address = intent?.getStringExtra(ADDRESS)
        if (address == null || !canConnect()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        try {
            startForeground(1, sessionNotification("cluster", "RTR Connect Bluetooth", "Passive motorcycle diagnostics"))
            transport.connect(address) { stopSelf(startId) }
        } catch (_: SecurityException) {
            transport.unavailable(LinkStage.PERMISSION, "Nearby devices permission is required.")
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        transport.stopSession(markDisconnected = transport.state.value.stage != LinkStage.ERROR &&
            transport.state.value.stage != LinkStage.DISABLED &&
            transport.state.value.stage != LinkStage.PERMISSION)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object { const val ADDRESS = "motorcycle_address" }
}
