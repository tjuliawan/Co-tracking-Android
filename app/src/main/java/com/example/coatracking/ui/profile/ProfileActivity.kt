package com.example.coatracking.ui.profile

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.example.coatracking.LoginActivity
import com.example.coatracking.R
import com.example.coatracking.SessionManager
import com.example.coatracking.data.Resource
import com.example.coatracking.data.remote.dto.UserDto
import com.example.coatracking.data.repository.AuthRepository
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

/**
 * Profil driver. Data utama diambil dari endpoint `auth/me`, dengan fallback
 * ke session lokal kalau request gagal (misal offline).
 */
class ProfileActivity : AppCompatActivity() {

    private lateinit var session: SessionManager
    private lateinit var auth: AuthRepository

    private lateinit var progress: ProgressBar
    private lateinit var txtFullName: TextView
    private lateinit var txtRoleBadge: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_profile)

        session = SessionManager(this)
        auth = AuthRepository(session)

        progress = findViewById(R.id.profileProgress)
        txtFullName = findViewById(R.id.txtFullName)
        txtRoleBadge = findViewById(R.id.txtRoleBadge)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<MaterialButton>(R.id.btnLogout).setOnClickListener { confirmLogout() }

        val txtAppVersion = findViewById<TextView>(R.id.txtAppVersion)
        txtAppVersion.text = "Versi ${com.example.coatracking.BuildConfig.VERSION_NAME}"

        renderFromSession()
        loadProfile()
    }

    private fun renderFromSession() {
        txtFullName.text = session.getUsername().ifBlank { "-" }
        txtRoleBadge.text = "DRIVER"
        bindRow(R.id.rowUsername, R.string.profile_username, session.getUsername())
        bindRow(R.id.rowEmail, R.string.profile_email, "-")
        bindRow(R.id.rowPhone, R.string.profile_phone, "-")
        bindRow(R.id.rowStatus, R.string.profile_status, "-")
        bindRow(R.id.rowCompany, R.string.profile_company, "HANDAL GUNA SARANA")
        bindRow(R.id.rowSim, R.string.profile_sim, "-")
        bindRow(R.id.rowSimExpired, R.string.profile_sim_expired, "-")
        bindRekeningRow(session.getNomorRekening())
    }

    private fun loadProfile() {
        progress.isVisible = true
        lifecycleScope.launch {
            when (val r = auth.me()) {
                is Resource.Success -> render(r.data)
                is Resource.Error -> Snackbar.make(
                    findViewById(R.id.profileRoot), r.message, Snackbar.LENGTH_LONG
                ).show()
            }
            progress.isVisible = false
        }
    }

    private fun render(user: UserDto) {
        txtFullName.text = user.usrLoginname
        txtRoleBadge.text = user.usrRolecode.uppercase()
        val statusLabel = if (user.recStatus == 1) "AKTIF" else "NONAKTIF"
        bindRow(R.id.rowUsername, R.string.profile_username, user.usrLoginname)
        bindRow(R.id.rowEmail, R.string.profile_email, user.usrLoginemail ?: "-")
        bindRow(R.id.rowPhone, R.string.profile_phone, user.drvPhoneDrt ?: "-")
        bindRow(R.id.rowStatus, R.string.profile_status, statusLabel)
        bindRow(R.id.rowCompany, R.string.profile_company, "HANDAL GUNA SARANA")
        bindRow(R.id.rowSim, R.string.profile_sim, user.drvLicense ?: "-")
        bindRow(R.id.rowSimExpired, R.string.profile_sim_expired, user.drvLicenseExpire ?: "-")

        // Sinkronkan ke SessionManager supaya ScanSpkActivity bisa pre-fill
        // nomor rekening tanpa perlu request auth/me lagi.
        val rekening = user.usrNomorRekening.orEmpty()
        session.saveNomorRekening(rekening)
        bindRekeningRow(rekening)
    }

    private fun bindRow(containerId: Int, labelRes: Int, value: String) {
        val row = findViewById<View>(containerId)
        row.findViewById<TextView>(R.id.txtRowLabel).setText(labelRes)
        row.findViewById<TextView>(R.id.txtRowValue).text = value.ifBlank { "-" }
    }

    /**
     * Read-only — nomor rekening bersumber dari RCM.ms_driver.drv_no_rek
     * (disinkronkan server saat auth/me, lihat AuthController::presentUser()),
     * bukan diedit driver dari app supaya tidak ada data ganda yang bisa
     * berbeda dari catatan resmi RCM.
     */
    private fun bindRekeningRow(value: String) {
        val row = findViewById<View>(R.id.rowRekening)
        row.findViewById<TextView>(R.id.txtRowLabel).setText(R.string.profile_rekening)
        row.findViewById<TextView>(R.id.txtRowValue).text = value.ifBlank { "-" }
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
                    startActivity(Intent(this@ProfileActivity, LoginActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    })
                    finish()
                }
            }
            .show()
    }
}
