package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.GroupDiscoveryStatus
import com.example.data.GroupRepository
import com.example.data.WhatsAppTarget
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GroupPersistenceTest {

    private lateinit var database: AppDatabase
    private lateinit var repository: GroupRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = GroupRepository(database.groupDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `manual group creation persists selection and target app`() = runTest {
        val id = repository.addGroup(
            name = "Field Team Updates",
            target = WhatsAppTarget.WHATSAPP_BUSINESS,
            notes = "Regional coordinators",
            confirmedByUser = true
        )

        val pending = repository.pendingGroups.first()
        assertEquals(1, pending.size)
        val group = pending.first()
        assertEquals(id, group.id)
        assertEquals("Field Team Updates", group.name)
        assertEquals(WhatsAppTarget.PACKAGE_WHATSAPP_BUSINESS, group.targetPackage)
        assertEquals(GroupDiscoveryStatus.USER_CONFIRMED, group.statusEnum)
        assertTrue(group.isSelected)
        assertFalse(group.isProcessed)
    }

    @Test
    fun `select all deselect all and single toggle work properly`() = runTest {
        repository.addGroup("Group A", WhatsAppTarget.WHATSAPP)
        repository.addGroup("Group B", WhatsAppTarget.WHATSAPP)

        repository.deselectAllPending()
        assertTrue(repository.pendingGroups.first().none { it.isSelected })

        repository.selectAllPending()
        assertTrue(repository.pendingGroups.first().all { it.isSelected })

        val first = repository.pendingGroups.first().first()
        repository.toggleSelection(first)
        val afterToggle = repository.pendingGroups.first()
        assertEquals(1, afterToggle.count { it.isSelected })
        assertFalse(afterToggle.first { it.id == first.id }.isSelected)
    }

    @Test
    fun `marking selected groups processed separates them and supports restore`() = runTest {
        repository.addGroup("Selected Group", WhatsAppTarget.WHATSAPP)
        repository.addGroup("Unselected Group", WhatsAppTarget.WHATSAPP)

        val unselected = repository.pendingGroups.first().first { it.name == "Unselected Group" }
        repository.toggleSelection(unselected)

        val processedCount = repository.markSelectedAsProcessed()
        assertEquals(1, processedCount)

        val pending = repository.pendingGroups.first()
        val processed = repository.processedGroups.first()
        assertEquals(1, pending.size)
        assertEquals("Unselected Group", pending.first().name)
        assertEquals(1, processed.size)
        assertEquals("Selected Group", processed.first().name)
        assertTrue(processed.first().isProcessed)
        assertFalse(processed.first().isSelected)

        // Restore back to active pending groups
        repository.restoreProcessedGroup(processed.first())
        assertEquals(2, repository.pendingGroups.first().size)
        assertEquals(0, repository.processedGroups.first().size)
    }

    @Test
    fun `delete removes group record cleanly`() = runTest {
        repository.addGroup("Temporary Group", WhatsAppTarget.WHATSAPP)
        val item = repository.pendingGroups.first().first()
        repository.deleteGroup(item)
        assertTrue(repository.allGroups.first().isEmpty())
    }
}
