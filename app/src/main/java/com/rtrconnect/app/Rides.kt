package com.rtrconnect.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.Writer
import java.time.Instant
import kotlin.math.*

@Entity(tableName = "rides")
internal data class RideEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val startedAt: Long, val endedAt: Long? = null)

@Entity(
    tableName = "ride_points", primaryKeys = ["rideId", "sequence"],
    foreignKeys = [ForeignKey(
        entity = RideEntity::class, parentColumns = ["id"], childColumns = ["rideId"], onDelete = ForeignKey.CASCADE
    )]
)
internal data class RidePoint(
    val rideId: Long, val sequence: Int, val time: Long, val latitude: Double, val longitude: Double,
    val speedMps: Float?
)

@Dao
internal interface RideDao {
    @Query("SELECT * FROM rides ORDER BY startedAt DESC")
    fun observe(): kotlinx.coroutines.flow.Flow<List<RideEntity>>

    @Query("SELECT * FROM ride_points WHERE rideId = :id ORDER BY sequence")
    fun observePoints(id: Long): kotlinx.coroutines.flow.Flow<List<RidePoint>>

    @Insert suspend fun insert(ride: RideEntity): Long
    @Insert suspend fun add(point: RidePoint)
    @Query("UPDATE rides SET endedAt = :end WHERE id = :id") suspend fun finish(id: Long, end: Long)
    @Query("DELETE FROM rides WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM rides") suspend fun deleteAll()
}

@Database(entities = [RideEntity::class, RidePoint::class], version = 1, exportSchema = false)
internal abstract class RideDatabase : RoomDatabase() {
    abstract fun rides(): RideDao
}

internal data class RideStatus(val recording: Boolean = false, val saving: Boolean = false, val detail: String? = null)

internal class RideRecorder(private val dao: RideDao, private val scope: CoroutineScope) {
    private val mutable = MutableStateFlow(RideStatus())
    val status = mutable.asStateFlow()
    private var fixes: Channel<Location>? = null
    private var stoppedAfterMs = 0L
    private var startedElapsedMs = 0L

    fun start(onFailure: () -> Unit): Boolean {
        if (status.value.recording || status.value.saving) return false
        val started = System.currentTimeMillis()
        startedElapsedMs = SystemClock.elapsedRealtime()
        stoppedAfterMs = 0L
        val input = Channel<Location>(128)
        fixes = input
        mutable.value = RideStatus(recording = true, detail = "Waiting for a GPS fix")
        scope.launch {
            var rideId: Long? = null
            try {
                val id = dao.insert(RideEntity(startedAt = started))
                rideId = id
                var sequence = 0
                for (fix in input) {
                    val speed = if (fix.hasSpeed() && fix.speed.isFinite() && fix.speed >= 0) fix.speed else null
                    val elapsed = fix.elapsedRealtimeNanos / 1_000_000 - startedElapsedMs
                    dao.add(RidePoint(id, sequence++, started + elapsed, fix.latitude, fix.longitude, speed))
                    if (status.value.recording) mutable.value = RideStatus(recording = true, detail = "$sequence GPS points saved")
                }
                dao.finish(id, started + stoppedAfterMs)
                mutable.value = RideStatus(detail = "Ride saved")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                fixes = null
                input.cancel()
                if (rideId != null) runCatching {
                    dao.finish(rideId, started + (SystemClock.elapsedRealtime() - startedElapsedMs))
                }
                mutable.value = RideStatus(detail = "Ride storage failed. Check ride history for saved points.")
                onFailure()
            }
        }
        return true
    }

    fun add(fix: Location) {
        if (!fix.hasAccuracy() || fix.accuracy > 35f ||
            fix.elapsedRealtimeNanos / 1_000_000 < startedElapsedMs
        ) return
        fixes?.trySend(Location(fix))
    }

    fun stop() {
        val input = fixes ?: return
        fixes = null
        stoppedAfterMs = SystemClock.elapsedRealtime() - startedElapsedMs
        mutable.value = RideStatus(saving = true, detail = "Saving ride")
        input.close()
    }

    fun showError(message: String) {
        if (!status.value.recording && !status.value.saving) mutable.value = RideStatus(detail = message)
    }
}

internal class RideSession : Service(), LocationListener {
    private val recorder get() = (application as RtrApplication).rides
    private val location get() = getSystemService(LocationManager::class.java)
    private var ownsRecording = false
    private val serviceScope = MainScope()

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when {
            !hasPermissions(listOf(Manifest.permission.ACCESS_FINE_LOCATION)) -> {
                recorder.showError("Allow precise location to record GPS rides.")
                stopSelf(startId)
            }
            !location.isProviderEnabled(LocationManager.GPS_PROVIDER) -> {
                recorder.showError("Turn on GPS to record a ride.")
                stopSelf(startId)
            }
            else -> {
                try {
                    startForeground(2, sessionNotification("ride", "Recording your ride", "Phone GPS · stored on this device"))
                    if (!ownsRecording) {
                        location.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2_000L, 3f, this, Looper.getMainLooper())
                        ownsRecording = recorder.start { stopSelf() }
                        if (!ownsRecording) {
                            stopSelf(startId)
                        } else if (intent?.getBooleanExtra(AUTOMATIC, false) == true) {
                            val bluetooth = (application as RtrApplication).bluetooth
                            serviceScope.launch {
                                bluetooth.state.first { !it.stage.inSession() }
                                stopSelf()
                            }
                        }
                    }
                } catch (_: RuntimeException) {
                    recorder.showError("GPS could not start. Check location settings and try again.")
                    stopSelf(startId)
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onLocationChanged(fix: Location) = recorder.add(fix)

    override fun onDestroy() {
        serviceScope.cancel()
        runCatching { location.removeUpdates(this) }
        if (ownsRecording) recorder.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object { const val AUTOMATIC = "automatic_ride" }
}

internal data class RideSummary(val durationSeconds: Long, val meters: Double, val topMps: Float) {
    val averageMps get() = if (durationSeconds > 0) meters / durationSeconds else 0.0
}

internal fun summarize(ride: RideEntity, points: List<RidePoint>): RideSummary {
    val end = ride.endedAt ?: points.lastOrNull()?.time ?: ride.startedAt
    val meters = points.zipWithNext().sumOf { (from, to) -> distanceMeters(from, to) }
    return RideSummary(((end - ride.startedAt) / 1_000).coerceAtLeast(0), meters, points.maxOfOrNull { it.speedMps ?: 0f } ?: 0f)
}

private fun distanceMeters(a: RidePoint, b: RidePoint): Double {
    val lat1 = Math.toRadians(a.latitude)
    val lat2 = Math.toRadians(b.latitude)
    val dLat = lat2 - lat1
    val dLon = Math.toRadians(b.longitude - a.longitude)
    val h = sin(dLat / 2).pow(2) + cos(lat1) * cos(lat2) * sin(dLon / 2).pow(2)
    return 12_742_000 * asin(sqrt(h.coerceIn(0.0, 1.0)))
}

internal fun writeRideCsv(writer: Writer, points: List<RidePoint>) {
    writer.appendLine("time_utc,latitude,longitude,phone_speed_mps")
    points.forEach {
        writer.appendLine("${Instant.ofEpochMilli(it.time)},${it.latitude},${it.longitude},${it.speedMps ?: ""}")
    }
}

internal fun writeRideGpx(writer: Writer, points: List<RidePoint>) {
    writer.appendLine("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
    writer.appendLine("<gpx version=\"1.1\" creator=\"RTR Connect\" xmlns=\"http://www.topografix.com/GPX/1/1\">")
    writer.appendLine("<trk><name>RTR Connect phone GPS ride</name><trkseg>")
    points.forEach {
        writer.appendLine("<trkpt lat=\"${it.latitude}\" lon=\"${it.longitude}\"><time>${Instant.ofEpochMilli(it.time)}</time></trkpt>")
    }
    writer.appendLine("</trkseg></trk></gpx>")
}
