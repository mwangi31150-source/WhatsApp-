package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Lightweight SQL aggregate snapshot keeping contact counts off the JVM heap on 4GB RAM devices.
 */
data class ContactStatsRow(
    val totalCount: Int = 0,
    val validCount: Int = 0,
    val approvedCount: Int = 0,
    val selectedApprovedCount: Int = 0,
    val invalidCount: Int = 0,
    val selectedCount: Int = 0
)

data class ImportTotalsRow(
    val totalImportedRows: Int = 0,
    val totalDuplicatesRemoved: Int = 0
)

@Dao
interface ContactDao {

    @Query("SELECT * FROM contacts ORDER BY isValid ASC, isApproved DESC, isSelected DESC, updatedAtMillis DESC, id DESC")
    fun observeAllContacts(): Flow<List<ContactEntity>>

    // Paginated SQL queries for smooth scrolling and bounded RAM on 10,000+ contact lists
    @Query("SELECT * FROM contacts ORDER BY isValid ASC, isApproved DESC, isSelected DESC, updatedAtMillis DESC, id DESC LIMIT :limit")
    fun observeAllPage(limit: Int): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE isValid = 1 ORDER BY isApproved DESC, isSelected DESC, updatedAtMillis DESC, id DESC LIMIT :limit")
    fun observeValidPage(limit: Int): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE isValid = 1 AND isApproved = 1 ORDER BY isSelected DESC, updatedAtMillis DESC, id DESC LIMIT :limit")
    fun observeApprovedPage(limit: Int): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE isValid = 0 ORDER BY updatedAtMillis DESC, id DESC LIMIT :limit")
    fun observeInvalidPage(limit: Int): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE isSelected = 1 ORDER BY isValid ASC, isApproved DESC, updatedAtMillis DESC, id DESC LIMIT :limit")
    fun observeSelectedPage(limit: Int): Flow<List<ContactEntity>>

    @Query(
        """
        SELECT
            COUNT(*) AS totalCount,
            COALESCE(SUM(CASE WHEN isValid = 1 THEN 1 ELSE 0 END), 0) AS validCount,
            COALESCE(SUM(CASE WHEN isValid = 1 AND isApproved = 1 THEN 1 ELSE 0 END), 0) AS approvedCount,
            COALESCE(SUM(CASE WHEN isValid = 1 AND isApproved = 1 AND isSelected = 1 THEN 1 ELSE 0 END), 0) AS selectedApprovedCount,
            COALESCE(SUM(CASE WHEN isValid = 0 THEN 1 ELSE 0 END), 0) AS invalidCount,
            COALESCE(SUM(CASE WHEN isSelected = 1 THEN 1 ELSE 0 END), 0) AS selectedCount
        FROM contacts
        """
    )
    fun observeContactStats(): Flow<ContactStatsRow>

    @Query(
        """
        SELECT
            COALESCE(SUM(totalRows), 0) AS totalImportedRows,
            COALESCE(SUM(duplicatesRemoved), 0) AS totalDuplicatesRemoved
        FROM import_summaries
        """
    )
    fun observeImportTotals(): Flow<ImportTotalsRow>

    @Query("SELECT * FROM contacts WHERE isValid = 1 AND isApproved = 1 ORDER BY id ASC")
    suspend fun getAllApprovedValidSnapshot(): List<ContactEntity>

    @Query("SELECT * FROM contacts WHERE isValid = 1 AND isApproved = 1 AND isSelected = 1 ORDER BY id ASC")
    suspend fun getSelectedApprovedValidSnapshot(): List<ContactEntity>

    @Query("SELECT COUNT(*) FROM contacts WHERE isValid = 0")
    suspend fun getInvalidCount(): Int

    @Query("SELECT * FROM contacts")
    suspend fun getAllContactsSnapshot(): List<ContactEntity>

    @Query("SELECT * FROM contacts WHERE isValid = 1")
    suspend fun getValidContactsSnapshot(): List<ContactEntity>

    @Query("SELECT * FROM contacts WHERE isValid = 1 AND normalizedPhone = :normalizedPhone LIMIT 1")
    suspend fun findValidByNormalizedPhone(normalizedPhone: String): ContactEntity?

    @Query("SELECT * FROM contacts WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ContactEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(contacts: List<ContactEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(contact: ContactEntity): Long

    @Update
    suspend fun update(contact: ContactEntity)

    @Update
    suspend fun updateAll(contacts: List<ContactEntity>)

    @Delete
    suspend fun delete(contact: ContactEntity)

    @Query("DELETE FROM contacts WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM contacts WHERE isSelected = 1")
    suspend fun deleteSelected(): Int

    @Query("UPDATE contacts SET isSelected = :selected WHERE id = :id")
    suspend fun setSelected(id: Long, selected: Boolean)

    @Query("UPDATE contacts SET isSelected = :selected")
    suspend fun setAllSelected(selected: Boolean)

    @Query("UPDATE contacts SET isApproved = :approved WHERE id = :id AND isValid = 1")
    suspend fun setApproved(id: Long, approved: Boolean)

    @Query("UPDATE contacts SET isApproved = :approved WHERE isSelected = 1 AND isValid = 1")
    suspend fun setSelectedApproved(approved: Boolean): Int

    @Query("UPDATE contacts SET isApproved = :approved WHERE isValid = 1")
    suspend fun setAllValidApproved(approved: Boolean): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertImportSummary(summary: ImportSummaryEntity): Long

    @Query("SELECT * FROM import_summaries ORDER BY createdAtMillis DESC")
    fun observeImportSummaries(): Flow<List<ImportSummaryEntity>>

    @Query("SELECT * FROM import_summaries ORDER BY createdAtMillis DESC LIMIT :limit")
    fun observeRecentImportSummaries(limit: Int): Flow<List<ImportSummaryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExportHistory(entry: ExportHistoryEntity): Long

    @Query("SELECT * FROM export_history ORDER BY createdAtMillis DESC")
    fun observeExportHistory(): Flow<List<ExportHistoryEntity>>

    @Query("DELETE FROM export_history WHERE id = :id")
    suspend fun deleteExportHistoryById(id: Long)

    @Query("DELETE FROM contacts")
    suspend fun deleteAllContacts(): Int

    @Query("DELETE FROM import_summaries")
    suspend fun clearImportSummaries(): Int

    @Query("DELETE FROM export_history")
    suspend fun clearExportHistory(): Int
}
