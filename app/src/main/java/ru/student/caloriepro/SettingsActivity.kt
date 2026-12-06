package ru.student.caloriepro

import android.os.Bundle
import android.widget.SeekBar
import androidx.appcompat.app.AlertDialog
import ru.student.caloriepro.databinding.ActivitySettingsBinding

class SettingsActivity : BaseActivity() {
    private val exportLauncher=registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if(uri!=null) {
            val result=runCatching { contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { out ->
                out.write("\uFEFF");out.write(getString(R.string.csv_header));out.newLine()
                val types=resources.getStringArray(R.array.meal_types)
                repository.allMeals().forEach { m -> val n=repository.nutrients(m);val food=repository.food(m.foodId)
                    out.write(listOf(m.date,types[m.type],food.name,m.grams,n.kcal,n.protein,n.fat,n.carbs).joinToString(";") { "\""+it.toString().replace("\"","\"\"")+"\"" });out.newLine()
                }
            } ?: error("Output unavailable") }
            toast(if(result.isSuccess) R.string.export_done else R.string.export_error)
        }
    }
    private val notificationPermission=registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { allowed ->
        if(_binding!=null) binding.reminder.isChecked=allowed
        if(!allowed) toast(R.string.reminder_denied)
    }
    private var _binding: ActivitySettingsBinding? = null
    private val binding get() = requireNotNull(_binding)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        _binding = ActivitySettingsBinding.inflate(layoutInflater)
        setup(binding.root, R.string.settings)
        if (savedInstanceState == null) {
            val value = repository.preferences()
            binding.goal.progress = (value.goal.kcal - 500) / 50
            binding.protein.progress = value.goal.proteinPercent - 10
            binding.fat.progress = value.goal.fatPercent - 10
            binding.unit.setSelection(if (value.kilojoules) 1 else 0)
            binding.showMacros.isChecked = value.showMacros
        }
        val listener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) { constrain(seekBar); render() }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        }
        listOf(binding.goal, binding.protein, binding.fat).forEach { it.setOnSeekBarChangeListener(listener) }
        binding.account.setOnClickListener { open(ProfileActivity::class.java) }
        binding.export.setOnClickListener { exportLauncher.launch("CaloriePro.csv") }
        binding.reminder.isChecked=repository.remindersEnabled()
        binding.reminder.setOnCheckedChangeListener { _, checked -> if(checked && android.os.Build.VERSION.SDK_INT>=33 && androidx.core.content.ContextCompat.checkSelfPermission(this,android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
        binding.save.setOnClickListener {
            val reminder = binding.reminder.isChecked
            val value = Preferences(goal(), binding.unit.selectedItemPosition == 1, binding.showMacros.isChecked)
            perform({ check(repository.savePreferences(value, reminder)) }) { MealReminder.schedule(this,reminder); toast(R.string.settings_saved); finish() }
        }
        binding.reset.setOnClickListener {
            AlertDialog.Builder(this).setTitle(R.string.reset_title).setMessage(R.string.reset_message)
                .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.delete) { _, _ ->
                    perform({ check(repository.clear()) }) { toast(R.string.reset_done) }
                }.show()
        }
        render()
    }
    override fun onPostCreate(savedInstanceState: Bundle?) { super.onPostCreate(savedInstanceState); constrain(null); render() }
    private fun constrain(changed: SeekBar?) {
        val sum = binding.protein.progress + binding.fat.progress
        if (sum > 70) {
            if (changed === binding.fat) binding.protein.progress = 70 - binding.fat.progress
            else binding.fat.progress = 70 - binding.protein.progress
        }
    }
    private fun goal() = Goal(500 + binding.goal.progress * 50, 10 + binding.protein.progress, 10 + binding.fat.progress)
    private fun render() {
        val g = goal()
        binding.goalValue.text = getString(R.string.goal_value, g.kcal)
        binding.proteinValue.text = getString(R.string.protein_percent, g.proteinPercent)
        binding.fatValue.text = getString(R.string.fat_percent, g.fatPercent)
        binding.carbsValue.text = getString(R.string.carbs_percent, g.carbsPercent)
        binding.macroNote.text = getString(R.string.macro_settings_note, number(g.nutrients.protein), number(g.nutrients.fat), number(g.nutrients.carbs))
    }
    override fun onDestroy() { super.onDestroy(); _binding = null }
}
