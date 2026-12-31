package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.contacts.ContactImportProcessor

/**
 * Local Room entity storing voluntarily provided/imported contact details,
 * explicit user approval state, and all associated source groups.
 */
@Entity(
    tableName = "contacts",
    indices = [
        Index(value = ["normalizedPhone"]),
        Index(value = ["isValid", "isApproved", "isSelected", "updatedAtMillis"])
    ]
)
data class ContactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val rawPhone: String,
    val normalizedPhone: String,
    val isValid: Boolean,
    val validationMessage: String = "",
    val sourceGroups: String = "",
    val isSelected: Boolean = false,
    val isApproved: Boolean = false,
    val notes: String = "",
    val importedAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    val sourceGroupList: List<String>
        get() = ContactImportProcessor.splitSourceGroups(sourceGroups)

    val displayName: String
        get() = name.trim().ifEmpty { "Unnamed Contact" }

    val displayPhone: String
        get() = if (isValid && normalizedPhone.isNotEmpty()) normalizedPhone else rawPhone
}
