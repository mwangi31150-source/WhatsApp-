package com.example.data

import kotlinx.coroutines.flow.Flow

/**
 * Local repository managing user-recorded groups in Room.
 * Strictly offline with zero external servers or fabricated group entries.
 */
class GroupRepository(private val groupDao: GroupDao) {

    val pendingGroups: Flow<List<GroupEntity>> = groupDao.observePendingGroups()
    val processedGroups: Flow<List<GroupEntity>> = groupDao.observeProcessedGroups()
    val allGroups: Flow<List<GroupEntity>> = groupDao.observeAllGroups()

    suspend fun addGroup(
        name: String,
        target: WhatsAppTarget,
        notes: String = "",
        confirmedByUser: Boolean = false
    ): Long {
        val trimmedName = name.trim()
        require(trimmedName.isNotEmpty()) { "Group name cannot be empty." }

        val status = if (confirmedByUser) {
            GroupDiscoveryStatus.USER_CONFIRMED
        } else {
            GroupDiscoveryStatus.MANUALLY_ADDED
        }
        return groupDao.insertGroup(
            GroupEntity(
                name = trimmedName,
                targetPackage = target.packageName,
                discoveryStatus = status.name,
                isSelected = true,
                isProcessed = false,
                notes = notes.trim(),
                createdAtMillis = System.currentTimeMillis(),
                lastSelectedAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun hasGroup(name: String): Boolean = groupDao.countByName(name.trim()) > 0

    suspend fun toggleSelection(group: GroupEntity) {
        groupDao.setGroupSelected(
            id = group.id,
            selected = !group.isSelected,
            timestamp = System.currentTimeMillis()
        )
    }

    suspend fun selectAllPending() {
        groupDao.setAllPendingSelected(selected = true, timestamp = System.currentTimeMillis())
    }

    suspend fun deselectAllPending() {
        groupDao.setAllPendingSelected(selected = false, timestamp = System.currentTimeMillis())
    }

    suspend fun markSelectedAsProcessed(): Int {
        return groupDao.markSelectedAsProcessed(
            status = GroupDiscoveryStatus.PROCESSED.name,
            timestamp = System.currentTimeMillis()
        )
    }

    suspend fun restoreProcessedGroup(group: GroupEntity) {
        groupDao.restoreToPending(
            id = group.id,
            status = GroupDiscoveryStatus.USER_CONFIRMED.name
        )
    }

    suspend fun toggleUserConfirmed(group: GroupEntity) {
        if (group.isProcessed) return
        val nextStatus = if (group.statusEnum == GroupDiscoveryStatus.USER_CONFIRMED) {
            GroupDiscoveryStatus.MANUALLY_ADDED
        } else {
            GroupDiscoveryStatus.USER_CONFIRMED
        }
        groupDao.updateDiscoveryStatus(group.id, nextStatus.name)
    }

    suspend fun deleteGroup(group: GroupEntity) {
        groupDao.deleteGroup(group)
    }

    suspend fun deleteAllGroups(): Int = groupDao.deleteAllGroups()
}
