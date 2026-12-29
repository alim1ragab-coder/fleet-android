package com.tagaddod.fleet.ui

import android.app.DatePickerDialog
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tagaddod.fleet.data.Api
import com.tagaddod.fleet.data.Draft
import com.tagaddod.fleet.data.FleetDatabase
import com.tagaddod.fleet.data.Store
import com.tagaddod.fleet.data.Vehicles
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.io.File
import java.util.Locale

private const val CLOSING_DRAFT = "closing_draft"

@Composable
fun DailyClosingScreen(store: Store, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { FleetDatabase.get(context).drafts() }

    var date by remember { mutableStateOf(today()) }
    var quantity by remember { mutableStateOf("") }
    var clientName by remember { mutableStateOf("") }
    var truckOwner by remember { mutableStateOf("") }
    var orderedQuantity by remember { mutableStateOf("") }
    var clients by remember { mutableStateOf<List<String>>(emptyList()) }
    var todayRows by remember { mutableStateOf<List<ClosingRow>>(emptyList()) }
    var photos by remember { mutableStateOf<List<File>>(emptyList()) }
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var restored by remember { mutableStateOf(false) }

    fun draftJson(): JSONObject = JSONObject()
        .put("date", date)
        .put("quantity", quantity)
        .put("clientName", clientName)
        .put("truckOwner", truckOwner)
        .put("orderedQuantity", orderedQuantity)
        .put("photos", JSONArray(photos.map { it.absolutePath }))

    fun keepDraft() {
        if (!restored) return
        val payload = draftJson().toString()
        scope.launch(Dispatchers.IO) {
            dao.save(Draft(CLOSING_DRAFT, "closing", payload, System.currentTimeMillis()))
        }
    }

    fun loadToday() {
        val token = store.token ?: return
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { Api.closeDays(token) } }
                .onSuccess { rows -> todayRows = rows.filter { it.date == today() } }
        }
    }

    LaunchedEffect(Unit) {
        val saved = withContext(Dispatchers.IO) { dao.load(CLOSING_DRAFT) }
        if (saved != null) {
            val json = runCatching { JSONObject(saved.payload) }.getOrNull()
            if (json != null) {
                date = json.optString("date", today())
                quantity = json.optString("quantity", "")
                clientName = json.optString("clientName", "")
                truckOwner = json.optString("truckOwner", "")
                orderedQuantity = json.optString("orderedQuantity", "")
                val savedPhotos = json.optJSONArray("photos")
                if (savedPhotos != null) {
                    val list = mutableListOf<File>()
                    for (i in 0 until savedPhotos.length()) {
                        val file = File(savedPhotos.optString(i, ""))
                        if (file.exists()) list.add(file)
                    }
                    photos = list
                }
                if (json.length() > 0) message = "رجّعت اللي كتبته آخر مرة."
            }
        }
        restored = true
        clients = parseCached(store.clientsJson)
        val token = store.token
        if (token != null) {
            runCatching { withContext(Dispatchers.IO) { Api.clients(token) } }.onSuccess { fresh ->
                clients = fresh
                store.clientsJson = org.json.JSONArray(fresh).toString()
            }
        }
        loadToday()
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingUri
        if (ok && uri != null) {
            scope.launch {
                runCatching { withContext(Dispatchers.IO) { ProofImage.prepare(context, uri) } }
                    .onSuccess { file ->
                        photos = photos + file
                        keepDraft()
                        error = null
                    }
                    .onFailure { error = it.message ?: "تعذر تجهيز الصورة." }
            }
        }
    }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { withContext(Dispatchers.IO) { ProofImage.prepare(context, uri) } }
                    .onSuccess { file ->
                        photos = photos + file
                        keepDraft()
                        error = null
                    }
                    .onFailure { error = it.message ?: "تعذر قراءة الصورة." }
            }
        }
    }

    fun takePhoto() {
        if (photos.size >= 10) {
            error = "الحد الأقصى 10 صور للفاتورة."
            return
        }
        val file = ProofImage.newFile(context)
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        pendingUri = uri
        camera.launch(uri)
    }

    fun save() {
        if (busy) return
        val token = store.token ?: return
        val received = quantity.trim().toDoubleOrNull()
        val ordered = orderedQuantity.trim().toDoubleOrNull()
        when {
            !Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(date) -> { error = "اختر تاريخ التقفيل."; return }
            clientName.isBlank() -> { error = "اكتب اسم العميل."; return }
            received == null || received <= 0 -> { error = "الكمية المستلمة لازم تكون رقم أكبر من صفر."; return }
            truckOwner.isBlank() -> { error = "اكتب اسم صاحب العربية (عربية مين)."; return }
            ordered == null || ordered <= 0 -> { error = "الكمية المطلوبة في الأوردر لازم تكون رقم أكبر من صفر."; return }
            photos.isEmpty() -> { error = "أضف صورة واحدة على الأقل للفاتورة."; return }
        }
        busy = true
        error = null
        message = null
        scope.launch {
            try {
                val payload = JSONObject()
                    .put("id", "and_close_" + System.currentTimeMillis())
                    .put("date", date)
                    .put("client", clientName.trim())
                    .put("vehicle", truckOwner.trim())
                    .put("receivedQty", received)
                    .put("orderQty", ordered)
                    .put("invoiceImages", withContext(Dispatchers.IO) {
                        val array = JSONArray()
                        photos.forEachIndexed { index, file ->
                            array.put(
                                JSONObject()
                                    .put("name", "invoice_" + (index + 1) + ".jpg")
                                    .put("type", "image/jpeg")
                                    .put("dataUrl", ProofImage.dataUrl(file))
                            )
                        }
                        array
                    })
                withContext(Dispatchers.IO) { Api.addCloseDay(token, payload) }
                withContext(Dispatchers.IO) { dao.clear(CLOSING_DRAFT) }
                quantity = ""
                clientName = ""
                truckOwner = ""
                orderedQuantity = ""
                photos = emptyList()
                message = "التقفيل اتحفظ وظهر للمشرف."
                loadToday()
            } catch (err: Exception) {
                error = err.message ?: "الحفظ فشل. الأرقام محفوظة على الموبايل، جرّب تاني."
            } finally {
                busy = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("رجوع", fontSize = 13.sp) }
            Spacer(Modifier.weight(1f))
            Text("تقفيل اليوم", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Wine)
        }
        Text(
            "الأرقام بتتحفظ على الموبايل أول ما تكتبها، والحفظ بيوصل للمشرف.",
            fontSize = 11.sp,
            color = Muted
        )
        Spacer(Modifier.height(10.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = date,
                onValueChange = { date = it; keepDraft() },
                label = { Text("1. التاريخ") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = {
                val parts = date.split("-")
                val cal = Calendar.getInstance()
                if (parts.size == 3) {
                    cal.set(parts[0].toIntOrNull() ?: 2026, (parts[1].toIntOrNull() ?: 1) - 1, parts[2].toIntOrNull() ?: 1)
                }
                DatePickerDialog(
                    context,
                    { _, year, month, day ->
                        date = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day)
                        keepDraft()
                    },
                    cal.get(Calendar.YEAR),
                    cal.get(Calendar.MONTH),
                    cal.get(Calendar.DAY_OF_MONTH)
                ).show()
            }) { Text("التاريخ", fontSize = 12.sp) }
        }
        Spacer(Modifier.height(8.dp))

        NumberField2("2. الكمية المستلمة", quantity) { quantity = it; keepDraft() }
        PickerField(
            label = "3. اسم العميل",
            value = clientName,
            options = clients,
            emptyHint = "مفيش عملاء مسجلين لسه — اكتب الاسم بنفسك.",
            onChange = { clientName = it; keepDraft() }
        )
        Spacer(Modifier.height(8.dp))
        PickerField(
            label = "4. عربية مين",
            value = truckOwner,
            options = Vehicles.ALL,
            emptyHint = "اكتب صاحب العربية بنفسه.",
            onChange = { truckOwner = it; keepDraft() }
        )
        Spacer(Modifier.height(8.dp))
        NumberField2("5. الكمية المطلوبة في الأوردر", orderedQuantity) { orderedQuantity = it; keepDraft() }

        Card(
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Line),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(12.dp)) {
                Text("6. صورة الفاتورة", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text(
                    if (photos.isEmpty()) "صوّر الفاتورة أو اختارها من المعرض. الحد الأقصى 10 صور."
                    else photos.size.toString() + " صورة — الحد الأقصى 10.",
                    fontSize = 11.sp,
                    color = Muted
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton2("صورة بالكاميرا") { takePhoto() }
                    OutlinedButton2("من المعرض") {
                        if (photos.size >= 10) error = "الحد الأقصى 10 صور للفاتورة." else gallery.launch("image/*")
                    }
                }
                if (photos.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        photos.forEach { file ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                val bitmap = remember(file.absolutePath) {
                                    BitmapFactory.decodeFile(file.absolutePath)
                                }
                                if (bitmap != null) {
                                    Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = "فاتورة",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(64.dp)
                                    )
                                }
                                TextButton(onClick = {
                                    photos = photos.filter { it != file }
                                    keepDraft()
                                }) { Text("مسح", fontSize = 10.sp) }
                            }
                        }
                    }
                }
            }
        }

        if (message != null) {
            Spacer(Modifier.height(8.dp))
            Text(message ?: "", color = Color(0xFF1B5E20), fontSize = 12.sp)
        }
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(error ?: "", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
        }

        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { save() },
            enabled = !busy,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            if (busy) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.height(18.dp))
            } else {
                Text("حفظ التقفيل", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("تقفيلات النهاردة", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Spacer(Modifier.height(6.dp))
        if (todayRows.isEmpty()) {
            Text("مفيش تقفيلات مسجلة النهاردة.", fontSize = 12.sp, color = Muted)
        } else {
            todayRows.forEach { row ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Line),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(row.client, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("مستلم ${fmtQty(row.received)}", fontSize = 11.sp, color = Muted)
                            Text("أوردر ${fmtQty(row.order)}", fontSize = 11.sp, color = Muted)
                            Text(row.vehicle, fontSize = 11.sp, color = Muted)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun OutlinedButton2(label: String, onClick: () -> Unit) {
    androidx.compose.material3.OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp)
    ) { Text(label, fontSize = 12.sp) }
}

@Composable
private fun NumberField2(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw -> onChange(raw.filter { it.isDigit() || it == '.' || it == ',' }.replace(',', '.')) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
    )
}

data class ClosingRow(
    val client: String,
    val received: Double,
    val order: Double,
    val vehicle: String,
    val date: String,
    val repName: String = ""
)

private fun parseCached(raw: String): List<String> {
    val out = mutableListOf<String>()
    runCatching {
        val array = org.json.JSONArray(raw)
        for (i in 0 until array.length()) out.add(array.optString(i, ""))
    }
    return out.filter { it.isNotBlank() }
}

private fun fmtQty(value: Double): String =
    if (value == Math.floor(value)) value.toLong().toString() else String.format(Locale.US, "%.3f", value)

private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
