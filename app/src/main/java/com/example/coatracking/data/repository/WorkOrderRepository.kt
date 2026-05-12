package com.example.coatracking.data.repository

import com.example.coatracking.SessionManager
import com.example.coatracking.data.Resource
import com.example.coatracking.data.remote.dto.ScanCloseRequest
import com.example.coatracking.data.remote.dto.ScanOpenRequest
import com.example.coatracking.data.remote.dto.TrackingBatchRequest
import com.example.coatracking.data.remote.dto.TrackingPointDto
import com.example.coatracking.data.remote.dto.WorkOrderDto
import com.example.coatracking.data.remote.dto.WorkOrderEventDto
import com.example.coatracking.data.remote.dto.WorkOrderEventRequest
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

/**
 * Repository untuk SPK (work order). Menggunakan endpoint `work-orders` (list)
 * dan `trips/{id}` (detail), sesuai docs/API.md.
 *
 * Endpoint events / scan / tracking masih dalam roadmap backend — call-nya
 * sudah disiapkan supaya begitu siap, tinggal pakai.
 */
class WorkOrderRepository(session: SessionManager) {

    private val caller = ApiCaller(session)

    suspend fun list(
        mine: String = "available",
        status: String? = null
    ): Resource<List<WorkOrderDto>> =
        caller.safeCall { caller.api.listWorkOrders(mine = mine, status = status) }

    suspend fun detail(id: Long): Resource<WorkOrderDto> =
        caller.safeCall { caller.api.getWorkOrder(id) }

    suspend fun scanOpen(
        qrToken: String?,
        manualCode: String?,
        lat: Double,
        lng: Double,
        claimedTruckId: Long?
    ): Resource<WorkOrderDto> = caller.safeCall {
        caller.api.scanOpen(
            ScanOpenRequest(qrToken, manualCode, lat, lng, claimedTruckId)
        )
    }

    suspend fun scanClose(
        workOrderId: Long,
        qrToken: String?,
        manualCode: String?,
        lat: Double,
        lng: Double
    ): Resource<WorkOrderDto> = caller.safeCall {
        caller.api.scanClose(
            workOrderId,
            ScanCloseRequest(qrToken, manualCode, lat, lng)
        )
    }

    suspend fun postEvent(
        workOrderId: Long,
        eventType: String,
        lat: Double,
        lng: Double,
        locationLabel: String? = null,
        notes: String? = null
    ): Resource<WorkOrderEventDto> = caller.safeCall {
        caller.api.postEvent(
            workOrderId,
            WorkOrderEventRequest(eventType, lat, lng, locationLabel, notes)
        )
    }

    suspend fun postEventWithProof(
        workOrderId: Long,
        eventType: String,
        lat: Double,
        lng: Double,
        locationLabel: String? = null,
        suratJalanNo: String? = null,
        tandaTerimaNo: String? = null,
        qtyFull: Int? = null,
        qtyEmpty: Int? = null,
        notes: String? = null,
        photoFile: File? = null,
        signatureFile: File? = null
    ): Resource<WorkOrderEventDto> = caller.safeCall {
        val image = "image/*".toMediaTypeOrNull()
        val photoPart = photoFile?.let {
            MultipartBody.Part.createFormData("photo", it.name, it.asRequestBody(image))
        }
        val sigPart = signatureFile?.let {
            MultipartBody.Part.createFormData("signature", it.name, it.asRequestBody(image))
        }
        caller.api.postEventWithProof(
            workOrderId = workOrderId,
            eventType = eventType.text(),
            lat = lat.toString().text(),
            lng = lng.toString().text(),
            locationLabel = locationLabel?.text(),
            suratJalanNo = suratJalanNo?.text(),
            tandaTerimaNo = tandaTerimaNo?.text(),
            qtyFull = qtyFull?.toString()?.text(),
            qtyEmpty = qtyEmpty?.toString()?.text(),
            notes = notes?.text(),
            photo = photoPart,
            signature = sigPart
        )
    }

    suspend fun uploadTrackingBatch(
        workOrderId: Long,
        points: List<TrackingPointDto>
    ): Resource<Unit> = caller.safeCallVoid {
        caller.api.postTrackingBatch(
            workOrderId,
            TrackingBatchRequest(workOrderId, points)
        )
    }

    private fun String.text(): RequestBody =
        toRequestBody("text/plain".toMediaTypeOrNull())
}
