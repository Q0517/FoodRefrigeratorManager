package com.example.ffridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationAdvisorTest {

    private val locations = StorageLocationEntity.DEFAULT_LOCATIONS
    private val noFoods = emptyList<FoodEntity>()

    private fun recommend(foodName: String): LocationRecommendation {
        val result = LocationAdvisor.recommend(foodName, locations, noFoods)
        assertNotNull("应该为 $foodName 给出推荐", result)
        return result!!
    }

    @Test
    fun dairyAndEggsGoToFridge() {
        val milk = recommend("牛奶")
        assertEquals("冷藏室", milk.location.name)
        assertTrue(milk.reason.contains("乳制品"))

        val eggs = recommend("鸡蛋")
        assertEquals("冷藏室", eggs.location.name)
    }

    @Test
    fun meatAndSeafoodGoToFreezer() {
        assertEquals("冷冻室", recommend("牛肉").location.name)
        assertEquals("冷冻室", recommend("Fish").location.name)
    }

    @Test
    fun vegetablesAndFruitGoToCrisper() {
        assertEquals("果蔬区", recommend("苹果").location.name)
        assertEquals("果蔬区", recommend("西红柿").location.name)
        // “牛油果”包含“牛”，不能被误判为肉类。
        assertEquals("果蔬区", recommend("牛油果").location.name)
        // 英文 egg 不能把 eggplant 误判为蛋类。
        assertEquals("果蔬区", recommend("Eggplant").location.name)
    }

    @Test
    fun drinksAndCondimentsGoToDoor() {
        assertEquals("冰箱门架", recommend("可乐").location.name)
        assertEquals("冰箱门架", recommend("番茄酱").location.name)
        assertEquals("果蔬区", recommend("番茄").location.name)
    }

    @Test
    fun leftoversGoToFridge() {
        assertEquals("冷藏室", recommend("剩菜").location.name)
    }

    @Test
    fun fullLocationIsReported() {
        val fridge = StorageLocationEntity("冷藏室", StorageZone.FRIDGE.name, 1, 1)
        val foods = listOf(
            FoodEntity(1, "牛奶", 1, "2026-01-01", "冷藏室")
        )

        val result = LocationAdvisor.recommend("酸奶", listOf(fridge), foods)
        assertNotNull(result)
        assertTrue(result!!.isFull)
        assertEquals(1, result.occupancy)
    }

    @Test
    fun excludeEditingFoodFromOccupancy() {
        val fridge = StorageLocationEntity("冷藏室", StorageZone.FRIDGE.name, 1, 1)
        val foods = listOf(
            FoodEntity(1, "牛奶", 1, "2026-01-01", "冷藏室")
        )

        val result = LocationAdvisor.recommend(
            foodName = "酸奶",
            locations = listOf(fridge),
            foods = foods,
            excludeFoodId = 1
        )
        assertNotNull(result)
        assertFalse(result!!.isFull)
        assertEquals(0, result.occupancy)
    }

    @Test
    fun missingZoneFallsBackToFridge() {
        val onlyFridge = listOf(
            StorageLocationEntity("冷藏室", StorageZone.FRIDGE.name, 12, 1)
        )

        val result = LocationAdvisor.recommend("苹果", onlyFridge, noFoods)
        assertNotNull(result)
        assertEquals("冷藏室", result!!.location.name)
        assertTrue(result.reason.contains("没有果蔬区位置"))
    }

    @Test
    fun emptyLocationsReturnsNull() {
        assertNull(LocationAdvisor.recommend("牛奶", emptyList(), noFoods))
    }
}
