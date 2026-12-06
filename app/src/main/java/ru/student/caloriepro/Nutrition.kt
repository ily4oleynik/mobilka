package ru.student.caloriepro

data class Nutrients(val kcal: Double = 0.0, val protein: Double = 0.0, val fat: Double = 0.0, val carbs: Double = 0.0) {
    operator fun plus(other: Nutrients) = Nutrients(kcal + other.kcal, protein + other.protein, fat + other.fat, carbs + other.carbs)
    fun portion(grams: Double): Nutrients {
        require(grams.isFinite() && grams in 1.0..5000.0)
        val factor = grams / 100.0
        return Nutrients(kcal * factor, protein * factor, fat * factor, carbs * factor)
    }
}
data class Goal(val kcal: Int = 2000, val proteinPercent: Int = 25, val fatPercent: Int = 30) {
    val carbsPercent get() = 100 - proteinPercent - fatPercent
    val nutrients get() = Nutrients(kcal.toDouble(), kcal * proteinPercent / 400.0, kcal * fatPercent / 900.0, kcal * carbsPercent / 400.0)
}
