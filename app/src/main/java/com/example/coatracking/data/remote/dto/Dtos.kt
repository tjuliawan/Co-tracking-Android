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

data class CompanyDto(
    val id: Long,
    val code: String? = null,
    val name: String
)

data class BranchDto(
    val id: Long,
    val code: String? = null,
    val name: String,
    val city: String? = null,
    val company: CompanyDto? = null
)

data class LoginRequest(
    @Json(name = "branch_id") val branchId: Long,
    val username: String,
    val password: String
)

data class LoginData(
    val token: String,
    val user: UserDto
)

data class UserDto(
    val id: Long,
    val username: String,
    val email: String? = null,
    val phone: String? = null,
    @Json(name = "full_name") val fullName: String? = null,
    val role: String,
    val status: String,
    val branch: BranchDto? = null
)

data class RegisterRequest(
    @Json(name = "branch_id") val branchId: Long,
    val username: String,
    val email: String,
    val phone: String,
    @Json(name = "full_name") val fullName: String,
    val password: String,
    @Json(name = "password_confirmation") val passwordConfirmation: String
)

data class RegisterData(
    val id: Long,
    val username: String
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
    val username: String? = null,
    @Json(name = "full_name") val fullName: String? = null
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
