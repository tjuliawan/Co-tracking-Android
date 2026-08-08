package com.example.coatracking.data.remote

import com.squareup.moshi.Json
import com.example.coatracking.data.remote.dto.ApiEnvelope
import com.example.coatracking.data.remote.dto.BranchDto
import com.example.coatracking.data.remote.dto.CheckinRequest
import com.example.coatracking.data.remote.dto.CheckinResponse
import com.example.coatracking.data.remote.dto.CompanyDto
import com.example.coatracking.data.remote.dto.DriverInOutStatusDto
import com.example.coatracking.data.remote.dto.LoginData
import com.example.coatracking.data.remote.dto.LoginRequest
import com.example.coatracking.data.remote.dto.RegisterData
import com.example.coatracking.data.remote.dto.RegisterRequest
import com.example.coatracking.data.remote.dto.ScanCloseRequest
import com.example.coatracking.data.remote.dto.ScanOpenRequest
import com.example.coatracking.data.remote.dto.SpkDto
import com.example.coatracking.data.remote.dto.SpkEventRequest
import com.example.coatracking.data.remote.dto.SpkEventResponse
import com.example.coatracking.data.remote.dto.SkipCheckinResponse
import com.example.coatracking.data.remote.dto.SpkProofData
import com.example.coatracking.data.remote.dto.SpkBbmDto
import com.example.coatracking.data.remote.dto.SpkBbmRequest
import com.example.coatracking.data.remote.dto.SpkCloseRequestDto
import com.example.coatracking.data.remote.dto.SpkCreateCloseRequestBody
import com.example.coatracking.data.remote.dto.SpkScanCloseRequest
import com.example.coatracking.data.remote.dto.SpkScanOpenRequest
import com.example.coatracking.data.remote.dto.TrackingBatchRequest
import com.example.coatracking.data.remote.dto.UserDto
import com.example.coatracking.data.remote.dto.WorkOrderDto
import com.example.coatracking.data.remote.dto.WorkOrderEventDto
import com.example.coatracking.data.remote.dto.WorkOrderEventRequest
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Endpoint backend Driver_Hub. Base URL: `<host>/api/v1/driver-hub/`.
 *
 * Sumber kebenaran: docs/API.md di repo Android (mirror dari backend Laravel).
 *
 * Endpoint yang diberi tag `// TODO backend` belum ada di server (lihat
 * §8 Roadmap pada API.md). Tetap dideklarasi agar Activity tinggal pakai
 * begitu rilis.
 */
interface DriverHubApi {

    // ---------- Lookup (public) ----------

    @GET("companies")
    suspend fun companies(): ApiEnvelope<List<CompanyDto>>

    /**
     * Branch lookup. Param `company_code` adalah `ms_company.company_code`
     * (mis. "PT. HGS"). Pakai query string karena value mengandung titik
     * + spasi yang menyulitkan path segment.
     */
    @GET("branches")
    suspend fun branches(@Query("company_code") companyCode: String): ApiEnvelope<List<BranchDto>>

    /** In-app update check. `data` null kalau belum ada rilis terdaftar di server. */
    @GET("app-version")
    suspend fun appVersion(): ApiEnvelope<com.example.coatracking.data.remote.dto.AppVersionDto>

    // ---------- Auth ----------

    @POST("auth/login")
    suspend fun login(@Body body: LoginRequest): ApiEnvelope<LoginData>

    data class UpdatePasswordRequest(@Json(name = "new_password") val newPassword: String)

    @POST("auth/update-password")
    suspend fun updatePassword(@Body body: UpdatePasswordRequest): ApiEnvelope<Any?>

    @POST("auth/register")
    suspend fun register(@Body body: RegisterRequest): ApiEnvelope<RegisterData>

    @GET("auth/me")
    suspend fun me(): ApiEnvelope<UserDto>

    @POST("auth/logout")
    suspend fun logout(): ApiEnvelope<Any?>

    // ---------- Work Orders ----------

    /** List SPK yang relevan untuk driver login. */
    @GET("work-orders")
    suspend fun listWorkOrders(
        @Query("mine") mine: String = "available",
        @Query("status") status: String? = null
    ): ApiEnvelope<List<WorkOrderDto>>

    /** Detail SPK (path `trips/{id}` per spec backend). */
    @GET("trips/{id}")
    suspend fun getWorkOrder(@Path("id") id: Long): ApiEnvelope<WorkOrderDto>

    // ---------- Events / Scan / Tracking ----------
    // Berikut belum tersedia di backend (Roadmap §8 API.md).
    // Path mengikuti rencana di docs agar siap pakai.

    // TODO backend: POST /trips/scan-open  (resolve SPK dari qr_token / manual_code)
    @POST("trips/scan-open")
    suspend fun scanOpen(
        @Body body: ScanOpenRequest
    ): ApiEnvelope<WorkOrderDto>

    // TODO backend: POST /trips/{id}/events/scan-close
    @POST("trips/{id}/events/scan-close")
    suspend fun scanClose(
        @Path("id") workOrderId: Long,
        @Body body: ScanCloseRequest
    ): ApiEnvelope<WorkOrderDto>

    // TODO backend: POST /trips/{id}/events
    @POST("trips/{id}/events")
    suspend fun postEvent(
        @Path("id") workOrderId: Long,
        @Body body: WorkOrderEventRequest
    ): ApiEnvelope<WorkOrderEventDto>

    // TODO backend: POST /trips/{id}/events (multipart)
    @Multipart
    @POST("trips/{id}/events")
    suspend fun postEventWithProof(
        @Path("id") workOrderId: Long,
        @Part("event_type") eventType: RequestBody,
        @Part("lat") lat: RequestBody,
        @Part("lng") lng: RequestBody,
        @Part("location_label") locationLabel: RequestBody?,
        @Part("surat_jalan_no") suratJalanNo: RequestBody?,
        @Part("tanda_terima_no") tandaTerimaNo: RequestBody?,
        @Part("qty_full") qtyFull: RequestBody?,
        @Part("qty_empty") qtyEmpty: RequestBody?,
        @Part("notes") notes: RequestBody?,
        @Part photo: MultipartBody.Part?,
        @Part signature: MultipartBody.Part?
    ): ApiEnvelope<WorkOrderEventDto>

    // TODO backend: POST /trips/{id}/locations  (batch GPS)
    @POST("trips/{id}/locations")
    suspend fun postTrackingBatch(
        @Path("id") workOrderId: Long,
        @Body body: TrackingBatchRequest
    ): ApiEnvelope<Any?>

    // ---------- SPK modern (drv_tr_spk) ----------

    /** Status gerbang Home: perlu check-in? sedang bawa SPK aktif? */
    @GET("inout/status")
    suspend fun inoutStatus(): ApiEnvelope<DriverInOutStatusDto>

    /** Check-in driver di pool (scan QR Pool) sebelum boleh ambil SPK baru. */
    @POST("inout/checkin")
    suspend fun inoutCheckin(@Body body: CheckinRequest): CheckinResponse

    /** Driver pilih "Nanti Saja" di modal checkin. */
    @POST("inout/skip")
    suspend fun inoutSkip(): SkipCheckinResponse

    /** Daftar SPK milik driver yang login. */
    @GET("spk")
    suspend fun spkList(
        @Query("status") status: String? = null
    ): ApiEnvelope<List<SpkDto>>

    /** Detail SPK by code (mis. "SPK-20260513-665D7F"). */
    @GET("spk/{code}")
    suspend fun spkShow(@Path("code") code: String): ApiEnvelope<SpkDto>

    /**
     * Konfirmasi titik (event) dengan validasi radius 30 m di server.
     * Event: `arrived_pabrik | loaded | arrived_depo | unloaded`.
     * Field bukti (`surat_jalan_no` saat loaded, `tanda_terima_no` saat
     * unloaded, `qty_full`, `qty_empty`) opsional di sini — file foto/ttd
     * dikirim terpisah via [spkUploadProof].
     */
    @POST("spk/{code}/event")
    suspend fun spkEvent(
        @Path("code") code: String,
        @Body body: SpkEventRequest
    ): SpkEventResponse

    /**
     * Scan-open: driver klaim SPK di pool.
     * Body cukup `qr_token` ATAU `manual_code`. Server validasi geofence pool
     * 200 m, expiry, suggested/allow_reassign.
     */
    @POST("spk/scan-open")
    suspend fun spkScanOpen(@Body body: SpkScanOpenRequest): SpkEventResponse

    /**
     * Scan-close: driver tutup SPK di pool setelah event `unloaded`.
     * `qr_token` di body harus cocok dengan SPK milik driver.
     */
    @POST("spk/{code}/scan-close")
    suspend fun spkScanClose(
        @Path("code") code: String,
        @Body body: SpkScanCloseRequest
    ): SpkEventResponse

    /**
     * Upload bukti (foto / TTD) untuk satu event SPK. Multipart.
     * `type` = "photo" atau "signature".
     */
    @Multipart
    @POST("spk/{code}/event/{eventId}/proof")
    suspend fun spkUploadProof(
        @Path("code") code: String,
        @Path("eventId") eventId: Long,
        @Part file: MultipartBody.Part,
        @Part("type") type: RequestBody
    ): ApiEnvelope<SpkProofData>

    /**
     * Submit pengisian BBM di SPBU. Setelah ini, driver baru bisa
     * konfirmasi event `left_spbu` (server cek SpkBbm pending/approved).
     */
    @POST("spk/{code}/bbm")
    suspend fun spkStoreBbm(
        @Path("code") code: String,
        @Body body: SpkBbmRequest
    ): ApiEnvelope<SpkBbmDto>

    /**
     * Submit batch GPS tracking untuk SPK ini.
     */
    @POST("spk/{code}/locations")
    suspend fun spkStoreTrackingBatch(
        @Path("code") code: String,
        @Body body: TrackingBatchRequest
    ): ApiEnvelope<Any?>

    /**
     * Ajukan permintaan force-close SPK (CO tracking belum selesai).
     * Idempotent: jika sudah ada pending request, kembalikan yang ada.
     */
    @POST("spk/{code}/close-request")
    suspend fun spkCreateCloseRequest(
        @Path("code") code: String,
        @Body body: SpkCreateCloseRequestBody
    ): ApiEnvelope<SpkCloseRequestDto>

    /** Polling status permintaan close terakhir untuk SPK ini. */
    @GET("spk/{code}/close-request/status")
    suspend fun spkCloseRequestStatus(
        @Path("code") code: String
    ): ApiEnvelope<SpkCloseRequestDto>
}
