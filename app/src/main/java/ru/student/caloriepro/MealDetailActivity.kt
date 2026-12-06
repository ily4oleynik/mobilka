package ru.student.caloriepro
import android.content.Intent
import android.os.Bundle
import ru.student.caloriepro.databinding.ActivityMealDetailBinding
class MealDetailActivity: BaseActivity() {
    private var _binding: ActivityMealDetailBinding?=null
    private val binding get()=requireNotNull(_binding)
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState);_binding=ActivityMealDetailBinding.inflate(layoutInflater);setup(binding.root,R.string.meal_details) }
    override fun onResume() { super.onResume(); render() }
    override fun onRemoteDataLoaded() { render() }
    private fun render() {
        val entry=repository.get(intent.getStringExtra(EXTRA_ENTRY) ?: "")
        if(entry==null) {toast(R.string.entry_missing);finish();return}
        val food=repository.food(entry.foodId)
        binding.detailTitle.text=food.name
        binding.detailDate.text=dateText(java.time.LocalDate.parse(entry.date))
        binding.detailEnergy.text=getString(R.string.portion,number(entry.grams),energy(repository.nutrients(entry).kcal),unit())
        binding.detailMacros.text=macroText(repository.nutrients(entry))
        binding.edit.setOnClickListener { startActivity(Intent(this,AddMealActivity::class.java).putExtra(EXTRA_ENTRY,entry.id).putExtra(EXTRA_DATE,entry.date)) }
    }
    override fun onDestroy() {super.onDestroy();_binding=null}
}
