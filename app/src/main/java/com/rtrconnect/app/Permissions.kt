package com.rtrconnect.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

// The version argument is Build.VERSION.SDK_INT at runtime and injectable in unit tests.
@SuppressLint("InlinedApi")
internal fun bluetoothPermissions(sdk: Int, scan: Boolean): List<String> = when {
    sdk >= 31 -> listOf(Manifest.permission.BLUETOOTH_CONNECT) +
        if (scan) listOf(Manifest.permission.BLUETOOTH_SCAN) else emptyList()
    scan -> listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    else -> emptyList()
}

internal fun Context.hasPermissions(permissions: List<String>) =
    permissions.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

internal fun Context.canConnect() = hasPermissions(bluetoothPermissions(Build.VERSION.SDK_INT, false))
