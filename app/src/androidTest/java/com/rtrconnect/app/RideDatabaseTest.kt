package com.rtrconnect.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RideDatabaseTest {
    @Test
    fun routeOrderAndCascadeDeletion() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, RideDatabase::class.java).build()
        try {
            val dao = db.rides()
            val id = dao.insert(RideEntity(startedAt = 1_000))
            dao.add(RidePoint(id, 1, 3_000, 1.0, 2.0, 2f))
            dao.add(RidePoint(id, 0, 2_000, 1.0, 2.0, null))
            dao.finish(id, 4_000)
            assertEquals(listOf(0, 1), dao.observePoints(id).first().map { it.sequence })
            assertEquals(4_000L, dao.observe().first().single().endedAt)
            dao.delete(id)
            assertTrue(dao.observe().first().isEmpty())
            assertTrue(dao.observePoints(id).first().isEmpty())
        } finally {
            db.close()
        }
    }
}
