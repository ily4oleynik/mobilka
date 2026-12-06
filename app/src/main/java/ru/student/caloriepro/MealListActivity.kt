package ru.student.caloriepro

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ru.student.caloriepro.databinding.ActivityMealListBinding
import ru.student.caloriepro.databinding.ItemMealBinding
import ru.student.caloriepro.databinding.ItemSectionBinding

class MealListActivity : BaseActivity() {
    private var _binding: ActivityMealListBinding? = null
    private val binding get() = requireNotNull(_binding)
    private val adapter = MealAdapter()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        _binding = ActivityMealListBinding.inflate(layoutInflater)
        setup(binding.root, R.string.meals)
        binding.dateLabel.text = dateText(date)
        binding.mealList.layoutManager = LinearLayoutManager(this)
        binding.mealList.adapter = adapter
        binding.addMeal.setOnClickListener { startActivity(Intent(this, AddMealActivity::class.java).putExtra(EXTRA_DATE, date.toString()).putExtra(EXTRA_TYPE, intent.getIntExtra(EXTRA_TYPE, 0))) }
    }
    override fun onResume() { super.onResume(); refresh() }
    override fun onRemoteDataLoaded() { refresh() }
    private fun refresh() {
        val entries = repository.meals(date)
        val types = resources.getStringArray(R.array.meal_types)
        adapter.rows = buildList {
            for (type in 0..3) {
                add(types[type])
                val section = entries.filter { it.type == type }
                if (section.isEmpty()) add(getString(R.string.empty_section)) else addAll(section)
            }
        }
        adapter.notifyDataSetChanged()
        binding.empty.isVisible = entries.isEmpty()
        val section = intent.getIntExtra(EXTRA_TYPE, -1)
        if (section in 0..3 && !adapter.scrolled) {
            binding.mealList.scrollToPosition(adapter.rows.indexOf(types[section]))
            adapter.scrolled = true
        }
    }
    private inner class MealAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        var rows = emptyList<Any>()
        var scrolled = false
        inner class Section(val row: ItemSectionBinding) : RecyclerView.ViewHolder(row.root)
        inner class Entry(val row: ItemMealBinding) : RecyclerView.ViewHolder(row.root)
        override fun getItemCount() = rows.size
        override fun getItemViewType(position: Int) = if (rows[position] is Meal) 1 else 0
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == 0) Section(ItemSectionBinding.inflate(inflater, parent, false)) else Entry(ItemMealBinding.inflate(inflater, parent, false))
        }
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val item = rows[position]
            if (holder is Section) holder.row.title.text = item as String
            if (holder is Entry && item is Meal) {
                val food = repository.food(item.foodId)
                holder.row.root.isClickable=true
                holder.row.root.isFocusable=true
                holder.row.root.setOnClickListener { startActivity(Intent(this@MealListActivity, MealDetailActivity::class.java).putExtra(EXTRA_ENTRY,item.id).putExtra(EXTRA_DATE,item.date)) }
                holder.row.name.text = food.name
                holder.row.details.text = getString(R.string.portion, number(item.grams), energy(repository.nutrients(item).kcal), unit())
                holder.row.delete.contentDescription = getString(R.string.delete_message, food.name)
                holder.row.delete.setOnClickListener {
                    AlertDialog.Builder(this@MealListActivity).setTitle(R.string.delete_title)
                        .setMessage(getString(R.string.delete_message, food.name)).setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.delete) { _, _ -> perform({ check(repository.delete(item.id)) }) { refresh() } }.show()
                }
            }
        }
    }
    override fun onDestroy() { super.onDestroy(); _binding = null }
}
