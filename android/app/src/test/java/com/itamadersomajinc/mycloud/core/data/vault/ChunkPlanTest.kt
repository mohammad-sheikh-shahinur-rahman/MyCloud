package com.itamadersomajinc.mycloud.core.data.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ChunkPlanTest {

    private val mb = 1024 * 1024

    @Test
    fun emptyFileProducesOneEmptySlice() {
        val slices = ChunkPlan.slices(0, 20 * mb)
        assertEquals(1, slices.size)
        assertEquals(0L, slices[0].offset)
        assertEquals(0L, slices[0].length)
    }

    @Test
    fun exactMultipleHasNoTrailingSlice() {
        val slices = ChunkPlan.slices((40L * mb), 20 * mb)
        assertEquals(2, slices.size)
        assertEquals(listOf(0L, 20L * mb), slices.map { it.offset })
        assertEquals(listOf(20L * mb, 20L * mb), slices.map { it.length })
        assertEquals(listOf(0, 1), slices.map { it.index })
    }

    @Test
    fun partialLastSliceIsCounted() {
        val slices = ChunkPlan.slices(20L * mb + 7, 20 * mb)
        assertEquals(2, slices.size)
        assertEquals(7L, slices.last().length)
        assertEquals(20L * mb, slices.last().offset)
    }

    @Test
    fun largeFileMatchesDesktopArithmetic() {
        val size = 100L * mb + 123
        assertEquals(6, ChunkPlan.count(size, 20 * mb))
        val slices = ChunkPlan.slices(size, 20 * mb)
        assertEquals(size, slices.sumOf { it.length })
        assertEquals(size, slices.last().offset + slices.last().length)
        slices.forEachIndexed { i, slice -> assertEquals(i, slice.index) }
    }

    @Test
    fun rejectsInvalidArguments() {
        assertThrows(IllegalArgumentException::class.java) { ChunkPlan.slices(-1, 20 * mb) }
        assertThrows(IllegalArgumentException::class.java) { ChunkPlan.slices(10, 0) }
    }
}
