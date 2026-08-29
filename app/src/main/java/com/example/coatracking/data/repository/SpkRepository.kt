package com.example.coatracking.data.repository

import com.example.coatracking.SessionManager
import com.example.coatracking.data.Resource
import com.example.coatracking.data.remote.dto.SpkDto
import com.example.coatracking.data.remote.dto.SpkBbmDto
import com.example.coatracking.data.remote.dto.SpkBbmRequest
import com.example.coatracking.data.remote.dto.SpkCloseRequestDto
import com.example.coatracking.data.remote.dto.SpkCreateCloseRequestBody
import com.example.coatracking.data.remote.dto.SpkEventRequest
import com.example.coatracking.data.remote.dto.SpkEventResponse
import com.example.coatracking.data.remote.dto.SpkScanCloseRequest
import com.example.coatracking.data.remote.dto.SpkScanOpenRequest
import com.example.coatracking.data.remote.dto.TrackingBatchRequest
import com.example.coatracking.data.remote.dto.TrackingPointDto
import org.json.JSONException
import org.json.JSONObject
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.File
import java.io.IOException

/**
 * Repository untuk SPK modern (drv_tr_spk).
 *
 * Endpoint:
 *   GET  /spk                              → [list]
 *   GET  /spk/{code}                       → [detail]
 *   POST /spk/scan-open                    → [scanOpen]
 *   POST /spk/{code}/scan-close            → [scanClose]
 *   POST /spk/{code}/event                 → [confirmEvent]
 *   POST /spk/{code}/event/{eventId}/proof → [uploadProof] (multipart)
 */
class SpkRepository(session: SessionManager) {

    private val caller = ApiCaller(session)

    suspend fun list(status: String? = null): Resource<List<SpkDto>> =
        caller.safeCall { caller.api.spkList(status) }

    suspend fun detail(code: String): Resource<SpkDto> =
        caller.safeCall { caller.api.spkShow(code) }

    suspend fun scanOpen(
        qrToken: String?,
        manualCode: String?,
        latitude: Double,
        longitude: Double,
        vehicleCode: String? = null,
    ): SpkEventResult = invokeSpkCall {
        caller.api.spkScanOpen(
            SpkScanOpenRequest(
                qrToken = qrToken?.takeIf { it.isNotBlank() },
                manualCode = manualCode?.takeIf { it.isNotBlank() },
                latitude = latitude,
                longitude = longitude,
                vehicleCode = vehicleCode?.takeIf { it.isNotBlank() },
            )
        )
    }

    suspend fun scanClose(
        code: String,
        qrToken: String,
        latitude: Double,
        longitude: Double,
        note: String? = null,
    ): SpkEventResult = invokeSpkCall {
        caller.api.spkScanClose(
            code,
            SpkScanCloseRequest(
                qrToken = qrToken,
                latitude = latitude,
                longitude = longitude,
                note = note,
            )
        )
    }

    suspend fun confirmEvent(
        code: String,
        event: String,
        latitude: Double,
        longitude: Double,
        note: String? = null,
        suratJalanNo: String? = null,
        tandaTerimaNo: String? = null,
        qtyFull: Double? = null,
        qtyEmpty: Double? = null,
    ): SpkEventResult = invokeSpkCall {
        caller.api.spkEvent(
            code,
            SpkEventRequest(
                event = event,
                latitude = latitude,
                longitude = longitude,
                note = note,
                suratJalanNo = suratJalanNo,
                tandaTerimaNo = tandaTerimaNo,
                qtyFull = qtyFull,
                qtyEmpty = qtyEmpty,
            )
        )
    }

    /** Upload bukti foto/TTD. `type` = "photo" atau "signature". */
    suspend fun uploadProof(
        code: String,
        eventId: Long,
        file: File,
        type: String,
    ): Resource<Unit> {
        return try {
            val mime = (guessMime(file) ?: "image/jpeg").toMediaTypeOrNull()
            val body = file.asRequestBody(mime)
            val part = MultipartBody.Part.createFormData("file", file.name, body)
            val typeRb = type.toRequestBody("text/plain".toMediaTypeOrNull())
            val resp = caller.api.spkUploadProof(code, eventId, part, typeRb)
            if (resp.success) Resource.Success(Unit)
            else Resource.Error(resp.message ?: "Gagal upload bukti.", code = 0)
        } catch (e: HttpException) {
            val raw = try { e.response()?.errorBody()?.string() } catch (_: Exception) { null }
            val msg = parseErrorMessage(raw) ?: "HTTP ${e.code()}"
            Resource.Error(msg, code = e.code())
        } catch (e: IOException) {
            Resource.Error("Tidak ada koneksi.", code = 0)
        } catch (e: Exception) {
            Resource.Error(e.message ?: "Kesalahan tidak diketahui.", code = 0)
        }
    }

    /**
     * Submit pengisian BBM di SPBU. Driver mengirim spbu_code (titik SPBU
     * di rute), jenis BBM, liter, harga/liter, dan opsional km kendaraan.
     * Server menolak bila status SPK bukan `in_progress` atau last event
     * bukan `arrived_spbu`.
     */
    suspend fun submitBbm(
        code: String,
        spbuCode: String,
        jenisBbm: String,
        liter: Double,
        hargaPerLiter: Double,
        kmMeter: Long? = null,
    ): Resource<SpkBbmDto> = caller.safeCall {
        caller.api.spkStoreBbm(
            code,
            SpkBbmRequest(
                spbuCode = spbuCode,
                jenisBbm = jenisBbm,
                liter = liter,
                hargaPerLiter = hargaPerLiter,
                kmMeter = kmMeter,
            )
        )
    }

    /**
     * Upload batch GPS tracking untuk SPK ini.
     */
    suspend fun uploadTrackingBatch(
        code: String,
        workOrderId: Long,
        points: List<TrackingPointDto>
    ): Resource<Unit> = caller.safeCallVoid {
        caller.api.spkStoreTrackingBatch(
            code,
            TrackingBatchRequest(workOrderId, points)
        )
    }

    suspend fun createCloseRequest(
        code: String,
        reason: String,
        latitude: Double,
        longitude: Double,
    ): Resource<SpkCloseRequestDto> = caller.safeCall {
        caller.api.spkCreateCloseRequest(
            code,
            SpkCreateCloseRequestBody(
                reason = reason,
                latitude = latitude,
                longitude = longitude,
            )
        )
    }

    suspend fun pollCloseRequestStatus(code: String): SpkCloseRequestDto? {
        return when (val result = caller.safeCall { caller.api.spkCloseRequestStatus(code) }) {
            is Resource.Success -> result.data
            is Resource.Error   -> null
        }
    }

    private suspend fun invokeSpkCall(block: suspend () -> SpkEventResponse): SpkEventResult {
        return try {
            val resp = block()
            val data = resp.data
            if (resp.success && data != null) {
                SpkEventResult.Success(spk = data, distanceM = resp.distanceM ?: 0.0)
            } else {
                SpkEventResult.OutOfRange(message = resp.message ?: "Gagal.")
            }
        } catch (e: HttpException) {
            val raw = try { e.response()?.errorBody()?.string() } catch (_: Exception) { null }
            val message = parseErrorMessage(raw) ?: "HTTP ${e.code()}"
            val isIncomplete = parseErrorType(raw) == "incomplete_co_tracking"
            SpkEventResult.OutOfRange(message, isIncompleteCoTracking = isIncomplete)
        } catch (e: IOException) {
            SpkEventResult.OutOfRange("Tidak ada koneksi.")
        } catch (e: Exception) {
            SpkEventResult.OutOfRange(e.message ?: "Kesalahan tidak diketahui.")
        }
    }

    private fun guessMime(file: File): String? = when (file.extension.lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png"         -> "image/png"
        "webp"        -> "image/webp"
        else          -> null
    }

    /**
     * Backend selalu mengirim "message" = pesan error pertama (lihat
     * SpkController — tiap catch(ValidationException) set 'message' dari
     * $e->validator->errors()->first()). Parse pakai JSONObject asli
     * (bukan regex) supaya pesan yang mengandung tanda kutip literal, mis.
     * `Foto bukti pada event "unloaded" belum diunggah.`, tidak terpotong
     * di kutip pertama seperti yang terjadi dengan regex sebelumnya.
     */
    private fun parseErrorMessage(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return try {
            JSONObject(raw).optString("message").takeIf { it.isNotBlank() }
        } catch (e: JSONException) {
            null
        }
    }

    private fun parseErrorType(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return try {
            JSONObject(raw).optString("error_type").takeIf { it.isNotBlank() }
        } catch (e: JSONException) {
            null
        }
    }
}

sealed class SpkEventResult {
    data class Success(val spk: SpkDto, val distanceM: Double) : SpkEventResult()
    data class OutOfRange(
        val message: String,
        val isIncompleteCoTracking: Boolean = false
    ) : SpkEventResult()
}
