package com.example.coatracking.ui.proof

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.example.coatracking.R
import com.example.coatracking.SessionManager
import com.example.coatracking.data.Resource
import com.example.coatracking.data.repository.SpkEventResult
import com.example.coatracking.data.repository.SpkRepository
import com.example.coatracking.util.ImageCompressor
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.material.button.MaterialButton
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/**
 * Form bukti checkpoint untuk event `loaded` (di pabrik) atau `unloaded` (di depo).
 * Field:
 *  - Foto (ambil dari kamera)
 *  - No Surat Jalan (loaded) / No Surat Tanda Terima (unloaded)
 *  - Qty Full (wajib), Qty Empty (opsional — relevan untuk shuttle)
 *  - Tanda tangan (untuk unloaded — di sini disederhanakan: capture ulang dgn kamera/ttd canvas TBD)
 *  - Catatan
 *
 * Catatan: signature pad canvas belum diimplementasi — bisa pakai library
 * `com.github.gcacace:signature-pad`. Untuk sekarang signature dikirim sebagai
 * foto kedua (opsional).
 */
class ProofUploadActivity : AppCompatActivity() {

    private lateinit var session: SessionManager
    private lateinit var repo: SpkRepository

    private lateinit var rootView: View
    private lateinit var progress: ProgressBar
    private lateinit var txtTitle: TextView
    private lateinit var imgPreview: ImageView
    private lateinit var btnTakePhoto: MaterialButton
    private lateinit var inputDocNo: TextInputEditText
    private lateinit var inputQtyFull: TextInputEditText
    private lateinit var inputQtyEmpty: TextInputEditText
    private lateinit var inputNotes: TextInputEditText
    private lateinit var btnSubmit: MaterialButton

    private var spkCode: String = ""
    private var eventType: String = ""

    private var photoFile: File? = null
    private var photoUri: Uri? = null

    private val cameraLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
            if (saved && photoUri != null) {
                imgPreview.setImageURI(photoUri)
                imgPreview.isVisible = true
            } else {
                photoFile = null
                photoUri = null
            }
        }

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) launchCamera() else Snackbar.make(
                rootView, R.string.proof_need_camera, Snackbar.LENGTH_LONG
            ).show()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_proof_upload)

        session = SessionManager(this)
        repo = SpkRepository(session)

        spkCode = intent.getStringExtra(EXTRA_SPK_CODE).orEmpty()
        eventType = intent.getStringExtra(EXTRA_EVENT).orEmpty()

        if (spkCode.isBlank() || eventType.isBlank()) {
            finish()
            return
        }

        rootView = findViewById(R.id.proofRoot)
        progress = findViewById(R.id.proofProgress)
        txtTitle = findViewById(R.id.txtProofTitle)
        imgPreview = findViewById(R.id.imgProofPreview)
        btnTakePhoto = findViewById(R.id.btnTakePhoto)
        inputDocNo = findViewById(R.id.inputDocNo)
        inputQtyFull = findViewById(R.id.inputQtyFull)
        inputQtyEmpty = findViewById(R.id.inputQtyEmpty)
        inputNotes = findViewById(R.id.inputNotes)
        btnSubmit = findViewById(R.id.btnSubmitProof)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        val isLoaded = eventType == "loaded"
        txtTitle.setText(if (isLoaded) R.string.proof_loaded_title else R.string.proof_unloaded_title)
        inputDocNo.hint = getString(
            if (isLoaded) R.string.proof_doc_surat_jalan else R.string.proof_doc_tanda_terima
        )

        btnTakePhoto.setOnClickListener { onTakePhoto() }
        btnSubmit.setOnClickListener { submit() }

        // Scan barcode/QR dokumen (mis. surat jalan) pakai kamera belakang
        // via Google Code Scanner. Hasil dimasukkan ke field nomor dokumen.
        findViewById<TextInputLayout>(R.id.tilDocNo).setEndIconOnClickListener {
            startDocBarcodeScanner()
        }

        // Modul UI scanner (Google Play Services) di-download on-demand, dan
        // app ini disebar lewat sideload APK (bukan Play Store) jadi tidak
        // ke-trigger auto-download saat install — panggil di sini supaya
        // modulnya sempat siap sebelum driver tap ikon scan di field ini.
        prefetchDocScannerModule()
    }

    private var docScanRetryCount = 0

    private fun prefetchDocScannerModule() {
        runCatching {
            val scanner = GmsBarcodeScanning.getClient(this)
            ModuleInstall.getClient(this)
                .installModules(ModuleInstallRequest.newBuilder().addApi(scanner).build())
        }
    }

    private fun startDocBarcodeScanner() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_QR_CODE,
                Barcode.FORMAT_CODE_128,
                Barcode.FORMAT_CODE_39,
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_EAN_8,
            )
            .enableAutoZoom()
            .build()
        GmsBarcodeScanning.getClient(this, options).startScan()
            .addOnSuccessListener { barcode ->
                docScanRetryCount = 0
                val raw = barcode.rawValue?.trim().orEmpty()
                if (raw.isNotBlank()) {
                    inputDocNo.setText(raw)
                    inputDocNo.setSelection(raw.length)
                }
            }
            .addOnCanceledListener { docScanRetryCount = 0 }
            .addOnFailureListener { e -> handleDocScanFailure(e) }
    }

    private fun handleDocScanFailure(e: Exception) {
        val msg = e.message.orEmpty()
        val moduleNotReady = msg.contains("module", ignoreCase = true) &&
            (msg.contains("download", ignoreCase = true) || msg.contains("waiting", ignoreCase = true))

        if (moduleNotReady && docScanRetryCount < 3) {
            docScanRetryCount++
            Snackbar.make(rootView, R.string.scan_module_preparing, Snackbar.LENGTH_SHORT).show()
            prefetchDocScannerModule()
            rootView.postDelayed({ startDocBarcodeScanner() }, 2500L * docScanRetryCount)
            return
        }

        docScanRetryCount = 0
        val text = if (moduleNotReady) {
            getString(R.string.scan_module_not_ready)
        } else {
            "Scanner gagal: ${msg.ifBlank { "tidak diketahui" }}"
        }
        Snackbar.make(rootView, text, Snackbar.LENGTH_LONG).show()
    }

    private fun onTakePhoto() {
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) launchCamera() else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    private fun launchCamera() {
        val file = File(cacheDir, "proof_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            this,
            "${packageName}.fileprovider",
            file
        )
        photoFile = file
        photoUri = uri
        cameraLauncher.launch(uri)
    }

    private fun submit() {
        val docNo = inputDocNo.text?.toString()?.trim().orEmpty()
        val qtyFullStr = inputQtyFull.text?.toString()?.trim().orEmpty()
        val qtyEmptyStr = inputQtyEmpty.text?.toString()?.trim().orEmpty()
        val notes = inputNotes.text?.toString()?.trim().orEmpty().ifEmpty { null }

        if (docNo.isBlank()) {
            inputDocNo.error = getString(R.string.proof_doc_required)
            return
        }
        if (photoFile == null || photoFile?.exists() != true) {
            Snackbar.make(rootView, R.string.proof_photo_required, Snackbar.LENGTH_LONG).show()
            return
        }
        val qtyFull = qtyFullStr.toDoubleOrNull()
        if (qtyFull == null || qtyFull < 0.0) {
            inputQtyFull.error = getString(R.string.proof_qty_required)
            return
        }
        val qtyEmpty = qtyEmptyStr.toDoubleOrNull()

        val isLoaded = eventType == "loaded"
        val suratJalan = if (isLoaded) docNo else null
        val tandaTerima = if (!isLoaded) docNo else null
        val photo = photoFile ?: return

        progress.isVisible = true
        btnSubmit.isEnabled = false
        lifecycleScope.launch {
            val loc = fetchCurrentLocation()
            if (loc == null) {
                progress.isVisible = false
                btnSubmit.isEnabled = true
                Snackbar.make(rootView, R.string.scan_failed_get_location, Snackbar.LENGTH_LONG).show()
                return@launch
            }
            if (loc.isFromMockProvider) {
                progress.isVisible = false
                btnSubmit.isEnabled = true
                Snackbar.make(rootView, "Terdeteksi Fake GPS. Harap matikan aplikasi Mock Location.", Snackbar.LENGTH_LONG).show()
                return@launch
            }
            // 1) POST event dengan dokumen + qty
            val evtResult = repo.confirmEvent(
                code = spkCode,
                event = eventType,
                latitude = loc.latitude,
                longitude = loc.longitude,
                note = notes,
                suratJalanNo = suratJalan,
                tandaTerimaNo = tandaTerima,
                qtyFull = qtyFull,
                qtyEmpty = qtyEmpty,
            )
            if (evtResult is SpkEventResult.OutOfRange) {
                progress.isVisible = false
                btnSubmit.isEnabled = true
                Snackbar.make(rootView, evtResult.message, Snackbar.LENGTH_LONG).show()
                return@launch
            }
            val spk = (evtResult as SpkEventResult.Success).spk
            val newEventId = spk.events?.maxByOrNull { it.id }?.id
            if (newEventId == null) {
                progress.isVisible = false
                btnSubmit.isEnabled = true
                Snackbar.make(rootView, "Event tidak ditemukan untuk upload bukti.", Snackbar.LENGTH_LONG).show()
                return@launch
            }
            // 2) Kompres foto agar ringan (≤ 500KB) sebelum upload
            val compressed = withContext(Dispatchers.IO) {
                runCatching { ImageCompressor.compressInPlace(photo) }.getOrDefault(photo)
            }
            // 3) Upload foto bukti ke event tersebut
            val proofResult = repo.uploadProof(spkCode, newEventId, compressed, "photo")
            progress.isVisible = false
            btnSubmit.isEnabled = true
            when (proofResult) {
                is Resource.Success -> {
                    setResult(RESULT_OK)
                    finish()
                }
                is Resource.Error -> Snackbar.make(rootView, proofResult.message, Snackbar.LENGTH_LONG).show()
            }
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
        const val EXTRA_SPK_CODE = "spk_code"
        const val EXTRA_EVENT = "event"
    }
}
