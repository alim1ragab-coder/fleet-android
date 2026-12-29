package com.tagaddod.fleet.ui

import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tagaddod.fleet.R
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

internal val Ink = Color(0xFF1E171A)
internal val Wine = Color(0xFF6B102E)
internal val WineDeep = Color(0xFF3A112D)
internal val Paper = Color(0xFFFBF8F4)
internal val Line = Color(0xFFE2D8CD)
internal val Muted = Color(0xFF4A433E)
internal val Amber = Color(0xFFFFC233)

private data class Service(val title: String, val subtitle: String, val art: Int)

private val SERVICES = listOf(
    Service("تحليل العينات", "حساب الجودة والخصم", R.drawable.tile_oil_analysis),
    Service("تقفيل اليوم", "الفاتورة والكمية", R.drawable.tile_daily_closing),
    Service("البسكول والكارتات", "الميزان وإيصالات الطريق", R.drawable.tile_bascule_tolls),
    Service("بدل السفر", "الرحلات والمحافظات", R.drawable.tile_travel_trips),
    Service("مواقع العملاء", "دليل خرائط GPS", R.drawable.tile_client_gps),
    Service("يوم عمل إضافي", "تسجيل ومراجعة", R.drawable.tile_extra_day),
    Service("السجلات", "سجل الرحلات الشهري", R.drawable.tile_records),
    Service("تسوية العهدة", "المصروفات والإكراميات", R.drawable.tile_cash_settlement)
)

@Composable
fun HomeScreen(store: Store, onSignedOut: () -> Unit, onOpenAnalysis: () -> Unit, onOpenClosing: () -> Unit, onOpenBascule: () -> Unit = {},
    onOpenTrip: () -> Unit = {},
    onOpenExtra: () -> Unit = {},
    onOpenRepExit: () -> Unit = {},
    onOpenRecords: () -> Unit = {},
    onOpenSettlement: () -> Unit = {},
    onOpenAnalyses: () -> Unit = {},
    onOpenDispatch: () -> Unit = {},
    onOpenLocations: () -> Unit = {},
    onOpenAdmin: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var state by remember { mutableStateOf<HomeState?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var soon by remember { mutableStateOf<String?>(null) }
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
            .background(Paper)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        Hero(state = state, fallbackName = store.name, onSoon = { soon = it }, onAnalysis = onOpenAnalysis, onClosing = onOpenClosing)

        if (loading && state == null) {
            Box(Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Wine)
            }
        }
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFF6E4E9))) {
                Column(Modifier.padding(12.dp)) {
                    Text(error ?: "", color = WineDeep, fontSize = 12.sp)
                    TextButton(onClick = { pull() }) { Text("جرّب تاني") }
                }
            }
        }

        if (state?.isAdmin == true) {
            Spacer(Modifier.height(16.dp))
            SectionHeader("أدوات المشرف", "تحكم ومتابعة فورية")
            Spacer(Modifier.height(8.dp))
            WideTile(
                title = "تحرك السيارات (جروب الواتساب)",
                subtitle = "تجهيز، حفظ ومنع تكرار خطوط سير السيارات والسائقين",
                background = Color(0xFFE8F8EF),
                border = Color(0xFF7BD8AF),
                onClick = { onOpenDispatch() }
            )
            Spacer(Modifier.height(8.dp))
            WideTile(
                title = "تفاصيل خروج المناديب",
                subtitle = "تسجيل الخروج والعودة بالصوت أو بالكتابة، ومقارنة الكمية بالتقفيل",
                background = Color(0xFFEFF6FF),
                border = Color(0xFF93C5FD),
                onClick = { onOpenRepExit() }
            )
            Spacer(Modifier.height(8.dp))
            WideTile(
                title = "تحليلات المناديب",
                subtitle = "كل تحليل عمله المندوب، مشارك أو مش مشارك، خلال فترة تختارها",
                background = Color(0xFFFDF2F6),
                border = Color(0xFFE7A9BE),
                onClick = { onOpenAnalyses() }
            )
            Spacer(Modifier.height(8.dp))
            WideTile(
                title = "إدارة النظام",
                subtitle = "الحسابات، البدل الافتراضي، سجل الفتحات والنسخ الاحتياطي",
                background = Color(0xFFF1F5F9),
                border = Color(0xFFCBD5E1),
                onClick = { onOpenAdmin() }
            )
        }

        Spacer(Modifier.height(16.dp))
        SectionHeader("خدماتنا", "اختر الخدمة المطلوبة")
        Spacer(Modifier.height(8.dp))
        SERVICES.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { service ->
                    ServiceTile(
                        service = service,
                        modifier = Modifier.weight(1f),
                        badge = if (service.title == "السجلات" && state?.isAdmin == true) state?.pendingExtra ?: 0 else 0,
                        onClick = {
                            when (service.title) {
                                "تحليل العينات" -> onOpenAnalysis()
                                "تقفيل اليوم" -> onOpenClosing()
                                "البسكول والكارتات" -> onOpenBascule()
                                "بدل السفر" -> onOpenTrip()
                                "يوم عمل إضافي" -> onOpenExtra()
                                "مواقع العملاء" -> onOpenLocations()
                                "السجلات" -> onOpenRecords()
                                "تسوية العهدة" -> onOpenSettlement()
                                else -> soon = service.title
                            }
                        }
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
        }

        Spacer(Modifier.height(8.dp))
        BubbleCard(context)
        Spacer(Modifier.height(8.dp))
        DeviceCard(
            tracking = tracking,
            interval = interval,
            reminderOn = reminderOn,
            reminderHour = reminderHour,
            reminderMinute = reminderMinute,
            lastSync = lastSync,
            onTracking = { on ->
                tracking = on
                store.trackingOn = on
                if (on) LocationService.start(context) else LocationService.stop(context)
            },
            onInterval = { minutes ->
                interval = minutes
                store.intervalMinutes = minutes
                if (store.trackingOn) LocationService.start(context)
            },
            onReminder = { on ->
                reminderOn = on
                store.reminderEnabled = on
                ReminderScheduler.schedule(context)
            },
            onPickTime = {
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
            },
            onRefresh = { pull() },
            loading = loading,
            onSignOut = {
                LocationService.stop(context)
                store.clearSession()
                onSignedOut()
            }
        )
        Spacer(Modifier.height(24.dp))
    }

    val soonTitle = soon
    if (soonTitle != null) {
        AlertDialog(
            onDismissRequest = { soon = null },
            title = { Text("قريب") },
            text = { Text("شاشة «$soonTitle» لسه بتتبني. النسخة الجاية هتفتحها من هنا.", textAlign = TextAlign.Start) },
            confirmButton = { TextButton(onClick = { soon = null }) { Text("تمام") } }
        )
    }
}

@Composable
private fun Hero(state: HomeState?, fallbackName: String, onSoon: (String) -> Unit, onAnalysis: () -> Unit, onClosing: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(330.dp)
            .clip(RoundedCornerShape(26.dp))
    ) {
        Image(
            painter = painterResource(R.drawable.hero_home),
            contentDescription = "أسطول تاجادود",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0x22162146),
                        0.45f to Color(0xCC3A112D),
                        1.0f to WineDeep
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            Text(
                "TAGADDOD · DELTA FLEET",
                color = Amber,
                fontSize = 10.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.6.sp
            )
            Text(
                "بوابة مشغلي الحركة والمناديب",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
            Text(
                greeting(state, fallbackName),
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 28.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "إدارة متكاملة لتحليل العينات، تقفيل اليوم، العهدة والبسكول، بدل السفر ومواقع العملاء.",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onAnalysis,
                    colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Ink),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text("تحليل عينة زيت", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                }
                OutlinedButton(
                    onClick = onClosing,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    modifier = Modifier.background(Color.White.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
                ) {
                    Text("تقفيل اليوم", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}

private fun greeting(state: HomeState?, fallbackName: String): String {
    val name = state?.name?.takeIf { it.isNotBlank() } ?: fallbackName
    val first = name.trim().split(" ").firstOrNull().orEmpty()
    return if (first.isNotBlank()) "أهلاً بك، $first" else "أهلاً بك"
}

@Composable
private fun SectionHeader(title: String, hint: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.weight(1f))
        Text(hint, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Muted)
    }
}

@Composable
private fun WideTile(
    title: String,
    subtitle: String,
    background: Color,
    border: Color,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, border),
        colors = CardDefaults.cardColors(containerColor = background),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, fontSize = 11.sp, color = Muted, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun ServiceTile(service: Service, badge: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Line),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        modifier = modifier
    ) {
        Column(Modifier.padding(9.dp)) {
            Image(
                painter = painterResource(service.art),
                contentDescription = service.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Paper)
            )
            Spacer(Modifier.height(6.dp))
            Text(service.title, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, color = Wine, maxLines = 1)
            Text(
                if (badge > 0) "$badge بانتظار المراجعة" else service.subtitle,
                fontSize = 10.sp,
                color = Muted,
                maxLines = 2,
                lineHeight = 13.sp
            )
        }
    }
}

@Composable
private fun DeviceCard(
    tracking: Boolean,
    interval: Int,
    reminderOn: Boolean,
    reminderHour: Int,
    reminderMinute: Int,
    lastSync: Long,
    onTracking: (Boolean) -> Unit,
    onInterval: (Int) -> Unit,
    onReminder: (Boolean) -> Unit,
    onPickTime: () -> Unit,
    onRefresh: () -> Unit,
    loading: Boolean,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    Card(
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Line),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("التتبع في الخلفية", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Ink)
                    Text(
                        if (tracking) "شغال — بيبعت مكانك كل $interval دقيقة" else "مقفول — مش بيبعت مكان",
                        fontSize = 11.sp,
                        color = Muted
                    )
                }
                Switch(checked = tracking, onCheckedChange = onTracking)
            }
            if (tracking) {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (minutes in listOf(5, 10, 15, 30)) {
                        if (minutes == interval) {
                            Button(onClick = { }, shape = RoundedCornerShape(12.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                                Text("$minutes د", fontSize = 11.sp)
                            }
                        } else {
                            OutlinedButton(onClick = { onInterval(minutes) }, shape = RoundedCornerShape(12.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                                Text("$minutes د", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("تذكير يومي", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Ink)
                    Text("إشعار الساعة ${two(reminderHour)}:${two(reminderMinute)}", fontSize = 11.sp, color = Muted)
                }
                Switch(checked = reminderOn, onCheckedChange = onReminder)
            }
            TextButton(onClick = onPickTime) { Text("غيّر وقت التذكير", fontSize = 12.sp) }
            Text(
                "آخر تحديث: ${if (lastSync > 0) clock(lastSync) else "—"}",
                fontSize = 11.sp,
                color = Muted
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))
                        )
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("إعدادات الموقع", fontSize = 11.sp) }
                OutlinedButton(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:" + context.packageName)
                                )
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("توفير البطارية", fontSize = 11.sp) }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onRefresh, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                    Text(if (loading) "بيحدّث…" else "تحديث", fontSize = 13.sp)
                }
                OutlinedButton(onClick = onSignOut, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                    Text("خروج", fontSize = 13.sp)
                }
            }
        }
    }
}

private fun two(value: Int): String = if (value < 10) "0$value" else value.toString()

private fun clock(at: Long): String =
    if (at <= 0L) "—" else SimpleDateFormat("h:mm a", Locale("ar", "EG")).format(Date(at))
