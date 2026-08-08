package com.example.coatracking.data.remote.dto

import com.squareup.moshi.Json

/**
 * Envelope standar response Driver_Hub backend:
 * `{ success, data, message, errors }`.
 *
 * Validation error 422 dari Laravel TIDAK pakai envelope ini — gunakan
 * [LaravelValidationError] saat parsing errorBody pada HTTP 422.
 */
data class ApiEnvelope<T>(
    val success: Boolean = true,
    val data: T? = null,
    val message: String? = null,
    val errors: Map<String, List<String>>? = null
)

/** Bentuk error 422 default Laravel. */
data class LaravelValidationError(
    val message: String? = null,
    val errors: Map<String, List<String>>? = null
)

// ---------- Auth ----------

/**
 * Company = `ms_company` (legacy lookup table di MS SQL server).
 * `company_code` adalah PK string (mis. "PT. HGS").
 */
data class CompanyDto(
    @Json(name = "company_code") val companyCode: String,
    @Json(name = "company_desc") val companyDesc: String
)

/**
 * Branch (cabang) = `ms_cabang` (legacy lookup table).
 * `cab_code` adalah PK string (mis. "0000"); `cab_compcode` = FK ke
 * `ms_company.company_code`.
 */
data class BranchDto(
    @Json(name = "cab_code") val cabCode: String,
    @Json(name = "cab_desc") val cabDesc: String,
    @Json(name = "cab_compcode") val cabCompcode: String,
    @Json(name = "cab_add_city") val cabAddCity: String? = null
)

data class LoginRequest(
    @Json(name = "usr_loginname") val usrLoginname: String,
    val password: String
)

data class LoginData(
    val token: String,
    val user: UserDto
)

/**
 * UserDto sekarang mengikuti skema baru `drvhub_users` setelah rename:
 * `usr_loginname / usr_loginemail / usr_rolecode / rec_status (1|0) /
 * rec_areacode (cab_code) / rec_comcode (cab_desc)`.
 *
 * `branch` & `company` di-resolve di server dari `ms_cabang` + `ms_company`.
 */
data class UserDto(
    val id: Long,
    @Json(name = "usr_loginname") val usrLoginname: String,
    @Json(name = "usr_loginemail") val usrLoginemail: String? = null,
    @Json(name = "usr_rolecode") val usrRolecode: String,
    @Json(name = "rec_status") val recStatus: Int = 1,
    @Json(name = "rec_areacode") val recAreacode: String? = null,
    @Json(name = "rec_comcode") val recComcode: String? = null,
    @Json(name = "usr_nomor_rekening") val usrNomorRekening: String? = null,
    @Json(name = "is_password_expired") val isPasswordExpired: Boolean = false,
    @Json(name = "drv_phone_drt") val drvPhoneDrt: String? = null,
    @Json(name = "drv_license") val drvLicense: String? = null,
    @Json(name = "drv_license_expire") val drvLicenseExpire: String? = null,
    val branch: BranchDto? = null,
    val company: CompanyDto? = null
)

data class RegisterRequest(
    @Json(name = "company_code") val companyCode: String,
    @Json(name = "rec_areacode") val recAreacode: String,
    @Json(name = "usr_loginname") val usrLoginname: String,
    @Json(name = "usr_loginemail") val usrLoginemail: String,
    val password: String,
    @Json(name = "password_confirmation") val passwordConfirmation: String
)

data class RegisterData(
    val id: Long,
    @Json(name = "usr_loginname") val usrLoginname: String
)

// ---------- Work Order / SPK ----------

data class WorkOrderDto(
    val id: Long,
    val code: String,
    @Json(name = "qr_token") val qrToken: String? = null,
    @Json(name = "manual_code") val manualCode: String? = null,
    val status: String,
    @Json(name = "route_summary") val routeSummary: String? = null,
    @Json(name = "required_truck_type") val requiredTruckType: String? = null,
    @Json(name = "allow_reassign") val allowReassign: Boolean = false,
    @Json(name = "issued_at") val issuedAt: String? = null,
    @Json(name = "expires_at") val expiresAt: String? = null,
    @Json(name = "accepted_at") val acceptedAt: String? = null,
    @Json(name = "closed_at") val closedAt: String? = null,
    val pool: PoolDto? = null,
    @Json(name = "suggested_driver") val suggestedDriver: SuggestedDriverDto? = null,
    @Json(name = "suggested_truck") val suggestedTruck: SuggestedTruckDto? = null,
    val delivery: DeliveryDto? = null,
    val issuer: SuggestedDriverDto? = null,
    val events: List<WorkOrderEventDto>? = null
)

data class PoolDto(
    val id: Long,
    val code: String? = null,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    @Json(name = "radius_m") val radiusM: Int = 200
)

data class SuggestedDriverDto(
    val id: Long,
    @Json(name = "usr_loginname") val usrLoginname: String? = null
)

data class SuggestedTruckDto(
    val id: Long,
    @Json(name = "plate_number") val plateNumber: String,
    @Json(name = "truck_type") val truckType: String? = null
)

data class DeliveryDto(
    val id: Long,
    val code: String? = null,
    val type: String,
    val status: String,
    @Json(name = "scheduled_at") val scheduledAt: String? = null,
    val pickup: LocationDto? = null,
    val drop: LocationDto? = null,
    val items: List<DeliveryItemDto>? = null
)

data class LocationDto(
    @Json(name = "customer_id") val customerId: Long? = null,
    val label: String? = null,
    val address: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    @Json(name = "contact_name") val contactName: String? = null,
    @Json(name = "contact_phone") val contactPhone: String? = null
)

data class DeliveryItemDto(
    val id: Long? = null,
    val sku: String? = null,
    @Json(name = "item_name") val itemName: String,
    val quantity: Int,
    @Json(name = "weight_kg") val weightKg: Double? = null,
    val notes: String? = null
)

// ---------- Events (placeholder, endpoint backend masih roadmap) ----------

data class ScanOpenRequest(
    @Json(name = "qr_token") val qrToken: String? = null,
    @Json(name = "manual_code") val manualCode: String? = null,
    val lat: Double,
    val lng: Double,
    @Json(name = "claimed_truck_id") val claimedTruckId: Long? = null
)

data class ScanCloseRequest(
    @Json(name = "qr_token") val qrToken: String? = null,
    @Json(name = "manual_code") val manualCode: String? = null,
    val lat: Double,
    val lng: Double
)

data class WorkOrderEventRequest(
    @Json(name = "event_type") val eventType: String,
    val lat: Double,
    val lng: Double,
    @Json(name = "location_label") val locationLabel: String? = null,
    val notes: String? = null
)

data class WorkOrderEventDto(
    val id: Long,
    @Json(name = "event_type") val eventType: String,
    val lat: Double? = null,
    val lng: Double? = null,
    @Json(name = "location_label") val locationLabel: String? = null,
    @Json(name = "surat_jalan_no") val suratJalanNo: String? = null,
    @Json(name = "tanda_terima_no") val tandaTerimaNo: String? = null,
    @Json(name = "qty_full") val qtyFull: Int? = null,
    @Json(name = "qty_empty") val qtyEmpty: Int? = null,
    @Json(name = "photo_url") val photoUrl: String? = null,
    @Json(name = "signature_url") val signatureUrl: String? = null,
    val notes: String? = null,
    @Json(name = "created_at") val createdAt: String? = null
)

data class TrackingBatchRequest(
    @Json(name = "work_order_id") val workOrderId: Long,
    val points: List<TrackingPointDto>
)

data class TrackingPointDto(
    val lat: Double,
    val lng: Double,
    val accuracy: Float? = null,
    val speed: Float? = null,
    val bearing: Float? = null,
    @Json(name = "recorded_at") val recordedAt: String
)

// ---------- SPK modern (drv_tr_spk) ----------

/**
 * SPK row dari backend modern.
 * Koordinat asal/tujuan ada di nested [SpkDestinationDto] (resolved server-side
 * dari drv_ms_destination → drv_ms_longlat). 30m radius check terjadi di server.
 */
data class SpkDto(
    val id: Long,
    @Json(name = "drv_spk_code")     val drvSpkCode: String,
    @Json(name = "drv_dn_code")      val drvDnCode: String? = null,
    @Json(name = "drv_spk_date")     val drvSpkDate: String? = null,
    @Json(name = "drv_date_start")   val drvDateStart: String? = null,
    @Json(name = "drv_date_end")     val drvDateEnd: String? = null,
    @Json(name = "drv_vehicle_code") val drvVehicleCode: String? = null,
    @Json(name = "drv_status")            val drvStatus: String,
    @Json(name = "drv_close_type")        val drvCloseType: String? = null,
    @Json(name = "drv_cancel_reason")     val drvCancelReason: String? = null,
    @Json(name = "drv_note")             val drvNote: String? = null,
    @Json(name = "drv_nomor_rekening")   val drvNomorRekening: String? = null,
    @Json(name = "drv_wajib_bbm")        val drvWajibBbm: Boolean = true,
    @Json(name = "rec_areacode")     val recAreacode: String? = null,
    @Json(name = "rec_comcode")      val recComcode: String? = null,
    val driver: SpkDriverDto? = null,
    val from: SpkDestinationDto? = null,
    val dest: SpkDestinationDto? = null,
    val route: SpkRouteDto? = null,
    val meta: SpkMetaDto? = null,
    val events: List<SpkEventDto>? = null,
    val items: List<SpkItemDto>? = null,
    @Json(name = "bbm_logs") val bbmLogs: List<SpkBbmDto>? = null,
    @Json(name = "close_request") val closeRequest: SpkCloseRequestDto? = null
)

/**
 * Master route (drv_ms_route) — sequence titik (longlat-based). Server
 * mengisi [points] dengan titik non-null, urut menaik (1..6).
 *
 * `hasFuelStop` / `fuelStops` dihasilkan server untuk menandai apakah
 * rute melewati 1+ titik bertipe SPBU. Handheld pakai ini untuk
 * memutuskan apakah step "Sampai SPBU → isi BBM → Keluar SPBU" perlu
 * muncul di state machine.
 */
data class SpkRouteDto(
    @Json(name = "route_vhcl_code")  val routeVhclCode: String,
    @Json(name = "drv_route_desc")   val drvRouteDesc: String? = null,
    val points: List<SpkRoutePointDto> = emptyList(),
    @Json(name = "has_fuel_stop")    val hasFuelStop: Boolean = false,
    @Json(name = "fuel_stops")       val fuelStops: List<SpkLonglatDto> = emptyList(),
    @Json(name = "spbu_after_depo")  val spbuAfterDepo: Boolean = false,
)

data class SpkRoutePointDto(
    val index: Int,
    val longlat: SpkLonglatDto? = null
)

data class SpkLonglatDto(
    @Json(name = "drv_code_longlat") val drvCodeLonglat: String,
    @Json(name = "drv_codedesc")     val drvCodedesc: String? = null,
    @Json(name = "drv_name")         val drvName: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val address: String? = null
)

data class SpkMetaDto(
    @Json(name = "qr_token")               val qrToken: String? = null,
    @Json(name = "manual_code")            val manualCode: String? = null,
    @Json(name = "expires_at")             val expiresAt: String? = null,
    @Json(name = "allow_reassign")         val allowReassign: Boolean = false,
    @Json(name = "suggested_driver_id")    val suggestedDriverId: Long? = null,
    @Json(name = "suggested_vehicle_code") val suggestedVehicleCode: String? = null,
    val pool: SpkDestinationDto? = null,
    // true = titik scan awal = titik muat (water tanker / PABRIK→PABRIK).
    // nextStep() melewati 'arrived_pabrik' karena driver sudah ada di sana saat scan_open.
    @Json(name = "scan_point_is_origin")   val scanPointIsOrigin: Boolean = false,
    @Json(name = "accepted_at")            val acceptedAt: String? = null,
    @Json(name = "accept_lat")             val acceptLat: Double? = null,
    @Json(name = "accept_lng")             val acceptLng: Double? = null,
    @Json(name = "closed_at")              val closedAt: String? = null,
    @Json(name = "close_lat")              val closeLat: Double? = null,
    @Json(name = "close_lng")              val closeLng: Double? = null
)

data class SpkEventDto(
    val id: Long,
    val event: String,
    @Json(name = "dest_code")        val destCode: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    @Json(name = "distance_m")       val distanceM: Double? = null,
    @Json(name = "surat_jalan_no")   val suratJalanNo: String? = null,
    @Json(name = "tanda_terima_no")  val tandaTerimaNo: String? = null,
    @Json(name = "qty_full")         val qtyFull: Double? = null,
    @Json(name = "qty_empty")        val qtyEmpty: Double? = null,
    @Json(name = "actor_loginname")  val actorLoginname: String? = null,
    val note: String? = null,
    @Json(name = "created_at")       val createdAt: String? = null
)

data class SpkDriverDto(
    val id: Long,
    @Json(name = "usr_loginname")  val usrLoginname: String? = null,
    @Json(name = "usr_loginemail") val usrLoginemail: String? = null
)

data class SpkDestinationDto(
    // Nullable: backend (SpkResource::presentLonglat) mengisi drv_dest_desc dari
    // drv_tr_longlat.drv_name, yang nullable di DB. Sebelumnya non-null di sini
    // membuat parsing (Moshi) rawan gagal saat titik longlat belum punya nama.
    @Json(name = "drv_dest_code")    val drvDestCode: String? = null,
    @Json(name = "drv_dest_desc")    val drvDestDesc: String? = null,
    @Json(name = "drv_codedesc")     val drvCodedesc: String? = null,
    @Json(name = "drv_code_longlat") val drvCodeLonglat: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val address: String? = null
)

data class SpkItemDto(
    val id: Long? = null,
    @Json(name = "drv_product_code") val drvProductCode: String,
    @Json(name = "drv_product_desc") val drvProductDesc: String? = null,
    @Json(name = "drv_qty_plan")     val drvQtyPlan: Double = 0.0,
    @Json(name = "drv_qty_sent")     val drvQtySent: Double = 0.0,
    @Json(name = "drv_qty_confirm")  val drvQtyConfirm: Double = 0.0,
    @Json(name = "drv_dntype_code")  val drvDntypeCode: String? = null,
    @Json(name = "drv_note")         val drvNote: String? = null
)

data class SpkEventRequest(
    val event: String,
    val latitude: Double,
    val longitude: Double,
    val note: String? = null,
    @Json(name = "surat_jalan_no")   val suratJalanNo: String? = null,
    @Json(name = "tanda_terima_no")  val tandaTerimaNo: String? = null,
    @Json(name = "qty_full")         val qtyFull: Double? = null,
    @Json(name = "qty_empty")        val qtyEmpty: Double? = null
)

data class SpkScanOpenRequest(
    @Json(name = "qr_token")     val qrToken: String? = null,
    @Json(name = "manual_code")  val manualCode: String? = null,
    val latitude: Double,
    val longitude: Double,
    @Json(name = "vehicle_code") val vehicleCode: String? = null
)

data class SpkScanCloseRequest(
    @Json(name = "qr_token") val qrToken: String,
    val latitude: Double,
    val longitude: Double,
    val note: String? = null,
)

data class SpkEventResponse(
    val success: Boolean = true,
    val message: String? = null,
    @Json(name = "distance_m") val distanceM: Double? = null,
    val idempotent: Boolean? = null,
    val data: SpkDto? = null,
    val errors: Map<String, List<String>>? = null,
    @Json(name = "error_type") val errorType: String? = null
)

/** Status gerbang Home: apakah driver perlu check-in / sedang bawa SPK aktif. */
data class DriverInOutStatusDto(
    @Json(name = "has_active_spk")  val hasActiveSpk: Boolean,
    @Json(name = "register_status") val registerStatus: Int,
    @Json(name = "last_spk_status") val lastSpkStatus: String? = null,
    @Json(name = "needs_checkin")   val needsCheckin: Boolean
)

data class CheckinRequest(
    @Json(name = "pool_code") val poolCode: String,
    val latitude: Double,
    val longitude: Double
)

data class CheckinData(
    @Json(name = "register_status")   val registerStatus: Int,
    @Json(name = "checkin_at")        val checkinAt: String? = null,
    @Json(name = "checkin_pool_code") val checkinPoolCode: String? = null
)

data class CheckinResponse(
    val success: Boolean = true,
    val message: String? = null,
    @Json(name = "distance_m") val distanceM: Double? = null,
    val idempotent: Boolean? = null,
    val data: CheckinData? = null,
    val errors: Map<String, List<String>>? = null
)

data class SkipCheckinData(
    @Json(name = "register_status") val registerStatus: Int
)

/** Driver pilih "Nanti Saja" di modal checkin — tidak ada geofence/scan. */
data class SkipCheckinResponse(
    val success: Boolean = true,
    val message: String? = null,
    val data: SkipCheckinData? = null,
    val errors: Map<String, List<String>>? = null
)

data class SpkProofData(
    val id: Long,
    @Json(name = "drv_event_id")   val drvEventId: Long? = null,
    @Json(name = "drv_type")       val drvType: String,
    @Json(name = "drv_mime")       val drvMime: String? = null,
    @Json(name = "drv_size_bytes") val drvSizeBytes: Long? = null
)

// ---------- BBM (SPBU fuel log) ----------

/**
 * Catatan pengisian BBM oleh driver di SPBU yang tercantum di rute SPK.
 * Approval workflow: pending → approved | rejected (dilakukan dispatcher
 * via panel web). Driver hanya mensubmit; tidak bisa edit/delete.
 */
data class SpkBbmDto(
    val id: Long,
    @Json(name = "drv_spbu_code")        val drvSpbuCode: String,
    @Json(name = "drv_jenis_bbm")        val drvJenisBbm: String,
    @Json(name = "drv_liter")            val drvLiter: Double,
    @Json(name = "drv_harga_per_liter")  val drvHargaPerLiter: Double,
    @Json(name = "drv_total")            val drvTotal: Double,
    @Json(name = "drv_km_meter")         val drvKmMeter: Long? = null,
    @Json(name = "drv_approval_status")  val drvApprovalStatus: String = "pending",
    @Json(name = "drv_approved_by")      val drvApprovedBy: String? = null,
    @Json(name = "drv_approved_at")      val drvApprovedAt: String? = null,
    @Json(name = "drv_rejection_reason") val drvRejectionReason: String? = null,
    @Json(name = "created_at")           val createdAt: String? = null
)

// ---------- Close Request (permintaan force-close SPK dari driver) ----------

/**
 * DTO untuk response close-request: GET/POST /spk/{code}/close-request.
 * Field `drv_status` berisi "pending" | "approved" | "rejected".
 */
data class SpkCloseRequestDto(
    val id: Long,
    @Json(name = "drv_spk_code")      val drvSpkCode: String? = null,
    @Json(name = "drv_status")        val drvStatus: String,
    @Json(name = "drv_last_event")    val drvLastEvent: String? = null,
    @Json(name = "drv_reject_reason") val drvRejectReason: String? = null,
    @Json(name = "drv_approved_by")   val drvApprovedBy: String? = null,
    @Json(name = "drv_approved_at")   val drvApprovedAt: String? = null,
    @Json(name = "created_at")        val createdAt: String? = null
)

/** Body POST /spk/{code}/close-request — ajukan permintaan force-close. Alasan wajib diisi. */
data class SpkCreateCloseRequestBody(
    val reason: String,
    val latitude: Double,
    val longitude: Double,
)

/**
 * Body POST `spk/{code}/bbm`. `spbuCode` harus salah satu fuel stop di
 * rute SPK (validasi server via `route.fuelStops`). `jenisBbm` enum
 * `solar | pertalite | pertamax | dex`.
 */
data class SpkBbmRequest(
    @Json(name = "spbu_code")       val spbuCode: String,
    @Json(name = "jenis_bbm")       val jenisBbm: String,
    val liter: Double,
    @Json(name = "harga_per_liter") val hargaPerLiter: Double,
    @Json(name = "km_meter")        val kmMeter: Long? = null
)

// ---------- In-app update (rilis APK) ----------

/**
 * Response GET /app-version. `data` null kalau belum ada rilis terdaftar
 * sama sekali di server (baru setup) -- bukan error.
 */
data class AppVersionDto(
    @Json(name = "version_code")  val versionCode: Int,
    @Json(name = "version_name")  val versionName: String,
    @Json(name = "apk_url")       val apkUrl: String,
    @Json(name = "release_notes") val releaseNotes: String? = null,
    @Json(name = "force_update")  val forceUpdate: Boolean = false,
)
