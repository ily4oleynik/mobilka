package ru.student.caloriepro
import android.os.Bundle
import android.content.Intent
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import ru.student.caloriepro.databinding.ActivityAccountBinding
class AccountActivity: BaseActivity() {
    private var _binding: ActivityAccountBinding?=null
    private val binding get()=requireNotNull(_binding)
    private val executor=java.util.concurrent.Executors.newSingleThreadExecutor()
    private val accounts by lazy {AccountStore(this)}
    private var mode=0
    private var busy=false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState);mode=savedInstanceState?.getInt("mode") ?: 0
        _binding=ActivityAccountBinding.inflate(layoutInflater);setup(binding.root,R.string.login_title)
        binding.signIn.setOnClickListener {execute()}
        binding.register.setOnClickListener {mode=if(mode==1)0 else 1;render()}
        binding.reset.setOnClickListener {mode=if(mode==2)0 else 2;render()}
        binding.guest.setOnClickListener {select("guest")};render()
    }
    private fun render() {
        binding.heading.setText(when(mode){1->R.string.register_heading;2->R.string.recovery_heading;else->R.string.login_heading})
        binding.note.setText(when(mode){1->R.string.register_note;2->R.string.recovery_note;else->R.string.login_note})
        binding.signIn.setText(if(busy) R.string.login_busy else when(mode){1->R.string.register;2->R.string.reset_password;else->R.string.sign_in})
        binding.register.setText(if(mode==1) R.string.back_to_login else R.string.register)
        binding.reset.setText(if(mode==2) R.string.back_to_login else R.string.forgot_password)
        binding.recovery.isVisible=mode==2;binding.recoveryLabel.isVisible=mode==2
        listOf(binding.signIn,binding.register,binding.reset,binding.guest).forEach {it.isEnabled=!busy}
    }
    private fun select(login: String) {
        ProfileStore(this).select(login);MealReminder.schedule(this,repository.remindersEnabled())
        startActivity(Intent(this,ProfileActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    }
    private fun execute() {
        if(busy)return
        val login=binding.login.text.toString().trim().lowercase(java.util.Locale.ROOT)
        val password=binding.password.text.toString();val code=binding.recovery.text.toString().trim();val action=mode
        if(login.isBlank() || password.isBlank()) {toast(R.string.account_error);return}
        busy=true;render()
        executor.execute {
            val result=runCatching {when(action){1->accounts.register(login,password);2->{check(accounts.reset(login,code,password));null};else->{check(accounts.login(login,password));null}}}
            runOnUiThread {
                if(_binding==null)return@runOnUiThread
                busy=false;render()
                result.onFailure {showFailure(it, R.string.account_error)}.onSuccess {code ->
                    if(code!=null) AlertDialog.Builder(this).setTitle(R.string.recovery_title).setMessage(getString(R.string.recovery_message,code)).setCancelable(false).setPositiveButton(R.string.ok) {_,_->select(login)}.show()
                    else select(login)
                }
            }
        }
    }
    override fun onSaveInstanceState(outState: Bundle) {outState.putInt("mode",mode);super.onSaveInstanceState(outState)}
    override fun onDestroy() {executor.shutdownNow();super.onDestroy();_binding=null}
}
