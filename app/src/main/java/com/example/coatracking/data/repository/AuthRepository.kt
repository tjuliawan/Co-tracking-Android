package com.example.coatracking.data.repository

import com.example.coatracking.SessionManager
import com.example.coatracking.data.Resource
import com.example.coatracking.data.remote.dto.BranchDto
import com.example.coatracking.data.remote.dto.CompanyDto
import com.example.coatracking.data.remote.dto.LoginData
import com.example.coatracking.data.remote.dto.LoginRequest
import com.example.coatracking.data.remote.dto.RegisterData
import com.example.coatracking.data.remote.dto.RegisterRequest
import com.example.coatracking.data.remote.dto.UserDto

/**
 * Wrapper untuk endpoint Auth + lookup company/branch.
 * Setelah login sukses, otomatis simpan token + user info ke [SessionManager].
 */
class AuthRepository(private val session: SessionManager) {

    private val caller = ApiCaller(session)

    suspend fun companies(): Resource<List<CompanyDto>> =
        caller.safeCall { caller.api.companies() }

    suspend fun branches(companyId: Long): Resource<List<BranchDto>> =
        caller.safeCall { caller.api.branches(companyId) }

    suspend fun login(branchId: Long, username: String, password: String): Resource<LoginData> {
        val result = caller.safeCall {
            caller.api.login(LoginRequest(branchId, username, password))
        }
        if (result is Resource.Success) {
            persist(result.data)
        }
        return result
    }

    suspend fun register(req: RegisterRequest): Resource<RegisterData> =
        caller.safeCall { caller.api.register(req) }

    suspend fun me(): Resource<UserDto> =
        caller.safeCall { caller.api.me() }

    suspend fun logout(): Resource<Unit> {
        val result = caller.safeCallVoid { caller.api.logout() }
        // Apapun hasilnya, hapus session lokal supaya user pasti keluar.
        session.clearSession()
        return result
    }

    private fun persist(data: LoginData) {
        val user = data.user
        val branch = user.branch
        val company = branch?.company
        session.saveSession(
            company = company?.name.orEmpty(),
            branch = branch?.name.orEmpty(),
            username = user.username,
            rememberMe = true
        )
        session.saveAuth(
            token = data.token,
            userId = user.id,
            branchId = branch?.id ?: 0L,
            poolId = null
        )
    }
}
