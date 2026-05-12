package com.example.coatracking

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.example.coatracking.data.Resource
import com.example.coatracking.data.remote.dto.BranchDto
import com.example.coatracking.data.remote.dto.CompanyDto
import com.example.coatracking.data.repository.AuthRepository
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.launch

/**
 * LoginActivity (Driver_Hub).
 *
 * Sumber data company/branch sekarang dari API real (`/companies`,
 * `/companies/{id}/branches`). Login memanggil `POST /auth/login`,
 * dan token disimpan via `SessionManager`.
 *
 * Validasi field-level untuk HTTP 422 ditampilkan langsung pada
 * `TextInputLayout`-nya, sedangkan error 401/403 lewat Snackbar.
 */
class LoginActivity : AppCompatActivity() {

    private lateinit var session: SessionManager
    private lateinit var authRepo: AuthRepository

    // Form
    private lateinit var tilCompany: TextInputLayout
    private lateinit var tilBranch: TextInputLayout
    private lateinit var tilUsername: TextInputLayout
    private lateinit var tilPassword: TextInputLayout
    private lateinit var edtCompany: MaterialAutoCompleteTextView
    private lateinit var edtBranch: MaterialAutoCompleteTextView
    private lateinit var edtUsername: TextInputEditText
    private lateinit var edtPassword: TextInputEditText
    private lateinit var cbRemember: MaterialCheckBox
    private lateinit var btnLogin: MaterialButton
    private lateinit var progress: View

    // Cache hasil API
    private var companies: List<CompanyDto> = emptyList()
    private var branches: List<BranchDto> = emptyList()
    private var selectedCompany: CompanyDto? = null
    private var selectedBranch: BranchDto? = null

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
        setupListeners()
        loadCompanies()
    }

    private fun applyWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, 0, 0, bars.bottom)
            insets
        }
    }

    private fun bindViews() {
        tilCompany = findViewById(R.id.tilCompany)
        tilBranch = findViewById(R.id.tilBranch)
        tilUsername = findViewById(R.id.tilUsername)
        tilPassword = findViewById(R.id.tilPassword)
        edtCompany = findViewById(R.id.edtCompany)
        edtBranch = findViewById(R.id.edtBranch)
        edtUsername = findViewById(R.id.edtUsername)
        edtPassword = findViewById(R.id.edtPassword)
        cbRemember = findViewById(R.id.cbRemember)
        btnLogin = findViewById(R.id.btnLogin)
        progress = findViewById(R.id.progressLogin)

        edtUsername.setOnFocusChangeListener { _, _ -> tilUsername.error = null }
        edtPassword.setOnFocusChangeListener { _, _ -> tilPassword.error = null }
    }

    private fun setupListeners() {
        edtCompany.setOnItemClickListener { _, _, position, _ ->
            selectedCompany = companies.getOrNull(position)
            tilCompany.error = null
            edtBranch.setText("", false)
            selectedBranch = null
            tilBranch.error = null
            selectedCompany?.let { loadBranches(it.id) }
        }
        edtBranch.setOnItemClickListener { _, _, position, _ ->
            selectedBranch = branches.getOrNull(position)
            tilBranch.error = null
        }
        btnLogin.setOnClickListener { attemptLogin() }
        findViewById<android.widget.TextView>(R.id.txtGoRegister).setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
    }

    private fun loadCompanies() {
        setLoading(true)
        tilCompany.helperText = getString(R.string.login_loading_companies)
        lifecycleScope.launch {
            val result = authRepo.companies()
            setLoading(false)
            tilCompany.helperText = null
            when (result) {
                is Resource.Success -> {
                    companies = result.data
                    val labels = companies.map { "${it.code} — ${it.name}" }
                    edtCompany.setAdapter(
                        ArrayAdapter(this@LoginActivity, android.R.layout.simple_list_item_1, labels)
                    )
                    if (companies.isEmpty()) {
                        tilCompany.error = getString(R.string.login_no_company)
                    }
                }
                is Resource.Error -> {
                    Snackbar.make(btnLogin, result.message, Snackbar.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun loadBranches(companyId: Long) {
        tilBranch.helperText = getString(R.string.login_loading_branches)
        tilBranch.isEnabled = false
        lifecycleScope.launch {
            val result = authRepo.branches(companyId)
            tilBranch.isEnabled = true
            tilBranch.helperText = null
            when (result) {
                is Resource.Success -> {
                    branches = result.data
                    val labels = branches.map { b ->
                        listOfNotNull(b.code, b.name, b.city).joinToString(" — ")
                    }
                    edtBranch.setAdapter(
                        ArrayAdapter(this@LoginActivity, android.R.layout.simple_list_item_1, labels)
                    )
                    if (branches.isEmpty()) {
                        tilBranch.helperText = getString(R.string.login_branch_locked)
                    }
                }
                is Resource.Error -> {
                    Snackbar.make(btnLogin, result.message, Snackbar.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun attemptLogin() {
        val username = edtUsername.text?.toString()?.trim().orEmpty()
        val password = edtPassword.text?.toString().orEmpty()

        var valid = true
        if (selectedCompany == null) {
            tilCompany.error = getString(R.string.err_company_required)
            valid = false
        }
        if (selectedBranch == null) {
            tilBranch.error = getString(R.string.err_branch_required)
            valid = false
        }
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

        val branch = selectedBranch ?: return
        setLoading(true)
        lifecycleScope.launch {
            val result = authRepo.login(branch.id, username, password)
            setLoading(false)
            when (result) {
                is Resource.Success -> {
                    Snackbar.make(
                        btnLogin,
                        getString(R.string.login_success, result.data.user.fullName ?: username),
                        Snackbar.LENGTH_SHORT
                    ).show()
                    btnLogin.postDelayed({ goToMain() }, 400)
                }
                is Resource.Error -> {
                    val fields = result.fieldErrors.orEmpty()
                    if (result.code == 422 && fields.isNotEmpty()) {
                        fields["username"]?.firstOrNull()?.let { tilUsername.error = it }
                        fields["password"]?.firstOrNull()?.let { tilPassword.error = it }
                        fields["branch_id"]?.firstOrNull()?.let { tilBranch.error = it }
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
