package ru.student.caloriepro
import android.app.*
import android.content.*
import android.os.Build
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.util.Calendar
class MealReminder: BroadcastReceiver() {
    override fun onReceive(context: Context,intent: Intent) {
        if(!Repository(context).remindersEnabled()) return
        if(intent.action==Intent.ACTION_BOOT_COMPLETED || intent.action==Intent.ACTION_TIMEZONE_CHANGED) { schedule(context,true);return }
        if(Build.VERSION.SDK_INT>=33 && ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) return
        val manager=context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("diary",context.getString(R.string.reminder_channel),NotificationManager.IMPORTANCE_DEFAULT))
        val open=PendingIntent.getActivity(context,0,Intent(context,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.notify(20,NotificationCompat.Builder(context,"diary").setSmallIcon(R.drawable.ic_app).setContentTitle(context.getString(R.string.reminder_title)).setContentText(context.getString(R.string.reminder_text)).setContentIntent(open).setAutoCancel(true).build())
    }
    companion object {
        fun schedule(context: Context,enabled: Boolean) {
            val alarm=context.getSystemService(AlarmManager::class.java)
            val pending=PendingIntent.getBroadcast(context,20,Intent(context,MealReminder::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            alarm.cancel(pending)
            if(enabled) {
                val next=Calendar.getInstance().apply {set(Calendar.HOUR_OF_DAY,20);set(Calendar.MINUTE,0);set(Calendar.SECOND,0);if(timeInMillis<=System.currentTimeMillis())add(Calendar.DAY_OF_YEAR,1)}
                alarm.setInexactRepeating(AlarmManager.RTC_WAKEUP,next.timeInMillis,AlarmManager.INTERVAL_DAY,pending)
            }
        }
    }
}
