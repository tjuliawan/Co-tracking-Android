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

import com.example.coatracking.data.local.TrackingDatabase
import com.example.coatracking.data.local.TrackingPointEntity
import com.example.coatracking.data.repository.SpkRepository

/**
 * Foreground service yang mengumpulkan titik GPS selama SPK berstatus
 * `accepted` / `in_progress`, lalu menyimpan ke Room DB lokal dan mengirim batch
 * ke backend tiap [BATCH_INTERVAL_MS].
 *
 * Sampling: tiap [SAMPLING_INTERVAL_MS] (default 30 detik).
 */
class TrackingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var uploadJob: Job? = null
    
    private var spkCode: String = ""
    private var spkId: Int = 0
    private var session: SessionManager? = null
    private var repo: SpkRepository? = null

    private val locationClient by lazy {
        LocationServices.getFusedLocationProviderClient(this)
    }

    private val trackingDao by lazy {
        TrackingDatabase.getDatabase(this).trackingDao()
    }

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val now = System.currentTimeMillis()
            scope.launch {
                result.locations.forEach { loc ->
                    // Pencegahan Fake GPS / Location Spoofing
                    if (loc.isFromMockProvider) {
                        return@forEach
                    }

                    trackingDao.insertPoint(
                        TrackingPointEntity(
                            spkId = spkId,
                            lat = loc.latitude,
                            lng = loc.longitude,
                            accuracy = loc.accuracy,
                            speed = if (loc.hasSpeed()) loc.speed else 0f,
                            recordedAt = now
                        )
                    )
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START

        // ACTION_STOP HARUS dikirim caller lewat startService() biasa (bukan
        // startForegroundService()) — lihat DeliveryListActivity/
        // DeliveryDetailActivity.syncTrackingService(). Kalau begitu, tidak ada
        // kontrak "wajib panggil startForeground()" yang berlaku di sini sama
        // sekali, jadi aman berhenti langsung.
        if (action == ACTION_STOP) {
            stopTracking()
            stopSelf()
            return START_NOT_STICKY
        }

        spkId = intent?.getIntExtra(EXTRA_WORK_ORDER_ID, 0) ?: 0
        spkCode = intent?.getStringExtra(EXTRA_SPK_CODE) ?: ""

        // Untuk action START, caller WAJIB sudah memanggil lewat
        // Context.startForegroundService() (bukan startService() biasa) DAN
        // sudah mengecek izin lokasi granted sebelum memanggil. Begitu caller
        // memakai startForegroundService(), Android mewajibkan service ini
        // memanggil startForeground() sebelum onStartCommand() selesai — walau
        // ujungnya langsung stopSelf() (mis. spkId tidak valid, atau izin
        // ternyata dicabut tepat di antara pengecekan caller dan sampai di
        // sini). Kalau kontrak ini dilanggar, OS bukan cuma menghentikan
        // service ini tapi FORCE-CLOSE SELURUH APLIKASI (RemoteServiceException:
        // "did not then call Service.startForeground()") — ini yang bikin app
        // force-close setiap driver membuka menu tanpa SPK aktif/izin lokasi.
        startForegroundCompat()

        if (spkId == 0 || spkCode.isEmpty() || !hasLocationPermission()) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (session == null) {
            session = SessionManager(this)
            repo = SpkRepository(session!!)
        }
        startTracking()
        scheduleBatchUpload()
        return START_STICKY
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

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
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIF_ID,
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(NOTIF_ID, notif)
            }
        } catch (e: SecurityException) {
            // API 34+ menolak FGS tipe "location" kalau izin lokasi tidak
            // granted. Caller normal sudah mengecek izin duluan sehingga ini
            // seharusnya tidak pernah kejadian — tapi kalau race condition
            // (izin dicabut tepat setelah caller cek), biarkan lolos di sini;
            // pemanggil (onStartCommand) tetap lanjut ke stopSelf() setelah ini.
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
            .setContentText("Merekam rute perjalanan SPK $spkCode")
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
        val r = repo ?: return
        uploadJob = scope.launch {
            while (true) {
                kotlinx.coroutines.delay(BATCH_INTERVAL_MS)
                flushBuffer(r)
            }
        }
    }

    private suspend fun flushBuffer(repo: SpkRepository) {
        if (spkId == 0 || spkCode.isEmpty()) return
        val points = trackingDao.getPoints(spkId, 50)
        if (points.isEmpty()) return

        val dtoPoints = points.map { 
            TrackingPointDto(
                lat = it.lat,
                lng = it.lng,
                accuracy = it.accuracy,
                speed = it.speed,
                bearing = null,
                recordedAt = millisToIso(it.recordedAt)
            )
        }

        when (repo.uploadTrackingBatch(spkCode, spkId.toLong(), dtoPoints)) {
            is Resource.Success -> {
                val ids = points.map { it.id }
                trackingDao.deletePoints(ids)
            }
            is Resource.Error -> { /* keep in DB; retry next tick */ }
        }
    }

    private fun stopTracking() {
        locationClient.removeLocationUpdates(locationCallback)
        uploadJob?.cancel()
        val r = repo ?: return
        scope.launch { flushBuffer(r) }
    }

    private fun millisToIso(millis: Long): String {
        // Pattern 'XXX' (offset ISO 8601 dengan titik dua, mis. "+07:00") butuh
        // API 24, sementara minSdk app ini 23 — pakai 'Z' (RFC 822, "+0700",
        // kompatibel dari API 1) lalu sisipkan ":" manual biar hasil akhirnya
        // tetap format ISO 8601 penuh seperti sebelumnya.
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US)
        fmt.timeZone = TimeZone.getDefault()
        val raw = fmt.format(Date(millis))
        return raw.substring(0, raw.length - 2) + ":" + raw.substring(raw.length - 2)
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
        const val EXTRA_SPK_CODE = "spk_code"

        private const val CHANNEL_ID = "tracking_channel"
        private const val NOTIF_ID = 1001
        private const val SAMPLING_INTERVAL_MS = 30_000L
        private const val BATCH_INTERVAL_MS = 120_000L
    }
}
