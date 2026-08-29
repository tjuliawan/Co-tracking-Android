package com.example.coatracking.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface TrackingDao {
    @Insert
    suspend fun insertPoint(point: TrackingPointEntity)

    @Query("SELECT * FROM tracking_points WHERE spkId = :spkId ORDER BY recordedAt ASC LIMIT :limit")
    suspend fun getPoints(spkId: Int, limit: Int): List<TrackingPointEntity>

    @Query("DELETE FROM tracking_points WHERE id IN (:ids)")
    suspend fun deletePoints(ids: List<Long>)

    @Query("SELECT COUNT(*) FROM tracking_points WHERE spkId = :spkId")
    suspend fun countPoints(spkId: Int): Int
}
