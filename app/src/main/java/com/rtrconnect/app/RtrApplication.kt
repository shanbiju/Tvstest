package com.rtrconnect.app

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

internal class RtrApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val preferences by lazy { PreferencesStore(this) }
    val settings by lazy { preferences.settings.stateIn(scope, SharingStarted.Eagerly, Settings()) }
    val database by lazy { Room.databaseBuilder(this, RideDatabase::class.java, "rides.db").build() }
    val rides by lazy { RideRecorder(database.rides(), scope) }
    val bluetooth by lazy { BluetoothTransport(this, scope) }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                NotificationChannel("cluster", "Bluetooth session", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel("ride", "Ride recording", NotificationManager.IMPORTANCE_LOW)
            )
        )
    }
}

internal fun Context.sessionNotification(channel: String, title: String, detail: String): Notification {
    val open = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
    )
    return Notification.Builder(this, channel)
        .setSmallIcon(R.drawable.ic_rtr)
        .setContentTitle(title)
        .setContentText(detail)
        .setContentIntent(open)
        .setOngoing(true)
        .build()
}
