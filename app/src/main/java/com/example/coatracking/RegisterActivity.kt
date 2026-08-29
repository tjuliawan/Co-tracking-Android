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
import androidx.lifecycle.lifecycleScope
import com.example.coatracking.data.Resource
import com.example.coatracking.data.remote.dto.BranchDto
import com.example.coatracking.data.remote.dto.CompanyDto
import com.example.coatracking.data.remote.dto.RegisterRequest
import com.example.coatracking.data.repository.AuthRepository
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.launch

/**
 * Form pendaftaran user baru. Company & Cabang di-load dari API
 * (`ms_company` & `ms_cabang`). Body request kirim:
 *
 *   company_code, rec_areacode (cab_code), usr_loginname,
 *   usr_loginemail, password, password_confirmation
 *
 * Field full_name / phone disembunyikan karena tabel `drvhub_users`
 * sudah tidak menyimpan kolom tersebut.
 */
class RegisterActivity : AppCompatActivity() {

    private lateinit var authRepo: AuthRepository

    private lateinit var tilCompany: TextInputLayout
    private lateinit var tilBranch: TextInputLayout
    private lateinit var tilUsername: TextInputLayout
    private lateinit var tilEmail: TextInputLayout
    private lateinit var tilPassword: TextInputLayout
    private lateinit var tilConfirmPassword: TextInputLayout

    private lateinit var edtCompany: MaterialAutoCompleteTextView
    private lateinit var edtBranch: MaterialAutoCompleteTextView
    private lateinit var edtUsername: TextInputEditText
    private lateinit var edtEmail: TextInputEditText
    private lateinit var edtPassword: TextInputEditText
    private lateinit var edtConfirmPassword: TextInputEditText

    private lateinit var cbAgree: MaterialCheckBox
    private lateinit var btnRegister: MaterialButton
    private lateinit var progress: View

    private var companies: List<CompanyDto> = emptyList()
    private var branches: List<BranchDto> = emptyList()
    private var selectedCompany: CompanyDto? = null
    private var selectedBranch: BranchDto? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_register)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, 0, 0, bars.bottom)
            insets
        }

        authRepo = AuthRepository(SessionManager(this))

        bindViews()
        setupActions()
        loadCompanies()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goToLogin()
        })
    }

    private fun bindViews() {
        tilCompany = findViewById(R.id.tilCompany)
        tilBranch = findViewById(R.id.tilBranch)
        tilUsername = findViewById(R.id.tilUsername)
        tilEmail = findViewById(R.id.tilEmail)
        tilPassword = findViewById(R.id.tilPassword)
        tilConfirmPassword = findViewById(R.id.tilConfirmPassword)

        edtCompany = findViewById(R.id.edtCompany)
        edtBranch = findViewById(R.id.edtBranch)
        edtUsername = findViewById(R.id.edtUsername)
        edtEmail = findViewById(R.id.edtEmail)
        edtPassword = findViewById(R.id.edtPassword)
        edtConfirmPassword = findViewById(R.id.edtConfirmPassword)

        cbAgree = findViewById(R.id.cbAgree)
        btnRegister = findViewById(R.id.btnRegister)
        progress = findViewById(R.id.progressRegister)

        // Field yang tidak dipakai oleh skema drvhub_users baru: full_name, phone.
        findViewById<View>(R.id.tilFullname).visibility = View.GONE
        findViewById<View>(R.id.tilPhone).visibility = View.GONE
    }

    private fun setupActions() {
        findViewById<ImageView>(R.id.btnBack).setOnClickListener { goToLogin() }
        findViewById<TextView>(R.id.txtGoLogin).setOnClickListener { goToLogin() }
        btnRegister.setOnClickListener { attemptRegister() }

        edtCompany.setOnItemClickListener { parent, _, pos, _ ->
            val selectedText = parent.adapter.getItem(pos) as String
            selectedCompany = companies.find { "${it.companyCode} — ${it.companyDesc}" == selectedText }
            tilCompany.error = null
            edtBranch.setText("", false)
            selectedBranch = null
            tilBranch.error = null
            selectedCompany?.let { loadBranches(it.companyCode) }
        }
        edtBranch.setOnItemClickListener { parent, _, pos, _ ->
            val selectedText = parent.adapter.getItem(pos) as String
            selectedBranch = branches.find { b ->
                listOfNotNull(b.cabCode, b.cabDesc, b.cabAddCity?.trim()?.ifBlank { null })
                    .joinToString(" — ") == selectedText
            }
            tilBranch.error = null
        }
    }

    private fun loadCompanies() {
        tilCompany.helperText = getString(R.string.login_loading_companies)
        lifecycleScope.launch {
            val result = authRepo.companies()
            tilCompany.helperText = null
            when (result) {
                is Resource.Success -> {
                    companies = result.data
                    val labels = companies.map { "${it.companyCode} — ${it.companyDesc}" }
                    edtCompany.setAdapter(
                        ArrayAdapter(this@RegisterActivity, android.R.layout.simple_list_item_1, labels)
                    )
                    if (companies.isEmpty()) {
                        tilCompany.error = getString(R.string.login_no_company)
                    }
                }
                is Resource.Error -> {
                    Snackbar.make(btnRegister, result.message, Snackbar.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun loadBranches(companyCode: String) {
        tilBranch.helperText = getString(R.string.login_loading_branches)
        tilBranch.isEnabled = false
        lifecycleScope.launch {
            val result = authRepo.branches(companyCode)
            tilBranch.isEnabled = true
            tilBranch.helperText = null
            when (result) {
                is Resource.Success -> {
                    branches = result.data
                    val labels = branches.map { b ->
                        listOfNotNull(b.cabCode, b.cabDesc, b.cabAddCity?.trim()?.ifBlank { null })
                            .joinToString(" — ")
                    }
                    edtBranch.setAdapter(
                        ArrayAdapter(this@RegisterActivity, android.R.layout.simple_list_item_1, labels)
                    )
                    if (branches.isEmpty()) {
                        tilBranch.helperText = getString(R.string.login_branch_locked)
                    }
                }
                is Resource.Error -> {
                    Snackbar.make(btnRegister, result.message, Snackbar.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun attemptRegister() {
        val username = edtUsername.text?.toString()?.trim().orEmpty()
        val email = edtEmail.text?.toString()?.trim().orEmpty()
        val password = edtPassword.text?.toString().orEmpty()
        val confirmPassword = edtConfirmPassword.text?.toString().orEmpty()

        var valid = true

        val companyText = edtCompany.text.toString()
        selectedCompany = companies.find { "${it.companyCode} — ${it.companyDesc}" == companyText }
        if (selectedCompany == null) {
            tilCompany.error = getString(R.string.err_company_required); valid = false
        }

        val branchText = edtBranch.text.toString()
        selectedBranch = branches.find { b ->
            listOfNotNull(b.cabCode, b.cabDesc, b.cabAddCity?.trim()?.ifBlank { null })
                .joinToString(" — ") == branchText
        }
        if (selectedBranch == null) {
            tilBranch.error = getString(R.string.err_branch_required); valid = false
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
            password.isEmpty() -> {
                tilPassword.error = getString(R.string.err_password_required); valid = false
            }
            password.length < 6 -> {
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

        val company = selectedCompany!!
        val branch = selectedBranch!!
        val req = RegisterRequest(
            companyCode = company.companyCode,
            recAreacode = branch.cabCode,
            usrLoginname = username,
            usrLoginemail = email,
            password = password,
            passwordConfirmation = confirmPassword
        )

        setLoading(true)
        lifecycleScope.launch {
            val result = authRepo.register(req)
            setLoading(false)
            when (result) {
                is Resource.Success -> {
                    Snackbar.make(btnRegister, getString(R.string.register_success), Snackbar.LENGTH_SHORT).show()
                    btnRegister.postDelayed({ goToLogin() }, 600)
                }
                is Resource.Error -> {
                    val fields = result.fieldErrors.orEmpty()
                    if (result.code == 422 && fields.isNotEmpty()) {
                        fields["company_code"]?.firstOrNull()?.let { tilCompany.error = it }
                        fields["rec_areacode"]?.firstOrNull()?.let { tilBranch.error = it }
                        fields["usr_loginname"]?.firstOrNull()?.let { tilUsername.error = it }
                        fields["usr_loginemail"]?.firstOrNull()?.let { tilEmail.error = it }
                        fields["password"]?.firstOrNull()?.let { tilPassword.error = it }
                    } else {
                        Snackbar.make(btnRegister, result.message, Snackbar.LENGTH_LONG).show()
                    }
                }
            }
        }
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
