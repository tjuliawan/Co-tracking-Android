package com.example.coatracking.ui.delivery

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.example.coatracking.R
import com.example.coatracking.SessionManager
import com.example.coatracking.data.Resource
import com.example.coatracking.data.remote.dto.DeliveryItemDto
import com.example.coatracking.data.remote.dto.LocationDto
import com.example.coatracking.data.remote.dto.WorkOrderDto
import com.example.coatracking.data.remote.dto.WorkOrderEventDto
import com.example.coatracking.data.repository.WorkOrderRepository
import com.example.coatracking.service.TrackingService
import com.example.coatracking.ui.proof.ProofUploadActivity
import com.example.coatracking.ui.scan.ScanSpkActivity
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.material.button.MaterialButton
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/**
 * Detail SPK single_drop. Field bindings mengikuti `WorkOrderDto` resmi
 * (`code`, `delivery.pickup`, `delivery.drop`, `pool`, `events`).
 *
 * Endpoint event/scan masih roadmap di backend — tombol checkpoint &
 * scan-close akan menampilkan pesan saat backend belum siap (HTTP 404).
 */
class DeliveryDetailActivity : AppCompatActivity() {

    private lateinit var session: SessionManager
    private lateinit var repo: WorkOrderRepository

    private lateinit var rootView: View
    private lateinit var progress: ProgressBar
    private lateinit var txtSpkNo: TextView
    private lateinit var txtStatus: TextView
    private lateinit var txtRoute: TextView
    private lateinit var txtPickupDetail: TextView
    private lateinit var txtDropDetail: TextView
    private lateinit var txtItems: TextView
    private lateinit var txtTruck: TextView

    private lateinit var btnArrivedPickup: MaterialButton
    private lateinit var btnLoaded: MaterialButton
    private lateinit var btnArrivedDrop: MaterialButton
    private lateinit var btnUnloaded: MaterialButton
    private lateinit var btnScanClose: MaterialButton

    private var workOrderId: Long = 0L
    private var workOrder: WorkOrderDto? = null

    private val proofLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result -> if (result.resultCode == RESULT_OK) load() }

    private val scanCloseLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            stopTrackingService()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_delivery_detail)

        session = SessionManager(this)
        repo = WorkOrderRepository(session)

        workOrderId = intent.getLongExtra(EXTRA_WORK_ORDER_ID, 0L)
        if (workOrderId == 0L) {
            finish()
            return
        }

        rootView = findViewById(R.id.detailRoot)
        progress = findViewById(R.id.detailProgress)
        txtSpkNo = findViewById(R.id.txtDetailSpk)
        txtStatus = findViewById(R.id.txtDetailStatus)
        txtRoute = findViewById(R.id.txtDetailRoute)
        txtPickupDetail = findViewById(R.id.txtDetailPickup)
        txtDropDetail = findViewById(R.id.txtDetailDrop)
        txtItems = findViewById(R.id.txtDetailItems)
        txtTruck = findViewById(R.id.txtDetailTruck)

        btnArrivedPickup = findViewById(R.id.btnArrivedPickup)
        btnLoaded = findViewById(R.id.btnLoaded)
        btnArrivedDrop = findViewById(R.id.btnArrivedDrop)
        btnUnloaded = findViewById(R.id.btnUnloaded)
        btnScanClose = findViewById(R.id.btnScanCloseDetail)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        btnArrivedPickup.setOnClickListener { postSimpleEvent(EVENT_ARRIVED_PICKUP) }
        btnArrivedDrop.setOnClickListener { postSimpleEvent(EVENT_ARRIVED_DROP) }
        btnLoaded.setOnClickListener { openProof(EVENT_LOADED) }
        btnUnloaded.setOnClickListener { openProof(EVENT_UNLOADED) }
        btnScanClose.setOnClickListener {
            scanCloseLauncher.launch(
                Intent(this, ScanSpkActivity::class.java)
                    .putExtra(ScanSpkActivity.EXTRA_MODE, ScanSpkActivity.MODE_CLOSE)
                    .putExtra(ScanSpkActivity.EXTRA_WORK_ORDER_ID, workOrderId)
            )
        }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        progress.isVisible = true
        lifecycleScope.launch {
            val result = repo.detail(workOrderId)
            progress.isVisible = false
            when (result) {
                is Resource.Success -> bind(result.data)
                is Resource.Error -> Snackbar.make(rootView, result.message, Snackbar.LENGTH_LONG).show()
            }
        }
    }

    private fun bind(wo: WorkOrderDto) {
        workOrder = wo
        txtSpkNo.text = wo.code
        txtStatus.text = wo.status.uppercase()

        val pickup = wo.delivery?.pickup
        val drop = wo.delivery?.drop
        txtRoute.text = wo.routeSummary
            ?: getString(R.string.wo_route_format, pickup?.label ?: "-", drop?.label ?: "-")

        txtPickupDetail.text = formatLocation(pickup)
        txtDropDetail.text = formatLocation(drop)

        txtItems.text = wo.delivery?.items.orEmpty().let { items ->
            if (items.isEmpty()) "-" else items.joinToString("\n") { formatItem(it) }
        }

        txtTruck.text = wo.suggestedTruck?.let {
            "${it.plateNumber}${it.truckType?.let { t -> " · $t" }.orEmpty()}"
        } ?: getString(R.string.detail_truck_unassigned)

        applyCheckpointState(wo.events.orEmpty(), wo.status)
        manageTrackingService(wo.status)
    }

    private fun formatLocation(loc: LocationDto?): String {
        if (loc == null) return "-"
        return buildString {
            append(loc.label ?: "-")
            if (!loc.address.isNullOrBlank()) append("\n").append(loc.address)
            if (!loc.contactName.isNullOrBlank()) append("\n").append(loc.contactName)
            if (!loc.contactPhone.isNullOrBlank()) append(" · ").append(loc.contactPhone)
        }
    }

    private fun formatItem(item: DeliveryItemDto): String =
        "• ${item.itemName} × ${item.quantity}" +
            (item.weightKg?.let { " (${it} kg)" } ?: "")

    /**
     * Aturan single_drop:
     *   accepted        -> btnArrivedPickup aktif
     *   arrived_pickup  -> btnLoaded aktif
     *   loaded          -> btnArrivedDrop aktif (status = in_progress)
     *   arrived_drop    -> btnUnloaded aktif
     *   unloaded        -> btnScanClose aktif
     */
    private fun applyCheckpointState(events: List<WorkOrderEventDto>, status: String) {
        val done = events.map { it.eventType }.toSet()
        val isClosed = status == "closed"

        val hasArrivedPickup = EVENT_ARRIVED_PICKUP in done
        val hasLoaded = EVENT_LOADED in done
        val hasArrivedDrop = EVENT_ARRIVED_DROP in done
        val hasUnloaded = EVENT_UNLOADED in done

        btnArrivedPickup.isEnabled = !isClosed && !hasArrivedPickup
        btnLoaded.isEnabled = !isClosed && hasArrivedPickup && !hasLoaded
        btnArrivedDrop.isEnabled = !isClosed && hasLoaded && !hasArrivedDrop
        btnUnloaded.isEnabled = !isClosed && hasArrivedDrop && !hasUnloaded
        btnScanClose.isEnabled = !isClosed && hasUnloaded

        markDone(btnArrivedPickup, hasArrivedPickup)
        markDone(btnLoaded, hasLoaded)
        markDone(btnArrivedDrop, hasArrivedDrop)
        markDone(btnUnloaded, hasUnloaded)
        markDone(btnScanClose, isClosed)
    }

    private fun markDone(btn: MaterialButton, done: Boolean) {
        btn.alpha = if (done) 0.6f else 1f
    }

    private fun postSimpleEvent(eventType: String) {
        progress.isVisible = true
        lifecycleScope.launch {
            val loc = fetchCurrentLocation()
            if (loc == null) {
                progress.isVisible = false
                Snackbar.make(rootView, R.string.scan_failed_get_location, Snackbar.LENGTH_LONG).show()
                return@launch
            }
            val locationLabel = when (eventType) {
                EVENT_ARRIVED_PICKUP -> workOrder?.delivery?.pickup?.label
                EVENT_ARRIVED_DROP -> workOrder?.delivery?.drop?.label
                else -> null
            }
            val result = repo.postEvent(
                workOrderId = workOrderId,
                eventType = eventType,
                lat = loc.first,
                lng = loc.second,
                locationLabel = locationLabel
            )
            progress.isVisible = false
            when (result) {
                is Resource.Success -> load()
                is Resource.Error -> {
                    val msg = if (result.code == 404) {
                        getString(R.string.error_endpoint_not_ready)
                    } else result.message
                    Snackbar.make(rootView, msg, Snackbar.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun openProof(eventType: String) {
        proofLauncher.launch(
            Intent(this, ProofUploadActivity::class.java)
                .putExtra(ProofUploadActivity.EXTRA_WORK_ORDER_ID, workOrderId)
                .putExtra(ProofUploadActivity.EXTRA_EVENT_TYPE, eventType)
                .putExtra(
                    ProofUploadActivity.EXTRA_LOCATION_LABEL,
                    if (eventType == EVENT_LOADED) workOrder?.delivery?.pickup?.label
                    else workOrder?.delivery?.drop?.label
                )
        )
    }

    private fun manageTrackingService(status: String) {
        when (status) {
            "accepted", "in_progress" -> startTrackingService()
            "closed", "cancelled", "expired" -> stopTrackingService()
        }
    }

    private fun startTrackingService() {
        val intent = Intent(this, TrackingService::class.java)
            .putExtra(TrackingService.EXTRA_WORK_ORDER_ID, workOrderId)
            .setAction(TrackingService.ACTION_START)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private fun stopTrackingService() {
        stopService(Intent(this, TrackingService::class.java))
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchCurrentLocation(): Pair<Double, Double>? {
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return null
        val client = LocationServices.getFusedLocationProviderClient(this)
        return suspendCoroutine { cont ->
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener { loc ->
                    cont.resume(loc?.let { it.latitude to it.longitude })
                }
                .addOnFailureListener { cont.resume(null) }
        }
    }

    companion object {
        const val EXTRA_WORK_ORDER_ID = "work_order_id"

        // Per docs/04-workflow.md, single_drop pakai event:
        //   arrived_pabrik / loaded / arrived_depo / unloaded.
        // Sebagai sinonim umum kami ekspos `arrived_pickup`/`arrived_drop`
        // (yang dipakai di Android), backend boleh tetap pakai pabrik/depo —
        // server bisa map alias bila perlu.
        const val EVENT_ARRIVED_PICKUP = "arrived_pabrik"
        const val EVENT_LOADED = "loaded"
        const val EVENT_ARRIVED_DROP = "arrived_depo"
        const val EVENT_UNLOADED = "unloaded"
    }
}
