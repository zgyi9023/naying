package com.yg.seedhub

import com.yg.seedhub.data.model.ResourceItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResourceSortTest {

    private fun mag(size: String) = ResourceItem("1", "t", size, emptyList(), "")

    @Test
    fun parseSizes() {
        assertEquals(86.86 * 1024 * 1024 * 1024, ResourceItem.parseSizeToBytes("86.86G").toDouble(), 1024.0)
        assertEquals(700.0 * 1024 * 1024, ResourceItem.parseSizeToBytes("700MB").toDouble(), 1024.0)
        assertEquals(1.5 * 1024.0 * 1024 * 1024 * 1024, ResourceItem.parseSizeToBytes("1.5T").toDouble(), 1024.0 * 1024)
        assertEquals(18.73 * 1024 * 1024 * 1024, ResourceItem.parseSizeToBytes("18.73G").toDouble(), 1024.0)
        assertTrue(ResourceItem.parseSizeToBytes("") < 0)
    }

    @Test
    fun sortBySizeDescAndAsc() {
        val list = listOf(mag("9.14G"), mag("18.73G"), mag("700MB"), mag("2.31G"))
        val desc = list.sortedByDescending { it.sizeBytes }.map { it.sizeText }
        val asc = list.sortedBy { it.sizeBytes }.map { it.sizeText }
        assertEquals(listOf("18.73G", "9.14G", "2.31G", "700MB"), desc)
        assertEquals(listOf("700MB", "2.31G", "9.14G", "18.73G"), asc)
        println("desc=$desc asc=$asc")
    }
}
