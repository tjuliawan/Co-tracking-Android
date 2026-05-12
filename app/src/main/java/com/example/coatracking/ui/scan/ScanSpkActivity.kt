package com.example.coatracking.ui.scan

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.EditText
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
import com.example.coatracking.data.repository.WorkOrderRepository
import com.example.coatracking.ui.delivery.DeliveryDetailActivity
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.material.button.MaterialButton
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.launch
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/**
 * Layar scan QR SPK di pool. Mendukung dua skenario:
 *  - `MODE_OPEN`  → scan-open sebelum berangkat (status `issued` → `accepted`).
 *    Backend resolve SPK dari `qr_token`/`manual_code` (POST /trips/scan-open).
 *  - `MODE_CLOSE` → scan-close sesudah kembali. Butuh `EXTRA_WORK_ORDER_ID`
 *    karena dipanggil dari `DeliveryDetailActivity` (POST /trips/{id}/events/scan-close).
 *
 * Hardware: Honeywell handheld → keyboard wedge. Activity menangkap key event
 * lalu submit otomatis saat ada Enter/Tab. Fallback manual code 6–12 digit.
 */
class ScanSpkActivity : AppCompatActivity() {

    private lateinit var session: SessionManager
    private lateinit var repo: WorkOrderRepository

    private lateinit var txtTitle: TextView
    private lateinit var txtSubtitle: TextView
    private lateinit var txtScanBuffer: TextView
    private lateinit var inputManual: TextInputEditText
    private lateinit var btnSubmit: MaterialButton
    private lateinit var progress: ProgressBar
    private lateinit var rootView: View

    private val scanBuffer = StringBuilder()
    private var mode: String = MODE_OPEN
    private var workOrderId: Long = 0L
    private var claimedTruckId: Long? = null

    private val locationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            val granted = result.values.any { it }
            if (!granted) {
                Snackbar.make(rootView, R.string.scan_need_location, Snackbar.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_scan_spk)

        session = SessionManager(this)
        repo = WorkOrderRepository(session)

        mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_OPEN
        workOrderId = intent.getLongExtra(EXTRA_WORK_ORDER_ID, 0L)
        claimedTruckId = intent.getLongExtra(EXTRA_TRUCK_ID, 0L).takeIf { it > 0L }

        if (mode == MODE_CLOSE && workOrderId == 0L) {
            Toast.makeText(this, R.string.scan_close_need_id, Toast.LENGTH_LONG).show()
            finish()
            return
        }

        rootView = findViewById(R.id.scanRoot)
        txtTitle = findViewById(R.id.txtScanTitle)
        txtSubtitle = findViewById(R.id.txtScanSubtitle)
        txtScanBuffer = findViewById(R.id.txtScanBuffer)
        inputManual = findViewById(R.id.inputManualCode)
        btnSubmit = findViewById(R.id.btnSubmitScan)
        progress = findViewById(R.id.scanProgress)

        applyMode()
        ensureLocationPermission()

        btnSubmit.setOnClickListener { onSubmitManual() }
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        findViewById<EditText>(R.id.scannerSink).requestFocus()
    }

    private fun applyMode() {
        if (mode == MODE_CLOSE) {
            txtTitle.setText(R.string.scan_close_title)
            txtSubtitle.setText(R.string.scan_close_subtitle)
            btnSubmit.setText(R.string.scan_close_action)
        } else {
            txtTitle.setText(R.string.scan_open_title)
            txtSubtitle.setText(R.string.scan_open_subtitle)
            btnSubmit.setText(R.string.scan_open_action)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_TAB -> {
                    if (scanBuffer.isNotEmpty()) {
                        val payload = scanBuffer.toString().trim()
                        scanBuffer.clear()
                        txtScanBuffer.text = getString(R.string.scan_received_prefix, payload)
                        submitScan(payload)
                        return true
                    }
                }
                else -> {
                    val ch = event.unicodeChar.toChar()
                    if (ch.code != 0 && !ch.isISOControl()) {
                        scanBuffer.append(ch)
                        txtScanBuffer.text = getString(
                            R.string.scan_buffer_prefix,
                            scanBuffer.length
                        )
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun onSubmitManual() {
        val code = inputManual.text?.toString()?.trim().orEmpty()
        if (code.length !in 6..12) {
            inputManual.error = getString(R.string.scan_manual_code_invalid)
            return
        }
        submitScan(qrToken = null, manualCode = code)
    }

    private fun submitScan(qrToken: String?, manualCode: String? = null) {
        setLoading(true)
        lifecycleScope.launch {
            val location = fetchCurrentLocation()
            if (location == null) {
                setLoading(false)
                Snackbar.make(rootView, R.string.scan_failed_get_location, Snackbar.LENGTH_LONG).show()
                return@launch
            }
            val result = if (mode == MODE_CLOSE) {
                repo.scanClose(
                    workOrderId = workOrderId,
                    qrToken = qrToken,
                    manualCode = manualCode,
                    lat = location.first,
                    lng = location.second
                )
            } else {
                repo.scanOpen(
                    qrToken = qrToken,
                    manualCode = manualCode,
                    lat = location.first,
                    lng = location.second,
                    claimedTruckId = claimedTruckId
                )
            }
            setLoading(false)
            when (result) {
                is Resource.Success -> {
                    val wo = result.data
                    Toast.makeText(
                        this@ScanSpkActivity,
                        getString(R.string.scan_success_prefix, wo.code),
                        Toast.LENGTH_SHORT
                    ).show()
                    if (mode == MODE_OPEN) {
                        startActivity(
                            Intent(this@ScanSpkActivity, DeliveryDetailActivity::class.java)
                                .putExtra(DeliveryDetailActivity.EXTRA_WORK_ORDER_ID, wo.id)
                        )
                    }
                    setResult(RESULT_OK)
                    finish()
                }
                is Resource.Error -> {
                    val msg = if (result.code == 404) {
                        getString(R.string.error_endpoint_not_ready)
                    } else result.message
                    Snackbar.make(rootView, msg, Snackbar.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        progress.isVisible = loading
        btnSubmit.isEnabled = !loading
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
        const val EXTRA_MODE = "mode"
        const val EXTRA_TRUCK_ID = "claimed_truck_id"
        const val EXTRA_WORK_ORDER_ID = "work_order_id"
        const val MODE_OPEN = "open"
        const val MODE_CLOSE = "close"
    }
}
