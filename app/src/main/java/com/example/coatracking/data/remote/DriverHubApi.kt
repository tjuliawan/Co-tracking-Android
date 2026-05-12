package com.example.coatracking.data.remote

import com.example.coatracking.data.remote.dto.ApiEnvelope
import com.example.coatracking.data.remote.dto.BranchDto
import com.example.coatracking.data.remote.dto.CompanyDto
import com.example.coatracking.data.remote.dto.LoginData
import com.example.coatracking.data.remote.dto.LoginRequest
import com.example.coatracking.data.remote.dto.RegisterData
import com.example.coatracking.data.remote.dto.RegisterRequest
import com.example.coatracking.data.remote.dto.ScanCloseRequest
import com.example.coatracking.data.remote.dto.ScanOpenRequest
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

    @GET("companies/{id}/branches")
    suspend fun branches(@Path("id") companyId: Long): ApiEnvelope<List<BranchDto>>

    // ---------- Auth ----------

    @POST("auth/login")
    suspend fun login(@Body body: LoginRequest): ApiEnvelope<LoginData>

    @POST("auth/register")
    suspend fun register(@Body body: RegisterRequest): ApiEnvelope<RegisterData>

    @GET("auth/me")
    suspend fun me(): ApiEnvelope<UserDto>

    @POST("auth/logout")
    suspend fun logout(): ApiEnvelope<Unit?>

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
    ): ApiEnvelope<Unit?>
}
