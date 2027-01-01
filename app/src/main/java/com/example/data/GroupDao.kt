package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface GroupDao {

    @Query("SELECT * FROM discovered_groups WHERE isProcessed = 0 ORDER BY isSelected DESC, createdAtMillis DESC")
    fun observePendingGroups(): Flow<List<GroupEntity>>

    @Query("SELECT * FROM discovered_groups WHERE isProcessed = 1 ORDER BY processedAtMillis DESC, createdAtMillis DESC")
    fun observeProcessedGroups(): Flow<List<GroupEntity>>

    @Query("SELECT * FROM discovered_groups ORDER BY createdAtMillis DESC")
    fun observeAllGroups(): Flow<List<GroupEntity>>

    @Query("SELECT * FROM discovered_groups WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): GroupEntity?

    @Query("SELECT COUNT(*) FROM discovered_groups WHERE name = :name COLLATE NOCASE")
    suspend fun countByName(name: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroup(group: GroupEntity): Long

    @Update
    suspend fun updateGroup(group: GroupEntity)

    @Delete
    suspend fun deleteGroup(group: GroupEntity)

    @Query("DELETE FROM discovered_groups WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query(
        "UPDATE discovered_groups " +
            "SET isSelected = :selected, lastSelectedAtMillis = CASE WHEN :selected = 1 THEN :timestamp ELSE lastSelectedAtMillis END " +
            "WHERE id = :id"
    )
    suspend fun setGroupSelected(id: Long, selected: Boolean, timestamp: Long)

    @Query(
        "UPDATE discovered_groups " +
            "SET isSelected = :selected, lastSelectedAtMillis = CASE WHEN :selected = 1 THEN :timestamp ELSE lastSelectedAtMillis END " +
            "WHERE isProcessed = 0"
    )
    suspend fun setAllPendingSelected(selected: Boolean, timestamp: Long)

    @Query(
        "UPDATE discovered_groups " +
            "SET isProcessed = 1, isSelected = 0, discoveryStatus = :status, processedAtMillis = :timestamp " +
            "WHERE isProcessed = 0 AND isSelected = 1"
    )
    suspend fun markSelectedAsProcessed(status: String, timestamp: Long): Int

    @Query(
        "UPDATE discovered_groups " +
            "SET isProcessed = 0, discoveryStatus = :status, processedAtMillis = NULL " +
            "WHERE id = :id"
    )
    suspend fun restoreToPending(id: Long, status: String)

    @Query(
        "UPDATE discovered_groups " +
            "SET discoveryStatus = :status " +
            "WHERE id = :id AND isProcessed = 0"
    )
    suspend fun updateDiscoveryStatus(id: Long, status: String)

    @Query("DELETE FROM discovered_groups")
    suspend fun deleteAllGroups(): Int
}
