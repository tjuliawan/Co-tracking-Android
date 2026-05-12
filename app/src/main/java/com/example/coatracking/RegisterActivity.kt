package com.example.coatracking

import android.content.Intent
import android.os.Bundle
import android.util.Patterns
import android.view.View
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

class RegisterActivity : AppCompatActivity() {

    private lateinit var tilCompany: TextInputLayout
    private lateinit var tilBranch: TextInputLayout
    private lateinit var tilFullname: TextInputLayout
    private lateinit var tilUsername: TextInputLayout
    private lateinit var tilEmail: TextInputLayout
    private lateinit var tilPhone: TextInputLayout
    private lateinit var tilPassword: TextInputLayout
    private lateinit var tilConfirmPassword: TextInputLayout

    private lateinit var edtCompany: MaterialAutoCompleteTextView
    private lateinit var edtBranch: MaterialAutoCompleteTextView
    private lateinit var edtFullname: TextInputEditText
    private lateinit var edtUsername: TextInputEditText
    private lateinit var edtEmail: TextInputEditText
    private lateinit var edtPhone: TextInputEditText
    private lateinit var edtPassword: TextInputEditText
    private lateinit var edtConfirmPassword: TextInputEditText

    private lateinit var cbAgree: MaterialCheckBox
    private lateinit var btnRegister: MaterialButton
    private lateinit var progress: View

    private val companies = listOf(
        "PT Logistik Nusantara",
        "PT Sinar Trans Jaya",
        "CV Cepat Sampai"
    )

    private val branchesByCompany: Map<String, List<String>> = mapOf(
        "PT Logistik Nusantara" to listOf("Jakarta Pusat", "Bandung", "Surabaya", "Medan"),
        "PT Sinar Trans Jaya" to listOf("Tangerang", "Semarang", "Yogyakarta"),
        "CV Cepat Sampai" to listOf("Bekasi", "Bogor", "Depok")
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_register)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, 0, 0, bars.bottom)
            insets
        }

        bindViews()
        setupCompanyDropdown()
        setupActions()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goToLogin()
        })
    }

    private fun bindViews() {
        tilCompany = findViewById(R.id.tilCompany)
        tilBranch = findViewById(R.id.tilBranch)
        tilFullname = findViewById(R.id.tilFullname)
        tilUsername = findViewById(R.id.tilUsername)
        tilEmail = findViewById(R.id.tilEmail)
        tilPhone = findViewById(R.id.tilPhone)
        tilPassword = findViewById(R.id.tilPassword)
        tilConfirmPassword = findViewById(R.id.tilConfirmPassword)

        edtCompany = findViewById(R.id.edtCompany)
        edtBranch = findViewById(R.id.edtBranch)
        edtFullname = findViewById(R.id.edtFullname)
        edtUsername = findViewById(R.id.edtUsername)
        edtEmail = findViewById(R.id.edtEmail)
        edtPhone = findViewById(R.id.edtPhone)
        edtPassword = findViewById(R.id.edtPassword)
        edtConfirmPassword = findViewById(R.id.edtConfirmPassword)

        cbAgree = findViewById(R.id.cbAgree)
        btnRegister = findViewById(R.id.btnRegister)
        progress = findViewById(R.id.progressRegister)
    }

    private fun setupCompanyDropdown() {
        edtCompany.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_list_item_1, companies)
        )
        edtCompany.setOnItemClickListener { _, _, pos, _ ->
            tilCompany.error = null
            edtBranch.setText("", false)
            tilBranch.error = null
            setupBranchDropdown(companies[pos])
        }
        edtBranch.setOnItemClickListener { _, _, _, _ -> tilBranch.error = null }
    }

    private fun setupBranchDropdown(company: String) {
        val branches = branchesByCompany[company].orEmpty()
        tilBranch.isEnabled = branches.isNotEmpty()
        edtBranch.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_list_item_1, branches)
        )
    }

    private fun setupActions() {
        findViewById<ImageView>(R.id.btnBack).setOnClickListener { goToLogin() }
        findViewById<TextView>(R.id.txtGoLogin).setOnClickListener { goToLogin() }
        btnRegister.setOnClickListener { attemptRegister() }
    }

    private fun attemptRegister() {
        val company = edtCompany.text?.toString()?.trim().orEmpty()
        val branch = edtBranch.text?.toString()?.trim().orEmpty()
        val fullname = edtFullname.text?.toString()?.trim().orEmpty()
        val username = edtUsername.text?.toString()?.trim().orEmpty()
        val email = edtEmail.text?.toString()?.trim().orEmpty()
        val phone = edtPhone.text?.toString()?.trim().orEmpty()
        val password = edtPassword.text?.toString().orEmpty()
        val confirmPassword = edtConfirmPassword.text?.toString().orEmpty()

        var valid = true

        if (company.isEmpty() || company !in companies) {
            tilCompany.error = getString(R.string.err_company_required); valid = false
        }
        val validBranches = branchesByCompany[company].orEmpty()
        if (branch.isEmpty() || branch !in validBranches) {
            tilBranch.error = getString(R.string.err_branch_required); valid = false
        }
        if (fullname.isEmpty()) {
            tilFullname.error = getString(R.string.err_fullname_required); valid = false
        }
        if (username.isEmpty()) {
            tilUsername.error = getString(R.string.err_username_required); valid = false
        }
        when {
            email.isEmpty() -> {
                tilEmail.error = getString(R.string.err_email_required); valid = false
            }
            !Patterns.EMAIL_ADDRESS.matcher(email).matches() -> {
                tilEmail.error = getString(R.string.err_email_invalid); valid = false
            }
        }
        when {
            phone.isEmpty() -> {
                tilPhone.error = getString(R.string.err_phone_required); valid = false
            }
            phone.length < 8 || !phone.all { it.isDigit() || it == '+' } -> {
                tilPhone.error = getString(R.string.err_phone_invalid); valid = false
            }
        }
        when {
            password.isEmpty() -> {
                tilPassword.error = getString(R.string.err_password_required); valid = false
            }
            password.length < 4 -> {
                tilPassword.error = getString(R.string.err_password_min); valid = false
            }
        }
        if (confirmPassword != password) {
            tilConfirmPassword.error = getString(R.string.err_password_mismatch); valid = false
        }
        if (!cbAgree.isChecked) {
            Snackbar.make(btnRegister, getString(R.string.err_agree_required), Snackbar.LENGTH_SHORT).show()
            valid = false
        }

        if (!valid) return

        setLoading(true)
        // TODO: ganti dengan panggilan API register sebenarnya
        btnRegister.postDelayed({
            setLoading(false)
            Snackbar.make(btnRegister, getString(R.string.register_success), Snackbar.LENGTH_SHORT).show()
            btnRegister.postDelayed({ goToLogin() }, 600)
        }, 800)
    }

    private fun setLoading(loading: Boolean) {
        btnRegister.isEnabled = !loading
        btnRegister.alpha = if (loading) 0.6f else 1f
        progress.visibility = if (loading) View.VISIBLE else View.GONE
    }

    private fun goToLogin() {
        startActivity(Intent(this, LoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        })
        finish()
    }
}