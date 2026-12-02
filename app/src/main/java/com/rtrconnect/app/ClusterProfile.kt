package com.rtrconnect.app

import java.util.UUID

internal enum class GattAction { NOTIFY, INDICATE, READ }
internal data class GattStep(val characteristic: UUID, val action: GattAction)

internal object ApachePassiveProfile {
    const val advertisedName = "TI05BL06"
    private fun uuid(short: String) = UUID.fromString("0000$short-d102-11e1-9b23-000240198212")

    val service = uuid("5500")
    val cccd: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    val steps = listOf(
        GattStep(uuid("5501"), GattAction.NOTIFY),
        GattStep(uuid("5503"), GattAction.INDICATE),
        GattStep(uuid("5504"), GattAction.READ)
    )
}

internal suspend fun <T> runGattQueue(steps: List<T>, perform: suspend (T) -> Unit) {
    for (step in steps) perform(step)
}

internal fun reconnectDelay(attempt: Int): Long? =
    listOf(1_000L, 2_500L, 5_000L).getOrNull(attempt)

internal fun ByteArray.toHex(): String = joinToString(" ") { "%02X".format(it.toInt() and 0xff) }
