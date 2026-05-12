package com.example.coatracking.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.coatracking.MainActivity
import com.example.coatracking.R
import com.example.coatracking.SessionManager
import com.example.coatracking.data.Resource
import com.example.coatracking.data.remote.dto.TrackingPointDto
import com.example.coatracking.data.repository.WorkOrderRepository
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Foreground service yang mengumpulkan titik GPS selama SPK berstatus
 * `accepted` / `in_progress`, lalu mengirim batch ke backend tiap [BATCH_INTERVAL_MS].
 *
 * Sampling: tiap [SAMPLING_INTERVAL_MS] (default 30 detik).
 */
class TrackingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val buffer = CopyOnWriteArrayList<TrackingPointDto>()

    private var uploadJob: Job? = null
    private var workOrderId: Long = 0L
    private var fused = LocationServices::class.java   // placeholder to satisfy IDE

    private val locationClient by lazy {
        LocationServices.getFusedLocationProviderClient(this)
    }

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val now = System.currentTimeMillis()
            result.locations.forEach { loc ->
                buffer.add(
                    TrackingPointDto(
                        lat = loc.latitude,
                        lng = loc.longitude,
                        accuracy = loc.accuracy,
                        speed = if (loc.hasSpeed()) loc.speed else null,
                        bearing = if (loc.hasBearing()) loc.bearing else null,
                        recordedAt = isoFormatter.format(Date(now))
                    )
                )
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START
        if (action == ACTION_STOP) {
            stopTracking()
            stopSelf()
            return START_NOT_STICKY
        }

        workOrderId = intent?.getLongExtra(EXTRA_WORK_ORDER_ID, 0L) ?: 0L
        startForegroundCompat()
        startTracking()
        scheduleBatchUpload()
        return START_STICKY
    }

    private fun startForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        getString(R.string.tracking_channel_name),
                        NotificationManager.IMPORTANCE_LOW
                    )
                )
            }
        }
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIF_ID,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_truck)
            .setContentTitle(getString(R.string.tracking_notif_title))
            .setContentText(getString(R.string.tracking_notif_text))
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
    }

    @SuppressLint("MissingPermission")
    private fun startTracking() {
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return

        val request = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY,
            SAMPLING_INTERVAL_MS
        ).setMinUpdateIntervalMillis(SAMPLING_INTERVAL_MS).build()

        locationClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
    }

    private fun scheduleBatchUpload() {
        uploadJob?.cancel()
        uploadJob = scope.launch {
            val session = SessionManager(this@TrackingService)
            val repo = WorkOrderRepository(session)
            while (true) {
                kotlinx.coroutines.delay(BATCH_INTERVAL_MS)
                flushBuffer(repo)
            }
        }
    }

    private suspend fun flushBuffer(repo: WorkOrderRepository) {
        if (workOrderId == 0L || buffer.isEmpty()) return
        val snapshot = buffer.toList()
        when (repo.uploadTrackingBatch(workOrderId, snapshot)) {
            is Resource.Success -> buffer.removeAll(snapshot.toSet())
            is Resource.Error -> { /* keep buffer; retry next tick */ }
        }
    }

    private fun stopTracking() {
        locationClient.removeLocationUpdates(locationCallback)
        uploadJob?.cancel()
    }

    override fun onDestroy() {
        stopTracking()
        scope.coroutineContext[Job]?.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.example.coatracking.tracking.START"
        const val ACTION_STOP = "com.example.coatracking.tracking.STOP"
        const val EXTRA_WORK_ORDER_ID = "work_order_id"

        private const val CHANNEL_ID = "tracking_channel"
        private const val NOTIF_ID = 1001
        private const val SAMPLING_INTERVAL_MS = 30_000L
        private const val BATCH_INTERVAL_MS = 120_000L

        private val isoFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }
    }
}
