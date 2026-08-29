package com.example.coatracking.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofenceStatusCodes
import com.google.android.gms.location.GeofencingEvent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Receiver broadcast dari OS saat geofence yang didaftarkan via
 * [SpkGeofenceManager] mengalami transisi ENTER/EXIT.
 *
 * Karena geofence event bisa fire walau app background, receiver
 * di-declare di manifest (bukan registered runtime). Hasilnya
 * dipublikasikan via [transitions] (SharedFlow) agar Activity foreground
 * bisa observe tanpa coupling langsung dengan broadcast API.
 */
class GeofenceTransitionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent)
        if (event == null) {
            Log.w(TAG, "null GeofencingEvent")
            return
        }
        if (event.hasError()) {
            val msg = GeofenceStatusCodes.getStatusCodeString(event.errorCode)
            Log.w(TAG, "geofence error: $msg")
            events.tryEmit(Event(Transition.ERROR, emptyList(), msg))
            return
        }
        
        // Pencegahan Fake GPS
        if (event.triggeringLocation?.isFromMockProvider == true) {
            Log.w(TAG, "Geofence transition rejected: Location spoofing detected")
            return
        }
        
        val transition = when (event.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> Transition.ENTER
            Geofence.GEOFENCE_TRANSITION_EXIT  -> Transition.EXIT
            else -> return
        }
        val ids = event.triggeringGeofences?.map { it.requestId }.orEmpty()
        Log.d(TAG, "transition=$transition ids=$ids")
        events.tryEmit(Event(transition, ids, null))
    }

    enum class Transition { ENTER, EXIT, ERROR }
    data class Event(
        val transition: Transition,
        val geofenceIds: List<String>,
        val errorMessage: String?
    )

    companion object {
        const val ACTION_TRANSITION = "com.example.coatracking.action.GEOFENCE_TRANSITION"
        private const val TAG = "GeofenceReceiver"

        // SharedFlow: replay=0 (event transient, tidak butuh state),
        // extraBufferCapacity untuk burst saat banyak transisi cepat.
        private val events = MutableSharedFlow<Event>(
            replay = 0,
            extraBufferCapacity = 8
        )

        /** Stream event geofence — collect dari Activity dalam lifecycleScope. */
        val transitions: SharedFlow<Event> = events.asSharedFlow()
    }
}
