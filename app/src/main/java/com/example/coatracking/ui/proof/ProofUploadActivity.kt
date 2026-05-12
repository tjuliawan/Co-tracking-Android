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
import com.example.coatracking.data.repository.WorkOrderRepository
import com.example.coatracking.ui.delivery.DeliveryDetailActivity
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.material.button.MaterialButton
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.launch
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
    private lateinit var repo: WorkOrderRepository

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

    private var workOrderId: Long = 0L
    private var eventType: String = ""
    private var locationLabel: String? = null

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
        repo = WorkOrderRepository(session)

        workOrderId = intent.getLongExtra(EXTRA_WORK_ORDER_ID, 0L)
        eventType = intent.getStringExtra(EXTRA_EVENT_TYPE).orEmpty()
        locationLabel = intent.getStringExtra(EXTRA_LOCATION_LABEL)

        if (workOrderId == 0L || eventType.isBlank()) {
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

        val isLoaded = eventType == DeliveryDetailActivity.EVENT_LOADED
        txtTitle.setText(if (isLoaded) R.string.proof_loaded_title else R.string.proof_unloaded_title)
        inputDocNo.hint = getString(
            if (isLoaded) R.string.proof_doc_surat_jalan else R.string.proof_doc_tanda_terima
        )

        btnTakePhoto.setOnClickListener { onTakePhoto() }
        btnSubmit.setOnClickListener { submit() }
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
        val qtyFull = qtyFullStr.toIntOrNull()
        if (qtyFull == null || qtyFull < 0) {
            inputQtyFull.error = getString(R.string.proof_qty_required)
            return
        }
        val qtyEmpty = qtyEmptyStr.toIntOrNull()

        val isLoaded = eventType == DeliveryDetailActivity.EVENT_LOADED
        val suratJalan = if (isLoaded) docNo else null
        val tandaTerima = if (!isLoaded) docNo else null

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
            val result = repo.postEventWithProof(
                workOrderId = workOrderId,
                eventType = eventType,
                lat = loc.first,
                lng = loc.second,
                locationLabel = locationLabel,
                suratJalanNo = suratJalan,
                tandaTerimaNo = tandaTerima,
                qtyFull = qtyFull,
                qtyEmpty = qtyEmpty,
                notes = notes,
                photoFile = photoFile,
                signatureFile = null
            )
            progress.isVisible = false
            btnSubmit.isEnabled = true
            when (result) {
                is Resource.Success -> {
                    setResult(RESULT_OK)
                    finish()
                }
                is Resource.Error -> Snackbar.make(rootView, result.message, Snackbar.LENGTH_LONG).show()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchCurrentLocation(): Pair<Double, Double>? {
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return null
        val client = LocationServices.getFusedLocationProviderClient(this)
        return suspendCoroutine { cont ->
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener { loc ->
                    cont.resume(loc?.let { it.latitude to it.longitude })
                }
                .addOnFailureListener { cont.resume(null) }
        }
    }

    companion object {
        const val EXTRA_WORK_ORDER_ID = "work_order_id"
        const val EXTRA_EVENT_TYPE = "event_type"
        const val EXTRA_LOCATION_LABEL = "location_label"
    }
}
