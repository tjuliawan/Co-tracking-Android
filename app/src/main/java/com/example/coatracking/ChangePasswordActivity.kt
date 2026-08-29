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
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.launch

class ChangePasswordActivity : AppCompatActivity() {

    private lateinit var session: SessionManager
    private lateinit var authRepo: AuthRepository

    private lateinit var tilNewPassword: TextInputLayout
    private lateinit var tilConfirmPassword: TextInputLayout
    private lateinit var edtNewPassword: TextInputEditText
    private lateinit var edtConfirmPassword: TextInputEditText
    private lateinit var btnSave: MaterialButton
    private lateinit var progress: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        session = SessionManager(this)
        authRepo = AuthRepository(session)

        setContentView(R.layout.activity_change_password)
        applyWindowInsets()
        bindViews()
        setupListeners()
    }

    private fun applyWindowInsets() {
        val mainView = findViewById<View>(android.R.id.content)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, 0, 0, bars.bottom)
            insets
        }
    }

    private fun bindViews() {
        tilNewPassword = findViewById(R.id.tilNewPassword)
        tilConfirmPassword = findViewById(R.id.tilConfirmPassword)
        edtNewPassword = findViewById(R.id.edtNewPassword)
        edtConfirmPassword = findViewById(R.id.edtConfirmPassword)
        btnSave = findViewById(R.id.btnSavePassword)
        progress = findViewById(R.id.progressChangePassword)

        edtNewPassword.setOnFocusChangeListener { _, _ -> tilNewPassword.error = null }
        edtConfirmPassword.setOnFocusChangeListener { _, _ -> tilConfirmPassword.error = null }
    }

    private fun setupListeners() {
        btnSave.setOnClickListener { attemptChangePassword() }
    }

    private fun attemptChangePassword() {
        val newPassword = edtNewPassword.text?.toString().orEmpty()
        val confirmPassword = edtConfirmPassword.text?.toString().orEmpty()

        var valid = true
        if (newPassword.length < 6) {
            tilNewPassword.error = "Password minimal 6 karakter"
            valid = false
        }
        if (newPassword != confirmPassword) {
            tilConfirmPassword.error = "Konfirmasi password tidak cocok"
            valid = false
        }
        if (!valid) return

        setLoading(true)
        lifecycleScope.launch {
            val result = authRepo.updatePassword(newPassword)
            setLoading(false)
            when (result) {
                is Resource.Success -> {
                    Snackbar.make(
                        btnSave,
                        "Password berhasil diperbarui",
                        Snackbar.LENGTH_SHORT
                    ).show()
                    btnSave.postDelayed({ goToMain() }, 400)
                }
                is Resource.Error -> {
                    Snackbar.make(btnSave, result.message, Snackbar.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        btnSave.isEnabled = !loading
        btnSave.alpha = if (loading) 0.6f else 1f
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
