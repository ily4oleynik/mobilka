package ru.student.caloriepro

import android.content.Intent
import android.os.Bundle
import android.widget.ArrayAdapter
import androidx.core.widget.doAfterTextChanged
import ru.student.caloriepro.databinding.ActivityAddMealBinding

class AddMealActivity : BaseActivity() {
    private var _binding: ActivityAddMealBinding? = null
    private val binding get() = requireNotNull(_binding)
    private var saving = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        _binding = ActivityAddMealBinding.inflate(layoutInflater)
        setup(binding.root, if (intent.hasExtra(EXTRA_ENTRY)) R.string.edit_meal else R.string.add_meal)
        binding.foodInput.setAdapter(ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, repository.foods.map { it.name }))
        if (savedInstanceState == null) {
            binding.mealType.setSelection(intent.getIntExtra(EXTRA_TYPE, 0).coerceIn(0, 3))
            repository.foods.find { it.id==intent.getIntExtra(EXTRA_FOOD,-1) }?.let { binding.foodInput.setText(it.name, false) }
            binding.gramsInput.setText(R.string.default_grams)
            intent.getStringExtra(EXTRA_ENTRY)?.let { id ->
                val entry=repository.get(id)
                if(entry==null) { toast(R.string.entry_missing);finish();return }
                binding.mealType.setSelection(entry.type)
                binding.foodInput.setText(repository.food(entry.foodId).name,false)
                binding.gramsInput.setText(number(entry.grams))
            }
        }
        binding.foodInput.doAfterTextChanged { binding.foodInput.error = null; preview() }
        binding.gramsInput.doAfterTextChanged { binding.gramsInput.error = null; preview() }
        binding.save.setOnClickListener { save() }
        binding.cancel.setOnClickListener { finish() }
        preview()
    }
    override fun onPostCreate(savedInstanceState: Bundle?) { super.onPostCreate(savedInstanceState); preview() }
    override fun onRemoteDataLoaded() {
        binding.foodInput.setAdapter(ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, repository.foods.map { it.name }))
        preview()
    }
    private fun chosenFood() = repository.foods.find { it.name.equals(binding.foodInput.text.toString().trim(), ignoreCase = true) }
    private fun grams() = binding.gramsInput.text.toString().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in 1.0..5000.0 }
    private fun preview() {
        val food = chosenFood()
        val grams = grams()
        val n = if (food != null && grams != null) food.nutrients.portion(grams) else Nutrients()
        binding.energy.text = getString(R.string.energy_value, energy(n.kcal), unit())
        binding.macroPreview.text = macroText(n)
    }
    private fun save() {
        if (saving) return
        val food = chosenFood()
        val grams = grams()
        if (food == null) { binding.foodInput.error = getString(R.string.food_error); return }
        if (grams == null) { binding.gramsInput.error = getString(R.string.grams_error); return }
        saving = true
        val entryId=intent.getStringExtra(EXTRA_ENTRY)
        val type = binding.mealType.selectedItemPosition
        val selected = date
        perform({
            check(if(entryId==null) repository.add(selected,type,food.id,grams)
                else repository.update(entryId,selected,type,food.id,grams))
        }, onFailure = { saving = false }) {
            setResult(RESULT_OK, Intent().putExtra(EXTRA_FOOD, food.id).putExtra("grams", grams).putExtra("kcal", food.nutrients.portion(grams).kcal))
            toast(R.string.saved)
            finish()
        }
    }
    override fun onDestroy() { super.onDestroy(); _binding = null }
}
