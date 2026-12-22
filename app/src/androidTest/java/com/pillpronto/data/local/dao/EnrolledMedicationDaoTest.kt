package com.pillpronto.data.local.dao

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pillpronto.data.local.PillProntoDatabase
import com.pillpronto.data.local.entity.EnrolledMedicationEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Teste Room pe baza de date in-memory (Faza 4b, extins Faza 4e) — nume de test fara
 * spatii/puncte, ca GtinMappingDaoTest (D8/DEX respinge nume de clase lambda cu spatii la
 * minSdk=26). */
@RunWith(AndroidJUnit4::class)
class EnrolledMedicationDaoTest {

    private lateinit var db: PillProntoDatabase
    private lateinit var dao: EnrolledMedicationDao

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, PillProntoDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.enrolledMedicationDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entity(
        codCim: String = "W43451001",
        embedding: ByteArray = byteArrayOf(1, 2, 3, 4),
        capturedAt: Long = 1000L,
        sourceImage: ByteArray = byteArrayOf(9, 9, 9),
        pipelineVersion: Int = 1
    ) = EnrolledMedicationEntity(
        codCim = codCim,
        embedding = embedding,
        capturedAt = capturedAt,
        sourceImage = sourceImage,
        pipelineVersion = pipelineVersion
    )

    @Test
    fun findAll_emptyTable_returnsEmptyList() = runTest {
        assertTrue(dao.findAll().isEmpty())
    }

    @Test
    fun insertAndFindAll_roundTrip() = runTest {
        val embedding = byteArrayOf(1, 2, 3, 4)
        val sourceImage = byteArrayOf(5, 6, 7)
        dao.insert(entity(embedding = embedding, sourceImage = sourceImage, pipelineVersion = 2))

        val all = dao.findAll()

        assertEquals(1, all.size)
        assertEquals("W43451001", all[0].codCim)
        assertArrayEquals(embedding, all[0].embedding)
        assertEquals(1000L, all[0].capturedAt)
        assertArrayEquals(sourceImage, all[0].sourceImage)
        assertEquals(2, all[0].pipelineVersion)
    }

    @Test
    fun insert_sameCodCimMultipleTimes_keepsSeparateRows() = runTest {
        dao.insert(entity(embedding = byteArrayOf(1), capturedAt = 1000L))
        dao.insert(entity(embedding = byteArrayOf(2), capturedAt = 2000L))

        val all = dao.findAll()

        assertEquals(2, all.size)
    }

    @Test
    fun updateEmbedding_overwritesEmbeddingAndVersion_keepsRestUnchanged() = runTest {
        val sourceImage = byteArrayOf(5, 6, 7)
        dao.insert(entity(embedding = byteArrayOf(1), sourceImage = sourceImage, pipelineVersion = 1))
        val insertedId = dao.findAll().single().id

        val newEmbedding = byteArrayOf(9, 8, 7, 6)
        dao.updateEmbedding(insertedId, newEmbedding, pipelineVersion = 2)

        val updated = dao.findAll().single()
        assertArrayEquals(newEmbedding, updated.embedding)
        assertEquals(2, updated.pipelineVersion)
        assertEquals("W43451001", updated.codCim)
        assertEquals(1000L, updated.capturedAt)
        assertArrayEquals(sourceImage, updated.sourceImage)
    }
}
