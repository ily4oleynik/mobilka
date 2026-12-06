package ru.student.caloriepro

import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import ru.student.caloriepro.databinding.ActivityAdminBinding

/** UI convenience checks complement the mandatory role checks in every /admin API route. */
class AdminActivity : BaseActivity() {
    private var _binding: ActivityAdminBinding? = null
    private val binding get() = requireNotNull(_binding)
    private var selectedId: Int? = null
    private var items = emptyList<Food>()
    private var initializing = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        _binding = ActivityAdminBinding.inflate(layoutInflater)
        setup(binding.root, R.string.admin_title)
        if (!ProfileStore(this).isAdmin) { toast(R.string.admin_only); finish(); return }
        selectedId = savedInstanceState?.getInt("selected", -1)?.takeIf { it >= 0 }
        binding.selection.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (!initializing && position in items.indices) { selectedId = items[position].id; showFood(items[position]) }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        binding.newFood.setOnClickListener { selectedId = null; showFood(null) }
        binding.save.setOnClickListener { save() }
        binding.archive.setOnClickListener {
            val id = selectedId ?: return@setOnClickListener
            AlertDialog.Builder(this).setTitle(R.string.admin_archive).setMessage(R.string.admin_archive_note)
                .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.admin_archive) { _, _ ->
                    perform({ check(repository.archiveFood(id)) }) { loadList(); toast(R.string.saved) }
                }.show()
        }
        loadList()
    }
    override fun onRemoteDataLoaded() { loadList() }
    private fun loadList() {
        if (!ProfileStore(this).isAdmin) { finish(); return }
        items = repository.allFoods.filter { it.ownerId == null }.sortedBy { it.name.lowercase() }
        initializing = true
        binding.selection.adapter = ArrayAdapter(this, R.layout.view_spinner_value,
            items.map { if(it.active) it.name else getString(R.string.admin_archived_name,it.name) }).apply {
            setDropDownViewResource(R.layout.item_spinner_option)
        }
        val index = items.indexOfFirst { it.id == selectedId }
        if (index >= 0) binding.selection.setSelection(index)
        binding.selection.post { initializing = false }
        showFood(items.find { it.id == selectedId })
    }
    private fun showFood(food: Food?) {
        binding.formTitle.setText(if(food==null)R.string.admin_new else R.string.admin_edit)
        binding.name.setText(food?.name.orEmpty())
        binding.category.setSelection((food?.category ?: 1)-1)
        binding.kcal.setText(food?.nutrients?.kcal?.let(::number).orEmpty())
        binding.protein.setText(food?.nutrients?.protein?.let(::number).orEmpty())
        binding.fat.setText(food?.nutrients?.fat?.let(::number).orEmpty())
        binding.carbs.setText(food?.nutrients?.carbs?.let(::number).orEmpty())
        binding.archive.isVisible = food?.active == true
        binding.save.setText(if(food?.active==false)R.string.admin_restore else R.string.save)
    }
    private fun save() {
        val name = binding.name.text.toString().trim()
        fun value(s: String, max: Double) = s.replace(',','.').toDoubleOrNull()?.takeIf {it.isFinite() && it in 0.0..max}
        val kcal=value(binding.kcal.text.toString(),2000.0)
        val protein=value(binding.protein.text.toString(),100.0)
        val fat=value(binding.fat.text.toString(),100.0)
        val carbs=value(binding.carbs.text.toString(),100.0)
        if(name.isBlank() || name.length>120 || kcal==null || protein==null || fat==null || carbs==null) {toast(R.string.admin_validation);return}
        val id=selectedId;val category=binding.category.selectedItemPosition+1
        perform({ check(repository.saveCommonFood(id,name,category,Nutrients(kcal,protein,fat,carbs))) }) {
            if(id==null) selectedId=repository.allFoods.filter {it.ownerId==null && it.name==name}.maxByOrNull {it.id}?.id
            loadList();toast(R.string.saved)
        }
    }
    override fun onSaveInstanceState(outState: Bundle) { outState.putInt("selected",selectedId ?: -1);super.onSaveInstanceState(outState) }
    override fun onDestroy() {super.onDestroy();_binding=null}
}
