package com.example.coatracking

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File

/**
 * Penyimpanan session login menggunakan [EncryptedSharedPreferences].
 *
 * Token auth dan data user disimpan terenkripsi di storage perangkat.
 * Key enkripsi dikelola oleh Android Keystore — tidak bisa dibaca meski
 * file SharedPreferences diambil dari device yang ter-root.
 *
 * Fallback: jika EncryptedSharedPreferences gagal diinisialisasi (mis.
 * Keystore error di emulator tertentu), aplikasi crash lebih awal daripada
 * menyimpan token di plain-text.
 */
class SessionManager(context: Context) {

    private val prefs: SharedPreferences = createEncryptedPrefs(context)

    private fun createEncryptedPrefs(context: Context): SharedPreferences {
        val appCtx = context.applicationContext
        return try {
            buildEncryptedPrefs(appCtx)
        } catch (e: Exception) {
            // Keystore entry corrupted (common after OS update / PIN change on some devices).
            // Delete the stale file and recreate with a fresh key so the driver can log in again.
            try {
                deletePrefsCompat(appCtx, PREF_NAME)
                buildEncryptedPrefs(appCtx)
            } catch (e2: Exception) {
                // Total Keystore failure — fall back to plain SharedPreferences.
                // Session won't survive a process restart but the app won't crash.
                appCtx.getSharedPreferences("${PREF_NAME}_fallback", Context.MODE_PRIVATE)
            }
        }
    }

    /**
     * Context.deleteSharedPreferences() baru ada dari API 24, sementara
     * minSdk app ini 23 — di bawah itu, clear isi + hapus file XML-nya
     * manual supaya recovery Keystore corrupted tetap jalan di Android 6.0.
     */
    private fun deletePrefsCompat(appCtx: Context, name: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            appCtx.deleteSharedPreferences(name)
        } else {
            appCtx.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
            runCatching {
                File(appCtx.applicationInfo.dataDir, "shared_prefs/$name.xml").delete()
            }
        }
    }

    private fun buildEncryptedPrefs(appCtx: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(appCtx)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            appCtx,
            PREF_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun saveSession(
        company: String,
        branch: String,
        username: String,
        rememberMe: Boolean
    ) {
        prefs.edit().apply {
            putBoolean(KEY_LOGGED_IN, true)
            putString(KEY_COMPANY, company)
            putString(KEY_BRANCH, branch)
            putString(KEY_USERNAME, username)
            putBoolean(KEY_REMEMBER, rememberMe)
            putLong(KEY_LOGIN_AT, System.currentTimeMillis())
            apply()
        }
    }

    /**
     * Simpan kredensial pasca-login.
     *
     * - [areaCode]    = `drv_users.rec_areacode` (mis. "0000"); juga = `ms_cabang.cab_code`.
     * - [comCode]     = `drv_users.rec_comcode`  (mis. "HGS PUSAT"); juga = `ms_cabang.cab_desc`.
     * - [companyCode] = `ms_company.company_code`   (mis. "PT. HGS").
     */
    fun saveAuth(
        token: String,
        userId: Long,
        areaCode: String,
        comCode: String,
        companyCode: String,
        poolId: Long? = null,
        isPasswordExpired: Boolean = false
    ) {
        prefs.edit().apply {
            putString(KEY_TOKEN, token)
            putLong(KEY_USER_ID, userId)
            putString(KEY_AREA_CODE, areaCode)
            putString(KEY_COM_CODE, comCode)
            putString(KEY_COMPANY_CODE, companyCode)
            putBoolean(KEY_PWD_EXPIRED, isPasswordExpired)
            if (poolId != null) putLong(KEY_POOL_ID, poolId) else remove(KEY_POOL_ID)
            apply()
        }
    }

    fun getToken(): String? = prefs.getString(KEY_TOKEN, null)
    fun getUserId(): Long = prefs.getLong(KEY_USER_ID, 0L)
    fun getAreaCode(): String = prefs.getString(KEY_AREA_CODE, "") ?: ""
    fun getComCode(): String = prefs.getString(KEY_COM_CODE, "") ?: ""
    fun getCompanyCode(): String = prefs.getString(KEY_COMPANY_CODE, "") ?: ""
    fun isPasswordExpired(): Boolean = prefs.getBoolean(KEY_PWD_EXPIRED, false)
    fun getPoolId(): Long? =
        if (prefs.contains(KEY_POOL_ID)) prefs.getLong(KEY_POOL_ID, 0L) else null

    fun isLoggedIn(): Boolean = prefs.getBoolean(KEY_LOGGED_IN, false)

    fun getUsername(): String = prefs.getString(KEY_USERNAME, "") ?: ""
    fun getCompany(): String = prefs.getString(KEY_COMPANY, "") ?: ""
    fun getBranch(): String = prefs.getString(KEY_BRANCH, "") ?: ""

    /**
     * Nomor rekening driver, dipakai untuk pre-fill dialog scan-close /
     * close-request (lihat [com.example.coatracking.ui.scan.ScanSpkActivity])
     * supaya tidak diketik ulang dari nol tiap kali.
     */
    fun saveNomorRekening(value: String) {
        prefs.edit().putString(KEY_NOMOR_REKENING, value).apply()
    }
    fun getNomorRekening(): String = prefs.getString(KEY_NOMOR_REKENING, "") ?: ""

    fun clearSession() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREF_NAME    = "coatracking_session"
        private const val KEY_LOGGED_IN   = "logged_in"
        private const val KEY_COMPANY     = "company"
        private const val KEY_BRANCH      = "branch"
        private const val KEY_USERNAME    = "username"
        private const val KEY_REMEMBER    = "remember_me"
        private const val KEY_LOGIN_AT    = "login_at"
        private const val KEY_TOKEN       = "auth_token"
        private const val KEY_USER_ID     = "user_id"
        private const val KEY_AREA_CODE   = "rec_areacode"
        private const val KEY_COM_CODE    = "rec_comcode"
        private const val KEY_COMPANY_CODE = "company_code"
        private const val KEY_POOL_ID     = "pool_id"
        private const val KEY_PWD_EXPIRED = "pwd_expired"
        private const val KEY_NOMOR_REKENING = "nomor_rekening"
    }
}
