package com.inssaprova.app

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.inssaprova.app.data.StudyDatabase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.util.Calendar

internal object StudyReminder {
    fun prefs(c: Context) = c.appSettingsPreferences()
    fun schedule(c: Context) {
        val p = prefs(c)
        val alarm = c.getSystemService(AlarmManager::class.java)
        val intent = PendingIntent.getBroadcast(c, 21, Intent(c, StudyReminderReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        alarm.cancel(intent)
        if (!p.getBoolean("reminder_enabled", false)) return
        val now = System.currentTimeMillis()
        val mask = p.getInt("reminder_days", 127)
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, p.getInt("reminder_hour", 8))
            set(Calendar.MINUTE, p.getInt("reminder_minute", 0))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        repeat(8) {
            if (next.timeInMillis > now && mask and (1 shl (next.get(Calendar.DAY_OF_WEEK)-1)) != 0) {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.timeInMillis, intent)
                return
            }
            next.add(Calendar.DAY_OF_YEAR, 1)
        }
    }
}

class StudyReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        StudyReminder.schedule(context)
        if (intent.action != null) return
        val p = StudyReminder.prefs(context)
        if (!p.getBoolean("reminder_enabled", false)) return
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val attempts = StudyDatabase.get(context).dao().attempts().first()
                val start = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                val remaining = context.getSharedPreferences("study_missions", Context.MODE_PRIVATE).getInt("daily_goal", p.getInt("daily_goal", 30)).coerceAtLeast(1) - attempts.filter { it.createdAt >= start }.distinctBy { it.questionId }.size
                val errors = attempts.distinctBy { it.questionId }.count { !it.correct }
                val messages = mutableListOf<String>()
                if (p.getBoolean("reminder_goal", true) && remaining > 0) messages.add("Faltam $remaining questões para sua meta diária.")
                if (p.getBoolean("reminder_errors", true) && errors > 0) messages.add("Você tem $errors questões erradas para revisar.")
                if (messages.isEmpty()) return@launch
                val manager = context.getSystemService(NotificationManager::class.java)
                manager.createNotificationChannel(NotificationChannel("study_reminders", "Lembretes de estudo", NotificationManager.IMPORTANCE_DEFAULT))
                val open = PendingIntent.getActivity(context, 22, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                manager.notify(21, Notification.Builder(context, "study_reminders")
                    .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("INSS Aprova")
                    .setContentText(messages.joinToString(" ")).setStyle(Notification.BigTextStyle().bigText(messages.joinToString(" ")))
                    .setContentIntent(open).setAutoCancel(true).build())
            } finally { pending.finish() }
        }
    }
}

@Composable
internal fun StudyReminderSettings() {
    val context = LocalContext.current
    val p = remember(context) { StudyReminder.prefs(context) }
    var enabled by remember { mutableStateOf(p.getBoolean("reminder_enabled", false)) }
    var hour by remember { mutableIntStateOf(p.getInt("reminder_hour", 8)) }
    var minute by remember { mutableIntStateOf(p.getInt("reminder_minute", 0)) }
    var days by remember { mutableIntStateOf(p.getInt("reminder_days", 127)) }
    var goal by remember { mutableStateOf(p.getBoolean("reminder_goal", true)) }
    var errors by remember { mutableStateOf(p.getBoolean("reminder_errors", true)) }
    fun save() {
        p.edit().putBoolean("reminder_enabled", enabled).putInt("reminder_hour", hour).putInt("reminder_minute", minute)
            .putInt("reminder_days", days).putBoolean("reminder_goal", goal).putBoolean("reminder_errors", errors).apply()
        StudyReminder.schedule(context)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        enabled = granted
        save()
    }
    Text("Lembretes de estudo", style = MaterialTheme.typography.titleMedium)
    Row { Text("Ativar lembretes", Modifier.weight(1f)); Switch(enabled, { value ->
        if (value && Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else { enabled = value; save() }
    }) }
    if (enabled) {
        OutlinedButton(onClick = {
            TimePickerDialog(context, { _, h, m -> hour = h; minute = m; save() }, hour, minute, true).show()
        }) { Text("Horário: %02d:%02d".format(hour, minute)) }
        Text("Dias da semana")
        listOf("Domingo", "Segunda", "Terça", "Quarta", "Quinta", "Sexta", "Sábado").forEachIndexed { i, name ->
            Row { Checkbox(days and (1 shl i) != 0, { checked ->
                val next = if (checked) days or (1 shl i) else days and (1 shl i).inv()
                if (next != 0) { days = next; save() }
            }); Text(name) }
        }
        Row { Text("Meta diária pendente", Modifier.weight(1f)); Switch(goal, { goal = it; save() }) }
        Row { Text("Caderno de erros", Modifier.weight(1f)); Switch(errors, { errors = it; save() }) }
        Text("O Android pode atrasar notificações para economizar bateria.", style = MaterialTheme.typography.bodySmall)
    }
}
