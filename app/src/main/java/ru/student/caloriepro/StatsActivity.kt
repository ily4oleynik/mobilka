package ru.student.caloriepro

import android.os.Bundle
import ru.student.caloriepro.databinding.ActivityStatsBinding

class StatsActivity : BaseActivity() {
    private var _binding: ActivityStatsBinding? = null
    private val binding get() = requireNotNull(_binding)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        _binding = ActivityStatsBinding.inflate(layoutInflater)
        setup(binding.root, R.string.stats, true)
    }
    override fun onResume() { super.onResume(); render() }
    override fun onRemoteDataLoaded() { render() }
    private fun render() {
        val days = (6 downTo 0).map { date.minusDays(it.toLong()) }
        val all = repository.allMeals()
        val totals = days.map { d -> repository.total(all.filter { it.date == d.toString() }) }
        val goal = repository.preferences().goal.kcal.toDouble()
        binding.period.text = getString(R.string.stats_period, dateText(date))
        binding.chart.setData(days, totals.map { it.kcal }, goal, repository.preferences().kilojoules)
        binding.average.text = getString(R.string.average, energy(totals.sumOf { it.kcal } / 7), unit())
        binding.days.text = getString(R.string.days_summary, totals.count { it.kcal <= goal }, totals.count { it.kcal > goal })
        binding.macros.text = getString(R.string.average_macros, number(totals.sumOf { it.protein } / 7), number(totals.sumOf { it.fat } / 7), number(totals.sumOf { it.carbs } / 7))
    }
    override fun onDestroy() { super.onDestroy(); _binding = null }
}
