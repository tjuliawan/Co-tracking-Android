package com.example.coatracking.ui.bbm

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.ArrayAdapter
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.example.coatracking.R
import com.example.coatracking.SessionManager
import com.example.coatracking.data.Resource
import com.example.coatracking.data.remote.dto.SpkDto
import com.example.coatracking.data.remote.dto.SpkLonglatDto
import com.example.coatracking.data.repository.SpkEventResult
import com.example.coatracking.data.repository.SpkRepository
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.material.button.MaterialButton
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.NumberFormat
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/**
 * Form pengisian BBM di SPBU.
 *
 * Dipanggil dari [com.example.coatracking.ui.delivery.DeliveryDetailActivity]
 * ketika step aktif = "Isi BBM di SPBU" (setelah event `arrived_spbu`).
 *
 * Setelah submit sukses, server akan mencatat `drv_tr_spk_bbm` dengan
 * status `pending`. Dispatcher meng-approve / reject via panel web.
 * Setelah submit, driver baru bisa lanjut konfirmasi event `left_spbu`.
 *
 * Validasi minimum di-client:
 *  - SPBU dipilih
 *  - Jenis BBM dipilih
 *  - Liter > 0
 *  - Harga per liter > 0
 * Validasi ketat (e.g. spbu_code harus salah satu fuel stop di rute SPK)
 * dilakukan server; client cukup expose pilihan dari `route.fuelStops`.
 */
class BbmFormActivity : AppCompatActivity() {

    private lateinit var session: SessionManager
    private lateinit var repo: SpkRepository

    private lateinit var inputSpbu: MaterialAutoCompleteTextView
    private lateinit var inputJenis: MaterialAutoCompleteTextView
    private lateinit var inputLiter: TextInputEditText
    private lateinit var inputHarga: TextInputEditText
    private lateinit var inputKm: TextInputEditText
    private lateinit var tilSpbu: TextInputLayout
    private lateinit var tilJenis: TextInputLayout
    private lateinit var tilLiter: TextInputLayout
    private lateinit var tilHarga: TextInputLayout
    private lateinit var txtTotal: TextView
    private lateinit var txtSubtitle: TextView
    private lateinit var btnSubmit: MaterialButton
    private lateinit var progress: ProgressBar
    private lateinit var root: View

    private var spkCode: String = ""
    private var fuelStops: List<SpkLonglatDto> = emptyList()
    private var selectedSpbuCode: String? = null
    private var selectedJenis: String? = null
    // true = drv_wajib_bbm false untuk SPK ini -> setelah submit, otomatis
    // lanjut konfirmasi event left_spbu tanpa perlu swipe manual di layar detail
    // (konsisten dengan auto-chain di DeliveryDetailActivity.autoFillBbmAndLeaveSpbu).
    private var wajibBbm: Boolean = true

    private val currency: NumberFormat =
        NumberFormat.getInstance(Locale("in", "ID"))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_bbm_form)

        session = SessionManager(this)
        repo = SpkRepository(session)

        spkCode = intent.getStringExtra(EXTRA_SPK_CODE).orEmpty()
        if (spkCode.isBlank()) { finish(); return }

        root          = findViewById(R.id.bbmRoot)
        inputSpbu     = findViewById(R.id.inputSpbu)
        inputJenis    = findViewById(R.id.inputJenis)
        inputLiter    = findViewById(R.id.inputLiter)
        inputHarga    = findViewById(R.id.inputHarga)
        inputKm       = findViewById(R.id.inputKm)
        tilSpbu       = findViewById(R.id.tilSpbu)
        tilJenis      = findViewById(R.id.tilJenis)
        tilLiter      = findViewById(R.id.tilLiter)
        tilHarga      = findViewById(R.id.tilHarga)
        txtTotal      = findViewById(R.id.txtTotalPreview)
        txtSubtitle   = findViewById(R.id.txtBbmSubtitle)
        btnSubmit     = findViewById(R.id.btnSubmitBbm)
        progress      = findViewById(R.id.bbmProgress)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        txtSubtitle.text = "SPK $spkCode · pengisian menunggu approval dispatcher"

        setupJenisDropdown()
        recalcTotal()
        attachTotalWatchers()

        btnSubmit.setOnClickListener { submit() }

        // Ambil daftar SPBU dari detail SPK (route.fuelStops).
        loadFuelStops()
    }

    private fun setupJenisDropdown() {
        val labels = JENIS_OPTIONS.map { it.second }
        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, labels)
        inputJenis.setAdapter(adapter)
        inputJenis.setOnItemClickListener { _, _, position, _ ->
            selectedJenis = JENIS_OPTIONS[position].first
            tilJenis.error = null
        }
    }

    private fun attachTotalWatchers() {
        val w = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { recalcTotal() }
        }
        inputLiter.addTextChangedListener(w)
        inputHarga.addTextChangedListener(w)
    }

    private fun recalcTotal() {
        val liter = inputLiter.text?.toString()?.replace(",", ".")?.toDoubleOrNull() ?: 0.0
        val harga = inputHarga.text?.toString()?.replace(",", ".")?.toDoubleOrNull() ?: 0.0
        val total = liter * harga
        txtTotal.text = "Total: Rp ${currency.format(total)}"
    }

    private fun loadFuelStops() {
        progress.isVisible = true
        btnSubmit.isEnabled = false
        lifecycleScope.launch {
            when (val res = repo.detail(spkCode)) {
                is Resource.Success -> bindFuelStops(res.data)
                is Resource.Error -> {
                    Snackbar.make(root, "Gagal memuat SPBU: ${res.message}", Snackbar.LENGTH_LONG)
                        .setAction("Coba lagi") { loadFuelStops() }
                        .show()
                }
            }
            progress.isVisible = false
            btnSubmit.isEnabled = true
        }
    }

    private fun bindFuelStops(s: SpkDto) {
        // G9: tampilkan status BBM existing jika ada (rejected → driver tahu alasan)
        val latestBbm = s.bbmLogs?.maxByOrNull { it.id }
        if (latestBbm != null) {
            val statusText = when (latestBbm.drvApprovalStatus) {
                "pending"  -> "BBM sebelumnya masih menunggu approval dispatcher."
                "approved" -> "BBM sebelumnya sudah disetujui."
                "rejected" -> "BBM sebelumnya DITOLAK: ${latestBbm.drvRejectionReason ?: "tanpa keterangan"}. Isi form baru di bawah."
                else       -> ""
            }
            if (statusText.isNotBlank()) {
                txtSubtitle.text = "SPK $spkCode · $statusText"
            }
        }

        fuelStops = s.route?.fuelStops.orEmpty()
        if (fuelStops.isEmpty()) {
            tilSpbu.error = "Rute SPK ini tidak memiliki SPBU. Tutup form ini."
            btnSubmit.isEnabled = false
            return
        }
        val labels = fuelStops.map { stop ->
            buildString {
                append(stop.drvCodeLonglat)
                stop.drvName?.let { append(" — "); append(it) }
            }
        }
        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, labels)
        inputSpbu.setAdapter(adapter)
        inputSpbu.setOnItemClickListener { _, _, position, _ ->
            selectedSpbuCode = fuelStops[position].drvCodeLonglat
            tilSpbu.error = null
        }
        // Auto-pilih bila cuma 1 SPBU (kasus paling umum).
        if (fuelStops.size == 1) {
            inputSpbu.setText(labels[0], false)
            selectedSpbuCode = fuelStops[0].drvCodeLonglat
        }

        wajibBbm = s.drvWajibBbm
        if (!s.drvWajibBbm) {
            inputLiter.setText("1")
            inputHarga.setText("1")
            
            val solarLabel = JENIS_OPTIONS.firstOrNull { it.first == "solar" }?.second ?: "Solar / Bio Solar"
            inputJenis.setText(solarLabel, false)
            selectedJenis = "solar"
            
            inputLiter.isEnabled = false
            inputHarga.isEnabled = false
            inputJenis.isEnabled = false
            
            txtSubtitle.text = "SPK $spkCode · BBM tidak wajib (Otomatis terisi 1, Solar)"
        }
    }

    private fun submit() {
        // Reset errors.
        tilSpbu.error = null
        tilJenis.error = null
        tilLiter.error = null
        tilHarga.error = null

        val spbu = selectedSpbuCode
        val jenis = selectedJenis
        val liter = inputLiter.text?.toString()?.replace(",", ".")?.toDoubleOrNull()
        val harga = inputHarga.text?.toString()?.replace(",", ".")?.toDoubleOrNull()
        val km = inputKm.text?.toString()?.toLongOrNull()

        var ok = true
        if (spbu.isNullOrBlank()) { tilSpbu.error = "Pilih SPBU"; ok = false }
        if (jenis.isNullOrBlank()) { tilJenis.error = "Pilih jenis BBM"; ok = false }
        when {
            liter == null || liter <= 0.0 -> { tilLiter.error = "Liter wajib > 0"; ok = false }
            liter > 1_000.0               -> { tilLiter.error = "Liter tidak wajar (maks. 1.000 liter per pengisian)"; ok = false }
        }
        when {
            harga == null || harga <= 0.0 -> { tilHarga.error = "Harga wajib > 0"; ok = false }
            harga > 50_000.0              -> { tilHarga.error = "Harga per liter tidak wajar (maks. Rp 50.000)"; ok = false }
        }
        if (!ok) return

        progress.isVisible = true
        btnSubmit.isEnabled = false
        lifecycleScope.launch {
            val res = repo.submitBbm(
                code = spkCode,
                spbuCode = spbu!!,
                jenisBbm = jenis!!,
                liter = liter!!,
                hargaPerLiter = harga!!,
                kmMeter = km,
            )
            when (res) {
                is Resource.Success -> {
                    if (!wajibBbm) {
                        // BBM tidak wajib — otomatis konfirmasi "Keluar SPBU" tanpa
                        // swipe manual tambahan. Backend juga tidak menegakkan
                        // geofence untuk event SPBU saat drv_wajib_bbm=false, jadi
                        // lokasi presisi tidak krusial di sini (fallback 0,0 aman).
                        val loc = fetchLocationOrFallback()
                        val eventRes = repo.confirmEvent(
                            code = spkCode,
                            event = "left_spbu",
                            latitude = loc.first,
                            longitude = loc.second,
                        )
                        progress.isVisible = false
                        when (eventRes) {
                            is SpkEventResult.Success -> {
                                Snackbar.make(root, "BBM (otomatis) tercatat & SPBU selesai.", Snackbar.LENGTH_LONG).show()
                            }
                            is SpkEventResult.OutOfRange -> {
                                // BBM sudah tersimpan; hanya event left_spbu otomatis yang
                                // gagal — tutup form, layar detail akan menampilkan swipe
                                // "Keluar SPBU" sebagai fallback manual.
                                Snackbar.make(root, "BBM tercatat, tapi gagal konfirmasi otomatis: ${eventRes.message}", Snackbar.LENGTH_LONG).show()
                            }
                        }
                        setResult(RESULT_OK)
                        finish()
                        return@launch
                    }
                    progress.isVisible = false
                    Snackbar.make(root, "Pengisian BBM terkirim. Menunggu approval dispatcher.", Snackbar.LENGTH_LONG).show()
                    setResult(RESULT_OK)
                    finish()
                }
                is Resource.Error -> {
                    progress.isVisible = false
                    btnSubmit.isEnabled = true
                    // Map field errors ke TextInputLayout bila ada.
                    res.fieldErrors?.forEach { (field, msgs) ->
                        val msg = msgs.firstOrNull() ?: return@forEach
                        when (field) {
                            "spbu_code"       -> tilSpbu.error = msg
                            "jenis_bbm"       -> tilJenis.error = msg
                            "liter"           -> tilLiter.error = msg
                            "harga_per_liter" -> tilHarga.error = msg
                        }
                    }
                    Snackbar.make(root, res.message, Snackbar.LENGTH_LONG).show()
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchLocationOrFallback(): Pair<Double, Double> {
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return 0.0 to 0.0

        val client = LocationServices.getFusedLocationProviderClient(this)
        val loc = withTimeoutOrNull(5_000L) {
            suspendCoroutine<Pair<Double, Double>?> { cont ->
                client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
                    .addOnSuccessListener { l -> cont.resume(l?.let { it.latitude to it.longitude }) }
                    .addOnFailureListener { cont.resume(null) }
            }
        }
        return loc ?: (0.0 to 0.0)
    }

    companion object {
        const val EXTRA_SPK_CODE = "spk_code"

        /** (api_value, label_ui) — sinkron dengan validasi backend. */
        private val JENIS_OPTIONS: List<Pair<String, String>> = listOf(
            "solar"     to "Solar / Bio Solar",
            "pertalite" to "Pertalite",
            "pertamax"  to "Pertamax",
            "dex"       to "Pertamina Dex",
        )
    }
}
