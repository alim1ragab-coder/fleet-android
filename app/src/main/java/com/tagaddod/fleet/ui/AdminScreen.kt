package com.tagaddod.fleet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tagaddod.fleet.data.Api
import com.tagaddod.fleet.data.Store
import com.tagaddod.fleet.data.normalizeArabic
import com.tagaddod.fleet.notify.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * إدارة النظام, the supervisor's screen: the default allowance, a sync, adding accounts, the
 * accounts themselves with their reset and delete, the opens log, and — for علي رجب alone — the
 * control tab for the reps' notifications.
 */
@Composable
fun AdminScreen(store: Store, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var data by remember { mutableStateOf<Api.AdminData?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    var allowance by remember { mutableStateOf("") }
    var newName by remember { mutableStateOf("") }
    var newPhone by remember { mutableStateOf("") }
    var newRole by remember { mutableStateOf("مندوب") }
    var asking by remember { mutableStateOf<Ask?>(null) }

    var reminderOn by remember { mutableStateOf(store.reminderEnabled) }
    var reminderHour by remember { mutableStateOf(store.reminderHour) }
    var reminderMinute by remember { mutableStateOf(store.reminderMinute) }

    val isAliRagab = remember(store.name) { normalizeArabic(store.name).contains(normalizeArabic("علي رجب")) }

    fun pull() {
        val token = store.token ?: return
        loading = true
        error = ""
        scope.launch {
            try {
                val fresh = withContext(Dispatchers.IO) { Api.adminData(token) }
                data = fresh
                if (allowance.isBlank()) allowance = trimNumber(fresh.defaultAllowance)
            } catch (err: Exception) {
                error = err.message ?: "تعذر تحميل إدارة النظام."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { pull() }

    fun run(action: Ask, pin: String) {
        val token = store.token ?: return
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    when (action) {
                        is Ask.Reset -> Api.resetPassword(token, action.account.phone, pin)
                        is Ask.Delete -> Api.deleteAccount(token, action.account.phone, pin)
                    }
                }
                note = when (action) {
                    is Ask.Reset -> "اتصفّر الرقم السري لـ «${action.account.name}»."
                    is Ask.Delete -> "اتحذف حساب «${action.account.name}» نهائياً من النظام."
                }
                asking = null
                pull()
            } catch (err: Exception) {
                error = err.message ?: "تعذر تنفيذ الطلب."
                asking = null
            }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "رجوع") }
                Column(Modifier.weight(1f)) {
                    Text("إدارة النظام", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "الحسابات، البدل الافتراضي، سجل الفتحات",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (loading && data == null) {
            item {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        if (error.isNotBlank()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Column(Modifier.padding(12.dp)) {
                        Text(error, fontSize = 12.sp, color = MaterialTheme.colorScheme.onErrorContainer)
                        TextButton(onClick = { pull() }) { Text("جرّب تاني") }
                    }
                }
            }
        }
        if (note.isNotBlank()) {
            item {
                Text(note, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
            }
        }

        // 1. بدل السفر الافتراضي
        item {
            Section("بدل السفر الافتراضي") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = allowance,
                        onValueChange = { allowance = it },
                        label = { Text("قيمة البدل (جنيه)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        val value = allowance.trim().toDoubleOrNull()
                        if (value == null || value < 0) {
                            error = "أدخل قيمة بدل صحيحة."
                        } else {
                            val token = store.token ?: return@Button
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { Api.setAllowance(token, value) }
                                    note = "اتحفظ البدل الافتراضي: ${trimNumber(value)} جنيه."
                                    error = ""
                                } catch (err: Exception) {
                                    error = err.message ?: "تعذر حفظ البدل."
                                }
                            }
                        }
                    }) { Text("حفظ البدل") }
                }
            }
        }

        // 2. مزامنة البيانات
        item {
            Section("مزامنة البيانات") {
                Text(
                    data?.syncLine ?: "لسه مفيش مزامنة.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = { pull() }) { Text("مزامنة الآن") }
            }
        }

        // 3. إضافة مندوب أو مشرف
        item {
            Section("إضافة مندوب أو مشرف") {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("الاسم") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = newPhone,
                    onValueChange = { newPhone = it },
                    label = { Text("رقم التليفون") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("مندوب", "مشرف").forEach { role ->
                        val active = newRole == role
                        OutlinedButton(onClick = { newRole = role }) {
                            Text(role, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Button(onClick = {
                    val phone = digitsOf(newPhone)
                    if (newName.trim().length < 2 || phone.length < 10) {
                        error = "أدخل اسمًا ورقم تليفون صحيحًا."
                    } else {
                        val token = store.token ?: return@Button
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { Api.addAccount(token, newName.trim(), phone, newRole) }
                                note = "اتضاف «${newName.trim()}» كـ$newRole. الحساب من غير رقم سري، وأول دخول بيعمله."
                                error = ""
                                newName = ""
                                newPhone = ""
                                pull()
                            } catch (err: Exception) {
                                error = err.message ?: "تعذر إضافة الحساب."
                            }
                        }
                    }
                }) { Text("إضافة الحساب") }
            }
        }

        // 4. الحسابات
        item {
            Section("الحسابات") {
                val accounts = data?.accounts.orEmpty()
                if (accounts.isEmpty()) {
                    Text("مفيش حسابات محمّلة.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                accounts.forEach { account ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                account.name + if (account.role == "admin") " (مشرف)" else "",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Text(account.phone, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                lastSeen(account.lastSeenAt) + if (!account.hasPin) " · يحتاج لإنشاء رقم سري" else "",
                                fontSize = 11.sp,
                                color = if (!account.hasPin) Gold else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { asking = Ask.Reset(account) }) { Text("تصفير الرقم السري", fontSize = 11.sp) }
                        TextButton(onClick = { asking = Ask.Delete(account) }) {
                            Text("حذف", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        // 5. سجل الفتحات · 48 ساعة
        item {
            Section("سجل الفتحات · 48 ساعة") {
                val opens = data?.opens.orEmpty()
                if (opens.isEmpty()) {
                    Text(
                        if (store.token == null) "سجل الدخول الأول عشان تشوف سجل الفتحات."
                        else "مفيش فتحات في آخر 48 ساعة.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                opens.forEach { open ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(open.name.ifBlank { open.phone }, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(openTime(open.at), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(6.dp))
                        Text("±${open.accuracy.toInt()}م", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // 6. إشعارات المناديب — علي رجب وحده
        if (isAliRagab) {
            item {
                Section("إشعارات المناديب") {
                    Text(
                        "التحكم في تنبيه التسجيل اليومي على الجهاز ده. الإشعارات محلية، مفيش دفع من السيرفر.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("تذكير التسجيل اليومي", fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Switch(
                            checked = reminderOn,
                            onCheckedChange = { on ->
                                reminderOn = on
                                store.reminderEnabled = on
                                ReminderScheduler.schedule(context)
                            }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("ميعاد التذكير", fontSize = 13.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            reminderHour = (reminderHour + 1) % 24
                            store.reminderHour = reminderHour
                            ReminderScheduler.schedule(context)
                        }) { Text("${two(reminderHour)}:${two(reminderMinute)}") }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }

    asking?.let { action ->
        AskPinDialog(
            action = action,
            onDismiss = { asking = null },
            onConfirm = { pin -> run(action, pin) }
        )
    }
}

sealed class Ask {
    data class Reset(val account: Api.AccountRow) : Ask()
    data class Delete(val account: Api.AccountRow) : Ask()
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun AskPinDialog(action: Ask, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    val account = when (action) {
        is Ask.Reset -> action.account
        is Ask.Delete -> action.account
    }
    val message = when (action) {
        is Ask.Reset -> "هتلغي الرقم السري لحساب «${account.name}» (${account.phone}). عند الدخول القادم سيتعيّن عليه تعيين رقم سري جديد. متأكد؟"
        is Ask.Delete -> "هتحذف حساب «${account.name}» (${account.phone} · ${account.role}) نهائياً من النظام. متأكد؟"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (action is Ask.Reset) "تصفير الرقم السري" else "حذف حساب") },
        text = {
            Column {
                Text(message, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it },
                    label = { Text("رقمك السري (المشرف)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { if (pin.isNotBlank()) onConfirm(pin) }) {
                Text("تأكيد", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

private fun digitsOf(value: String): String =
    value.filter { it.isDigit() }.let { if (it.startsWith("20") && it.length > 10) "0" + it.drop(2) else it }

private fun trimNumber(value: Double): String {
    val rounded = Math.round(value * 100.0) / 100.0
    return if (rounded == Math.floor(rounded)) rounded.toLong().toString() else rounded.toString()
}

private fun two(value: Int): String = String.format(Locale.US, "%02d", value)

/** «لسه مفتحش» / «دلوقتي» / «من N دقيقة» / «النهاردة HH:mm» / «امبارح HH:mm» / «من N ساعة». */
private fun lastSeen(stamp: String): String {
    if (stamp.isBlank() || stamp == "null") return "لسه مفتحش"
    val at = parseStamp(stamp) ?: return stamp
    val now = System.currentTimeMillis()
    val diff = now - at
    val minutes = diff / 60000
    return when {
        minutes < 1 -> "دلوقتي"
        minutes < 60 -> "من $minutes دقيقة"
        sameDay(at, now) -> "النهاردة " + clock(at)
        sameDay(at, now - 24 * 3600 * 1000L) -> "امبارح " + clock(at)
        minutes < 48 * 60 -> "من ${minutes / 60} ساعة"
        else -> clock(at) + " " + dateOf(at)
    }
}

private fun openTime(stamp: String): String {
    val at = parseStamp(stamp) ?: return stamp
    return if (sameDay(at, System.currentTimeMillis())) clock(at) else clock(at) + " " + dateOf(at)
}

private fun parseStamp(stamp: String): Long? {
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss",
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd HH:mm",
        "yyyy-MM-dd"
    )
    patterns.forEach { pattern ->
        runCatching {
            val format = SimpleDateFormat(pattern, Locale.US)
            format.timeZone = java.util.TimeZone.getTimeZone("UTC")
            format.parse(stamp)?.let { return it.time }
        }
    }
    return stamp.toLongOrNull()
}

private fun sameDay(a: Long, b: Long): Boolean {
    val ca = Calendar.getInstance().apply { timeInMillis = a }
    val cb = Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) &&
        ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
}

private fun clock(at: Long): String = SimpleDateFormat("HH:mm", Locale.US).format(Date(at))

private fun dateOf(at: Long): String = SimpleDateFormat("d/M", Locale.US).format(Date(at))
