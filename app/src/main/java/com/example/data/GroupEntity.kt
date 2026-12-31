package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class GroupDiscoveryStatus(val label: String) {
    MANUALLY_ADDED("Manually Added"),
    USER_CONFIRMED("User Confirmed"),
    PROCESSED("Processed");

    companion object {
        fun fromName(value: String): GroupDiscoveryStatus =
            entries.firstOrNull { it.name == value } ?: MANUALLY_ADDED
    }
}

/**
 * Local Room entity representing a user-recorded WhatsApp group.
 * No participant lists, messages, or fabricated counts are stored here.
 */
@Entity(tableName = "discovered_groups")
data class GroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val targetPackage: String = WhatsAppTarget.PACKAGE_WHATSAPP,
    val discoveryStatus: String = GroupDiscoveryStatus.MANUALLY_ADDED.name,
    val isSelected: Boolean = false,
    val isProcessed: Boolean = false,
    val notes: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val lastSelectedAtMillis: Long? = null,
    val processedAtMillis: Long? = null
) {
    val statusEnum: GroupDiscoveryStatus
        get() = GroupDiscoveryStatus.fromName(discoveryStatus)

    val targetEnum: WhatsAppTarget
        get() = WhatsAppTarget.fromPackageName(targetPackage) ?: WhatsAppTarget.WHATSAPP
}
