package com.example.coatracking.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "tracking_points")
data class TrackingPointEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val spkId: Int,
    val lat: Double,
    val lng: Double,
    val speed: Float,
    val accuracy: Float,
    val recordedAt: Long // Timestamp in ms
)
