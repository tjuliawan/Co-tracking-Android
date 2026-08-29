package com.example.coatracking.util

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.coatracking.BuildConfig
import com.example.coatracking.SessionManager
import com.example.coatracking.data.remote.ApiClient
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume

/**
 * In-app update untuk APK yang didistribusikan di luar Play Store (sideload).
 * Google Play In-App Update API TIDAK berlaku di sini — mekanisme ini
 * dibangun sendiri di atas backend Driver_Hub (`GET /app-version`).
 *
 * Alur: cek versi server → kalau lebih baru dari [BuildConfig.VERSION_CODE],
 * download APK via [DownloadManager] (progress & notifikasi ditangani OS)
 * → begitu selesai, trigger dialog instal sistem Android lewat [FileProvider].
 *
 * PENTING (harus dijaga tim IT saat build rilis): APK wajib ditandatangani
 * dengan keystore yang SAMA di setiap rilis. Kalau signing key berbeda,
 * Android menolak update in-place dan meminta uninstall dulu — sesi driver
 * & data tracking offline (Room DB) akan hilang.
 */
object AppUpdateManager {

    data class UpdateInfo(
        val versionCode: Int,
        val versionName: String,
        val apkUrl: String,
        val releaseNotes: String?,
        val forceUpdate: Boolean,
    )

    sealed class DownloadResult {
        object Success : DownloadResult()
        object NeedsInstallPermission : DownloadResult()
        data class Failed(val reason: String) : DownloadResult()
    }

    private const val APK_FILE_NAME = "coatracking-update.apk"

    /**
     * Null kalau tidak ada update TERSEDIA, atau kalau gagal cek (offline,
     * server down, dsb). Splash screen tidak boleh pernah macet karena
     * pengecekan update gagal — selalu fail-safe ke null.
     */
    suspend fun checkForUpdate(context: Context): UpdateInfo? {
        return try {
            val api = ApiClient.get(SessionManager(context))
            val data = api.appVersion().data ?: return null
            if (data.versionCode <= BuildConfig.VERSION_CODE) return null
            UpdateInfo(
                versionCode = data.versionCode,
                versionName = data.versionName,
                apkUrl = data.apkUrl,
                releaseNotes = data.releaseNotes,
                forceUpdate = data.forceUpdate,
            )
        } catch (e: Exception) {
            null
        }
    }

    fun canInstallUnknownApps(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    /** Arahkan driver ke pengaturan "Izinkan dari sumber ini" khusus app ini. */
    fun requestInstallPermission(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        )
        context.startActivity(intent)
    }

    /**
     * Download APK ke penyimpanan internal app (scoped storage, tanpa perlu
     * izin storage tambahan), tunggu sampai selesai, lalu buka dialog instal
     * sistem. Aman dipanggil dari lifecycleScope Activity manapun.
     */
    suspend fun downloadAndInstall(
        appContext: Context,
        info: UpdateInfo,
        onProgress: (Int) -> Unit = {}
    ): DownloadResult {
        val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

        val destFile = File(
            appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
            APK_FILE_NAME
        )
        // Bersihkan file lama supaya tidak ke-install versi basi kalau download
        // sebelumnya gagal setengah jalan.
        if (destFile.exists()) destFile.delete()

        val request = DownloadManager.Request(Uri.parse(info.apkUrl))
            .setTitle("Update CO-Tracking ${info.versionName}")
            .setDescription("Mengunduh pembaruan aplikasi…")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(appContext, Environment.DIRECTORY_DOWNLOADS, APK_FILE_NAME)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(true)

        val downloadId = dm.enqueue(request)
        val status = awaitDownloadStatus(appContext, dm, downloadId, onProgress)

        if (status != DownloadManager.STATUS_SUCCESSFUL) {
            return DownloadResult.Failed(
                "Download gagal (status $status). Cek koneksi internet lalu coba lagi."
            )
        }

        if (!canInstallUnknownApps(appContext)) {
            return DownloadResult.NeedsInstallPermission
        }

        val uri = FileProvider.getUriForFile(
            appContext, "${appContext.packageName}.fileprovider", destFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        appContext.startActivity(installIntent)
        return DownloadResult.Success
    }

    private suspend fun awaitDownloadStatus(
        appContext: Context,
        dm: DownloadManager,
        downloadId: Long,
        onProgress: (Int) -> Unit
    ): Int {
        var finishStatus = -1
        while (true) {
            val cursor = dm.query(DownloadManager.Query().setFilterById(downloadId))
            if (cursor == null) {
                kotlinx.coroutines.delay(500)
                continue
            }
            cursor.use {
                if (it.moveToFirst()) {
                    val statusIdx = it.getColumnIndex(DownloadManager.COLUMN_STATUS)
                    val status = it.getInt(statusIdx)
                    
                    val bytesDownloadedIdx = it.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                    val bytesTotalIdx = it.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                    
                    if (bytesDownloadedIdx >= 0 && bytesTotalIdx >= 0) {
                        val downloaded = it.getLong(bytesDownloadedIdx)
                        val total = it.getLong(bytesTotalIdx)
                        if (total > 0) {
                            val percent = ((downloaded * 100) / total).toInt()
                            onProgress(percent)
                        }
                    }
                    
                    if (status == DownloadManager.STATUS_SUCCESSFUL || status == DownloadManager.STATUS_FAILED) {
                        finishStatus = status
                    }
                } else {
                    finishStatus = DownloadManager.STATUS_FAILED
                }
            }
            if (finishStatus != -1) {
                break
            }
            kotlinx.coroutines.delay(500)
        }
        return finishStatus
    }
}
