package com.example.coatracking.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingClient
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices

/**
 * Wrapper [GeofencingClient] khusus untuk geofence titik aktif SPK
 * (asal/tujuan saat tahap slide). Koordinat diambil dari master
 * `drv_ms_destination` → `drv_ms_longlat` yang sudah di-resolve server di
 * [com.example.coatracking.data.remote.dto.SpkDestinationDto].
 *
 * Strategi:
 *  - Satu geofence aktif pada satu waktu (id = [GEOFENCE_ID]). Saat status SPK
 *    pindah (asal → tujuan), [register] akan replace koordinat lama.
 *  - Radius default 50 m, sama dengan validasi server di `SpkEventService`.
 *  - INITIAL_TRIGGER_ENTER → kalau driver sudah di dalam radius saat geofence
 *    didaftarkan (mis. buka detail SPK ketika sudah sampai depo), event ENTER
 *    langsung fire tanpa perlu keluar-masuk dulu.
 *  - Tidak pakai DWELL — driver butuh feedback real-time.
 *
 * Catatan: GeofencingClient bekerja di OS-level. Transition tetap fire walau
 * app di background, namun untuk radius kecil (50 m) reliability bergantung
 * pada GPS/WiFi/cell signal di lokasi.
 */
class SpkGeofenceManager(private val context: Context) {

    private val client: GeofencingClient by lazy {
        LocationServices.getGeofencingClient(context)
    }

    private val pendingIntent: PendingIntent by lazy {
        val intent = Intent(context, GeofenceTransitionReceiver::class.java).apply {
            action = GeofenceTransitionReceiver.ACTION_TRANSITION
        }
        // FLAG_MUTABLE wajib di Android 12+ supaya OS bisa inject extras
        // transisi ke PendingIntent saat fire.
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        PendingIntent.getBroadcast(context, REQUEST_CODE, intent, flags)
    }

    /**
     * Daftarkan geofence baru untuk titik [lat]/[lng] dengan [radiusMeters].
     * Geofence lama (jika ada) dihapus dulu agar koordinat selalu refresh.
     * Tidak melakukan apa-apa kalau permission FINE_LOCATION belum granted.
     */
    @SuppressLint("MissingPermission")
    fun register(lat: Double, lng: Double, radiusMeters: Float = RADIUS_DEFAULT_M) {
        if (!hasLocationPermission()) {
            Log.w(TAG, "register skipped: FINE_LOCATION not granted")
            return
        }

        val geofence = Geofence.Builder()
            .setRequestId(GEOFENCE_ID)
            .setCircularRegion(lat, lng, radiusMeters)
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(
                Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT
            )
            .build()

        val request = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
            .addGeofence(geofence)
            .build()

        // Sequential: remove → add. Kalau langsung addGeofences tanpa remove,
        // request lama tidak diganti — sisa di OS sampai expire.
        client.removeGeofences(pendingIntent)
            .addOnCompleteListener {
                client.addGeofences(request, pendingIntent)
                    .addOnSuccessListener {
                        Log.d(TAG, "geofence registered lat=$lat lng=$lng r=$radiusMeters")
                    }
                    .addOnFailureListener { e ->
                        Log.w(TAG, "geofence add failed: ${e.message}")
                    }
            }
    }

    /** Hapus geofence aktif (mis. saat keluar activity / step selesai). */
    fun clear() {
        client.removeGeofences(pendingIntent)
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    companion object {
        const val GEOFENCE_ID = "spk_active_target"
        const val RADIUS_DEFAULT_M = 50f
        private const val REQUEST_CODE = 1001
        private const val TAG = "SpkGeofence"
    }
}
