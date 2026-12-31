package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class ExportActionType(val label: String) {
    VCF_EXPORT("VCF File Export"),
    VCF_SHARE("VCF Share"),
    DEVICE_CONTACTS("Saved to Contacts")
}

/**
 * Privacy-minimal export summary stored locally in Room.
 * Intentionally stores NO personal names or phone numbers.
 */
@Entity(tableName = "export_history")
data class ExportHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val exportType: String,
    val exportedCount: Int,
    val skippedDuplicates: Int,
    val invalidExcluded: Int,
    val destinationLabel: String,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    val typeLabel: String
        get() = ExportActionType.entries.firstOrNull { it.name == exportType }?.label ?: exportType
}
