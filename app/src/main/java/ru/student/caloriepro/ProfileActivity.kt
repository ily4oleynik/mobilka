package ru.student.caloriepro
import android.content.Intent
import android.os.Bundle
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.activity.result.contract.ActivityResultContracts
import ru.student.caloriepro.databinding.ActivityProfileBinding
import ru.student.caloriepro.databinding.DialogProfileBinding
class ProfileActivity: BaseActivity() {
    private var _binding: ActivityProfileBinding?=null
    private val binding get()=requireNotNull(_binding)
    private val profile by lazy { ProfileStore(this) }
    private val photo=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) {
            val result=runCatching {
                val file=java.io.File(filesDir,"avatar_"+profile.owner+".img")
                val bytes=contentResolver.openInputStream(uri)!!.use { it.readBytesLimited(8*1024*1024) }
                val bounds=BitmapFactory.Options().apply {inJustDecodeBounds=true}
                BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
                require(bounds.outWidth>0 && bounds.outHeight>0)
                file.writeBytes(bytes);check(profile.saveAvatar(file.absolutePath))
            }
            if(result.isSuccess) render() else toast(R.string.profile_photo_error)
        }
    }
    private fun java.io.InputStream.readBytesLimited(limit: Int): ByteArray {
        val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
        while(true) {val count=read(buffer);if(count<0)break;require(out.size()+count<=limit);out.write(buffer,0,count)}
        return out.toByteArray()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState);_binding=ActivityProfileBinding.inflate(layoutInflater);setup(binding.root,R.string.profile_title,true)
        binding.editProfile.setOnClickListener {edit()}
        binding.choosePhoto.setOnClickListener {photo.launch(arrayOf("image/*"))}
        binding.goals.setOnClickListener {open(SettingsActivity::class.java)}
        binding.admin.setOnClickListener { open(AdminActivity::class.java) }
        binding.preferences.setOnClickListener {open(SettingsActivity::class.java)}
        binding.signIn.setOnClickListener {open(AccountActivity::class.java)}
        binding.switchAccount.setOnClickListener {open(AccountActivity::class.java)}
        binding.logout.setOnClickListener {AlertDialog.Builder(this).setTitle(R.string.logout_title).setMessage(R.string.logout_text).setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.profile_logout) {_,_->perform({ AccountStore(this).logout() }) { MealReminder.schedule(this,repository.remindersEnabled());render() }}.show()}
    }
    override fun onResume() {super.onResume();render()}
    override fun onRemoteDataLoaded() { render() }
    private fun render() {
        binding.admin.isVisible = profile.isAdmin
        (binding.switchAccount.parent as android.view.View).isVisible = !profile.isGuest
        binding.displayName.text=profile.displayName
        binding.accountStatus.text=if(profile.isGuest) getString(R.string.profile_guest_status) else getString(R.string.server_profile_status,profile.owner,getString(if(profile.isAdmin)R.string.role_admin else R.string.role_user))
        binding.weight.text=profile.weight?.let {getString(R.string.weight_value,number(it))} ?: "—"
        binding.target.text=profile.target?.let {getString(R.string.weight_value,number(it))} ?: "—"
        binding.height.text=profile.height?.let {getString(R.string.height_value,number(it))} ?: "—"
        binding.signIn.isVisible=profile.isGuest;binding.switchAccount.isVisible=!profile.isGuest;binding.logout.isVisible=!profile.isGuest
        val entries=repository.allMeals();binding.records.text=getString(R.string.profile_records,entries.size,entries.map {it.date}.distinct().size)
        val goal=repository.preferences().goal;binding.goalSummary.text=getString(R.string.profile_goal_summary,goal.kcal,goal.proteinPercent,goal.fatPercent,goal.carbsPercent)
        binding.avatar.setImageResource(R.drawable.ic_avatar)
        profile.avatar?.let {path -> runCatching {
            val bounds=BitmapFactory.Options().apply {inJustDecodeBounds=true};BitmapFactory.decodeFile(path,bounds)
            var sample=1;while(bounds.outWidth/sample>256 || bounds.outHeight/sample>256)sample*=2
            BitmapFactory.decodeFile(path,BitmapFactory.Options().apply {inSampleSize=sample})?.let {binding.avatar.setImageBitmap(it)}
        } }
    }
    private fun edit() {
        val form=DialogProfileBinding.inflate(layoutInflater)
        form.name.setText(profile.displayName)
        form.weight.setText(profile.weight?.let(::number).orEmpty())
        form.target.setText(profile.target?.let(::number).orEmpty())
        form.height.setText(profile.height?.let(::number).orEmpty())
        val dialog=AlertDialog.Builder(this).setTitle(R.string.profile_edit).setView(form.root)
            .setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.save,null).create()
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name=form.name.text.toString()
            val weight=form.weight.text.toString();val target=form.target.text.toString();val height=form.height.text.toString()
            fun parse(value: String): Double? = if(value.isBlank()) null else value.replace(',','.').toDoubleOrNull() ?: error("invalid")
            val values=runCatching { Triple(parse(weight),parse(target),parse(height)) }
            if(values.isFailure) {toast(R.string.profile_invalid);return@setOnClickListener}
            val v=values.getOrThrow()
            if(name.length>32 || listOf(v.first,v.second).any {it!=null && (!it.isFinite() || it !in 20.0..400.0)} || v.third?.let {!it.isFinite() || it !in 100.0..250.0}==true) {toast(R.string.profile_invalid);return@setOnClickListener}
            perform({ check(profile.save(name,v.first,v.second,v.third)) }) {dialog.dismiss();render();toast(R.string.profile_saved)}
        } };dialog.show()
    }
    override fun onDestroy() {super.onDestroy();_binding=null}
}
