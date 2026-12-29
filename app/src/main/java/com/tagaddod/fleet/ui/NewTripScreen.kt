package com.tagaddod.fleet.ui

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tagaddod.fleet.data.Api
import com.tagaddod.fleet.data.ApiException
import com.tagaddod.fleet.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** بدل السفر: one trip per rep per day; the allowance itself comes from the server. */
@Composable
fun NewTripScreen(store: Store, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("tagaddod_store", android.content.Context.MODE_PRIVATE) }

    var date by remember { mutableStateOf(todayIso()) }
    var place by remember { mutableStateOf("") }
    var client by remember { mutableStateOf("") }
    var repPhone by remember { mutableStateOf(store.phone) }
    var reps by remember { mutableStateOf(listOf<Pair<String, String>>()) }
    var clients by remember { mutableStateOf(listOf<String>()) }
    var places by remember { mutableStateOf(listOf<String>()) }
    var allowance by remember { mutableStateOf(0.0) }
    var error by remember { mutableStateOf("") }
    var done by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }

    // draft survives closing the app (tagaddod_trip_draft_v1)
    LaunchedEffect(Unit) {
        prefs.getString("tagaddod_trip_draft_v1", null)?.let { raw ->
            try {
                val o = JSONObject(raw)
                date = o.optString("date", date)
                place = o.optString("place", "")
                client = o.optString("client", "")
                repPhone = o.optString("repPhone", store.phone).ifBlank { store.phone }
            } catch (_: Exception) {
            }
        }
        val token = store.token ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            try {
                val snapshot = Api.tripLookups(token)
                reps = snapshot.reps
                clients = snapshot.clients
                places = snapshot.places
                allowance = snapshot.allowance
            } catch (_: Exception) {
            }
        }
    }

    fun saveDraft() {
        prefs.edit().putString(
            "tagaddod_trip_draft_v1",
            JSONObject()
                .put("date", date)
                .put("place", place)
                .put("client", client)
                .put("repPhone", repPhone)
                .toString()
        ).apply()
    }

    fun submit() {
        error = ""
        done = ""
        if (date.isBlank()) {
            error = "اختر تاريخ الرحلة."
            return
        }
        if (store.role == "admin" && repPhone.isBlank()) {
            error = "اختر المندوب."
            return
        }
        if (place.isBlank()) {
            error = "اكتب المكان."
            return
        }
        if (client.isBlank()) {
            error = "اكتب اسم العميل."
            return
        }
        val token = store.token ?: run { error = "سجّل الدخول الأول."; return }
        saving = true
        scope.launch {
            try {
                val duplicate = withContext(Dispatchers.IO) { Api.tripExists(token, repPhone.ifBlank { store.phone }, date) }
                if (duplicate) {
                    error = "تم تسجيل رحلة لهذا المندوب في هذا التاريخ بالفعل."
                    saving = false
                    return@launch
                }
                withContext(Dispatchers.IO) {
                    Api.addTrip(
                        token = token,
                        date = date,
                        place = place.trim(),
                        client = client.trim(),
                        repPhone = repPhone.ifBlank { store.phone }
                    )
                }
                done = "تم تسجيل الرحلة. البدل ${fmt(allowance)} جنيه."
                prefs.edit().remove("tagaddod_trip_draft_v1").apply()
                place = ""
                client = ""
            } catch (e: ApiException) {
                error = e.message ?: "تعذر تسجيل الرحلة."
            } catch (e: Exception) {
                error = "تعذر الاتصال بالسيرفر. جرّب تاني."
            } finally {
                saving = false
            }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "رجوع") }
                Text("تسجيل بدل السفر", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            }
        }

        item {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .padding(4.dp)
            ) {
                DateRow3(date) { date = it; saveDraft() }
                Spacer(Modifier.height(8.dp))
                if (store.role == "admin" && reps.isNotEmpty()) {
                    Text("المندوب", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        reps.take(4).forEach { (name, phone) ->
                            TextButton(onClick = { repPhone = phone; saveDraft() }) {
                                Text(
                                    if (phone == repPhone) "✓ $name" else name,
                                    fontSize = 13.sp,
                                    color = if (phone == repPhone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        "المندوب: ${store.name.ifBlank { store.phone }}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = place,
                    onValueChange = { place = it; saveDraft() },
                    label = { Text("المكان") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                if (places.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        places.filter { it.isNotBlank() && it != place }.take(3).forEach { suggestion ->
                            TextButton(onClick = { place = suggestion; saveDraft() }) { Text(suggestion, fontSize = 12.sp) }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = client,
                    onValueChange = { client = it; saveDraft() },
                    label = { Text("اسم العميل") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                if (clients.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        clients.filter { it.isNotBlank() && it != client }.take(3).forEach { suggestion ->
                            TextButton(onClick = { client = suggestion; saveDraft() }) { Text(suggestion, fontSize = 12.sp) }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    if (allowance > 0) "قيمة البدل: ${fmt(allowance)} جنيه (من إعداد السيرفر)" else "قيمة البدل بتتحدد من السيرفر وقت الحفظ.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (error.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (done.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(done, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(10.dp))
                Button(onClick = { submit() }, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                    Text(if (saving) "جاري الحفظ..." else "حفظ الرحلة")
                }
            }
        }
    }
}

@Composable
private fun DateRow3(iso: String, onChange: (String) -> Unit) {
    val parts = iso.split("-")
    var day by remember(iso) { mutableStateOf(parts.getOrElse(2) { "" }) }
    var month by remember(iso) { mutableStateOf(parts.getOrElse(1) { "" }) }
    var year by remember(iso) { mutableStateOf(parts.getOrElse(0) { "" }) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = day, onValueChange = { day = it.filter { c -> c.isDigit() }.take(2); pushDate(day, month, year, onChange) },
            label = { Text("يوم") }, modifier = Modifier.width(74.dp), singleLine = true
        )
        Spacer(Modifier.width(6.dp))
        OutlinedTextField(
            value = month, onValueChange = { month = it.filter { c -> c.isDigit() }.take(2); pushDate(day, month, year, onChange) },
            label = { Text("شهر") }, modifier = Modifier.width(74.dp), singleLine = true
        )
        Spacer(Modifier.width(6.dp))
        OutlinedTextField(
            value = year, onValueChange = { year = it.filter { c -> c.isDigit() }.take(4); pushDate(day, month, year, onChange) },
            label = { Text("سنة") }, modifier = Modifier.width(96.dp), singleLine = true
        )
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = {
            val today = todayIso()
            day = today.substring(8, 10); month = today.substring(5, 7); year = today.substring(0, 4)
            onChange(today)
        }) { Text("النهاردة") }
    }
}

private fun pushDate(day: String, month: String, year: String, onChange: (String) -> Unit) {
    val d = day.toIntOrNull() ?: return
    val m = month.toIntOrNull() ?: return
    val y = year.toIntOrNull() ?: return
    if (d in 1..31 && m in 1..12 && y in 2000..2100) {
        onChange(String.format(Locale.US, "%04d-%02d-%02d", y, m, d))
    }
}

private fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

private fun fmt(value: Double): String {
    val rounded = Math.round(value * 100.0) / 100.0
    return if (rounded == Math.floor(rounded)) rounded.toLong().toString() else String.format(Locale.US, "%.2f", rounded)
}
