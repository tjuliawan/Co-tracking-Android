package com.example.coatracking.data.repository

import com.example.coatracking.SessionManager
import com.example.coatracking.data.Resource
import com.example.coatracking.data.remote.dto.CheckinRequest
import com.example.coatracking.data.remote.dto.CheckinData
import com.example.coatracking.data.remote.dto.DriverInOutStatusDto
import org.json.JSONException
import org.json.JSONObject
import retrofit2.HttpException
import java.io.IOException

/**
 * Repository check-in/out driver (drv_inout_controll).
 *
 * Endpoint:
 *   GET  /inout/status   → [status]
 *   POST /inout/checkin  → [checkin]
 *   POST /inout/skip     → [skip]
 */
class DriverInOutRepository(session: SessionManager) {

    private val caller = ApiCaller(session)

    suspend fun status(): Resource<DriverInOutStatusDto> =
        caller.safeCall { caller.api.inoutStatus() }

    /** Driver pilih "Nanti Saja" — tidak ada geofence, cukup catat & lanjut. */
    suspend fun skip(): Resource<Unit> {
        return try {
            val resp = caller.api.inoutSkip()
            if (resp.success) Resource.Success(Unit)
            else Resource.Error(resp.message ?: "Gagal.")
        } catch (e: HttpException) {
            val raw = try { e.response()?.errorBody()?.string() } catch (_: Exception) { null }
            Resource.Error(parseErrorMessage(raw) ?: "HTTP ${e.code()}")
        } catch (e: IOException) {
            Resource.Error("Tidak ada koneksi.")
        } catch (e: Exception) {
            Resource.Error(e.message ?: "Kesalahan tidak diketahui.")
        }
    }

    suspend fun checkin(
        poolCode: String,
        latitude: Double,
        longitude: Double,
    ): CheckinResult {
        return try {
            val resp = caller.api.inoutCheckin(
                CheckinRequest(poolCode = poolCode, latitude = latitude, longitude = longitude)
            )
            val data = resp.data
            if (resp.success && data != null) {
                CheckinResult.Success(data = data, distanceM = resp.distanceM ?: 0.0)
            } else {
                CheckinResult.OutOfRange(message = resp.message ?: "Gagal.")
            }
        } catch (e: HttpException) {
            val raw = try { e.response()?.errorBody()?.string() } catch (_: Exception) { null }
            val message = parseErrorMessage(raw) ?: "HTTP ${e.code()}"
            CheckinResult.OutOfRange(message)
        } catch (e: IOException) {
            CheckinResult.OutOfRange("Tidak ada koneksi.")
        } catch (e: Exception) {
            CheckinResult.OutOfRange(e.message ?: "Kesalahan tidak diketahui.")
        }
    }

    private fun parseErrorMessage(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return try {
            JSONObject(raw).optString("message").takeIf { it.isNotBlank() }
        } catch (e: JSONException) {
            null
        }
    }
}

sealed class CheckinResult {
    data class Success(val data: CheckinData, val distanceM: Double) : CheckinResult()
    data class OutOfRange(val message: String) : CheckinResult()
}
