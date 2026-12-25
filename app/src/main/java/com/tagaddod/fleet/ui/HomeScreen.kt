package com.tagaddod.fleet.ui

import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tagaddod.fleet.data.Api
import com.tagaddod.fleet.data.HomeState
import com.tagaddod.fleet.data.Store
import com.tagaddod.fleet.notify.ReminderScheduler
import com.tagaddod.fleet.service.LocationHelper
import com.tagaddod.fleet.service.LocationService
import com.tagaddod.fleet.widget.StatusWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(store: Store, onSignedOut: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var state by remember { mutableStateOf<HomeState?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var tracking by remember { mutableStateOf(store.trackingOn) }
    var reminderOn by remember { mutableStateOf(store.reminderEnabled) }
    var reminderHour by remember { mutableStateOf(store.reminderHour) }
    var reminderMinute by remember { mutableStateOf(store.reminderMinute) }
    var interval by remember { mutableStateOf(store.intervalMinutes) }
    var lastSync by remember { mutableStateOf(store.lastSyncAt) }

    fun pull() {
        val token = store.token ?: return
        loading = true
        error = null
        scope.launch {
            try {
                val fix = withContext(Dispatchers.IO) { LocationHelper.lastKnown(context) }
                val fresh = withContext(Dispatchers.IO) { Api.getState(token, fix) }
                state = fresh
                store.name = fresh.name
                store.role = fresh.role
                store.lastSummary = fresh.widgetLine()
                store.lastSubLine = fresh.widgetSub()
                store.lastSyncAt = System.currentTimeMillis()
                lastSync = store.lastSyncAt
                StatusWidgetProvider.updateAll(context)
            } catch (err: Exception) {
                error = err.message ?: "تعذر التحديث."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { pull() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Maroon)
                .padding(horizontal = 18.dp, vertical = 20.dp)
        ) {
            Column {
                Text(
                    "مشغلي الحركة",
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = 12.sp
                )
                Text(
                    state?.name?.takeIf { it.isNotBlank() } ?: store.name.ifBlank { "مندوب" },
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    if (state?.isAdmin == true) "مشرف" else "مندوب",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 12.sp
                )
            }
        }

        Column(modifier = Modifier.padding(16.dp)) {
            if (loading && state == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) { CircularProgressIndicator(color = Maroon) }
            }

            if (error != null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(error ?: "", color = MaroonDark, fontSize = 13.sp)
                        TextButton(onClick = { pull() }) { Text("جرّب تاني") }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            val shown = state
            if (shown != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard(
                        "رحلاتي",
                        shown.tripCount.toString(),
                        "بدل ${HomeState.fmt(shown.allowanceTotal)} ج.م",
                        Modifier.weight(1f)
                    )
                    KpiCard(
                        "إضافي معلق",
                        shown.pendingExtra.toString(),
                        "مستني موافقة",
                        Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard(
                        if (shown.isAdmin) "رحلات الشهر" else "أيام الشهر",
                        shown.monthTrips.toString(),
                        "بدل ${HomeState.fmt(shown.monthAllowance)} ج.م",
                        Modifier.weight(1f)
                    )
                    KpiCard(
                        if (shown.isAdmin) "مناديب" else "آخر تحديث",
                        if (shown.isAdmin) shown.activeReps.toString() else clock(lastSync),
                        if (shown.isAdmin) "أماكن ${shown.locations}" else "من السيرفر",
                        Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(16.dp))
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("التتبع في الخلفية", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(
                                if (tracking) "شغال — بيبعت مكانك كل $interval دقيقة"
                                else "مقفول — مش بيبعت مكان",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = tracking,
                            onCheckedChange = { on ->
                                tracking = on
                                store.trackingOn = on
                                if (on) LocationService.start(context) else LocationService.stop(context)
                            }
                        )
                    }
                    if (tracking) {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (minutes in listOf(5, 10, 15, 30)) {
                                val selected = interval == minutes
                                if (selected) {
                                    Button(onClick = { }) { Text("$minutes د", fontSize = 12.sp) }
                                } else {
                                    OutlinedButton(onClick = {
                                        interval = minutes
                                        store.intervalMinutes = minutes
                                        if (store.trackingOn) LocationService.start(context)
                                    }) { Text("$minutes د", fontSize = 12.sp) }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "آخر تحديث: ${if (lastSync > 0) clock(lastSync) else "—"}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("تذكير يومي", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(
                                "إشعار الساعة ${two(reminderHour)}:${two(reminderMinute)}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = reminderOn,
                            onCheckedChange = { on ->
                                reminderOn = on
                                store.reminderEnabled = on
                                ReminderScheduler.schedule(context)
                            }
                        )
                    }
                    TextButton(onClick = {
                        TimePickerDialog(
                            context,
                            { _, hour, minute ->
                                reminderHour = hour
                                reminderMinute = minute
                                store.reminderHour = hour
                                store.reminderMinute = minute
                                ReminderScheduler.schedule(context)
                            },
                            reminderHour,
                            reminderMinute,
                            true
                        ).show()
                    }) { Text("غيّر وقت التذكير") }
                }
            }

            Spacer(Modifier.height(12.dp))

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("صلاحيات لازم تتظبط مرة واحدة", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        "الموقع «دايم» عشان التتبع يشتغل والشاشة مقفولة، واستثناء من توفير البطارية.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + context.packageName)
                                )
                            )
                        }) { Text("إعدادات الموقع", fontSize = 12.sp) }
                        OutlinedButton(onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                        Uri.parse("package:" + context.packageName)
                                    )
                                )
                            }
                        }) { Text("توفير البطارية", fontSize = 12.sp) }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { pull() }, modifier = Modifier.weight(1f)) {
                    Text(if (loading) "بيحدّث…" else "تحديث")
                }
                OutlinedButton(
                    onClick = {
                        LocationService.stop(context)
                        store.clearSession()
                        onSignedOut()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("خروج") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun KpiCard(label: String, value: String, sub: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Maroon)
            Text(sub, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun two(value: Int): String = if (value < 10) "0$value" else value.toString()

private fun clock(at: Long): String =
    if (at <= 0L) "—" else SimpleDateFormat("h:mm a", Locale("ar", "EG")).format(Date(at))
