package com.rtrconnect.app

import android.Manifest
import org.junit.Assert.*
import org.junit.Test

class PassiveProfileTest {
    @Test
    fun exactObservedProfileAndPassiveOrder() {
        assertEquals("00005500-d102-11e1-9b23-000240198212", ApachePassiveProfile.service.toString())
        assertEquals("00002902-0000-1000-8000-00805f9b34fb", ApachePassiveProfile.cccd.toString())
        assertEquals(
            listOf("00005501-d102-11e1-9b23-000240198212", "00005503-d102-11e1-9b23-000240198212", "00005504-d102-11e1-9b23-000240198212"),
            ApachePassiveProfile.steps.map { it.characteristic.toString() }
        )
        assertEquals(listOf(GattAction.NOTIFY, GattAction.INDICATE, GattAction.READ), ApachePassiveProfile.steps.map { it.action })
        assertEquals("00", byteArrayOf(0).toHex())
        assertEquals("00 7F 80 FF", byteArrayOf(0, 127, (-128).toByte(), (-1).toByte()).toHex())
    }

    @Test
    fun permissionsAreSpecificToAndroidVersionAndOperation() {
        assertEquals(listOf(Manifest.permission.ACCESS_FINE_LOCATION), bluetoothPermissions(29, true))
        assertTrue(bluetoothPermissions(30, false).isEmpty())
        assertEquals(
            listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN),
            bluetoothPermissions(31, true)
        )
        assertEquals(listOf(Manifest.permission.BLUETOOTH_CONNECT), bluetoothPermissions(33, false))
    }

    @Test
    fun reconnectBudgetTerminatesAndActiveStatesKeepSessionOpen() {
        assertEquals(listOf(1000L, 2500L, 5000L, null), (0..3).map(::reconnectDelay))
        assertTrue(LinkStage.RECONNECTING.inSession())
        assertTrue(LinkStage.TRANSPORT.inSession())
        assertFalse(LinkStage.ERROR.inSession())
        assertFalse(LinkStage.DISCONNECTED.inSession())
    }
}
