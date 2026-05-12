package com.example.coatracking

import android.content.Context
import android.content.SharedPreferences

/**
 * Penyimpanan session login menggunakan SharedPreferences.
 * Session tetap tersimpan selama user tidak melakukan logout.
 */
class SessionManager(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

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

    fun saveAuth(token: String, userId: Long, branchId: Long, poolId: Long?) {
        prefs.edit().apply {
            putString(KEY_TOKEN, token)
            putLong(KEY_USER_ID, userId)
            putLong(KEY_BRANCH_ID, branchId)
            if (poolId != null) putLong(KEY_POOL_ID, poolId) else remove(KEY_POOL_ID)
            apply()
        }
    }

    fun getToken(): String? = prefs.getString(KEY_TOKEN, null)
    fun getUserId(): Long = prefs.getLong(KEY_USER_ID, 0L)
    fun getBranchId(): Long = prefs.getLong(KEY_BRANCH_ID, 0L)
    fun getPoolId(): Long? =
        if (prefs.contains(KEY_POOL_ID)) prefs.getLong(KEY_POOL_ID, 0L) else null

    fun isLoggedIn(): Boolean = prefs.getBoolean(KEY_LOGGED_IN, false)

    fun getUsername(): String = prefs.getString(KEY_USERNAME, "") ?: ""
    fun getCompany(): String = prefs.getString(KEY_COMPANY, "") ?: ""
    fun getBranch(): String = prefs.getString(KEY_BRANCH, "") ?: ""

    fun clearSession() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREF_NAME = "coatracking_session"
        private const val KEY_LOGGED_IN = "logged_in"
        private const val KEY_COMPANY = "company"
        private const val KEY_BRANCH = "branch"
        private const val KEY_USERNAME = "username"
        private const val KEY_REMEMBER = "remember_me"
        private const val KEY_LOGIN_AT = "login_at"
        private const val KEY_TOKEN = "auth_token"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_BRANCH_ID = "branch_id"
        private const val KEY_POOL_ID = "pool_id"
    }
}
