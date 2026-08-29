package com.example.coatracking.ui.delivery

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.example.coatracking.R
import com.example.coatracking.SessionManager
import com.example.coatracking.data.Resource
import com.example.coatracking.data.repository.SpkRepository
import com.example.coatracking.ui.scan.ScanSpkActivity
import com.example.coatracking.service.TrackingService
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import androidx.core.content.ContextCompat
import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import android.net.Uri
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Daftar SPK milik driver (drv_tr_spk). Filter:
 *  - [FILTER_ACTIVE]  → status ∈ {accepted, in_progress}
 *                      (SPK sudah di-scan-open di pool, masih jalan).
 *  - [FILTER_HISTORY] → status ∈ {closed, expired, cancelled}.
 *  - [FILTER_ALL]     → semua.
 *
 * Catatan: status 'issued' SENGAJA disembunyikan — backend juga
 * memfilter index() dengan `drv_status != 'issued'` default, jadi
 * SPK baru tampil setelah driver klaim via scan-open.
 */
class DeliveryListActivity : AppCompatActivity() {

    private lateinit var session: SessionManager
    private lateinit var repo: SpkRepository
    private lateinit var adapter: SpkAdapter

    private lateinit var rootView: View
    private lateinit var recycler: RecyclerView
    private lateinit var refresh: SwipeRefreshLayout
    private lateinit var progress: ProgressBar
    private lateinit var txtEmpty: TextView
    private lateinit var txtTitle: TextView

    private val filter: String
        get() = intent.getStringExtra(EXTRA_FILTER) ?: FILTER_ACTIVE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_delivery_list)

        session = SessionManager(this)
        repo = SpkRepository(session)

        rootView = findViewById(R.id.deliveryListRoot)
        recycler = findViewById(R.id.recyclerWorkOrders)
        refresh = findViewById(R.id.swipeRefresh)
        progress = findViewById(R.id.listProgress)
        txtEmpty = findViewById(R.id.txtListEmpty)
        txtTitle = findViewById(R.id.txtListTitle)

        txtTitle.text = when (filter) {
            FILTER_HISTORY -> "Riwayat SPK"
            FILTER_ACTIVE -> "SPK Aktif"
            else -> "Semua SPK"
        }

        adapter = SpkAdapter { spk ->
            startActivity(
                Intent(this, DeliveryDetailActivity::class.java)
                    .putExtra(DeliveryDetailActivity.EXTRA_SPK_CODE, spk.drvSpkCode)
            )
        }
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnScanOpen)?.setOnClickListener {
            startActivity(Intent(this, ScanSpkActivity::class.java))
        }

        refresh.setOnRefreshListener { load() }
    }

    override fun onResume() {
        super.onResume()
        load()
        checkBatteryOptimization()
    }

    private fun checkBatteryOptimization() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (pm.isIgnoringBatteryOptimizations(packageName)) return
        val prefs = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val lastPromptMs = prefs.getLong("battery_opt_prompt_ms", 0L)
        if (System.currentTimeMillis() - lastPromptMs < 7 * 24 * 60 * 60 * 1_000L) return
        prefs.edit().putLong("battery_opt_prompt_ms", System.currentTimeMillis()).apply()
        MaterialAlertDialogBuilder(this)
            .setTitle("Peringatan Baterai")
            .setMessage("Aplikasi ini membutuhkan akses lokasi di latar belakang. Harap matikan pengoptimalan baterai untuk memastikan pelacakan SPK tidak terputus saat layar mati.")
            .setPositiveButton("Buka Pengaturan") { _, _ ->
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            }
            .setNegativeButton("Nanti", null)
            .show()
    }

    private fun load() {
        progress.isVisible = !refresh.isRefreshing
        lifecycleScope.launch {
            val result = repo.list()
            progress.isVisible = false
            refresh.isRefreshing = false
            when (result) {
                is Resource.Success -> {
                    val items = when (filter) {
                        FILTER_HISTORY -> result.data.filter { it.drvStatus in HISTORY_STATUSES }
                        FILTER_ACTIVE -> result.data.filter { it.drvStatus in ACTIVE_STATUSES }
                        else -> result.data
                    }
                    adapter.submitList(items)
                    txtEmpty.isVisible = items.isEmpty()
                    syncTrackingService(items)
                }
                is Resource.Error -> {
                    // Tampilkan pesan error inline (txtEmpty) + tombol retry
                    // via Snackbar action. Tanpa ini, daftar tampak "kosong"
                    // padahal sebenarnya request gagal.
                    txtEmpty.text = "Gagal memuat: ${result.message}\nTarik ke bawah untuk muat ulang."
                    txtEmpty.isVisible = adapter.itemCount == 0
                    Snackbar.make(rootView, result.message, Snackbar.LENGTH_LONG)
                        .setAction("Coba lagi") { load() }
                        .show()
                }
            }
        }
    }

    private fun syncTrackingService(items: List<com.example.coatracking.data.remote.dto.SpkDto>) {
        val activeSpk = items.firstOrNull { it.drvStatus in ACTIVE_STATUSES }
        val intent = Intent(this, TrackingService::class.java)
        if (activeSpk != null) {
            // Jangan startForegroundService() tanpa izin lokasi granted — TrackingService
            // mensyaratkan FGS tipe "location" (API 34+ melempar SecurityException fatal
            // tanpa izin ini, lihat TrackingService.kt).
            if (!hasFineLocationPermission()) return
            intent.action = TrackingService.ACTION_START
            intent.putExtra(TrackingService.EXTRA_SPK_CODE, activeSpk.drvSpkCode)
            intent.putExtra(TrackingService.EXTRA_WORK_ORDER_ID, activeSpk.id.toInt())
            ContextCompat.startForegroundService(this, intent)
        } else {
            // ACTION_STOP TIDAK boleh lewat startForegroundService() — itu mewajibkan
            // service memanggil startForeground() sebelum stopSelf(), padahal di sini
            // kita justru mau menghentikannya. Pakai startService() biasa.
            intent.action = TrackingService.ACTION_STOP
            startService(intent)
        }
    }

    private fun hasFineLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    companion object {
        const val EXTRA_FILTER = "extra_filter"
        const val FILTER_ALL = "all"
        const val FILTER_ACTIVE = "active"
        const val FILTER_HISTORY = "history"

        // SPK aktif = sudah di-scan-open (accepted) atau sedang trip (in_progress).
        // SPK 'issued' sengaja disembunyikan (driver harus scan QR fisik dulu).
        // Status backend (lihat Spk::STATUS_*): issued, accepted, in_progress,
        // closed, expired, cancelled.
        private val ACTIVE_STATUSES = setOf(
            "accepted", "in_progress"
        )

        private val HISTORY_STATUSES = setOf(
            "closed", "expired", "cancelled"
        )
    }
}
