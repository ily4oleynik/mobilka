package ru.student.caloriepro
import android.os.Bundle
import ru.student.caloriepro.databinding.ActivityImportFoodBinding
class ImportFoodActivity: BaseActivity() {
    private var _binding: ActivityImportFoodBinding?=null
    private val binding get()=requireNotNull(_binding)
    private val executor=java.util.concurrent.Executors.newSingleThreadExecutor()
    private var product: ImportedFood?=null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState);_binding=ActivityImportFoodBinding.inflate(layoutInflater);setup(binding.root,R.string.import_food)
        binding.fetch.setOnClickListener {
            val code=binding.barcode.text.toString().trim()
            if(code.length !in listOf(8,12,13,14) || !code.all(Char::isDigit)) { binding.barcode.error=getString(R.string.barcode_error);return@setOnClickListener }
            product=null;binding.save.isEnabled=false;binding.fetch.isEnabled=false;binding.result.setText(R.string.import_loading)
            executor.execute { val result=runCatching { FoodApi().lookup(code) };runOnUiThread {
                if(_binding==null) return@runOnUiThread
                binding.fetch.isEnabled=true
                result.onSuccess { p -> product=p;binding.result.text=p.name+"\n"+getString(R.string.per_100,energy(p.nutrients.kcal),unit())+"\n"+macroText(p.nutrients);binding.save.isEnabled=true }
                    .onFailure { binding.result.setText(R.string.import_error) }
            } }
        }
        binding.save.setOnClickListener { product?.let { p -> perform({ check(repository.importFood(p.barcode,p.name,p.nutrients)) }) {toast(R.string.import_done);finish()} } }
    }
    override fun onDestroy() { executor.shutdownNow();super.onDestroy();_binding=null }
}
