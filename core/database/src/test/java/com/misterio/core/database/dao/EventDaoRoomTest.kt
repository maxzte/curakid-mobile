package com.misterio.core.database.dao

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.database.AppDatabase
import com.misterio.core.database.entity.ChildEntity
import com.misterio.core.database.entity.EventEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EventDaoRoomTest {

    private lateinit var db: AppDatabase
    private lateinit var childDao: ChildDao
    private lateinit var eventDao: EventDao
    private val childId = UUID.randomUUID()

    @Before
    fun setUp() = runTest {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        childDao = db.childDao()
        eventDao = db.eventDao()
        childDao.insertChild(
            ChildEntity(
                id = childId,
                name = "Софія",
                birthDate = LocalDate.of(2024, 1, 10),
                gender = "FEMALE",
                isSynced = true,
            )
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun event(
        id: UUID = UUID.randomUUID(),
        title: String = "Checkup",
        date: LocalDateTime = LocalDateTime.of(2026, 6, 1, 10, 0),
        isSynced: Boolean = true,
        isDeleted: Boolean = false,
    ) = EventEntity(
        id = id,
        childId = childId,
        title = title,
        type = "DOCTOR",
        date = date,
        description = null,
        status = "PLANNED",
        isSynced = isSynced,
        isDeleted = isDeleted,
    )

    @Test
    fun `getEvents orders ascending and hides soft-deleted rows`() = runTest {
        val later = event(title = "Later", date = LocalDateTime.of(2026, 7, 1, 10, 0))
        val earlier = event(title = "Earlier", date = LocalDateTime.of(2026, 5, 1, 10, 0))
        val deleted = event(title = "Deleted", date = LocalDateTime.of(2026, 6, 1, 10, 0))
        eventDao.insertEvents(listOf(later, earlier, deleted))
        eventDao.softDeleteEvent(deleted.id)

        val active = eventDao.getEvents(childId).first()
        assertEquals(listOf("Earlier", "Later"), active.map { it.title })
        assertNull(eventDao.getEventById(deleted.id).first())
        assertEquals(listOf(deleted.id), eventDao.getPendingDeleteEvents().map { it.id })
    }

    @Test
    fun `syncWithServer protects unsynced edits and pending soft-deletes while pruning stale synced events`() = runTest {
        val staleSynced = event(title = "StaleSynced", isSynced = true)
        val localUnsynced = event(title = "LocalDraft", isSynced = false)
        val pendingDelete = event(title = "PendingDelete", isSynced = true, isDeleted = true)
        val remoteNew = event(title = "RemoteNew", isSynced = true)

        eventDao.insertEvents(listOf(staleSynced, localUnsynced, pendingDelete))

        // Remote payload tries to overwrite localUnsynced and resurrect pendingDelete, while omitting staleSynced
        eventDao.syncWithServer(
            childId = childId,
            remoteEvents = listOf(
                localUnsynced.copy(title = "ServerOverwrite", isSynced = true),
                pendingDelete.copy(title = "ServerResurrect", isSynced = true, isDeleted = false),
                remoteNew,
            )
        )

        val activeById = eventDao.getEvents(childId).first().associateBy { it.id }
        assertNull(activeById[staleSynced.id])
        assertNull(activeById[pendingDelete.id])
        assertEquals("LocalDraft", activeById[localUnsynced.id]?.title)
        assertEquals("RemoteNew", activeById[remoteNew.id]?.title)
        assertEquals(listOf(pendingDelete.id), eventDao.getPendingDeleteEvents().map { it.id })
    }

    @Test
    fun `markAsSynced updates batch of event ids`() = runTest {
        val e1 = event(title = "E1", isSynced = false)
        val e2 = event(title = "E2", isSynced = false)
        eventDao.insertEvents(listOf(e1, e2))

        assertEquals(2, eventDao.getAllUnsyncedEvents().size)
        eventDao.markAsSynced(listOf(e1.id, e2.id))
        assertEquals(0, eventDao.getAllUnsyncedEvents().size)
    }
}
