package ru.student.caloriepro

import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import ru.student.caloriepro.databinding.ActivitySyncBinding

class SyncActivity : BaseActivity() {
    private var _binding: ActivitySyncBinding?=null
    private val binding get()=requireNotNull(_binding)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        _binding=ActivitySyncBinding.inflate(layoutInflater)
        setup(binding.root,R.string.sync_title)
        binding.retry.setOnClickListener { perform({repository.sync()},onFailure={render()}) {render()} }
        binding.mine.setOnClickListener { confirm(R.string.sync_mine_note) {perform({repository.api.applyLocalChanges()},onFailure={render()}) {render()}} }
        binding.discard.setOnClickListener { confirm(R.string.sync_discard_note) {
            repository.api.discardPending();render();connectionStatus()
            perform({repository.sync()},onFailure={render()}) {render()}
        } }
        render()
    }
    private fun confirm(message: Int, block: ()->Unit) {
        AlertDialog.Builder(this).setTitle(R.string.sync_title).setMessage(message)
            .setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.ok) {_,_->block()}.show()
    }
    override fun onRemoteDataLoaded() {render()}
    private fun render() {
        val api=repository.api;val pending=api.pending;val count=pending.count(api.owner)
        val conflict=pending.status(api.owner)=="conflict"
        binding.status.text=if(count==0)getString(R.string.sync_clean) else getString(R.string.sync_pending,count)
        binding.problem.text=pending.error(api.owner)
        binding.problem.isVisible=binding.problem.text.isNotBlank()
        binding.mine.isVisible=conflict;binding.discard.isVisible=count>0
        binding.retry.isEnabled=!conflict
        val operations=pending.batch(api.owner).optJSONArray("operations")
        binding.operations.text=if(operations==null) "" else (0 until operations.length()).joinToString("\n") { i ->
            val label=when(operations.getJSONObject(i).getString("kind")) {
                "meal_save"->R.string.sync_kind_meal_save
                "meal_delete"->R.string.sync_kind_meal_delete
                "meal_clear"->R.string.sync_kind_meal_clear
                "profile"->R.string.sync_kind_profile
                else->R.string.sync_kind_preferences
            }
            getString(R.string.sync_operation,i+1,getString(label))
        }
    }
    override fun onDestroy() {super.onDestroy();_binding=null}
}
