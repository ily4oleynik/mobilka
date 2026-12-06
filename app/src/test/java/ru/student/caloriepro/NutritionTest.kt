package ru.student.caloriepro

import org.junit.Assert.assertEquals
import org.junit.Test

class NutritionTest {
    @Test fun portionScalesAllNutrients() {
        val n = Nutrients(165.0, 31.0, 3.6, 0.0).portion(150.0)
        assertEquals(247.5, n.kcal, 0.0001)
        assertEquals(46.5, n.protein, 0.0001)
        assertEquals(5.4, n.fat, 0.0001)
        assertEquals(0.0, n.carbs, 0.0001)
    }
    @Test fun goalMacroEnergyMatchesCalorieGoal() {
        for (protein in 10..60) for (fat in 10..50) {
            if (protein + fat <= 90) {
                val n = Goal(2000, protein, fat).nutrients
                assertEquals(2000.0, n.protein * 4 + n.fat * 9 + n.carbs * 4, 0.0001)
            }
        }
    }
    @Test fun totalsKeepPrecision() {
        val n = Nutrients(52.0, 0.3, 0.2, 13.8).portion(150.0) + Nutrients(89.0, 1.1, 0.3, 22.8).portion(120.0)
        assertEquals(184.8, n.kcal, 0.0001)
    }
    @Test(expected = IllegalArgumentException::class) fun rejectsInvalidPortion() { Nutrients().portion(Double.NaN) }
}
