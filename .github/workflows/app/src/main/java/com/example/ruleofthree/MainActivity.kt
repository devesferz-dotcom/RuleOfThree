package com.example.ruleofthree

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.*
import androidx.glance.text.FontWeight as GlanceFontWeight
import androidx.glance.text.Text as GlanceText
import androidx.glance.text.TextDecoration as GlanceTextDecoration
import androidx.glance.text.TextStyle as GlanceTextStyle
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.Calendar
import java.util.concurrent.TimeUnit

class DailyReminderWorker(private val context: Context, workerParams: WorkerParameters) : CoroutineWorker(context, workerParams) {
    override suspend fun doWork(): Result {
        showNotification()
        return Result.success()
    }

    private fun showNotification() {
        val channelId = "daily_reminder_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "تذكير المهام اليومي", NotificationManager.IMPORTANCE_DEFAULT)
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val intent = Intent(context, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK }
        val pendingIntent = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_menu_today)
            .setContentTitle("صباح الإنجاز! ☀️")
            .setContentText("ما هي مهامك الـ 3 الأهم اليوم؟")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(1001, notification)
    }

    companion object {
        fun scheduleDailyReminder(context: Context, hour: Int = 8, minute: Int = 0) {
            val now = Calendar.getInstance()
            val target = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            if (target.before(now)) target.add(Calendar.DAY_OF_YEAR, 1)
            val req = PeriodicWorkRequestBuilder<DailyReminderWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(target.timeInMillis - now.timeInMillis, TimeUnit.MILLISECONDS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("daily_morning_reminder", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}

class RuleOfThreeWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val prefs = context.getSharedPreferences("rule_of_three_prefs", Context.MODE_PRIVATE)
        val tasks = listOf(
            Triple(prefs.getString("task_1_title", "إنهاء تصميم واجهة التطبيق") ?: "", prefs.getBoolean("task_1_done", false), true),
            Triple(prefs.getString("task_2_title", "مراجعة الرسائل المهمة") ?: "", prefs.getBoolean("task_2_done", false), false),
            Triple(prefs.getString("task_3_title", "المشي لمدة 20 دقيقة") ?: "", prefs.getBoolean("task_3_done", false), false)
        )
        provideContent { GlanceTheme { WidgetContent(tasks = tasks) } }
    }
}

@Composable
private fun WidgetContent(tasks: List<Triple<String, Boolean, Boolean>>) {
    val doneCount = tasks.count { it.second }
    Column(
        modifier = GlanceModifier.fillMaxSize().background(GlanceTheme.colors.surface).cornerRadius(20.dp).padding(14.dp).clickable(actionStartActivity<MainActivity>()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            GlanceText("مهامك الـ 3 اليوم", style = GlanceTextStyle(color = GlanceTheme.colors.onSurface, fontSize = 15.sp, fontWeight = GlanceFontWeight.Bold), modifier = GlanceModifier.defaultWeight())
            GlanceText("$doneCount / 3", style = GlanceTextStyle(color = GlanceTheme.colors.primary, fontSize = 14.sp, fontWeight = GlanceFontWeight.Bold))
        }
        Spacer(modifier = GlanceModifier.height(10.dp))
         for ((title, isDone, isBig) in tasks) {
            Row(modifier = GlanceModifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                GlanceText(if (isDone) "✓ " else if (isBig) "★ " else "• ", ) }
        } } }
