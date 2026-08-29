package com.example.coatracking.ui.delivery

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.example.coatracking.R
import com.example.coatracking.SessionManager
import com.example.coatracking.data.Resource
import com.example.coatracking.data.remote.dto.SpkDto
import com.example.coatracking.data.repository.SpkEventResult
import com.example.coatracking.data.repository.SpkRepository
import com.example.coatracking.service.GeofenceTransitionReceiver
import com.example.coatracking.service.SpkGeofenceManager
import com.example.coatracking.service.TrackingService
import com.example.coatracking.ui.bbm.BbmFormActivity
import com.example.coatracking.ui.proof.ProofUploadActivity
import com.example.coatracking.ui.scan.ScanSpkActivity
import com.example.coatracking.ui.widget.SwipeConfirmButton
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.material.button.MaterialButton
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Detail SPK modern (drv_tr_spk). Alur konfirmasi:
 *  - SCAN saat keluar pool  (status assigned  → departed)
 *  - SLIDE saat di lapangan (departed → arrived_pabrik → loaded
 *                            → arrived_depo → unloaded)
 *  - SCAN saat masuk pool lagi (unloaded → done)
 *
 * Event slide divalidasi server (Haversine, 200 m). Event scan tidak
 * dicek radius (driver di pool, lokasi belum tentu termaster).
 *
 * UX live-tracking:
 *  - MapView osmdroid menampilkan marker asal (hijau), tujuan (merah),
 *    lingkaran radius 200 m di sekitar target aktif, dan dot driver biru
 *    yang ter-update tiap 2 detik selama Activity di foreground.
 *  - Saat tahap slide aktif & jarak ke target ≤ 200 m, swipe button
 *    otomatis enabled (hijau). Di luar radius → disabled + label
 *    "Mendekat… (XXX m)".
 *  - Validasi final tetap di server (Haversine 200 m).
 */
class DeliveryDetailActivity : AppCompatActivity() {

    private lateinit var session: SessionManager
    private lateinit var repo: SpkRepository
    private lateinit var geofenceManager: SpkGeofenceManager

    private lateinit var rootView: View
    private lateinit var progress: ProgressBar
    private lateinit var txtSpkNo: TextView
    private lateinit var txtStatus: TextView
    private lateinit var txtMeta: TextView
    private lateinit var txtFromTitle: TextView
    private lateinit var txtFromAddress: TextView
    private lateinit var btnNavOrigin: MaterialButton
    private lateinit var txtDestTitle: TextView
    private lateinit var txtDestAddress: TextView
    private lateinit var btnNavDest: MaterialButton
    private lateinit var txtItems: TextView
    private lateinit var txtNote: TextView
    private lateinit var txtNextStep: TextView
    private lateinit var txtRadiusHint: TextView
    private lateinit var txtDistance: TextView
    private lateinit var txtGeofenceBanner: TextView
    private lateinit var swipeConfirm: SwipeConfirmButton
    private lateinit var btnScanEvent: MaterialButton
    private lateinit var btnRequestCloseFallback: TextView
    private lateinit var mapDetail: MapView

    private lateinit var containerOrigin: View
    private lateinit var containerDest: View
    private lateinit var containerItems: View
    private lateinit var cardMap: View

    private var spkCode: String = ""
    private var spk: SpkDto? = null

    // Map overlays — disimpan agar bisa di-update tanpa rebuild seluruh map.
    private var originMarker: Marker? = null
    private var destMarker: Marker? = null
    private var driverMarker: Marker? = null
    private var radiusCircle: Polygon? = null

    // Live location.
    private val fusedClient by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private var lastDriverLat: Double? = null
    private var lastDriverLng: Double? = null
    private var lastDistanceM: Double? = null

    /**
     * State geofence in-app. `null` = belum ada fix GPS, `true` = di dalam radius
     * 200 m terhadap titik aktif (asal/tujuan), `false` = di luar.
     * Sumber kebenaran: event ENTER/EXIT dari [GeofenceTransitionReceiver]
     * (OS-level via [SpkGeofenceManager]). Distance haversine in-app hanya
     * untuk feedback jarak real-time, tidak lagi sebagai trigger transisi.
     */
    private var insideGeofence: Boolean? = null

    /** Koordinat target geofence terdaftar (lat,lng). null kalau belum register. */
    private var registeredTarget: Pair<Double, Double>? = null
    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            onLiveLocation(loc.latitude, loc.longitude)
        }
    }
    private var locationUpdatesActive = false

    private val scanLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result -> if (result.resultCode == RESULT_OK) load() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // osmdroid butuh user-agent + path cache. Sebelumnya `Configuration.load()`
        // dipanggil di main thread dan men-trigger NDC mkdirs di external storage
        // (~1 detik di device low-end) → potensi ANR. Sekarang:
        //  1) Set path eksplisit ke filesDir/cacheDir (internal, cepat, tanpa
        //     izin tambahan) sebelum setContentView.
        //  2) Load SharedPreferences di IO thread setelah view ter-inflate.
        // MapView.onResume() di onResume() aman dipanggil walau Configuration
        // belum di-load — osmdroid akan pakai default sampai load selesai.
        val cfg = Configuration.getInstance()
        // User-Agent deskriptif (bukan cuma package name mentah) — identitas
        // app + kontak jelas, sesuai anjuran penyedia tile map manapun yang
        // dipakai (mengurangi resiko keblokir dianggap traffic anonim/abuse).
        cfg.userAgentValue = "CO-Tracking-DriverHub/1.0 (it_div@tirta-group.com)"
        cfg.osmdroidBasePath = filesDir.resolve("osmdroid").apply { mkdirs() }
        cfg.osmdroidTileCache = cacheDir.resolve("osmdroid-tiles").apply { mkdirs() }

        setContentView(R.layout.activity_delivery_detail)

        // Load SharedPreferences osmdroid di background — hanya untuk membaca
        // tile-size/expiry preferences, tidak fatal kalau telat.
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                cfg.load(
                    this@DeliveryDetailActivity,
                    getSharedPreferences("osmdroid_prefs", Context.MODE_PRIVATE)
                )
            }
        }

        session = SessionManager(this)
        repo = SpkRepository(session)
        geofenceManager = SpkGeofenceManager(applicationContext)

        spkCode = intent.getStringExtra(EXTRA_SPK_CODE).orEmpty()
        if (spkCode.isBlank()) { finish(); return }

        rootView = findViewById(R.id.detailRoot)
        progress = findViewById(R.id.detailProgress)
        txtSpkNo = findViewById(R.id.txtDetailSpk)
        txtStatus = findViewById(R.id.txtDetailStatus)
        txtMeta = findViewById(R.id.txtDetailMeta)
        txtFromTitle = findViewById(R.id.txtFromTitle)
        txtFromAddress = findViewById(R.id.txtFromAddress)
        btnNavOrigin = findViewById(R.id.btnNavOrigin)
        txtDestTitle = findViewById(R.id.txtDestTitle)
        txtDestAddress = findViewById(R.id.txtDestAddress)
        btnNavDest = findViewById(R.id.btnNavDest)
        txtItems = findViewById(R.id.txtDetailItems)
        txtNote = findViewById(R.id.txtDetailNote)
        txtNextStep = findViewById(R.id.txtNextStep)
        txtRadiusHint = findViewById(R.id.txtRadiusHint)
        txtDistance = findViewById(R.id.txtDistance)
        txtGeofenceBanner = findViewById(R.id.txtGeofenceBanner)
        swipeConfirm = findViewById(R.id.swipeConfirm)
        btnScanEvent = findViewById(R.id.btnScanEvent)
        btnRequestCloseFallback = findViewById(R.id.btnRequestCloseFallback)
        mapDetail = findViewById(R.id.mapDetail)
        containerOrigin = findViewById(R.id.containerOrigin)
        containerDest = findViewById(R.id.containerDest)
        containerItems = findViewById(R.id.containerItems)
        cardMap = findViewById(R.id.cardMap)

        setupMap()
        // Tampilkan placeholder segera supaya driver tahu data lagi dimuat
        // — sebelum ini TextViews kosong di runtime (tools:text hanya
        // muncul di preview Android Studio) sehingga layar terlihat
        // "cuma map" sampai load() selesai.
        showLoadingPlaceholders()

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        swipeConfirm.setOnConfirmedListener { handleConfirm() }
        btnScanEvent.setOnClickListener { launchScanForCurrentState() }
        btnRequestCloseFallback.setOnClickListener { launchScanCloseAttempt() }

        observeGeofenceTransitions()
    }

    /**
     * Subscribe SharedFlow event geofence dari [GeofenceTransitionReceiver].
     * Hanya event dengan id [SpkGeofenceManager.GEOFENCE_ID] yang ditanggapi
     * (filter ekstra supaya tidak bentrok kalau di masa depan ada geofence lain).
     */
    private fun observeGeofenceTransitions() {
        lifecycleScope.launch {
            GeofenceTransitionReceiver.transitions.collectLatest { event ->
                if (event.geofenceIds.isNotEmpty() &&
                    SpkGeofenceManager.GEOFENCE_ID !in event.geofenceIds) {
                    return@collectLatest
                }
                when (event.transition) {
                    GeofenceTransitionReceiver.Transition.ENTER -> handleGeofenceEnter()
                    GeofenceTransitionReceiver.Transition.EXIT  -> handleGeofenceExit()
                    GeofenceTransitionReceiver.Transition.ERROR -> {
                        event.errorMessage?.let {
                            Snackbar.make(rootView, "Geofence error: $it", Snackbar.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
    }

    private fun handleGeofenceEnter() {
        if (insideGeofence == true) return
        insideGeofence = true
        val s = spk ?: return
        val step = nextStep(s) ?: return
        txtGeofenceBanner.isVisible = true
        txtGeofenceBanner.text = "✓ Anda di lokasi target. Geser untuk konfirmasi: ${step.label}."
        vibrateEnter()
        Snackbar.make(rootView, "Masuk geofence — siap konfirmasi.", Snackbar.LENGTH_SHORT).show()
    }

    private fun handleGeofenceExit() {
        if (insideGeofence == false) return
        insideGeofence = false
        txtGeofenceBanner.isVisible = false
    }

    override fun onResume() {
        super.onResume()
        mapDetail.onResume()
        load()
        startLocationUpdates()
    }

    override fun onPause() {
        super.onPause()
        mapDetail.onPause()
        stopLocationUpdates()
    }

    override fun onDestroy() {
        super.onDestroy()
        // Hapus geofence saat user keluar dari detail — supaya tidak ada
        // geofence menggantung di OS untuk SPK yang sudah tidak dilihat.
        geofenceManager.clear()
        registeredTarget = null
        // osmdroid tidak punya onDestroy publik, cukup detach overlays.
        mapDetail.overlays.clear()
    }

    private fun load() {
        progress.isVisible = true
        lifecycleScope.launch {
            val result = repo.detail(spkCode)
            progress.isVisible = false
            when (result) {
                is Resource.Success -> bind(result.data)
                is Resource.Error -> {
                    // Tampilkan error persistent supaya driver tahu kenapa
                    // detail kosong — sebelumnya hanya Snackbar 2 detik lalu
                    // hilang dan user lihat "cuma map".
                    showErrorState(result.message)
                    Snackbar.make(rootView, result.message, Snackbar.LENGTH_INDEFINITE)
                        .setAction("Coba lagi") { load() }
                        .show()
                }
            }
        }
    }

    /**
     * Isi TextViews dengan placeholder sementara load() belum selesai.
     * Tanpa ini, di runtime semua TextView kosong (tools:text hanya
     * efek preview), sehingga layar kelihatan "hanya peta".
     */
    private fun showLoadingPlaceholders() {
        txtSpkNo.text = spkCode
        txtStatus.text = "MEMUAT…"
        txtMeta.text = "Memuat detail SPK…"
        containerOrigin.isVisible = false
        containerDest.isVisible = false
        containerItems.isVisible = false
        cardMap.isVisible = false
        txtNote.isVisible = false
        txtNextStep.text = "Memuat…"
        txtRadiusHint.text = ""
        swipeConfirm.isVisible = false
        btnScanEvent.isVisible = false
    }

    private fun showErrorState(message: String) {
        txtSpkNo.text = spkCode
        txtStatus.text = "ERROR"
        txtMeta.text = message
        containerOrigin.isVisible = false
        containerDest.isVisible = false
        containerItems.isVisible = false
        cardMap.isVisible = false
        txtNote.isVisible = false
        txtNextStep.text = "Gagal memuat SPK. Tarik untuk muat ulang (atau ketuk kembali)."
        txtRadiusHint.text = ""
        swipeConfirm.isVisible = false
        btnScanEvent.isVisible = false
    }

    private fun bind(s: SpkDto) {
        spk = s
        txtSpkNo.text = s.drvSpkCode
        txtStatus.text = s.drvStatus.uppercase()

        val parts = mutableListOf<String>()
        s.driver?.usrLoginname?.let { parts += "Driver: $it" }
        s.drvDnCode?.let { parts += "DN: $it" }
        s.drvVehicleCode?.let { parts += "Kendaraan: $it" }
        s.drvSpkDate?.let { parts += it.substring(0, minOf(10, it.length)) }
        txtMeta.text = parts.joinToString(" · ").ifBlank { "-" }

        val from = s.from
        if (from != null) {
            containerOrigin.isVisible = true
            val code = from.drvDestCode ?: from.drvCodeLonglat ?: "-"
            val name = from.drvDestDesc ?: code
            txtFromTitle.text = "$code — $name${from.drvCodedesc?.let { " [$it]" }.orEmpty()}"
            txtFromAddress.text = formatAddress(from.address, from.latitude, from.longitude)
            btnNavOrigin.isVisible = from.latitude != null && from.longitude != null
            btnNavOrigin.setOnClickListener { openNavigation(from.latitude, from.longitude) }
        } else {
            containerOrigin.isVisible = false
        }

        val dest = s.dest
        if (dest != null) {
            containerDest.isVisible = true
            val code = dest.drvDestCode ?: dest.drvCodeLonglat ?: "-"
            val name = dest.drvDestDesc ?: code
            txtDestTitle.text = "$code — $name${dest.drvCodedesc?.let { " [$it]" }.orEmpty()}"
            txtDestAddress.text = formatAddress(dest.address, dest.latitude, dest.longitude)
            btnNavDest.isVisible = dest.latitude != null && dest.longitude != null
            btnNavDest.setOnClickListener { openNavigation(dest.latitude, dest.longitude) }
        } else {
            containerDest.isVisible = false
        }

        val items = s.items.orEmpty()
        if (items.isNotEmpty()) {
            containerItems.isVisible = true
            txtItems.text = items.joinToString("\n") {
                "• ${it.drvProductCode}${it.drvProductDesc?.let { d -> " ($d)" }.orEmpty()} × ${it.drvQtyPlan}"
            }
        } else {
            containerItems.isVisible = false
        }

        txtNote.text = s.drvNote?.let { "Catatan: $it" }.orEmpty()
        txtNote.isVisible = !s.drvNote.isNullOrBlank()

        // Reset distance feedback on rebind.
        txtDistance.isVisible = false
        txtGeofenceBanner.isVisible = false
        lastDistanceM = null
        // Reset state geofence saat bind ulang. Step bisa berubah (asal → tujuan)
        // sehingga target koordinat berbeda — paksa re-evaluasi transisi.
        insideGeofence = null

        renderStaticMapOverlays(s)
        applyNextStepUi(s)
        syncGeofenceWithStep(s)
        syncTrackingService(s)
        // Re-evaluasi enable swipe terhadap last known location (kalau ada).
        lastDriverLat?.let { lat -> lastDriverLng?.let { lng -> onLiveLocation(lat, lng) } }
    }

    private fun syncTrackingService(s: SpkDto) {
        val intent = Intent(this, TrackingService::class.java)
        if (s.drvStatus == "accepted" || s.drvStatus == "in_progress") {
            // Jangan coba start FGS tipe "location" tanpa izin lokasi granted —
            // di Android 14+ startForeground() dengan FOREGROUND_SERVICE_TYPE_LOCATION
            // tanpa izin melempar SecurityException fatal (force close saat buka SPK
            // aktif). TrackingService sendiri juga menjaga diri (defense in depth),
            // tapi cek di sini mencegah percobaan start yang percuma.
            if (!hasFineLocationPermission()) return
            intent.action = TrackingService.ACTION_START
            intent.putExtra(TrackingService.EXTRA_SPK_CODE, s.drvSpkCode)
            intent.putExtra(TrackingService.EXTRA_WORK_ORDER_ID, s.id.toInt())
            ContextCompat.startForegroundService(this, intent)
        } else if (s.drvStatus == "closed" || s.drvStatus == "done") {
            // ACTION_STOP TIDAK boleh lewat startForegroundService() — itu mewajibkan
            // service memanggil startForeground() sebelum stopSelf(), padahal di sini
            // kita justru mau menghentikannya. Pakai startService() biasa.
            intent.action = TrackingService.ACTION_STOP
            startService(intent)
        }
    }

    /**
     * Register / refresh / clear geofence sesuai step SPK saat ini.
     *  - Step slide & ada koordinat target  → register (replace bila beda titik).
     *  - Step non-slide / tidak ada koordinat → clear.
     */
    private fun syncGeofenceWithStep(s: SpkDto) {
        val target = activeTarget(s)
        if (target == null) {
            if (registeredTarget != null) {
                geofenceManager.clear()
                registeredTarget = null
            }
            txtGeofenceBanner.isVisible = false
            return
        }
        if (registeredTarget != target) {
            geofenceManager.register(target.first, target.second, RADIUS_METERS.toFloat())
            registeredTarget = target
            // Banner dimatikan sampai event ENTER datang dari OS.
            txtGeofenceBanner.isVisible = false
        }
    }

    private fun formatAddress(addr: String?, lat: Double?, lng: Double?): String {
        val coord = if (lat != null && lng != null) "koordinat: $lat, $lng" else null
        return listOfNotNull(addr, coord).joinToString(" — ").ifBlank { "-" }
    }

    private fun openNavigation(lat: Double?, lng: Double?) {
        if (lat == null || lng == null) return
        val uri = android.net.Uri.parse("google.navigation:q=$lat,$lng")
        val intent = Intent(Intent.ACTION_VIEW, uri)
        intent.setPackage("com.google.android.apps.maps")
        if (intent.resolveActivity(packageManager) != null) {
            startActivity(intent)
        } else {
            val fallbackUri = android.net.Uri.parse("https://maps.google.com/?q=$lat,$lng")
            startActivity(Intent(Intent.ACTION_VIEW, fallbackUri))
        }
    }

    private fun applyNextStepUi(s: SpkDto) {
        val step = nextStep(s)
        btnRequestCloseFallback.isVisible = false
        if (step == null) {
            txtNextStep.text = when {
                s.drvStatus == "closed" && s.drvCloseType == "request" ->
                    "SPK ditutup via approval dispatcher (selesai dengan catatan)."
                s.drvStatus == "closed" -> "SPK telah ditutup."
                s.drvStatus == "cancelled" ->
                    "SPK ini dibatalkan oleh dispatcher.\nAlasan: ${s.drvCancelReason?.ifBlank { null } ?: "-"}"
                s.drvStatus == "expired" -> "SPK sudah kedaluwarsa (tidak diambil sebelum batas waktu)."
                else -> "Tidak ada langkah aktif."
            }
            txtRadiusHint.text = ""
            swipeConfirm.isVisible = true
            swipeConfirm.setText("Selesai")
            swipeConfirm.setEnabledSlide(false)
            btnScanEvent.isVisible = false
            return
        }
        txtNextStep.text = "Langkah berikutnya: ${step.label}"
        when (step.kind) {
            StepKind.SCAN_CLOSE -> {
                txtRadiusHint.text = "Kembali ke pool, lalu scan QR SPK untuk menutup trip."
                swipeConfirm.isVisible = false
                btnScanEvent.isVisible = true
                btnScanEvent.text = "Scan QR — ${step.label.uppercase()}"
            }
            StepKind.PENDING_CLOSE_REQUEST -> {
                txtRadiusHint.text = "Permintaan force-close SPK sudah diajukan.\n" +
                    "Menunggu persetujuan dispatcher.\n\n" +
                    "Tekan tombol di bawah untuk memeriksa status terbaru."
                swipeConfirm.isVisible = false
                btnScanEvent.isVisible = true
                btnScanEvent.text = "Refresh Status Approval"
            }
            StepKind.FILL_BBM -> {
                val fillHint = buildString {
                    step.note?.let { append(it).append("\n\n") }
                    append("Tap tombol di bawah untuk mengisi form BBM.")
                }
                txtRadiusHint.text = fillHint
                swipeConfirm.isVisible = false
                btnScanEvent.isVisible = true
                btnScanEvent.text = "Isi Form BBM"
            }
            StepKind.SLIDE_ORIGIN -> {
                txtRadiusHint.text = if (step.needsProof)
                    "Anda berada di titik muat. Selesaikan muat, isi surat jalan + foto, lalu geser untuk konfirmasi KELUAR (radius 200 m)."
                else "Pastikan berada dalam radius 200 m dari titik muat untuk konfirmasi MASUK."
                swipeConfirm.isVisible = true
                btnScanEvent.isVisible = false
                btnRequestCloseFallback.isVisible = true
                swipeConfirm.setText("Geser: ${step.label.uppercase()}")
                swipeConfirm.setEnabledSlide(true)
                swipeConfirm.reset()
            }
            StepKind.SLIDE_DEST -> {
                txtRadiusHint.text = if (step.needsProof)
                    "Anda berada di depo. Selesaikan pengiriman, isi tanda terima + foto, lalu geser untuk konfirmasi KELUAR (radius 200 m)."
                else "Pastikan berada dalam radius 200 m dari titik depo untuk konfirmasi MASUK."
                swipeConfirm.isVisible = true
                btnScanEvent.isVisible = false
                btnRequestCloseFallback.isVisible = true
                swipeConfirm.setText("Geser: ${step.label.uppercase()}")
                swipeConfirm.setEnabledSlide(true)
                swipeConfirm.reset()
            }
            StepKind.SLIDE_SPBU -> {
                val baseHint = if (step.eventKey == "left_spbu")
                    "Geser untuk konfirmasi KELUAR SPBU (radius 200 m)."
                else "Pastikan berada dalam radius 200 m dari titik SPBU untuk konfirmasi MASUK."
                txtRadiusHint.text = step.note?.let { "$it\n$baseHint" } ?: baseHint
                swipeConfirm.isVisible = true
                btnScanEvent.isVisible = false
                btnRequestCloseFallback.isVisible = true
                swipeConfirm.setText("Geser: ${step.label.uppercase()}")
                swipeConfirm.setEnabledSlide(true)
                swipeConfirm.reset()
            }
        }
    }

    private fun launchScanForCurrentState() {
        val s = spk ?: return
        val step = nextStep(s) ?: return
        when (step.kind) {
            StepKind.SCAN_CLOSE -> launchScanCloseAttempt()
            StepKind.FILL_BBM -> {
                // Pakai launcher yang sama dengan scan (cuma butuh reload pada RESULT_OK).
                scanLauncher.launch(
                    Intent(this, BbmFormActivity::class.java)
                        .putExtra(BbmFormActivity.EXTRA_SPK_CODE, spkCode)
                )
            }
            StepKind.PENDING_CLOSE_REQUEST -> {
                // Reload SPK — jika dispatcher sudah approve, SPK akan berstatus "closed"
                load()
            }
            else -> Unit
        }
    }

    /**
     * Buka ScanSpkActivity dalam mode scan-close (event "scan_close").
     *
     * Dipakai dari dua tempat: (1) langkah terakhir wizard [StepKind.SCAN_CLOSE]
     * setelah semua checkpoint lengkap, dan (2) [btnRequestCloseFallback] —
     * jalan pintas untuk driver yang sudah kembali ke pool tapi lupa/tidak bisa
     * mengonfirmasi salah satu checkpoint di tengah rute. Di kasus (2), percobaan
     * scan-close ini akan ditolak backend (checkpoint belum lengkap) dan
     * ScanSpkActivity otomatis menampilkan dialog "Ajukan ke Dispatcher" —
     * jadi tidak perlu logika baru, cukup buka pintu masuk yang sama lebih awal.
     */
    private fun launchScanCloseAttempt() {
        scanLauncher.launch(
            Intent(this, ScanSpkActivity::class.java)
                .putExtra(ScanSpkActivity.EXTRA_MODE, ScanSpkActivity.MODE_EVENT)
                .putExtra(ScanSpkActivity.EXTRA_SPK_CODE, spkCode)
                .putExtra(ScanSpkActivity.EXTRA_EVENT, "scan_close")
        )
    }

    private val proofLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result -> if (result.resultCode == RESULT_OK) load() }

    private fun handleConfirm() {
        val current = spk ?: return
        val step = nextStep(current) ?: run { swipeConfirm.reset(); return }
        val event = step.eventKey ?: run { swipeConfirm.reset(); return }

        // Event yang butuh bukti → buka ProofUploadActivity (akan
        // memanggil confirmEvent + uploadProof sendiri lalu return RESULT_OK).
        if (step.needsProof) {
            proofLauncher.launch(
                Intent(this, ProofUploadActivity::class.java)
                    .putExtra(ProofUploadActivity.EXTRA_SPK_CODE, current.drvSpkCode)
                    .putExtra(ProofUploadActivity.EXTRA_EVENT, event)
            )
            swipeConfirm.reset()
            return
        }

        progress.isVisible = true
        swipeConfirm.setEnabledSlide(false)
        lifecycleScope.launch {
            // Bungkus seluruh path dengan try/finally supaya swipe TIDAK
            // pernah stuck di posisi terkunci kalau ada exception tak
            // terduga (mis. jaringan timeout, parsing error, dsb).
            try {
                if (!hasFineLocationPermission()) {
                    progress.isVisible = false
                    swipeConfirm.setEnabledSlide(true)
                    swipeConfirm.reset()
                    showPersistentError(
                        "Izin lokasi belum diberikan. Buka Settings → Apps → CO-Tracking → " +
                                "Permissions → Location → Allow only while using the app."
                    )
                    return@launch
                }
                val loc = fetchCurrentLocation()
                if (loc == null) {
                    progress.isVisible = false
                    swipeConfirm.setEnabledSlide(true)
                    swipeConfirm.reset()
                    showPersistentError(
                        "Gagal mendapatkan lokasi. Pastikan GPS / Lokasi HP aktif (mode High accuracy), " +
                                "lalu coba geser lagi."
                    )
                    return@launch
                }
                val result = repo.confirmEvent(spkCode, event, loc.first, loc.second)
                progress.isVisible = false
                when (result) {
                    is SpkEventResult.Success -> {
                        val dist = String.format("%.2f", result.distanceM)
                        txtDistance.isVisible = true
                        txtDistance.text = "Posisi Anda $dist m dari titik referensi ✓"
                        Snackbar.make(rootView, "Berhasil — $dist m", Snackbar.LENGTH_SHORT).show()
                        
                        if (event == "arrived_spbu" && !result.spk.drvWajibBbm) {
                            autoFillBbmAndLeaveSpbu(result.spk, loc)
                        } else {
                            bind(result.spk)
                        }
                    }
                    is SpkEventResult.OutOfRange -> {
                        swipeConfirm.setEnabledSlide(true)
                        swipeConfirm.reset()
                        txtDistance.isVisible = true
                        txtDistance.text = result.message
                        showPersistentError(result.message)
                    }
                }
            } catch (e: Exception) {
                progress.isVisible = false
                swipeConfirm.setEnabledSlide(true)
                swipeConfirm.reset()
                showPersistentError(
                    "Gagal mengirim event: ${e.message ?: "kesalahan tidak diketahui"}"
                )
            }
        }
    }

    private fun autoFillBbmAndLeaveSpbu(spk: SpkDto, loc: Pair<Double, Double>) {
        progress.isVisible = true
        swipeConfirm.setEnabledSlide(false)
        lifecycleScope.launch {
            try {
                val spbuCode = spk.route?.fuelStops?.firstOrNull()?.drvCodeLonglat ?: "DUMMY"
                val resBbm = repo.submitBbm(
                    code = spk.drvSpkCode,
                    spbuCode = spbuCode,
                    jenisBbm = "solar",
                    liter = 1.0,
                    hargaPerLiter = 1.0,
                    kmMeter = 0L
                )
                if (resBbm is Resource.Error) {
                    showPersistentError("Gagal auto-BBM: ${resBbm.message}")
                    bind(spk)
                    return@launch
                }
                
                val resLeft = repo.confirmEvent(spk.drvSpkCode, "left_spbu", loc.first, loc.second)
                when (resLeft) {
                    is SpkEventResult.Success -> {
                        Snackbar.make(rootView, "Otomatis lewati SPBU berhasil ✓", Snackbar.LENGTH_LONG).show()
                        bind(resLeft.spk)
                    }
                    is SpkEventResult.OutOfRange -> {
                        showPersistentError(resLeft.message)
                        bind(spk)
                    }
                }
            } catch (e: Exception) {
                showPersistentError("Gagal skip SPBU: ${e.message}")
                bind(spk)
            } finally {
                progress.isVisible = false
                swipeConfirm.setEnabledSlide(true)
                swipeConfirm.reset()
            }
        }
    }

    /**
     * Tampilkan Snackbar error persistent (LENGTH_INDEFINITE) + tombol Tutup.
     * Sebelumnya pakai LENGTH_LONG yang hilang dalam ~3 detik, sehingga di HP
     * driver sering ke-skip dan kelihatan "swipe tanpa respon".
     */
    private fun showPersistentError(message: String) {
        Snackbar.make(rootView, message, Snackbar.LENGTH_INDEFINITE)
            .setAction("Tutup") { /* dismiss */ }
            .show()
    }

    private fun hasFineLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchCurrentLocation(): Pair<Double, Double>? {
        if (!hasFineLocationPermission()) return null

        // 1) Pakai posisi live yang sudah di-stream di onResume() (update tiap
        //    1–2 detik). Ini menghindari hang akibat getCurrentLocation()
        //    menunggu GPS fix presisi tinggi yang sering tidak datang di
        //    dalam pabrik / di bawah atap — sebelumnya bikin swipe stuck
        //    di posisi terkunci tanpa pesan error apapun.
        val liveLat = lastDriverLat
        val liveLng = lastDriverLng
        if (liveLat != null && liveLng != null) return liveLat to liveLng

        // 2) Fallback ke last known cached + getCurrentLocation dengan timeout 8 dtk.
        val client = LocationServices.getFusedLocationProviderClient(this)
        return withTimeoutOrNull(8_000L) {
            suspendCoroutine<Pair<Double, Double>?> { cont ->
                client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                    .addOnSuccessListener { loc -> cont.resume(loc?.let { it.latitude to it.longitude }) }
                    .addOnFailureListener { cont.resume(null) }
            }
        }
    }

    // ---------------- MAP & LIVE LOCATION ----------------

    private fun setupMap() {
        mapDetail.setTileSource(MAP_TILE_SOURCE)
        mapDetail.setMultiTouchControls(true)
        mapDetail.setUseDataConnection(true)
        mapDetail.controller.setZoom(15.0)
        mapDetail.controller.setCenter(GeoPoint(-6.2, 106.816))
    }

    private fun renderStaticMapOverlays(s: SpkDto) {
        mapDetail.overlays.clear()
        originMarker = null
        destMarker = null
        radiusCircle = null
        driverMarker = null

        val originLat = s.from?.latitude
        val originLng = s.from?.longitude
        val destLat = s.dest?.latitude
        val destLng = s.dest?.longitude

        val hasFuelStops = s.route?.fuelStops?.isNotEmpty() == true
        if (originLat == null && destLat == null && !hasFuelStops) {
            cardMap.isVisible = false
            return
        }
        cardMap.isVisible = true

        if (originLat != null && originLng != null) {
            originMarker = Marker(mapDetail).apply {
                position = GeoPoint(originLat, originLng)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                title = "Asal: ${s.from?.drvDestCode ?: s.from?.drvCodeLonglat ?: "-"}"
            }
            mapDetail.overlays.add(originMarker)
        }
        if (destLat != null && destLng != null) {
            destMarker = Marker(mapDetail).apply {
                position = GeoPoint(destLat, destLng)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                title = "Tujuan: ${s.dest?.drvDestCode ?: s.dest?.drvCodeLonglat ?: "-"}"
            }
            mapDetail.overlays.add(destMarker)
        }

        // Marker SPBU (kalau rute melewati SPBU). MVP: tampilkan semua.
        s.route?.fuelStops.orEmpty().forEach { fuel ->
            val la = fuel.latitude
            val ln = fuel.longitude
            if (la != null && ln != null) {
                val m = Marker(mapDetail).apply {
                    position = GeoPoint(la, ln)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    title = "SPBU: ${fuel.drvCodeLonglat}${fuel.drvName?.let { " — $it" }.orEmpty()}"
                }
                mapDetail.overlays.add(m)
            }
        }

        val target = activeTarget(s)
        if (target != null) {
            radiusCircle = buildRadiusCircle(target.first, target.second, RADIUS_METERS)
            mapDetail.overlays.add(radiusCircle)
            mapDetail.controller.setCenter(GeoPoint(target.first, target.second))
            mapDetail.controller.setZoom(17.0)
        } else if (originLat != null && originLng != null) {
            mapDetail.controller.setCenter(GeoPoint(originLat, originLng))
        }
        mapDetail.invalidate()
    }

    private fun buildRadiusCircle(lat: Double, lng: Double, radiusMeters: Double): Polygon {
        val pts = Polygon.pointsAsCircle(GeoPoint(lat, lng), radiusMeters)
        return Polygon().apply {
            this.points = pts
            fillPaint.color = Color.argb(60, 33, 150, 243)
            outlinePaint.color = Color.argb(200, 33, 150, 243)
            outlinePaint.strokeWidth = 3f
        }
    }

    private fun activeTarget(s: SpkDto): Pair<Double, Double>? {
        val step = nextStep(s) ?: return null
        return when (step.kind) {
            StepKind.SLIDE_ORIGIN -> {
                val la = s.from?.latitude; val ln = s.from?.longitude
                if (la != null && ln != null) la to ln else null
            }
            StepKind.SLIDE_DEST -> {
                val la = s.dest?.latitude; val ln = s.dest?.longitude
                if (la != null && ln != null) la to ln else null
            }
            StepKind.SLIDE_SPBU, StepKind.FILL_BBM -> {
                // Untuk MVP: pakai SPBU pertama di rute.
                val spbu = s.route?.fuelStops?.firstOrNull()
                val la = spbu?.latitude; val ln = spbu?.longitude
                if (la != null && ln != null) la to ln else null
            }
            else -> null
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        if (locationUpdatesActive) return
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return

        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2_000L)
            .setMinUpdateIntervalMillis(1_000L)
            .setMinUpdateDistanceMeters(1f)
            .build()
        fusedClient.requestLocationUpdates(req, locationCallback, Looper.getMainLooper())
        locationUpdatesActive = true
    }

    private fun stopLocationUpdates() {
        if (!locationUpdatesActive) return
        fusedClient.removeLocationUpdates(locationCallback)
        locationUpdatesActive = false
    }

    private fun onLiveLocation(lat: Double, lng: Double) {
        lastDriverLat = lat
        lastDriverLng = lng

        val driverPoint = GeoPoint(lat, lng)
        val marker = driverMarker
        if (marker == null) {
            driverMarker = Marker(mapDetail).apply {
                position = driverPoint
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                title = "Posisi Anda"
            }
            mapDetail.overlays.add(driverMarker)
        } else {
            marker.position = driverPoint
        }
        mapDetail.invalidate()

        val s = spk ?: return
        val step = nextStep(s) ?: return
        val target = activeTarget(s) ?: return
        val isSlideStep = step.kind == StepKind.SLIDE_ORIGIN ||
                step.kind == StepKind.SLIDE_DEST ||
                step.kind == StepKind.SLIDE_SPBU
        if (!isSlideStep) return

        val distanceM = haversineMeters(lat, lng, target.first, target.second)
        lastDistanceM = distanceM
        val distanceStr = if (distanceM < 1_000) "${distanceM.toInt()} m"
        else String.format("%.2f km", distanceM / 1_000.0)

        // Slide tetap selalu enabled — server adalah otoritas final (Haversine 200 m).
        swipeConfirm.setEnabledSlide(true)

        // Note: in/out geofence ditentukan oleh [GeofenceTransitionReceiver]
        // (OS-level), bukan oleh haversine ini. Haversine cuma untuk display.
        if (insideGeofence == true) {
            swipeConfirm.setText("Geser: ${step.label.uppercase()}")
            txtDistance.isVisible = true
            txtDistance.text = "Anda berada di lokasi (${distanceM.toInt()} m). Geser untuk konfirmasi."
        } else {
            swipeConfirm.setText("Geser: ${step.label.uppercase()} ($distanceStr)")
            txtDistance.isVisible = true
            txtDistance.text = "Jarak ke target: $distanceStr (radius 200 m — server validasi)"
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrateEnter() {
        // Pakai VibratorManager (API 31+) bila tersedia, fallback ke Vibrator legacy.
        val pattern = longArrayOf(0, 80, 60, 80)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            val v = vm?.defaultVibrator ?: return
            v.vibrate(VibrationEffect.createWaveform(pattern, -1))
        } else {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                v.vibrate(pattern, -1)
            }
        }
    }

    private fun haversineMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLng / 2) * sin(dLng / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return r * c
    }

    companion object {
        const val EXTRA_SPK_CODE = "spk_code"
        private const val RADIUS_METERS = 200.0

        /**
         * Tile OSM Mapnik default osmdroid (tile.openstreetmap.org) mulai
         * nge-block (403) — server komunitas itu memang eksplisit melarang
         * pemakaian app produksi volume tinggi begini. Pindah ke CARTO
         * Voyager (basemaps.cartocdn.com), server komersial gratis yang jauh
         * lebih toleran untuk embed di app, gaya tampilan mirip street-map
         * biasa (bukan topografi) supaya navigasi ke alamat tetap jelas.
         * Kalau ini juga suatu saat kena limit, cukup ganti baseUrl di sini.
         */
        val MAP_TILE_SOURCE = XYTileSource(
            "CartoVoyager",
            0, 20, 256, ".png",
            arrayOf(
                "https://a.basemaps.cartocdn.com/rastertiles/voyager/",
                "https://b.basemaps.cartocdn.com/rastertiles/voyager/",
                "https://c.basemaps.cartocdn.com/rastertiles/voyager/",
                "https://d.basemaps.cartocdn.com/rastertiles/voyager/",
            ),
        )

        enum class StepKind { SLIDE_ORIGIN, SLIDE_DEST, SLIDE_SPBU, FILL_BBM, SCAN_CLOSE, PENDING_CLOSE_REQUEST }
        data class Step(
            val label: String,
            val kind: StepKind,
            val eventKey: String?,
            val needsProof: Boolean = false,
            /** Info tambahan untuk ditampilkan di bawah label step (mis. status BBM). */
            val note: String? = null,
        )

        /**
         * State machine single-trip: (drv_status, last_event, route, meta) -> Step.
         * Sesuai SpkEventService di backend.
         *
         * Rute reguler (POOL → PABRIK → DEPO → POOL):
         *   scan_open → arrived_pabrik → loaded → [SPBU] → arrived_depo → unloaded → scan_close
         *
         * Rute dinamis / water tanker (PABRIK → tujuan → PABRIK):
         *   scan_point_is_origin = true  → skip arrived_pabrik (sudah di sana saat scan_open)
         *   dest null              → skip arrived_depo/unloaded (tidak ada titik tujuan)
         */
        fun nextStep(s: SpkDto): Step? {
            // Pending force-close request overrides all other steps
            if (s.closeRequest?.drvStatus == "pending" &&
                (s.drvStatus == "accepted" || s.drvStatus == "in_progress")) {
                return Step(
                    label = "Menunggu Persetujuan Dispatcher",
                    kind = StepKind.PENDING_CLOSE_REQUEST,
                    eventKey = null
                )
            }

            val status = s.drvStatus
            val hasFuel = s.route?.hasFuelStop == true
            val spbuAfterDepo = hasFuel && (s.route?.spbuAfterDepo == true)
            // Water tanker / rute PABRIK-ke-PABRIK: scan point = titik muat.
            val scanPointIsOrigin = s.meta?.scanPointIsOrigin == true
            // Rute tanpa tujuan formal: driver muat dan kembali tanpa unloading event.
            val hasDest = s.dest != null

            val last = s.events?.maxByOrNull { it.id }?.event
                ?: when (status) {
                    "accepted"    -> "scan_open"
                    "in_progress" -> "loaded"
                    else          -> null
                }
            return when (status) {
                "accepted" -> when (last) {
                    "scan_open" -> if (scanPointIsOrigin) {
                        // Driver sudah di titik muat saat scan_open → langsung ke loaded.
                        Step("Keluar Titik Muat (Selesai Muat)", StepKind.SLIDE_ORIGIN, "loaded", needsProof = true)
                    } else {
                        Step("Masuk Pabrik", StepKind.SLIDE_ORIGIN, "arrived_pabrik")
                    }
                    "arrived_pabrik" -> Step("Keluar Pabrik (Selesai Muat)", StepKind.SLIDE_ORIGIN, "loaded", needsProof = true)
                    else             -> null
                }
                "in_progress" -> when (last) {
                    // Backend sekarang men-set status 'in_progress' begitu
                    // arrived_pabrik dikonfirmasi (bukan menunggu 'loaded' lagi)
                    // — lihat SpkEventService::execute(). Case ini dijaga sama
                    // seperti di cabang "accepted" di atas. (Fixed: Memastikan step Selesai Muat muncul)
                    "arrived_pabrik" -> Step("Keluar Pabrik (Selesai Muat)", StepKind.SLIDE_ORIGIN, "loaded", needsProof = true)
                    "loaded" -> when {
                        // Branch B: SPBU sebelum DEPO.
                        hasFuel && !spbuAfterDepo ->
                            Step("Sampai di SPBU", StepKind.SLIDE_SPBU, "arrived_spbu")
                        // Ada titik tujuan → konfirmasi tiba di tujuan.
                        hasDest ->
                            Step("Masuk Depo", StepKind.SLIDE_DEST, "arrived_depo")
                        // Rute tanpa tujuan (water tanker kembali ke titik asal).
                        else ->
                            Step("Scan SPK di Titik Akhir (Selesai)", StepKind.SCAN_CLOSE, null)
                    }

                    "arrived_spbu" -> {
                        val latestBbm = s.bbmLogs?.maxByOrNull { it.id }
                        when {
                            latestBbm == null ->
                                Step("Isi Form Pengisian BBM", StepKind.FILL_BBM, null)
                            latestBbm.drvApprovalStatus == "rejected" ->
                                Step(
                                    "BBM Ditolak — Isi Ulang Form",
                                    StepKind.FILL_BBM, null,
                                    note = "Alasan: ${latestBbm.drvRejectionReason ?: "tidak ada keterangan"}. " +
                                           "Isi ulang form dan tunggu approval, atau geser kiri untuk tetap keluar SPBU."
                                )
                            latestBbm.drvApprovalStatus == "approved" ->
                                Step("Keluar SPBU", StepKind.SLIDE_SPBU, "left_spbu", note = "BBM disetujui ✓")
                            else ->
                                Step(
                                    "Keluar SPBU", StepKind.SLIDE_SPBU, "left_spbu",
                                    note = "BBM menunggu persetujuan dispatcher. Anda masih bisa keluar SPBU."
                                )
                        }
                    }

                    // Branch B → setelah SPBU lanjut ke tujuan.
                    // Branch C → setelah SPBU langsung scan-close (DEPO sudah sebelumnya).
                    "left_spbu" -> if (spbuAfterDepo) {
                        Step("Scan SPK di Titik Akhir (Selesai)", StepKind.SCAN_CLOSE, null)
                    } else {
                        Step("Masuk Depo", StepKind.SLIDE_DEST, "arrived_depo")
                    }

                    "arrived_depo" -> Step("Keluar Depo (Selesai Kirim)", StepKind.SLIDE_DEST, "unloaded", needsProof = true)

                    // Branch A & B → scan-close setelah unloaded.
                    // Branch C → SPBU dulu setelah unloaded.
                    "unloaded" -> if (spbuAfterDepo) {
                        Step("Sampai di SPBU", StepKind.SLIDE_SPBU, "arrived_spbu")
                    } else {
                        Step("Scan SPK di Titik Akhir (Selesai)", StepKind.SCAN_CLOSE, null)
                    }

                    else -> null
                }
                else -> null
            }
        }
    }
}
