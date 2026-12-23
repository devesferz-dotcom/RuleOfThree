package com.example.ruleofthree

import android.Manifest
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class RuleTask(
    val id: Int,
    val title: String,
    val isBigTask: Boolean,
    val isDone: Boolean = false
)

class MainActivity : ComponentActivity() {
    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                DailyReminderWorker.scheduleDailyReminder(this, hour = 8, minute = 0)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            DailyReminderWorker.scheduleDailyReminder(this, hour = 8, minute = 0)
        }
        enableEdgeToEdge()
        setContent {
            val systemDark = isSystemInDarkTheme()
            var isDarkTheme by remember { mutableStateOf(systemDark) }
            val colorScheme = if (isDarkTheme) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colorScheme) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        RuleOfThreeApp(isDarkTheme = isDarkTheme, onToggleTheme = { isDarkTheme = !isDarkTheme })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RuleOfThreeApp(isDarkTheme: Boolean, onToggleTheme: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("rule_of_three_prefs", Context.MODE_PRIVATE) }
    val dateFormatter = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US) }
    val todayKey = remember { dateFormatter.format(Date()) }
    val yesterdayKey = remember {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -1)
        dateFormatter.format(cal.time)
    }
    val lastSavedDate = remember { prefs.getString("last_date", "") ?: "" }
    val lastCompletedDate = remember { prefs.getString("last_completed_date", "") ?: "" }
    val isNewDay = lastSavedDate != todayKey

    var streakCount by remember {
        val savedStreak = prefs.getInt("streak_count", 0)
        val validStreak = if (lastCompletedDate == todayKey || lastCompletedDate == yesterdayKey) savedStreak else 0
        if (validStreak != savedStreak) prefs.edit().putInt("streak_count", validStreak).apply()
        mutableIntStateOf(validStreak)
    }

    var tasks by remember {
        val loaded = listOf(
            RuleTask(1, prefs.getString("task_1_title", "إنهاء تصميم واجهة التطبيق") ?: "", true, if (isNewDay) false else prefs.getBoolean("task_1_done", false)),
            RuleTask(2, prefs.getString("task_2_title", "مراجعة الرسائل المهمة") ?: "", false, if (isNewDay) false else prefs.getBoolean("task_2_done", false)),
            RuleTask(3, prefs.getString("task_3_title", "المشي لمدة 20 دقيقة") ?: "", false, if (isNewDay) false else prefs.getBoolean("task_3_done", false))
        )
        if (isNewDay) {
            prefs.edit().apply {
                putString("last_date", todayKey)
                loaded.forEach { putBoolean("task_${it.id}_done", false) }
                apply()
            }
        }
        mutableStateOf(loaded)
    }

    fun saveTasks(updated: List<RuleTask>) {
        tasks = updated
        val allNowDone = updated.count { it.isDone } == 3
        val currentLastCompleted = prefs.getString("last_completed_date", "") ?: ""
        var newStreak = streakCount
        val editor = prefs.edit()
        editor.putString("last_date", todayKey)
        if (allNowDone && currentLastCompleted != todayKey) {
            newStreak += 1
            editor.putInt("streak_count", newStreak)
            editor.putString("last_completed_date", todayKey)
        } else if (!allNowDone && currentLastCompleted == todayKey) {
            newStreak = (newStreak - 1).coerceAtLeast(0)
            editor.putInt("streak_count", newStreak)
            editor.putString("last_completed_date", if (newStreak > 0) yesterdayKey else "")
        }
        streakCount = newStreak
        updated.forEach { task ->
            editor.putString("task_${task.id}_title", task.title)
            editor.putBoolean("task_${task.id}_done", task.isDone)
        }
        editor.apply()
        scope.launch { RuleOfThreeWidget().updateAll(context) }
    }

    var editingTask by remember { mutableStateOf<RuleTask?>(null) }
    var editedText by remember { mutableStateOf("") }
    val completedCount = tasks.count { it.isDone }
    val allDone = completedCount == 3
    val todayDate = remember { SimpleDateFormat("EEEE، d MMMM", Locale("ar")).format(Date()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("قاعدة الـ 3 مهام", fontWeight = FontWeight.Bold)
                        Text(todayDate, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                actions = {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (streakCount > 0) Color(0xFFFF6D00).copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Default.LocalFireDepartment, contentDescription = "سلسلة الأيام", tint = if (streakCount > 0) Color(0xFFFF6D00) else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            Text("$streakCount", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = if (streakCount > 0) Color(0xFFFF6D00) else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    IconButton(onClick = { saveTasks(tasks.map { it.copy(isDone = false) }) }) { Icon(Icons.Default.Refresh, contentDescription = "إعادة تعيين الإنجاز") }
                    IconButton(onClick = onToggleTheme) { Icon(if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode, contentDescription = "تبديل المظهر") }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("تقدم اليوم", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("$completedCount / 3", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                    LinearProgressIndicator(progress = { completedCount / 3f }, modifier = Modifier.fillMaxWidth().height(10.dp).clip(CircleShape))
                }
            }
            tasks.forEach { task ->
                TaskCardItem(
                    task = task,
                    onToggleDone = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        saveTasks(tasks.map { if (it.id == task.id) it.copy(isDone = !it.isDone) else it })
                    },
                    onEditClick = { editingTask = task; editedText = task.title }
                )
            }
            AnimatedVisibility(visible = allDone, enter = fadeIn() + scaleIn()) {
                Card(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                        Column {
                            Text("أحسنت! يوم ناجح 🎉", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text("سلسلة إنجازاتك الآن: $streakCount يوم متتالي 🔥", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f))
                        }
                    }
                }
            }
        }
    }

    if (editingTask != null) {
        AlertDialog(
            onDismissRequest = { editingTask = null },
            title = { Text(if (editingTask!!.isBigTask) "تعديل المهمة الكبرى" else "تعديل المهمة") },
            text = { OutlinedTextField(value = editedText, onValueChange = { editedText = it }, label = { Text("عنوان المهمة") }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = {
                    val trimmed = editedText.trim()
                    if (trimmed.isNotEmpty()) saveTasks(tasks.map { if (it.id == editingTask!!.id) it.copy(title = trimmed) else it })
                    editingTask = null
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(onClick = { editingTask = null }) { Text("إلغاء") } }
        )
    }
}

@Composable
fun TaskCardItem(task: RuleTask, onToggleDone: () -> Unit, onEditClick: () -> Unit) {
    ElevatedCard(
        onClick = onToggleDone,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(containerColor = if (task.isBigTask) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surface)
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = task.isDone, onCheckedChange = { onToggleDone() })
            Column(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Box(modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (task.isBigTask) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                    Text(if (task.isBigTask) "المهمة الكبرى" else "مهمة سريعة", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = if (task.isBigTask) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(task.title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (task.isBigTask) FontWeight.SemiBold else FontWeight.Normal, textDecoration = if (task.isDone) TextDecoration.LineThrough else TextDecoration.None, color = if (task.isDone) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f) else MaterialTheme.colorScheme.onSurface)
            }
            IconButton(onClick = onEditClick) { Icon(Icons.Default.Edit, contentDescription = "تعديل المهمة", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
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
        tasks.forEach { (title, isDone, isBig) ->
            Row(modifier = GlanceModifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                GlanceText(if (isDone) "✓ " else if (isBig) "★ " else "• ", style = GlanceTextStyle(color = if (isDone) GlanceTheme.colors.primary else GlanceTheme.colors.secondary, fontSize = 14.sp, fontWeight = GlanceFontWeight.Bold))
                GlanceText(title, maxLines = 1, style = GlanceTextStyle(color = if (isDone) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface, fontSize = 13.sp, fontWeight = if (isBig) GlanceFontWeight.Medium else GlanceFontWeight.Normal, textDecoration = if (isDone) GlanceTextDecoration.LineThrough else GlanceTextDecoration.None))
            }
        }
    }
}

class RuleOfThreeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RuleOfThreeWidget()
}
