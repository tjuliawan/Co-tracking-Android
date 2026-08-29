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

    suspend fun branches(companyCode: String): Resource<List<BranchDto>> =
        caller.safeCall { caller.api.branches(companyCode) }

    /**
     * Login driver pakai `usr_loginname` + password saja.
     * Area (rec_areacode/rec_comcode) di-resolve server dari kolom user
     * dan dikembalikan via [LoginData.user] untuk disimpan ke session.
     */
    suspend fun login(loginname: String, password: String): Resource<LoginData> {
        val result = caller.safeCall {
            caller.api.login(LoginRequest(loginname, password))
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

    suspend fun updatePassword(newPassword: String): Resource<Unit> {
        val result = caller.safeCallVoid {
            caller.api.updatePassword(
                com.example.coatracking.data.remote.DriverHubApi.UpdatePasswordRequest(newPassword)
            )
        }
        if (result is Resource.Success) {
            val token = session.getToken() ?: return result
            session.saveAuth(
                token = token,
                userId = session.getUserId(),
                areaCode = session.getAreaCode(),
                comCode = session.getComCode(),
                companyCode = session.getCompanyCode(),
                poolId = session.getPoolId(),
                isPasswordExpired = false
            )
        }
        return result
    }

    suspend fun logout(): Resource<Unit> {
        val result = caller.safeCallVoid { caller.api.logout() }
        // Apapun hasilnya, hapus session lokal supaya user pasti keluar.
        session.clearSession()
        return result
    }

    private fun persist(data: LoginData) {
        val user = data.user
        val branch = user.branch
        val company = user.company
        session.saveSession(
            company = company?.companyDesc.orEmpty(),
            branch = branch?.cabDesc.orEmpty(),
            username = user.usrLoginname,
            rememberMe = true
        )
        session.saveAuth(
            token = data.token,
            userId = user.id,
            areaCode = user.recAreacode.orEmpty(),
            comCode = user.recComcode.orEmpty(),
            companyCode = company?.companyCode.orEmpty(),
            poolId = null,
            isPasswordExpired = user.isPasswordExpired
        )
    }
}
