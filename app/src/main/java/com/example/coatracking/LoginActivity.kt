package com.example.coatracking

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.example.coatracking.data.Resource
import com.example.coatracking.data.repository.AuthRepository
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.launch

/**
 * LoginActivity (Driver_Hub) — versi handheld driver.
 *
 * Driver TIDAK perlu memilih company / branch. Cukup username + password.
 * Area dan cabang di-resolve otomatis di backend dari kolom `rec_areacode`
 * pada `drv_users` (di-set saat dispatcher membuat akun driver).
 */
class LoginActivity : AppCompatActivity() {

    private lateinit var session: SessionManager
    private lateinit var authRepo: AuthRepository

    private lateinit var tilUsername: TextInputLayout
    private lateinit var tilPassword: TextInputLayout
    private lateinit var edtUsername: TextInputEditText
    private lateinit var edtPassword: TextInputEditText
    private lateinit var cbRemember: MaterialCheckBox
    private lateinit var btnLogin: MaterialButton
    private lateinit var progress: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        session = SessionManager(this)
        authRepo = AuthRepository(session)

        if (session.isLoggedIn()) {
            goToMain()
            return
        }

        setContentView(R.layout.activity_login)
        applyWindowInsets()
        bindViews()
        prefillRememberedUsername()
        setupListeners()
    }

    private fun applyWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, 0, 0, bars.bottom)
            insets
        }
    }

    private fun bindViews() {
        tilUsername = findViewById(R.id.tilUsername)
        tilPassword = findViewById(R.id.tilPassword)
        edtUsername = findViewById(R.id.edtUsername)
        edtPassword = findViewById(R.id.edtPassword)
        cbRemember = findViewById(R.id.cbRemember)
        btnLogin = findViewById(R.id.btnLogin)
        progress = findViewById(R.id.progressLogin)

        edtUsername.setOnFocusChangeListener { _, _ -> tilUsername.error = null }
        edtPassword.setOnFocusChangeListener { _, _ -> tilPassword.error = null }
    }

    private fun prefillRememberedUsername() {
        // SessionManager menyimpan username dari login terakhir (selama belum logout
        // total / clearSession). Pre-fill biar driver tidak perlu mengetik ulang.
        val remembered = session.getUsername()
        if (remembered.isNotBlank()) {
            edtUsername.setText(remembered)
            edtPassword.requestFocus()
        } else {
            edtUsername.requestFocus()
        }
    }

    private fun setupListeners() {
        btnLogin.setOnClickListener { attemptLogin() }
        findViewById<android.widget.TextView>(R.id.txtGoRegister).setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
    }

    private fun attemptLogin() {
        val username = edtUsername.text?.toString()?.trim().orEmpty()
        val password = edtPassword.text?.toString().orEmpty()

        var valid = true
        if (username.isEmpty()) {
            tilUsername.error = getString(R.string.err_username_required)
            valid = false
        }
        when {
            password.isEmpty() -> {
                tilPassword.error = getString(R.string.err_password_required)
                valid = false
            }
            password.length < 4 -> {
                tilPassword.error = getString(R.string.err_password_min)
                valid = false
            }
        }
        if (!valid) return

        setLoading(true)
        lifecycleScope.launch {
            val result = authRepo.login(username, password)
            setLoading(false)
            when (result) {
                is Resource.Success -> {
                    Snackbar.make(
                        btnLogin,
                        getString(R.string.login_success, result.data.user.usrLoginname),
                        Snackbar.LENGTH_SHORT
                    ).show()
                    if (result.data.user.isPasswordExpired) {
                        val intent = Intent(this@LoginActivity, ChangePasswordActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        }
                        startActivity(intent)
                        finish()
                    } else {
                        btnLogin.postDelayed({ goToMain() }, 400)
                    }
                }
                is Resource.Error -> {
                    val fields = result.fieldErrors.orEmpty()
                    if (result.code == 422 && fields.isNotEmpty()) {
                        fields["usr_loginname"]?.firstOrNull()?.let { tilUsername.error = it }
                        fields["password"]?.firstOrNull()?.let { tilPassword.error = it }
                    } else {
                        Snackbar.make(btnLogin, result.message, Snackbar.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        btnLogin.isEnabled = !loading
        btnLogin.alpha = if (loading) 0.6f else 1f
        progress.isVisible = loading
    }

    private fun goToMain() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }
}
