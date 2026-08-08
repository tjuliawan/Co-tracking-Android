package com.example.coatracking

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.example.coatracking.data.Resource
import com.example.coatracking.data.remote.dto.DriverInOutStatusDto
import com.example.coatracking.data.remote.dto.SpkDto
import com.example.coatracking.data.repository.AuthRepository
import com.example.coatracking.data.repository.DriverInOutRepository
import com.example.coatracking.data.repository.SpkRepository
import com.example.coatracking.ui.delivery.DeliveryDetailActivity
import com.example.coatracking.ui.delivery.DeliveryListActivity
import com.example.coatracking.ui.profile.ProfileActivity
import com.example.coatracking.ui.scan.ScanSpkActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/**
 * Dashboard driver. Flow utama:
 *   1) Driver login -> sampai sini.
 *   2) Lihat statistik SPK (tersedia / aktif / selesai).
 *   3) Pengingat check-in: kalau tidak ada SPK aktif & belum check-in, modal
 *      muncul menawarkan "Check-in Sekarang" atau "Nanti Saja" (lihat
 *      applyGate()) — TIDAK mengunci tombol "Scan SPK" sama sekali.
 *   4) Tekan "Scan SPK" (atau quick action) -> ScanSpkActivity.
 *   5) Setelah scan-open, otomatis dibawa ke DeliveryDetailActivity.
 *   6) SPK aktif (status accepted/in_progress) selalu muncul sebagai card di
 *      bawah dashboard untuk akses cepat.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var session: SessionManager
    private lateinit var spkRepo: SpkRepository
    private lateinit var auth: AuthRepository
    private lateinit var inoutRepo: DriverInOutRepository

    private lateinit var swipe: SwipeRefreshLayout
    private lateinit var cardActive: MaterialCardView
    private lateinit var cardNoActive: MaterialCardView
    private lateinit var txtCode: TextView
    private lateinit var txtStatus: TextView
    private lateinit var txtDestination: TextView
    private lateinit var btnDetail: MaterialButton

    private var checkinDialog: AlertDialog? = null

    private var activeSpk: SpkDto? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        session = SessionManager(this)
        if (!session.isLoggedIn()) {
            goToLogin()
            return
        }

        setContentView(R.layout.activity_main)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, 0)
            insets
        }

        spkRepo = SpkRepository(session)
        auth = AuthRepository(session)
        inoutRepo = DriverInOutRepository(session)

        bindHeader()
        bindScanCta()
        bindStats(pending = 0, active = 0, done = 0)
        bindQuickActions()
        bindActiveCard()

        swipe = findViewById(R.id.swipeMain)
        swipe.setOnRefreshListener { refreshAll(showSpinner = false) }
    }

    override fun onResume() {
        super.onResume()
        if (session.isLoggedIn()) {
            refreshAll(showSpinner = true)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        dismissCheckinDialog()
    }

    // --------------- bindings ---------------

    private fun bindHeader() {
        findViewById<TextView>(R.id.txtGreeting).text =
            getString(R.string.main_greeting, session.getUsername())
        findViewById<TextView>(R.id.txtBranchInfo).text =
            getString(R.string.main_branch_info, session.getCompany(), session.getBranch())
        findViewById<ImageView>(R.id.btnLogoutTop).setOnClickListener { confirmLogout() }
    }

    private fun bindScanCta() {
        findViewById<View>(R.id.cardScan).setOnClickListener { openScan() }
        findViewById<MaterialButton>(R.id.btnScanOpen).setOnClickListener { openScan() }
    }

    private fun bindStats(pending: Int, active: Int, done: Int) {
        fillStat(R.id.statPending, R.drawable.ic_package, pending.toString(), getString(R.string.main_stat_pending))
        fillStat(R.id.statActive, R.drawable.ic_truck, active.toString(), getString(R.string.main_stat_active))
        fillStat(R.id.statDone, R.drawable.ic_shield_check, done.toString(), getString(R.string.main_stat_done))
    }

    private fun fillStat(containerId: Int, iconRes: Int, value: String, label: String) {
        val container = findViewById<View>(containerId)
        container.findViewById<ImageView>(R.id.imgStatIcon).setImageResource(iconRes)
        container.findViewById<TextView>(R.id.txtStatValue).text = value
        container.findViewById<TextView>(R.id.txtStatLabel).text = label
    }

    private fun bindQuickActions() {
        fillAction(R.id.actionScan, R.drawable.ic_location, R.string.main_action_scan) { openScan() }
        fillAction(R.id.actionCheckin, R.drawable.ic_shield_check, R.string.main_action_checkin) { openCheckin() }
        fillAction(R.id.actionDeliveries, R.drawable.ic_package, R.string.main_action_deliveries) {
            startActivity(Intent(this, DeliveryListActivity::class.java))
        }
        fillAction(R.id.actionHistory, R.drawable.ic_history, R.string.main_action_history) {
            startActivity(
                Intent(this, DeliveryListActivity::class.java)
                    .putExtra(DeliveryListActivity.EXTRA_FILTER, DeliveryListActivity.FILTER_HISTORY)
            )
        }
        fillAction(R.id.actionProfile, R.drawable.ic_person, R.string.main_action_profile) {
            startActivity(Intent(this, ProfileActivity::class.java))
        }
    }

    private fun fillAction(containerId: Int, iconRes: Int, labelRes: Int, onClick: () -> Unit) {
        val container = findViewById<View>(containerId)
        container.findViewById<ImageView>(R.id.imgActionIcon).setImageResource(iconRes)
        container.findViewById<TextView>(R.id.txtActionLabel).setText(labelRes)
        container.setOnClickListener { onClick() }
    }

    private fun bindActiveCard() {
        cardActive = findViewById(R.id.cardActiveDelivery)
        cardNoActive = findViewById(R.id.cardNoActive)
        txtCode = findViewById(R.id.txtDeliveryCode)
        txtStatus = findViewById(R.id.txtActiveStatus)
        txtDestination = findViewById(R.id.txtDeliveryDestination)
        btnDetail = findViewById(R.id.btnDeliveryDetail)
        btnDetail.setOnClickListener {
            activeSpk?.let { s -> openDetail(s.drvSpkCode) }
        }
        cardActive.setOnClickListener {
            activeSpk?.let { s -> openDetail(s.drvSpkCode) }
        }
    }

    // --------------- data loading ---------------

    private fun refreshAll(showSpinner: Boolean) {
        if (showSpinner) swipe.isRefreshing = true
        lifecycleScope.launch {
            val all = when (val r = spkRepo.list()) {
                is Resource.Success -> r.data
                is Resource.Error   -> emptyList()
            }
            // Status backend (lihat Spk::STATUS_* + docs/API.md):
            //   issued → accepted → in_progress → closed (alur normal)
            //   expired / cancelled (terminal di luar happy path)
            //
            // Catatan: endpoint /spk default men-filter 'issued' (driver belum
            // klaim) sehingga 'pending' di sini = 0 sampai backend menyediakan
            // count terpisah. Untuk sementara, pending dihitung dari sisi
            // server-only SPK yang sudah masuk ke driver (= 0 default).
            val pending = 0
            val active = all.filter { it.drvStatus in ACTIVE_STATUSES }
            val done = all.count { it.drvStatus in DONE_STATUSES }

            bindStats(pending = pending, active = active.size, done = done)
            // Prioritaskan SPK in_progress (sedang trip) di atas accepted
            // (baru scan_open tapi belum ada event lapangan).
            val featured = active.firstOrNull { it.drvStatus == "in_progress" }
                ?: active.firstOrNull()
            renderActive(featured)

            val gate = when (val g = inoutRepo.status()) {
                is Resource.Success -> g.data
                is Resource.Error   -> null
            }
            applyGate(gate)

            swipe.isRefreshing = false
        }
    }

    /**
     * Modal checkin — murni pengingat, TIDAK mengunci tombol "Scan SPK"
     * apa pun kondisinya (keputusan bisnis: supaya tidak ada perselisihan
     * operasional). Muncul kalau driver belum check-in dan tidak sedang
     * bawa SPK aktif (server sudah menggabungkan kedua kondisi itu jadi
     * satu flag `needsCheckin`). Kalau gagal ambil status (mis. offline),
     * modal tidak dipaksa tampil.
     */
    private fun applyGate(gate: DriverInOutStatusDto?) {
        if (gate?.needsCheckin == true) {
            showCheckinReminderDialog()
        } else {
            dismissCheckinDialog()
        }
    }

    private fun showCheckinReminderDialog() {
        if (checkinDialog?.isShowing == true) return
        checkinDialog = MaterialAlertDialogBuilder(this)
            .setTitle("Belum Register")
            .setMessage("Anda belum register hari ini. Silakan register (scan QR Pool), atau lanjutkan nanti.")
            .setCancelable(false)
            .setPositiveButton("Register Sekarang") { _, _ -> openCheckin() }
            .setNegativeButton("Nanti Saja") { _, _ -> skipCheckin() }
            .show()
    }

    private fun skipCheckin() {
        lifecycleScope.launch {
            inoutRepo.skip()
            dismissCheckinDialog()
        }
    }

    private fun dismissCheckinDialog() {
        checkinDialog?.dismiss()
        checkinDialog = null
    }

    private fun renderActive(s: SpkDto?) {
        activeSpk = s
        if (s == null) {
            cardActive.isVisible = false
            cardNoActive.isVisible = true
            return
        }
        cardActive.isVisible = true
        cardNoActive.isVisible = false
        txtCode.text = s.drvSpkCode
        txtStatus.text = s.drvStatus.uppercase()
        val pickup = s.from?.drvDestDesc ?: "-"
        val drop = s.dest?.drvDestDesc ?: "-"
        txtDestination.text = getString(R.string.wo_route_format, pickup, drop)
    }

    // --------------- navigation ---------------

    private fun openScan() {
        startActivity(
            Intent(this, ScanSpkActivity::class.java)
                .putExtra(ScanSpkActivity.EXTRA_MODE, ScanSpkActivity.MODE_OPEN)
        )
    }

    private fun openCheckin() {
        startActivity(
            Intent(this, ScanSpkActivity::class.java)
                .putExtra(ScanSpkActivity.EXTRA_MODE, ScanSpkActivity.MODE_CHECKIN)
        )
    }

    private fun openDetail(spkCode: String) {
        startActivity(
            Intent(this, DeliveryDetailActivity::class.java)
                .putExtra(DeliveryDetailActivity.EXTRA_SPK_CODE, spkCode)
        )
    }

    private fun confirmLogout() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.main_logout_confirm)
            .setMessage(R.string.main_logout_message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.main_logout) { _, _ ->
                lifecycleScope.launch {
                    auth.logout()
                    session.clearSession()
                    goToLogin()
                }
            }
            .show()
    }

    private fun goToLogin() {
        startActivity(Intent(this, LoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        })
        finish()
    }

    companion object {
        // Alur status SPK (lihat docs/04-workflow.md & docs/API.md):
        //   issued → accepted → in_progress → closed
        //   (+ expired / cancelled terminal di luar happy path)
        //
        // SPK 'issued' = belum di-scan driver, sengaja disembunyikan dari
        // dashboard active card. SPK 'accepted' = sudah scan_open (resmi
        // milik driver), wajib tampil sebagai SPK Aktif.
        private val ACTIVE_STATUSES = setOf(
            "accepted", "in_progress"
        )

        private val DONE_STATUSES = setOf(
            "closed", "expired", "cancelled"
        )
    }
}
