package com.example.coatracking

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar

class MainActivity : AppCompatActivity() {

    private lateinit var session: SessionManager
    private var trackingActive = false

    private lateinit var txtStatusValue: TextView
    private lateinit var statusDot: View
    private lateinit var btnTracking: MaterialButton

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

        bindHeader()
        bindStatusCard()
        bindStats()
        bindQuickActions()
        bindActiveDelivery()
    }

    private fun bindHeader() {
        findViewById<TextView>(R.id.txtGreeting).text =
            getString(R.string.main_greeting, session.getUsername())
        findViewById<TextView>(R.id.txtBranchInfo).text =
            getString(R.string.main_branch_info, session.getCompany(), session.getBranch())
        findViewById<ImageView>(R.id.btnLogoutTop).setOnClickListener { confirmLogout() }
    }

    private fun bindStatusCard() {
        txtStatusValue = findViewById(R.id.txtStatusValue)
        statusDot = findViewById(R.id.statusDot)
        btnTracking = findViewById(R.id.btnTracking)

        btnTracking.setOnClickListener { toggleTracking() }
        findViewById<View>(R.id.btnEditTruck).setOnClickListener {
            Snackbar.make(btnTracking, getString(R.string.feature_coming_soon), Snackbar.LENGTH_SHORT).show()
        }
        updateTrackingUi()
    }

    private fun toggleTracking() {
        trackingActive = !trackingActive
        updateTrackingUi()
        val msg = if (trackingActive) R.string.tracking_started else R.string.tracking_stopped
        Snackbar.make(btnTracking, getString(msg), Snackbar.LENGTH_SHORT).show()
        // TODO: kirim lokasi ke API saat trackingActive == true (FusedLocationProvider + WorkManager)
    }

    private fun updateTrackingUi() {
        if (trackingActive) {
            txtStatusValue.setText(R.string.main_status_active)
            btnTracking.setText(R.string.main_stop_tracking)
        } else {
            txtStatusValue.setText(R.string.main_status_idle)
            btnTracking.setText(R.string.main_start_tracking)
        }
    }

    private fun bindStats() {
        fillStat(R.id.statPending, R.drawable.ic_package, "3", getString(R.string.main_stat_pending))
        fillStat(R.id.statDone, R.drawable.ic_shield_check, "7", getString(R.string.main_stat_done))
        fillStat(R.id.statDistance, R.drawable.ic_truck, "82", getString(R.string.main_stat_distance))
    }

    private fun fillStat(containerId: Int, iconRes: Int, value: String, label: String) {
        val container = findViewById<View>(containerId)
        container.findViewById<ImageView>(R.id.imgStatIcon).setImageResource(iconRes)
        container.findViewById<TextView>(R.id.txtStatValue).text = value
        container.findViewById<TextView>(R.id.txtStatLabel).text = label
    }

    private fun bindQuickActions() {
        fillAction(R.id.actionDeliveries, R.drawable.ic_package, R.string.main_action_deliveries) {
            startActivity(Intent(this, com.example.coatracking.ui.delivery.DeliveryListActivity::class.java))
        }
        fillAction(R.id.actionMap, R.drawable.ic_location, R.string.main_action_map) {
            comingSoon()
        }
        fillAction(R.id.actionHistory, R.drawable.ic_history, R.string.main_action_history) {
            comingSoon()
        }
        fillAction(R.id.actionProfile, R.drawable.ic_person, R.string.main_action_profile) {
            comingSoon()
        }
    }

    private fun fillAction(containerId: Int, iconRes: Int, labelRes: Int, onClick: () -> Unit) {
        val container = findViewById<View>(containerId)
        container.findViewById<ImageView>(R.id.imgActionIcon).setImageResource(iconRes)
        container.findViewById<TextView>(R.id.txtActionLabel).setText(labelRes)
        container.setOnClickListener { onClick() }
    }

    private fun bindActiveDelivery() {
        findViewById<MaterialButton>(R.id.btnDeliveryDetail).setOnClickListener { comingSoon() }
    }

    private fun comingSoon() {
        Snackbar.make(
            findViewById(R.id.main),
            getString(R.string.feature_coming_soon),
            Snackbar.LENGTH_SHORT
        ).show()
    }

    private fun confirmLogout() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.main_logout_confirm)
            .setMessage(R.string.main_logout_message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.main_logout) { _, _ ->
                session.clearSession()
                goToLogin()
            }
            .show()
    }

    private fun goToLogin() {
        startActivity(Intent(this, LoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        })
        finish()
    }
}