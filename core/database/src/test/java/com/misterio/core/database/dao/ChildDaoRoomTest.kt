package com.misterio.core.database.dao

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.database.AppDatabase
import com.misterio.core.database.entity.ChildEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChildDaoRoomTest {

    private lateinit var db: AppDatabase
    private lateinit var childDao: ChildDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        childDao = db.childDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun child(
        id: UUID = UUID.randomUUID(),
        name: String = "Оленка",
        isSynced: Boolean = true,
    ) = ChildEntity(
        id = id,
        name = name,
        birthDate = LocalDate.of(2024, 5, 1),
        gender = "FEMALE",
        isSynced = isSynced,
    )

    @Test
    fun `insertChild, getChildById, markAsSynced, and deleteChild work against SQLite`() = runTest {
        val localChild = child(name = "Максим", isSynced = false)
        childDao.insertChild(localChild)

        assertEquals(1, childDao.getUnsyncedChildren().size)
        assertEquals("Максим", childDao.getChildById(localChild.id)?.name)

        childDao.markAsSynced(localChild.id)
        assertEquals(0, childDao.getUnsyncedChildren().size)
        assertEquals(true, childDao.getChildById(localChild.id)?.isSynced)

        childDao.deleteChild(childDao.getChildById(localChild.id)!!)
        assertNull(childDao.getChildById(localChild.id))
    }

    @Test
    fun `syncWithServer prunes stale synced rows while preserving unsynced local edits`() = runTest {
        val staleSynced = child(name = "Stale", isSynced = true)
        val localUnsynced = child(name = "LocalEdit", isSynced = false)
        val remoteNew = child(name = "RemoteNew", isSynced = true)

        childDao.insertChildren(listOf(staleSynced, localUnsynced))

        // Server returns a conflicting synced version for localUnsynced + remoteNew, and omits staleSynced
        val remoteConflicting = localUnsynced.copy(name = "ServerOld", isSynced = true)
        childDao.syncWithServer(listOf(remoteConflicting, remoteNew))

        val all = childDao.getAllChildren().first().associateBy { it.id }
        assertNull(all[staleSynced.id])
        assertEquals("LocalEdit", all[localUnsynced.id]?.name)
        assertEquals(false, all[localUnsynced.id]?.isSynced)
        assertNotNull(all[remoteNew.id])
    }

    @Test
    fun `syncWithServer with empty remote list deletes synced children but keeps unsynced`() = runTest {
        val synced = child(name = "Synced", isSynced = true)
        val unsynced = child(name = "OfflineCreated", isSynced = false)
        childDao.insertChildren(listOf(synced, unsynced))

        childDao.syncWithServer(emptyList())

        val remaining = childDao.getAllChildren().first()
        assertEquals(listOf(unsynced.id), remaining.map { it.id })
    }
}
