package com.example.coatracking.data.repository

import com.example.coatracking.SessionManager
import com.example.coatracking.data.Resource
import com.example.coatracking.data.remote.ApiClient
import com.example.coatracking.data.remote.DriverHubApi
import com.example.coatracking.data.remote.dto.ApiEnvelope
import com.example.coatracking.data.remote.dto.LaravelValidationError
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import retrofit2.HttpException
import java.io.IOException

/**
 * Helper umum: jalankan suspend call ke API dan map ke [Resource].
 * Menangani envelope sukses + error 422 Laravel + IOException.
 */
internal class ApiCaller(private val session: SessionManager) {

    val api: DriverHubApi = ApiClient.get(session)

    suspend fun <T> safeCall(block: suspend () -> ApiEnvelope<T>): Resource<T> {
        return try {
            val envelope = block()
            val data = envelope.data
            if (envelope.success && data != null) {
                Resource.Success(data)
            } else {
                Resource.Error(
                    message = envelope.message ?: "Permintaan gagal",
                    fieldErrors = envelope.errors
                )
            }
        } catch (e: HttpException) {
            mapHttpError(e)
        } catch (e: IOException) {
            Resource.Error(message = "Tidak ada koneksi atau server tidak merespons")
        } catch (e: Exception) {
            Resource.Error(message = e.message ?: "Terjadi kesalahan")
        }
    }

    /** Versi untuk endpoint yang sukses tanpa payload `data` (mis. logout, batch). */
    suspend fun safeCallVoid(block: suspend () -> ApiEnvelope<*>): Resource<Unit> {
        return try {
            val envelope = block()
            if (envelope.success) {
                Resource.Success(Unit)
            } else {
                Resource.Error(
                    message = envelope.message ?: "Permintaan gagal",
                    fieldErrors = envelope.errors
                )
            }
        } catch (e: HttpException) {
            mapHttpError(e)
        } catch (e: IOException) {
            Resource.Error(message = "Tidak ada koneksi atau server tidak merespons")
        } catch (e: Exception) {
            Resource.Error(message = e.message ?: "Terjadi kesalahan")
        }
    }

    private fun mapHttpError(e: HttpException): Resource.Error {
        val raw = try {
            e.response()?.errorBody()?.string()
        } catch (_: Exception) {
            null
        }
        if (raw.isNullOrBlank()) {
            return Resource.Error("HTTP ${e.code()}: ${e.message()}", code = e.code())
        }
        val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()

        // Bentuk 1 — envelope standard `{success,data,message,errors}`
        try {
            val envType = Types.newParameterizedType(ApiEnvelope::class.java, Any::class.java)
            val parsed = moshi.adapter<ApiEnvelope<Any>>(envType).fromJson(raw)
            if (parsed?.success == false || parsed?.message != null) {
                return Resource.Error(
                    message = parsed.message ?: defaultMessageFor(e.code()),
                    code = e.code(),
                    fieldErrors = parsed.errors
                )
            }
        } catch (_: Exception) { /* fallthrough */ }

        // Bentuk 2 — Laravel validation 422 `{message, errors:{field:[...]}}`
        try {
            val parsed = moshi.adapter(LaravelValidationError::class.java).fromJson(raw)
            if (parsed?.errors != null || parsed?.message != null) {
                return Resource.Error(
                    message = parsed.message ?: defaultMessageFor(e.code()),
                    code = e.code(),
                    fieldErrors = parsed.errors
                )
            }
        } catch (_: Exception) { /* fallthrough */ }

        return Resource.Error(defaultMessageFor(e.code()), code = e.code())
    }

    private fun defaultMessageFor(code: Int): String = when (code) {
        401 -> "Sesi habis, silakan login ulang."
        403 -> "Akun belum aktif atau tidak diizinkan."
        404 -> "Data tidak ditemukan."
        422 -> "Data tidak valid."
        in 500..599 -> "Server bermasalah, coba lagi nanti."
        else -> "HTTP $code"
    }
}
