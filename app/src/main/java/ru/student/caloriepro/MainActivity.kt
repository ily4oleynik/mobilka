package ru.student.caloriepro

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import ru.student.caloriepro.databinding.ActivityMainBinding
import java.time.LocalDate

class MainActivity : BaseActivity() {
    private var _binding: ActivityMainBinding? = null
    private val binding get() = requireNotNull(_binding)
    private var selectedDate = LocalDate.now()
    private val addLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (it.resultCode == RESULT_OK) refresh() }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedDate = savedInstanceState?.getString(EXTRA_DATE)?.let(LocalDate::parse) ?: LocalDate.now()
        _binding = ActivityMainBinding.inflate(layoutInflater)
        setup(binding.root, R.string.diary, true)
        binding.previousDay.setOnClickListener { selectedDate = selectedDate.minusDays(1); refresh() }
        binding.nextDay.setOnClickListener { selectedDate = selectedDate.plusDays(1); refresh() }
        binding.addMeal.setOnClickListener { addLauncher.launch(Intent(this, AddMealActivity::class.java).putExtra(EXTRA_DATE, selectedDate.toString())) }
        listOf(binding.meal0, binding.meal1, binding.meal2, binding.meal3).forEachIndexed { index, button ->
            button.setOnClickListener { startActivity(Intent(this, MealListActivity::class.java).putExtra(EXTRA_DATE, selectedDate.toString()).putExtra(EXTRA_TYPE, index)) }
        }
        binding.apple.setOnClickListener { quickAdd(6, 150.0) }
        binding.banana.setOnClickListener { quickAdd(7, 120.0) }
        binding.yogurt.setOnClickListener { quickAdd(8, 150.0) }
        binding.foodDatabase.setOnClickListener { open(FoodDatabaseActivity::class.java, selectedDate) }
        binding.statistics.setOnClickListener { open(StatsActivity::class.java, selectedDate) }
        binding.settings.setOnClickListener { open(SettingsActivity::class.java) }
    }
    override fun onResume() { super.onResume(); refresh() }
    override fun onRemoteDataLoaded() { refresh() }
    private fun quickAdd(food: Int, grams: Double) {
        val day = selectedDate
        perform({ check(repository.add(day, 3, food, grams)) }) { toast(R.string.saved); refresh() }
    }
    private fun refresh() {
        val entries = repository.meals(selectedDate)
        val n = repository.total(entries)
        val preferences = repository.preferences()
        val goal = preferences.goal.nutrients
        val exceeded = n.kcal > goal.kcal
        intent.putExtra(EXTRA_DATE, selectedDate.toString())
        binding.calorieRing.setProgress(n.kcal, goal.kcal)
        binding.dateLabel.text = dateText(selectedDate)
        binding.nextDay.isEnabled = selectedDate < LocalDate.now()
        binding.calories.text = energy(n.kcal)
        binding.energyGoal.text = energy(goal.kcal)
        binding.nextDay.alpha=if(binding.nextDay.isEnabled) 1f else 0.3f
        binding.calories.setTextColor(ContextCompat.getColor(this, if (exceeded) R.color.danger else R.color.ink))
        binding.summaryCard.setBackgroundResource(if (exceeded) R.drawable.bg_danger else R.drawable.bg_card)
        binding.remaining.text = energy((goal.kcal-n.kcal).coerceAtLeast(0.0))
        binding.limitNotice.isVisible = exceeded
        binding.calorieProgress.max = preferences.goal.kcal
        binding.calorieProgress.progress = n.kcal.toInt().coerceAtMost(preferences.goal.kcal)
        binding.calorieProgress.progressTintList = ColorStateList.valueOf(ContextCompat.getColor(this, if (exceeded) R.color.danger else R.color.primary))
        binding.macroPanel.isVisible = preferences.showMacros
        fun macro(value: Double, target: Double, label: TextView, progress: ProgressBar, color: Int) {
            label.text = getString(R.string.macro_total, number(value), number(target))
            progress.max = 1000
            progress.progress = (value / target * 1000).toInt().coerceIn(0, 1000)
            progress.progressTintList = ColorStateList.valueOf(ContextCompat.getColor(this, color))
        }
        macro(n.protein, goal.protein, binding.proteinValue, binding.proteinProgress, R.color.protein)
        macro(n.fat, goal.fat, binding.fatValue, binding.fatProgress, R.color.fat)
        macro(n.carbs, goal.carbs, binding.carbsValue, binding.carbsProgress, R.color.carbs)
        val names = resources.getStringArray(R.array.meal_types)
        val previews=listOf(binding.mealPreview0,binding.mealPreview1,binding.mealPreview2,binding.mealPreview3)
        listOf(binding.mealAdd0,binding.mealAdd1,binding.mealAdd2,binding.mealAdd3).forEachIndexed { index, plus ->
            plus.contentDescription=getString(R.string.add_to_meal,names[index])
            plus.setOnClickListener { addLauncher.launch(Intent(this,AddMealActivity::class.java).putExtra(EXTRA_DATE,selectedDate.toString()).putExtra(EXTRA_TYPE,index)) }
        }
        listOf(binding.meal0, binding.meal1, binding.meal2, binding.meal3).forEachIndexed { index, button ->
            val section=entries.filter { it.type==index }
            button.text = getString(R.string.meal_summary, names[index], energy(repository.total(section).kcal), unit()).removeSuffix(" ›")
            previews[index].text=if(section.isEmpty()) getString(R.string.meal_empty) else section.take(3).joinToString("\n") { m -> repository.food(m.foodId).name+" · "+getString(R.string.portion,number(m.grams),energy(repository.nutrients(m).kcal),unit()) } + if(section.size>3) "\n"+getString(R.string.meal_more,section.size-3) else ""
            previews[index].setOnClickListener { button.performClick() }
        }
    }
    override fun onSaveInstanceState(outState: Bundle) { outState.putString(EXTRA_DATE, selectedDate.toString()); super.onSaveInstanceState(outState) }
    override fun onDestroy() { super.onDestroy(); _binding = null }
}
