package ru.student.caloriepro

import androidx.core.content.ContextCompat
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import java.text.DecimalFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

abstract class BaseActivity : AppCompatActivity() {
    private val network = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var operationBusy = false
    private var progress: androidx.appcompat.app.AlertDialog? = null
    private var connectionStatus: TextView? = null
    private val timer=android.os.Handler(android.os.Looper.getMainLooper())
    private var loading=false
    private val retry=object: Runnable {
        override fun run() { loadRemote();timer.postDelayed(this,15000) }
    }
    protected fun connectionStatus(offline: Boolean=false) {
        val api=repository.api;val count=api.pending.count(api.owner)
        connectionStatus?.apply {
            isVisible=offline || count>0
            text=when {
                api.pending.status(api.owner)=="conflict" -> getString(R.string.sync_conflict_banner)
                count>0 -> getString(R.string.sync_pending_banner,count)
                else -> getString(R.string.offline_status)
            }
        }
    }
    protected open fun onRemoteDataLoaded() = Unit
    protected fun showFailure(error: Throwable, fallback: Int = R.string.operation_failed) {
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle(R.string.operation_failed)
            .setMessage(if (error is ApiException) error.message else getString(fallback))
            .setPositiveButton(R.string.ok, null).show()
    }
    protected fun <T> perform(block: () -> T, onFailure: () -> Unit = {}, onSuccess: (T) -> Unit) {
        if (operationBusy) return
        operationBusy = true
        progress = androidx.appcompat.app.AlertDialog.Builder(this).setMessage(R.string.server_saving).setCancelable(false).show()
        network.execute {
            val result = runCatching(block)
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                progress?.dismiss(); progress = null; operationBusy = false
                result.onSuccess { connectionStatus(); onSuccess(it) }
                    .onFailure { onFailure(); showFailure(it) }
            }
        }
    }
    private fun loadRemote() {
        if(loading || isFinishing || isDestroyed) return
        loading=true
        val owner = repository.api.owner
        network.execute {
            val result = runCatching { repository.sync() }
            runOnUiThread {
                loading=false
                if (isDestroyed || isFinishing || repository.api.owner != owner) return@runOnUiThread
                connectionStatus(result.isFailure)
                onRemoteDataLoaded()
            }
        }
    }
    override fun onResume() {
        super.onResume()
        if (this !is AccountActivity && this !is AuthorActivity) { loadRemote();timer.postDelayed(retry,15000) }
    }
    override fun onPause() {timer.removeCallbacks(retry);super.onPause()}
    override fun onDestroy() {
        timer.removeCallbacks(retry)
        progress?.dismiss(); network.shutdownNow(); super.onDestroy()
    }
    protected val repository by lazy { Repository(this) }
    protected val date: LocalDate get() = runCatching { LocalDate.parse(intent.getStringExtra(EXTRA_DATE)) }.getOrDefault(LocalDate.now())
    protected fun setup(root: View, title: Int, isMain: Boolean = false) {
        fun dp(value: Int)=(value*resources.displayMetrics.density).toInt()
        val frame=android.widget.LinearLayout(this).apply {orientation=android.widget.LinearLayout.VERTICAL;setBackgroundColor(ContextCompat.getColor(this@BaseActivity,R.color.surface))}
        connectionStatus = TextView(this).apply {
            setText(R.string.offline_status); textSize = 12f
            setPadding(dp(16),dp(8),dp(16),dp(8))
            setTextColor(ContextCompat.getColor(this@BaseActivity,R.color.danger))
            isVisible = false; setOnClickListener { if(repository.api.pending.count(repository.api.owner)>0 && this@BaseActivity !is SyncActivity) open(SyncActivity::class.java) else loadRemote() }
        }
        frame.addView(connectionStatus)
        frame.addView(root,android.widget.LinearLayout.LayoutParams(-1,0,1f))
        val destinations=listOf(MainActivity::class.java to R.string.nav_diary,FoodDatabaseActivity::class.java to R.string.nav_food,StatsActivity::class.java to R.string.nav_stats,ProfileActivity::class.java to R.string.nav_settings)
        var navigation: View?=null
        if(destinations.any {it.first==javaClass}) {
            val nav=android.widget.LinearLayout(this).apply {orientation=android.widget.LinearLayout.HORIZONTAL;setPadding(dp(4),dp(4),dp(4),dp(4));minimumHeight=dp(64);setBackgroundColor(ContextCompat.getColor(this@BaseActivity,R.color.surface))}
            destinations.forEach { (target,label) ->
                val selected=target==javaClass
                val color=ContextCompat.getColor(this,if(selected)R.color.primary_dark else R.color.muted)
                val tab=android.widget.LinearLayout(this).apply {orientation=android.widget.LinearLayout.VERTICAL;gravity=android.view.Gravity.CENTER;setPadding(dp(4),dp(6),dp(4),dp(6));minimumHeight=dp(56);isClickable=true;isFocusable=true;contentDescription=getString(label);isSelected=selected}
                val icon=when(label){R.string.nav_diary->R.drawable.ic_nav_diary;R.string.nav_food->R.drawable.ic_nav_food;R.string.nav_stats->R.drawable.ic_nav_stats;else->R.drawable.ic_nav_profile}
                val image=android.widget.ImageView(this).apply {setImageResource(icon);setColorFilter(color);importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO}
                tab.addView(image,android.widget.LinearLayout.LayoutParams(dp(22),dp(22)))
                val caption=TextView(this).apply {text=getString(label);textSize=11f;setTextColor(color);gravity=android.view.Gravity.CENTER;includeFontPadding=false;maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END;setPadding(0,dp(4),0,0)}
                tab.addView(caption,android.widget.LinearLayout.LayoutParams(-1,-2))
                tab.setOnClickListener {if(!selected)startActivity(Intent(this,target).putExtra(EXTRA_DATE,date.toString()).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))}
                nav.addView(tab,android.widget.LinearLayout.LayoutParams(0,-2,1f))
            }
            frame.addView(nav);navigation=nav
        }
        setContentView(frame)
        val controller=androidx.core.view.WindowCompat.getInsetsController(window,frame)
        val light=resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK != android.content.res.Configuration.UI_MODE_NIGHT_YES
        controller.isAppearanceLightStatusBars=light;controller.isAppearanceLightNavigationBars=light
        findViewById<TextView>(R.id.pageTitle).setText(title)
        findViewById<ImageButton>(R.id.backButton).apply {isVisible=!isMain;setOnClickListener {finish()}}
        findViewById<ImageButton>(R.id.aboutButton).apply {isVisible=this@BaseActivity !is AuthorActivity;setOnClickListener {startActivity(Intent(this@BaseActivity,AuthorActivity::class.java))}}
        ViewCompat.setOnApplyWindowInsetsListener(frame) {view,insets ->
            val bars=insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left,bars.top,bars.right,bars.bottom)
            navigation?.isVisible=!insets.isVisible(WindowInsetsCompat.Type.ime())
            insets
        }
        ViewCompat.requestApplyInsets(frame)
    }
    override fun onNewIntent(intent: Intent) {super.onNewIntent(intent);setIntent(intent)}
    protected fun open(target: Class<*>, selected: LocalDate = date) {
        startActivity(Intent(this, target).putExtra(EXTRA_DATE, selected.toString()))
    }
    protected fun toast(id: Int) = Toast.makeText(this, id, Toast.LENGTH_SHORT).show()
    protected fun number(value: Double): String = DecimalFormat("0.#").format(value)
    protected fun energy(kcal: Double): String = number(if (repository.preferences().kilojoules) kcal * 4.184 else kcal)
    protected fun unit(): String = getString(if (repository.preferences().kilojoules) R.string.kj else R.string.kcal)
    protected fun macroText(n: Nutrients) = getString(R.string.macro_detail, number(n.protein), number(n.fat), number(n.carbs))
    protected fun dateText(value: LocalDate) = value.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ru")))
    companion object { const val EXTRA_DATE = "date"; const val EXTRA_FOOD = "food"; const val EXTRA_TYPE = "type"; const val EXTRA_ENTRY="entry" }
}
