package com.example.coatracking.ui.scan

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.example.coatracking.R
import com.example.coatracking.SessionManager
import com.example.coatracking.data.Resource
import com.example.coatracking.data.remote.dto.SpkDto
import com.example.coatracking.data.repository.CheckinResult
import com.example.coatracking.data.repository.DriverInOutRepository
import com.example.coatracking.data.repository.SpkEventResult
import com.example.coatracking.data.repository.SpkRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import com.example.coatracking.ui.delivery.DeliveryDetailActivity
import com.example.coatracking.ui.delivery.DeliveryListActivity
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/**
 * Layar scan QR SPK menggunakan kamera (Google Code Scanner / ML Kit).
 *
 * Mendukung tiga skenario:
 *  - `MODE_OPEN`    → scan untuk membuka SPK di pool (POST /spk/scan-open).
 *  - `MODE_EVENT`   → scan-close SPK di pool (POST /spk/{code}/scan-close).
 *    Membutuhkan `EXTRA_SPK_CODE` dan `EXTRA_EVENT` = "scan_close".
 *  - `MODE_CHECKIN` → scan QR Pool untuk check-in driver (POST /inout/checkin),
 *    sebelum boleh scan-open SPK baru — lihat MainActivity.applyGate().
 *
 * Fallback: input manual kode SPK / kode 8-digit jika QR tidak terbaca.
 */
class ScanSpkActivity : AppCompatActivity() {

    private lateinit var session: SessionManager
    private lateinit var repo: SpkRepository
    private lateinit var inoutRepo: DriverInOutRepository

    private lateinit var txtTitle: TextView
    private lateinit var txtSubtitle: TextView
    private lateinit var txtScanBuffer: TextView
    private lateinit var inputManual: TextInputEditText
    private lateinit var btnSubmit: MaterialButton
    private lateinit var btnScanCamera: MaterialButton
    private lateinit var progress: ProgressBar
    private lateinit var rootView: View

    private var mode: String = MODE_OPEN
    private var expectedSpkCode: String = ""
    private var eventKey: String = ""
    private var pollingJob: Job? = null
    private var scanModuleRetryCount = 0

    private val locationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            val granted = result.values.any { it }
            if (!granted) {
                Snackbar.make(rootView, R.string.scan_need_location, Snackbar.LENGTH_LONG).show()
            }
        }

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCameraScanner() else Snackbar.make(
                rootView, R.string.scan_need_camera, Snackbar.LENGTH_LONG
            ).show()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_scan_spk)

        session = SessionManager(this)
        repo = SpkRepository(session)
        inoutRepo = DriverInOutRepository(session)

        mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_OPEN
        expectedSpkCode = intent.getStringExtra(EXTRA_SPK_CODE).orEmpty()
        eventKey = intent.getStringExtra(EXTRA_EVENT).orEmpty()

        if (mode == MODE_EVENT && (expectedSpkCode.isBlank() || eventKey.isBlank())) {
            Toast.makeText(this, "Parameter scan event tidak lengkap.", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        rootView = findViewById(R.id.scanRoot)
        txtTitle = findViewById(R.id.txtScanTitle)
        txtSubtitle = findViewById(R.id.txtScanSubtitle)
        txtScanBuffer = findViewById(R.id.txtScanBuffer)
        inputManual = findViewById(R.id.inputManualCode)
        btnSubmit = findViewById(R.id.btnSubmitScan)
        btnScanCamera = findViewById(R.id.btnScanCamera)
        progress = findViewById(R.id.scanProgress)

        applyMode()
        ensureLocationPermission()
        prefetchScannerModule()

        btnScanCamera.setOnClickListener { onTapScanCamera() }
        btnSubmit.setOnClickListener { onSubmitManual() }
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
    }

    private fun applyMode() {
        when (mode) {
            MODE_EVENT -> {
                txtTitle.text = "Scan SPK — TUTUP DI POOL"
                txtSubtitle.text = "Arahkan kamera ke QR SPK $expectedSpkCode untuk menutup di pool."
                btnSubmit.text = "Konfirmasi Tutup"
            }
            MODE_CHECKIN -> {
                txtTitle.text = "Scan QR Pool — Register"
                txtSubtitle.text = "Arahkan kamera ke QR Pool untuk register sebelum mengambil SPK."
                btnSubmit.text = "Konfirmasi Register"
            }
            else -> {
                txtTitle.setText(R.string.scan_open_title)
                txtSubtitle.setText(R.string.scan_open_subtitle)
                btnSubmit.setText(R.string.scan_open_action)
            }
        }
    }

    private fun onTapScanCamera() {
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) startCameraScanner() else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    /**
     * Modul UI scanner kamera itu punya kode-nya sendiri di Google Play
     * Services, TIDAK dibundel di APK — normalnya di-download otomatis saat
     * app di-install lewat Play Store (dipicu meta-data `barcode_ui` di
     * AndroidManifest). Tapi app ini didistribusikan lewat sideload APK
     * langsung (lihat update in-app di luar Play Store), jadi trigger
     * otomatis itu TIDAK jalan — modul baru mulai download begitu
     * `startScan()` pertama kali beneran dipanggil. Panggil di sini
     * (begitu layar scan dibuka) supaya modul sempat selesai download
     * SEBELUM user tap tombol scan.
     */
    private fun prefetchScannerModule() {
        runCatching {
            val scanner = GmsBarcodeScanning.getClient(this)
            ModuleInstall.getClient(this)
                .installModules(ModuleInstallRequest.newBuilder().addApi(scanner).build())
        }
    }

    /**
     * Buka UI scanner kamera dari Google Play Services. Hasil sukses →
     * langsung submit ke server. Kalau modulnya belum selesai download
     * (baru terjadi di percobaan-percobaan pertama setelah install), retry
     * otomatis beberapa kali dengan jeda — modulnya sudah dipicu download
     * dari prefetchScannerModule()/percobaan sebelumnya, biasanya selesai
     * dalam hitungan detik kalau koneksi lancar.
     */
    private fun startCameraScanner() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_QR_CODE,
                Barcode.FORMAT_CODE_128,
                Barcode.FORMAT_CODE_39
            )
            .enableAutoZoom()
            .build()
        val scanner = GmsBarcodeScanning.getClient(this, options)
        scanner.startScan()
            .addOnSuccessListener { barcode ->
                scanModuleRetryCount = 0
                val raw = barcode.rawValue?.trim().orEmpty()
                if (raw.isBlank()) {
                    Snackbar.make(rootView, R.string.scan_qr_empty, Snackbar.LENGTH_LONG).show()
                    return@addOnSuccessListener
                }
                txtScanBuffer.text = getString(R.string.scan_received_prefix, raw)
                submitScan(raw)
            }
            .addOnCanceledListener {
                scanModuleRetryCount = 0
                // user batalkan; tidak perlu pesan
            }
            .addOnFailureListener { e -> handleScanFailure(e) }
    }

    private fun handleScanFailure(e: Exception) {
        val msg = e.message.orEmpty()
        val moduleNotReady = msg.contains("module", ignoreCase = true) &&
            (msg.contains("download", ignoreCase = true) || msg.contains("waiting", ignoreCase = true))

        if (moduleNotReady && scanModuleRetryCount < MAX_SCAN_MODULE_RETRIES) {
            scanModuleRetryCount++
            Snackbar.make(rootView, R.string.scan_module_preparing, Snackbar.LENGTH_SHORT).show()
            prefetchScannerModule()
            rootView.postDelayed({ startCameraScanner() }, SCAN_MODULE_RETRY_DELAY_MS * scanModuleRetryCount)
            return
        }

        scanModuleRetryCount = 0
        val text = if (moduleNotReady) {
            getString(R.string.scan_module_not_ready)
        } else {
            getString(R.string.scan_camera_failed, msg.ifBlank { "unknown" })
        }
        Snackbar.make(rootView, text, Snackbar.LENGTH_LONG).show()
    }

    private fun onSubmitManual() {
        // drv_spk_code formatnya alfanumerik + dash, contoh: SPK-20260513-ABCDEF.
        val code = inputManual.text?.toString()
            ?.trim()
            ?.replace(" ", "")
            ?.uppercase()
            .orEmpty()
        if (code.length < 4) {
            inputManual.error = getString(R.string.scan_manual_code_invalid)
            return
        }
        submitScan(code)
    }

    private fun submitScan(scanned: String) {
        if (scanned.isBlank()) return
        when (mode) {
            MODE_EVENT -> submitEventScan(scanned)
            MODE_CHECKIN -> submitCheckin(scanned)
            else -> submitOpenScan(scanned)
        }
    }

    /**
     * MODE_CHECKIN: kirim kode Pool (isi QR Pool) + GPS ke `/inout/checkin`.
     * Isinya bisa token rotasi (drv_checkin_qr_token) atau kode pool mentah
     * (fallback input manual) — keduanya sengaja di-generate uppercase-only
     * di sisi web Absensi Driver, supaya `.uppercase()` di sini aman dipakai
     * untuk keduanya tanpa perlu tahu bedanya.
     */
    private fun submitCheckin(scanned: String) {
        setLoading(true)
        lifecycleScope.launch {
            val loc = fetchCurrentLocation()
            if (loc == null) {
                setLoading(false)
                Snackbar.make(rootView, R.string.scan_failed_get_location, Snackbar.LENGTH_LONG).show()
                return@launch
            }
            if (loc.isFromMockProvider) {
                setLoading(false)
                Snackbar.make(rootView, "Terdeteksi Fake GPS. Harap matikan aplikasi Mock Location.", Snackbar.LENGTH_LONG).show()
                return@launch
            }
            val result = inoutRepo.checkin(
                poolCode = scanned.uppercase(),
                latitude = loc.latitude,
                longitude = loc.longitude,
            )
            setLoading(false)
            when (result) {
                is CheckinResult.Success -> {
                    Toast.makeText(this@ScanSpkActivity, "Register berhasil.", Toast.LENGTH_SHORT).show()
                    setResult(RESULT_OK)
                    finish()
                }
                is CheckinResult.OutOfRange -> {
                    Snackbar.make(rootView, result.message, Snackbar.LENGTH_LONG).show()
                }
            }
        }
    }

    /**
     * MODE_OPEN: kirim qr_token / manual_code + GPS ke `/spk/scan-open`.
     */
    private fun submitOpenScan(scanned: String) {
        setLoading(true)
        lifecycleScope.launch {
            val loc = fetchCurrentLocation()
            if (loc == null) {
                setLoading(false)
                Snackbar.make(rootView, R.string.scan_failed_get_location, Snackbar.LENGTH_LONG).show()
                return@launch
            }
            if (loc.isFromMockProvider) {
                setLoading(false)
                Snackbar.make(rootView, "Terdeteksi Fake GPS. Harap matikan aplikasi Mock Location.", Snackbar.LENGTH_LONG).show()
                return@launch
            }
            // Heuristik routing input ke field yang tepat:
            //   - ULID qr_token = 26 char Crockford base32, tanpa dash.
            //   - manual_code  = 8 char alphanumeric tanpa dash.
            //   - drv_spk_code = format SPK-YYYYMMDD-XXXXXX (mengandung dash).
            val asQr = scanned.length == 26 && !scanned.contains('-')
            val result = if (asQr) {
                repo.scanOpen(qrToken = scanned, manualCode = null, latitude = loc.latitude, longitude = loc.longitude)
            } else {
                repo.scanOpen(qrToken = null, manualCode = scanned, latitude = loc.latitude, longitude = loc.longitude)
            }
            setLoading(false)
            when (result) {
                is SpkEventResult.Success -> showSpkPreviewDialog(result.spk)
                is SpkEventResult.OutOfRange -> {
                    Snackbar.make(rootView, result.message, Snackbar.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun showSpkPreviewDialog(spk: SpkDto) {
        val message = buildSpkPreviewMessage(spk)
        MaterialAlertDialogBuilder(this)
            .setTitle("SPK ${spk.drvSpkCode} — Aktif")
            .setMessage("SPK berhasil di-scan dan sekarang menjadi milik Anda.\n\n$message")
            .setCancelable(false)
            .setPositiveButton("Konfirmasi") { _, _ -> confirmAndGoToActiveList(spk) }
            .setNeutralButton("Buka Detail") { _, _ -> proceedAfterPreview(spk) }
            .show()
    }

    private fun buildSpkPreviewMessage(spk: SpkDto): String {
        val sb = StringBuilder()
        sb.append("Status\t: ").append(spk.drvStatus.uppercase()).append('\n')
        spk.drvDnCode?.takeIf { it.isNotBlank() }?.let {
            sb.append("DN\t\t: ").append(it).append('\n')
        }
        spk.drvSpkDate?.takeIf { it.isNotBlank() }?.let {
            sb.append("Tanggal\t: ").append(it).append('\n')
        }
        spk.drvVehicleCode?.takeIf { it.isNotBlank() }?.let {
            sb.append("Kendaraan: ").append(it).append('\n')
        }
        spk.driver?.usrLoginname?.takeIf { it.isNotBlank() }?.let {
            sb.append("Driver\t: ").append(it).append('\n')
        }
        spk.from?.let {
            sb.append("Dari\t\t: ").append((it.drvDestDesc ?: "").ifBlank { it.drvDestCode ?: "-" }).append('\n')
        }
        spk.dest?.let {
            sb.append("Tujuan\t: ").append((it.drvDestDesc ?: "").ifBlank { it.drvDestCode ?: "-" }).append('\n')
        }
        val items = spk.items.orEmpty()
        if (items.isNotEmpty()) {
            val totalPlan = items.sumOf { it.drvQtyPlan }
            sb.append("Item\t\t: ").append(items.size)
                .append(" baris (plan ").append(formatQty(totalPlan)).append(")\n")
            items.take(3).forEach { item ->
                sb.append("  • ")
                    .append(item.drvProductCode)
                if (!item.drvProductDesc.isNullOrBlank()) {
                    sb.append(" – ").append(item.drvProductDesc)
                }
                sb.append(" (").append(formatQty(item.drvQtyPlan)).append(")\n")
            }
            if (items.size > 3) {
                sb.append("  • … (+").append(items.size - 3).append(" lainnya)\n")
            }
        }
        spk.drvNote?.takeIf { it.isNotBlank() }?.let {
            sb.append("Catatan\t: ").append(it).append('\n')
        }
        return sb.toString().trimEnd()
    }

    private fun formatQty(value: Double): String {
        return if (value % 1.0 == 0.0) value.toLong().toString() else "%.2f".format(value)
    }

    private fun proceedAfterPreview(spk: SpkDto) {
        Toast.makeText(
            this@ScanSpkActivity,
            getString(R.string.scan_success_prefix, spk.drvSpkCode),
            Toast.LENGTH_SHORT
        ).show()
        startActivity(
            Intent(this@ScanSpkActivity, DeliveryDetailActivity::class.java)
                .putExtra(DeliveryDetailActivity.EXTRA_SPK_CODE, spk.drvSpkCode)
        )
        setResult(RESULT_OK)
        finish()
    }

    private fun confirmAndGoToActiveList(spk: SpkDto) {
        Toast.makeText(
            this@ScanSpkActivity,
            "SPK ${spk.drvSpkCode} ditambahkan ke SPK Aktif.",
            Toast.LENGTH_SHORT
        ).show()
        startActivity(
            Intent(this@ScanSpkActivity, DeliveryListActivity::class.java)
                .putExtra(DeliveryListActivity.EXTRA_FILTER, DeliveryListActivity.FILTER_ACTIVE)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
        setResult(RESULT_OK)
        finish()
    }

    /**
     * MODE_EVENT: scan-close SPK di pool.
     * Nomor rekening TIDAK lagi diminta manual di sini — sudah otomatis
     * terisi dari RCM.ms_driver.drv_no_rek saat SPK di-import (lihat
     * ImportSpkFromRcmService), jadi begitu QR divalidasi langsung submit.
     */
    private fun submitEventScan(scanned: String) {
        if (!scanned.equals(expectedSpkCode, ignoreCase = true)) {
            // Bisa juga scanned = qr_token (ULID) — terima asal panjang > 12.
            if (scanned.length <= 12) {
                Snackbar.make(
                    rootView,
                    "QR tidak cocok. Diharapkan $expectedSpkCode, hasil scan: $scanned",
                    Snackbar.LENGTH_LONG
                ).show()
                return
            }
        }
        performScanClose(scanned)
    }

    private fun performScanClose(scanned: String) {
        setLoading(true)
        lifecycleScope.launch {
            val loc = fetchCurrentLocation()
            if (loc == null) {
                setLoading(false)
                Snackbar.make(rootView, R.string.scan_failed_get_location, Snackbar.LENGTH_LONG).show()
                return@launch
            }
            if (loc.isFromMockProvider) {
                setLoading(false)
                Snackbar.make(rootView, "Terdeteksi Fake GPS. Harap matikan aplikasi Mock Location.", Snackbar.LENGTH_LONG).show()
                return@launch
            }
            val qrToken = if (scanned.equals(expectedSpkCode, ignoreCase = true)) "" else scanned
            val result = repo.scanClose(expectedSpkCode, qrToken, loc.latitude, loc.longitude)
            setLoading(false)
            when (result) {
                is SpkEventResult.Success -> {
                    Toast.makeText(
                        this@ScanSpkActivity,
                        getString(R.string.scan_success_prefix, expectedSpkCode),
                        Toast.LENGTH_SHORT
                    ).show()
                    setResult(RESULT_OK)
                    finish()
                }
                is SpkEventResult.OutOfRange -> {
                    if (result.isIncompleteCoTracking) {
                        showCloseRequestDialog(loc.latitude, loc.longitude, result.message)
                    } else {
                        Snackbar.make(rootView, result.message, Snackbar.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun showCloseRequestDialog(lat: Double, lng: Double, errorMsg: String) {
        val inputReason = TextInputEditText(this).apply {
            maxLines = 3
        }
        val inputLayout = TextInputLayout(this).apply {
            hint = "Contoh: Semua produk sudah terkirim tapi app CO belum update"
            addView(inputReason)
        }
        val container = android.widget.FrameLayout(this).also { fl ->
            val padPx = (resources.displayMetrics.density * 20).toInt()
            fl.setPadding(padPx, 8, padPx, 0)
            fl.addView(inputLayout)
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("CO Tracking Belum Selesai")
            .setMessage(
                "$errorMsg\n\nKarena belum menyelesaikan semua titik CO Tracking, " +
                "Anda perlu meminta persetujuan dispatcher untuk menutup SPK ini.\n\n" +
                "Jelaskan alasan singkat kenapa SPK ini tidak bisa diselesaikan normal (wajib diisi):"
            )
            .setView(container)
            .setCancelable(false)
            .setPositiveButton("Ajukan ke Dispatcher", null)
            .setNegativeButton("Batal", null)
            .create()

        // Listener manual (bukan lewat setPositiveButton) supaya dialog tidak otomatis
        // tertutup saat alasan masih kosong — validasi wajib sebelum submit.
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val reason = inputReason.text?.toString()?.trim().orEmpty()
                if (reason.isEmpty()) {
                    inputLayout.error = "Alasan wajib diisi"
                    return@setOnClickListener
                }
                inputLayout.error = null
                dialog.dismiss()
                submitCloseRequest(lat, lng, reason)
            }
        }
        dialog.show()
    }

    private fun submitCloseRequest(lat: Double, lng: Double, reason: String) {
        setLoading(true)
        lifecycleScope.launch {
            val result = repo.createCloseRequest(
                code = expectedSpkCode,
                reason = reason,
                latitude = lat,
                longitude = lng,
            )
            setLoading(false)
            when (result) {
                is Resource.Success -> {
                    Snackbar.make(
                        rootView,
                        "Permintaan dikirim. Menunggu persetujuan dispatcher…",
                        Snackbar.LENGTH_SHORT
                    ).show()
                    startCloseRequestPolling()
                }
                is Resource.Error -> {
                    Snackbar.make(
                        rootView,
                        "Gagal mengirim: ${result.message}",
                        Snackbar.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun startCloseRequestPolling() {
        pollingJob?.cancel()
        showWaitingForApprovalUi()
        pollingJob = lifecycleScope.launch {
            while (true) {
                delay(30_000L)
                if (isFinishing || isDestroyed) break
                val dto = repo.pollCloseRequestStatus(expectedSpkCode)
                when (dto?.drvStatus) {
                    "approved" -> {
                        Toast.makeText(
                            this@ScanSpkActivity,
                            "SPK $expectedSpkCode disetujui dispatcher! Trip selesai.",
                            Toast.LENGTH_LONG
                        ).show()
                        setResult(RESULT_OK)
                        finish()
                        break
                    }
                    "rejected" -> {
                        showRejectedDialog(dto.drvRejectReason)
                        break
                    }
                    else -> {
                        val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
                            .format(java.util.Date())
                        txtScanBuffer.text = "Masih menunggu… (dicek pukul $time)"
                    }
                }
            }
        }
    }

    private fun showWaitingForApprovalUi() {
        txtTitle.text = "Menunggu Persetujuan"
        txtSubtitle.text = "Permintaan close SPK $expectedSpkCode telah dikirim ke dispatcher.\nAnda akan diberi tahu saat keputusan masuk."
        txtScanBuffer.text = "Memeriksa status setiap 30 detik…"
        txtScanBuffer.isVisible = true
        inputManual.isVisible = false
        btnSubmit.isVisible = false
        btnScanCamera.isVisible = false
        progress.isVisible = true
    }

    private fun showRejectedDialog(reason: String?) {
        progress.isVisible = false
        val msg = "Dispatcher menolak permintaan close SPK ini.\n\n" +
            "Alasan: ${reason ?: "tidak ada keterangan."}\n\n" +
            "Anda harus menyelesaikan semua titik CO Tracking, atau ajukan permintaan baru."
        MaterialAlertDialogBuilder(this)
            .setTitle("Permintaan Ditolak")
            .setMessage(msg)
            .setCancelable(false)
            .setPositiveButton("Kembali ke Scan") { _, _ -> restoreScanUi() }
            .show()
    }

    private fun restoreScanUi() {
        applyMode()
        inputManual.isVisible = true
        btnSubmit.isVisible = true
        btnScanCamera.isVisible = true
        progress.isVisible = false
        txtScanBuffer.text = ""
    }

    override fun onDestroy() {
        super.onDestroy()
        pollingJob?.cancel()
    }

    private fun setLoading(loading: Boolean) {
        progress.isVisible = loading
        btnSubmit.isEnabled = !loading
        btnScanCamera.isEnabled = !loading
        inputManual.isEnabled = !loading
    }

    private fun ensureLocationPermission() {
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchCurrentLocation(): android.location.Location? {
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return null
        val client = LocationServices.getFusedLocationProviderClient(this)
        return withTimeoutOrNull(8_000L) {
            suspendCoroutine { cont ->
                client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                    .addOnSuccessListener { loc ->
                        cont.resume(loc)
                    }
                    .addOnFailureListener { cont.resume(null) }
            }
        }
    }

    companion object {
        const val EXTRA_MODE = "mode"
        const val EXTRA_SPK_CODE = "spk_code"
        const val EXTRA_EVENT = "event"
        const val MODE_OPEN = "open"
        const val MODE_EVENT = "event"
        const val MODE_CHECKIN = "checkin"
        const val EVENT_SCAN_CLOSE = "scan_close"

        private const val MAX_SCAN_MODULE_RETRIES = 3
        private const val SCAN_MODULE_RETRY_DELAY_MS = 2500L
    }
}
