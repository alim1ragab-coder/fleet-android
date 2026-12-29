package com.tagaddod.fleet.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.tagaddod.fleet.data.Api
import com.tagaddod.fleet.data.ApiException
import com.tagaddod.fleet.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** مواقع العملاء: the GPS directory every other screen trusts, saved once and reused. */
@Composable
fun LocationsScreen(store: Store, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("tagaddod_store", Context.MODE_PRIVATE) }

    var client by remember { mutableStateOf("") }
    var place by remember { mutableStateOf("") }
    var mapsUrl by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var lat by remember { mutableStateOf<Double?>(null) }
    var lng by remember { mutableStateOf<Double?>(null) }
    var error by remember { mutableStateOf("") }
    var done by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var rows by remember { mutableStateOf(listOf<Api.PlaceRow>()) }
    var deleteTarget by remember { mutableStateOf<Api.PlaceRow?>(null) }
    var showDuplicates by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    fun loadRows() {
        val token = store.token ?: return
        scope.launch {
            try {
                rows = withContext(Dispatchers.IO) { Api.places(token) }
            } catch (_: Exception) {
            }
        }
    }

    LaunchedEffect(Unit) {
        prefs.getString("tagaddod_location_draft_v1", null)?.let { raw ->
            runCatching {
                val o = JSONObject(raw)
                client = o.optString("clientName", "")
                place = o.optString("place", "")
                mapsUrl = o.optString("mapsUrl", "")
                notes = o.optString("notes", "")
            }
        }
        loadRows()
    }

    fun saveDraft() {
        prefs.edit().putString(
            "tagaddod_location_draft_v1",
            JSONObject().put("clientName", client).put("place", place)
                .put("mapsUrl", mapsUrl).put("notes", notes).toString()
        ).apply()
    }

    fun captureGps() {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        if (fine != PackageManager.PERMISSION_GRANTED) {
            permissionLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
            error = "افتح إعدادات الموقع الجغرافي (GPS) من شريط الإشعارات أو فعّل أذونات الموقع للتطبيق حتى يتم حفظ موقع العميل."
            return
        }
        try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (loc == null) {
                error = "افتح إعدادات الموقع الجغرافي (GPS) من شريط الإشعارات أو فعّل أذونات الموقع للتطبيق حتى يتم حفظ موقع العميل."
            } else {
                lat = loc.latitude
                lng = loc.longitude
                error = ""
                done = "تم التقاط موقعك الحالي بنجاح."
            }
        } catch (_: Exception) {
            error = "افتح إعدادات الموقع الجغرافي (GPS) من شريط الإشعارات أو فعّل أذونات الموقع للتطبيق حتى يتم حفظ موقع العميل."
        }
    }

    fun submit() {
        error = ""
        done = ""
        if (client.isBlank()) {
            error = "أدخل اسم العميل أولًا."
            return
        }
        if (mapsUrl.isNotBlank() && !mapsUrl.startsWith("http://") && !mapsUrl.startsWith("https://")) {
            error = "رابط الخريطة يجب أن يبدأ بـ http:// أو https://"
            return
        }
        val token = store.token ?: run { error = "سجّل الدخول الأول."; return }
        saving = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    Api.addLocation(
                        token = token,
                        clientName = client.trim(),
                        place = place.trim(),
                        mapsUrl = mapsUrl.trim(),
                        lat = lat,
                        lng = lng,
                        notes = notes.trim(),
                        createdByPhone = store.phone,
                        createdByName = store.name
                    )
                }
                done = "تم حفظ موقع العميل."
                prefs.edit().remove("tagaddod_location_draft_v1").apply()
                client = ""
                place = ""
                mapsUrl = ""
                notes = ""
                lat = null
                lng = null
                loadRows()
            } catch (e: ApiException) {
                error = e.message ?: "تعذر حفظ الموقع."
            } catch (e: Exception) {
                error = "تعذر الاتصال بالسيرفر. جرّب تاني."
            } finally {
                saving = false
            }
        }
    }

    val duplicates = rows.groupBy { normalizeAr(it.clientName) }.filter { it.value.size > 1 }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "رجوع") }
                Text("مواقع العملاء", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            }
        }

        item {
            Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp)).padding(14.dp)
            ) {
                OutlinedTextField(
                    value = client,
                    onValueChange = { client = it; saveDraft() },
                    label = { Text("اسم العميل") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                if (rows.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth()) {
                        rows.map { it.clientName }.distinct().filter { it.isNotBlank() && it != client }.take(3).forEach { name ->
                            TextButton(onClick = { client = name; saveDraft() }) { Text(name, fontSize = 12.sp) }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = place,
                    onValueChange = { place = it; saveDraft() },
                    label = { Text("المنطقة") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("طنطا", "كفر الشيخ", "المنصورة", "الإسكندرية").forEach { region ->
                        TextButton(onClick = { place = region; saveDraft() }) { Text(region, fontSize = 12.sp) }
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = mapsUrl,
                    onValueChange = { mapsUrl = it; saveDraft() },
                    label = { Text("رابط الموقع") },
                    placeholder = { Text("https://maps.app.goo.gl/…") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { captureGps() }) {
                        Text(
                            if (lat != null) "تم التقاط الموقع ✓" else "التقاط الموقع الحالي (GPS)",
                            fontSize = 12.sp
                        )
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it; saveDraft() },
                    label = { Text("ملاحظات") },
                    placeholder = { Text("بجوار / مدخل...") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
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
                    Text(if (saving) "جاري الحفظ..." else "حفظ الموقع")
                }
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "الدليل (${rows.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { showDuplicates = true }) { Text("تنظيف التكرار", fontSize = 12.sp) }
            }
        }

        items(rows.size) { index ->
            val row = rows[index]
            Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp)).padding(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(row.clientName, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            listOfNotNull(
                                row.place.takeIf { it.isNotBlank() },
                                row.notes.takeIf { it.isNotBlank() }
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (row.mapsUrl.isNotBlank()) {
                        TextButton(onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(row.mapsUrl)))
                            }
                        }) { Text("الخريطة", fontSize = 12.sp) }
                    }
                    TextButton(onClick = { deleteTarget = row }) {
                        Text("حذف", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    if (showDuplicates) {
        AlertDialog(
            onDismissRequest = { showDuplicates = false },
            title = { Text("اقتراحات توحيد أسماء العملاء") },
            text = {
                Column {
                    Text(
                        "توحيد محلي فقط دون تعديل Google Sheets — اختر الشكل القياسي ليُستخدم في التقارير والاقتراحات والإدخالات الجديدة.",
                        style = MaterialTheme.typography.labelSmall
                    )
                    if (duplicates.isEmpty()) {
                        Text("مفيش تكرار في مواقع العملاء.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        duplicates.forEach { (_, group) ->
                            Text(
                                "«${group.first().clientName}» (${group.size} سجل)",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showDuplicates = false }) { Text("تمام") } }
        )
    }

    deleteTarget?.let { row ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("حذف موقع") },
            text = {
                Text("هتحذف موقع العميل «${row.clientName}» (${row.place}) من الدليل ومن Google Sheets. متأكد؟")
            },
            confirmButton = {
                TextButton(onClick = {
                    val token = store.token
                    val target = row
                    deleteTarget = null
                    if (token != null) {
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { Api.deleteLocation(token, target.id) }
                                loadRows()
                            } catch (_: Exception) {
                                error = "تعذر حذف الموقع."
                            }
                        }
                    }
                }) { Text("حذف", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("إلغاء") } }
        )
    }
}

private fun normalizeAr(value: String): String =
    value.replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
        .replace('ة', 'ه').replace('ى', 'ي').replace(" ", "").trim()

private fun shareLocation(context: Context, client: String, place: String, notes: String, mapsUrl: String) {
    val lines = mutableListOf<String>()
    lines.add("📍 اسم العميل: $client")
    if (place.isNotBlank()) lines.add("📌 المنطقة: $place")
    if (notes.isNotBlank()) lines.add("📝 ملاحظات: $notes")
    if (mapsUrl.isNotBlank()) lines.add("🗺️ رابط الموقع: $mapsUrl")
    val text = lines.joinToString("\n")
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        putExtra(Intent.EXTRA_TITLE, "موقع العميل: $client" + if (place.isNotBlank()) " ($place)" else "")
    }
    context.startActivity(Intent.createChooser(intent, "موقع العميل"))
}
