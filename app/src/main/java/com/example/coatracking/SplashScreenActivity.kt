package com.example.coatracking

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.view.animation.AnimationUtils
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.example.coatracking.util.AppUpdateManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SplashScreenActivity : AppCompatActivity() {

    private val splashDurationMs = 1800L

    private val installSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { pendingUpdate?.let { showUpdateDialog(it) } }

    /** Update yang sedang ditawarkan — dipakai lagi kalau user balik dari Settings izin instal. */
    private var pendingUpdate: AppUpdateManager.UpdateInfo? = null

    /** true selagi dialog update/download/izin sedang kita kelola sendiri — cegah dialog dobel dari onResume. */
    private var handlingUpdateFlow = false

    override fun onResume() {
        super.onResume()
        // Driver membatalkan dialog instal sistem (mis. tekan back) lalu kembali
        // ke splash. Untuk update WAJIB, tawarkan lagi supaya tidak bisa lolos
        // masuk ke app dengan versi lama. Untuk update opsional, lanjut ke app.
        val update = pendingUpdate
        if (!handlingUpdateFlow && update != null) {
            if (update.forceUpdate) {
                showUpdateDialog(update)
            } else {
                navigateNext()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_splash_screen)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        findViewById<android.widget.TextView>(R.id.txtVersion).text = "Versi ${com.example.coatracking.BuildConfig.VERSION_NAME}"

        playEntranceAnimations()
        checkUpdateThenNavigate()
    }

    private fun playEntranceAnimations() {
        val logoAnim = AnimationUtils.loadAnimation(this, R.anim.splash_logo_in)
        val textAnim = AnimationUtils.loadAnimation(this, R.anim.splash_text_in)
        findViewById<View>(R.id.logoCircle).startAnimation(logoAnim)
        findViewById<View>(R.id.txtBrand).startAnimation(textAnim)
        findViewById<View>(R.id.txtTagline).startAnimation(textAnim)
    }

    /**
     * Cek in-app update (paralel dengan durasi splash, bukan menambah waktu
     * tunggu) lalu navigasi. Kalau ada update, tampilkan dialog dulu —
     * update wajib (`forceUpdate`) memblokir navigasi sampai driver
     * menyelesaikan instalasi; update opsional bisa di-skip ("Nanti").
     */
    private fun checkUpdateThenNavigate() {
        lifecycleScope.launch {
            val updateDeferred = async(Dispatchers.IO) {
                AppUpdateManager.checkForUpdate(this@SplashScreenActivity)
            }
            delay(splashDurationMs)
            val update = updateDeferred.await()
            if (update != null) {
                pendingUpdate = update
                showUpdateDialog(update)
            } else {
                navigateNext()
            }
        }
    }

    private fun showUpdateDialog(update: AppUpdateManager.UpdateInfo) {
        handlingUpdateFlow = true
        val message = buildString {
            append("Versi ${update.versionName} tersedia.")
            if (!update.releaseNotes.isNullOrBlank()) {
                append("\n\n").append(update.releaseNotes)
            }
            if (update.forceUpdate) {
                append("\n\nUpdate ini wajib dipasang sebelum melanjutkan.")
            }
        }

        val builder = MaterialAlertDialogBuilder(this)
            .setTitle("Update Tersedia")
            .setMessage(message)
            .setCancelable(false)
            .setPositiveButton("Update Sekarang") { _, _ -> startDownload(update) }

        if (!update.forceUpdate) {
            builder.setNegativeButton("Nanti") { dialog, _ ->
                dialog.dismiss()
                navigateNext()
            }
        }

        val dialog = builder.show()
        if (update.forceUpdate) {
            // Cegah tombol back menutup dialog tanpa update (setCancelable(false)
            // sudah menahan tap-di-luar, ini menahan hardware/gesture back juga).
            dialog.setOnKeyListener { _, keyCode, _ -> keyCode == KeyEvent.KEYCODE_BACK }
        }
    }

    private fun startDownload(update: AppUpdateManager.UpdateInfo) {
        val progressDialog = MaterialAlertDialogBuilder(this)
            .setTitle("Mengunduh Update")
            .setMessage("Mohon tunggu, 0%...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        lifecycleScope.launch {
            val result = AppUpdateManager.downloadAndInstall(this@SplashScreenActivity, update) { percent ->
                progressDialog.setMessage("Mengunduh pembaruan... $percent%")
            }
            progressDialog.dismiss()
            when (result) {
                is AppUpdateManager.DownloadResult.Success -> {
                    handlingUpdateFlow = false
                    // Dialog instal sistem sedang tampil di atas kita. Jangan panggil
                    // navigateNext() di sini, biarkan dialog instal sistem muncul.
                    // Kalau driver batal instal dan kembali ke splash, onResume
                    // akan dipanggil dan mengeksekusi navigateNext() atau showUpdateDialog().
                }
                is AppUpdateManager.DownloadResult.NeedsInstallPermission -> {
                    showInstallPermissionDialog(update)
                }
                is AppUpdateManager.DownloadResult.Failed -> {
                    showDownloadFailedDialog(update, result.reason)
                }
            }
        }
    }

    private fun showInstallPermissionDialog(update: AppUpdateManager.UpdateInfo) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Izin Diperlukan")
            .setMessage(
                "Untuk memasang update, izinkan CO-Tracking menginstal aplikasi dari " +
                        "sumber ini di halaman Pengaturan yang akan terbuka."
            )
            .setCancelable(false)
            .setPositiveButton("Buka Pengaturan") { _, _ ->
                installSettingsLauncher.launch(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName")
                    )
                )
            }
            .apply { if (!update.forceUpdate) setNegativeButton("Nanti") { d, _ -> d.dismiss(); navigateNext() } }
            .show()
    }

    private fun showDownloadFailedDialog(update: AppUpdateManager.UpdateInfo, reason: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Update Gagal")
            .setMessage(reason)
            .setCancelable(false)
            .setPositiveButton("Coba Lagi") { _, _ -> startDownload(update) }
            .apply { if (!update.forceUpdate) setNegativeButton("Nanti") { d, _ -> d.dismiss(); navigateNext() } }
            .show()
    }

    private fun navigateNext() {
        val session = SessionManager(this)
        val target = if (session.isLoggedIn()) {
            if (session.isPasswordExpired()) {
                ChangePasswordActivity::class.java
            } else {
                MainActivity::class.java
            }
        } else {
            LoginActivity::class.java
        }
        startActivity(Intent(this, target).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        })
        finish()
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }
}
