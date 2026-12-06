package ru.student.caloriepro

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.LayoutInflater
import android.widget.AdapterView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ru.student.caloriepro.databinding.ActivityFoodDatabaseBinding
import ru.student.caloriepro.databinding.ItemFoodBinding

class FoodDatabaseActivity : BaseActivity() {
    private var _binding: ActivityFoodDatabaseBinding? = null
    private val binding get() = requireNotNull(_binding)
    private val adapter = FoodAdapter()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        _binding = ActivityFoodDatabaseBinding.inflate(layoutInflater)
        setup(binding.root, R.string.food_database, true)
        binding.foodList.layoutManager = LinearLayoutManager(this)
        binding.foodList.adapter = adapter
        binding.category.adapter = dropdownAdapter(resources.getStringArray(R.array.categories).toList())
        binding.sort.adapter = dropdownAdapter(
            listOf(
                getString(R.string.sort_name),
                getString(R.string.sort_energy),
                getString(R.string.sort_protein)
            )
        )
        binding.sort.onItemSelectedListener=object: AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?,view: View?,position: Int,id: Long)=filter()
            override fun onNothingSelected(parent: AdapterView<*>?)=Unit
        }
        binding.importFood.setOnClickListener { open(ImportFoodActivity::class.java) }
        binding.search.doAfterTextChanged { filter() }
        binding.category.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) = filter()
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        filter()
    }
    override fun onResume() { super.onResume(); filter() }
    override fun onRemoteDataLoaded() { filter() }
    private fun dropdownAdapter(items: List<String>) =
        android.widget.ArrayAdapter(this, R.layout.view_spinner_value, items).apply {
            setDropDownViewResource(R.layout.item_spinner_option)
        }
    private fun filter() {
        val query = binding.search.text.toString().trim()
        val category = binding.category.selectedItemPosition
        adapter.items = repository.foods.filter { it.name.contains(query, ignoreCase = true) && (category <= 0 || it.category == category) }
        adapter.items=when(binding.sort.selectedItemPosition) {
            1 -> adapter.items.sortedBy { it.nutrients.kcal }
            2 -> adapter.items.sortedByDescending { it.nutrients.protein }
            else -> adapter.items.sortedBy { it.name.lowercase() }
        }
        adapter.notifyDataSetChanged()
        binding.count.text = getString(R.string.shown, adapter.items.size, repository.foods.size)
        binding.empty.isVisible = adapter.items.isEmpty()
    }
    private inner class FoodAdapter : RecyclerView.Adapter<FoodAdapter.Holder>() {
        var items = emptyList<Food>()
        inner class Holder(val row: ItemFoodBinding) : RecyclerView.ViewHolder(row.root)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(ItemFoodBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        override fun getItemCount() = items.size
        override fun onBindViewHolder(holder: Holder, position: Int) {
            val food = items[position]
            holder.row.name.text = food.name
            holder.row.energy.text = getString(R.string.per_100, energy(food.nutrients.kcal), unit())
            holder.row.macros.text = macroText(food.nutrients)
            holder.row.root.setOnClickListener { startActivity(Intent(this@FoodDatabaseActivity, AddMealActivity::class.java).putExtra(EXTRA_DATE, date.toString()).putExtra(EXTRA_FOOD, food.id)) }
        }
    }
    override fun onDestroy() { super.onDestroy(); _binding = null }
}
