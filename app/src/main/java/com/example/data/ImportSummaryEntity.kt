package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class ImportSourceType(val label: String) {
    MANUAL("Manual Entry"),
    CSV("CSV Import"),
    CHAT_EXPORT("WhatsApp Chat Export"),
    BULK_PASTE("Bulk Paste"),
    CONTACT_PICKER("Device Contact Picker")
}

/**
 * Persists summary statistics for every local import run across app restarts.
 */
@Entity(tableName = "import_summaries")
data class ImportSummaryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceType: String,
    val sourceGroup: String,
    val totalRows: Int,
    val uniqueAdded: Int,
    val duplicatesRemoved: Int,
    val invalidCount: Int,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    val sourceLabel: String
        get() = ImportSourceType.entries.firstOrNull { it.name == sourceType }?.label ?: sourceType
}
