package com.tagaddod.fleet.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import com.tagaddod.fleet.data.Api
import com.tagaddod.fleet.data.DispatchBook
import com.tagaddod.fleet.data.DispatchRecord
import com.tagaddod.fleet.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * حركة السيارات: prepare the WhatsApp movement message for each vehicle, refuse a duplicate
 * fingerprint, keep the local history and the driver/vehicle books.
 */
@Composable
fun DispatchScreen(store: Store, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val book = remember { DispatchBook(context) }

    var blocks by remember { mutableStateOf<List<DispatchRecord>>(book.blocks()) }
    var history by remember { mutableStateOf<List<DispatchRecord>>(book.history()) }
    var query by remember { mutableStateOf("") }
    var duplicateAsk by remember { mutableStateOf<DispatchRecord?>(null) }
    var resetAsk by remember { mutableStateOf(false) }
    var vehicleEditor by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }

    fun saveBlocks() = book.saveBlocks(blocks)

    fun buildMessage(block: DispatchRecord): String {
        val lines = mutableListOf<String>()
        val plate = block.plate.trim()
        lines.add(
            if (plate.isBlank()) "تحرك ${block.vehicleType}رقم"
            else "تحرك ${block.vehicleType} رقم $plate"
        )
        val from = block.routeFrom.trim()
        val to = block.routeTo.trim()
        when {
            from.isNotBlank() && to.isNotBlank() -> lines.add("من $from إلى $to")
            // Same as the web app: with only one side filled it prints the bare place name.
            from.isNotBlank() -> lines.add(from)
            to.isNotBlank() -> lines.add(to)
        }
        lines.add("سائق: ${block.driverName.trim()}")
        lines.add("هاتف: ${withLeadingZero(block.driverPhone)}")
        if (block.repName.isNotBlank()) {
            lines.add("مندوب: ${block.repName.trim()}")
            lines.add("هاتف: ${withLeadingZero(block.repPhone)}")
        }
        return lines.joinToString("\n")
    }

    fun share(record: DispatchRecord, message: String) {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("TAGADDOD", message))
        } catch (_: Exception) {
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
            putExtra(Intent.EXTRA_TITLE, "تحرك سيارة رقم ${record.plate}")
        }
        context.startActivity(Intent.createChooser(intent, "تحرك سيارة رقم ${record.plate}"))
    }

    fun publish(index: Int) {
        val block = blocks[index]
        status = ""
        if (block.plate.isBlank()) {
            status = "أدخل رقم العربية في (عربية ${index + 1})."
            return
        }
        if (block.routeFrom.isBlank() && block.routeTo.isBlank()) {
            status = "اكتب «من» أو «إلى» على الأقل."
            return
        }
        if (block.driverName.isBlank() || block.driverPhone.isBlank()) {
            status = "أدخل اسم السائق ورقم هاتفه في (عربية ${index + 1})."
            return
        }
        if (block.repName.isNotBlank() && block.repPhone.isBlank()) {
            status = "أدخل رقم هاتف المندوب أو اترك خانة المندوب فارغة في (عربية ${index + 1})."
            return
        }
        val fingerprint = block.fingerprint()
        val existing = history.firstOrNull { it.fingerprint() == fingerprint }
        val message = buildMessage(block)
        if (existing != null) {
            duplicateAsk = block
            return
        }
        val record = block.copy(
            message = message,
            createdAt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).format(Date())
        )
        history = (listOf(record) + history).take(500)
        book.saveHistory(history)
        blocks = blocks.toMutableList().also { it[index] = record }
        saveBlocks()
        book.rememberVehicle(record)
        val token = store.token
        if (token != null) {
            scope.launch {
                withContext(Dispatchers.IO) {
                    runCatching { Api.addDispatch(token, record) }
                }
            }
        }
        share(record, message)
        status = "تم حفظ ونسخ ومشاركة عربية ${index + 1} بنجاح."
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "رجوع") }
                Text("تحرك سيارة", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            }
        }

        blocks.forEachIndexed { index, block ->
            item {
                Column(
                    Modifier.fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
                        .padding(14.dp)
                ) {
                    Text("عربية ${index + 1}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth()) {
                        book.vehicleTypes().take(4).forEach { type ->
                            TextButton(onClick = {
                                blocks = blocks.toMutableList().also { it[index] = it[index].copy(vehicleType = type) }
                                saveBlocks()
                            }) {
                                Text(
                                    if (type == block.vehicleType) "✓ $type" else type,
                                    fontSize = 12.sp,
                                    color = if (type == block.vehicleType) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = block.plate,
                        onValueChange = {
                            blocks = blocks.toMutableList().also { list -> list[index] = list[index].copy(plate = it) }
                            saveBlocks()
                        },
                        label = { Text("رقم العربية") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = block.routeFrom,
                        onValueChange = {
                            blocks = blocks.toMutableList().also { list -> list[index] = list[index].copy(routeFrom = it) }
                            saveBlocks()
                        },
                        label = { Text("من") },
                        placeholder = { Text("مخزن الأشراف / طنطا / الإسكندرية") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = block.routeTo,
                        onValueChange = {
                            blocks = blocks.toMutableList().also { list -> list[index] = list[index].copy(routeTo = it) }
                            saveBlocks()
                        },
                        label = { Text("إلى") },
                        placeholder = { Text("طنطا والعودة / الإسكندرية والعودة / المنصورة والعودة") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = block.driverName,
                        onValueChange = { value ->
                            val known = book.vehicleFor(block.plate)
                            val phone = if (known != null && known.driver == value) known.phone else block.driverPhone
                            blocks = blocks.toMutableList().also {
                                it[index] = it[index].copy(driverName = value, driverPhone = phone)
                            }
                            saveBlocks()
                        },
                        label = { Text("اسم السائق") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = block.driverPhone,
                        onValueChange = {
                            blocks = blocks.toMutableList().also { list -> list[index] = list[index].copy(driverPhone = it) }
                            saveBlocks()
                        },
                        label = { Text("رقم تليفون السائق") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = block.repName,
                        onValueChange = {
                            val rep = book.repFor(it)
                            blocks = blocks.toMutableList().also { list ->
                                list[index] = list[index].copy(repName = it, repPhone = rep?.phone ?: list[index].repPhone)
                            }
                            saveBlocks()
                        },
                        label = { Text("مندوب (اختياري)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    if (block.repName.isNotBlank()) {
                        OutlinedTextField(
                            value = block.repPhone,
                            onValueChange = {
                                blocks = blocks.toMutableList().also { list -> list[index] = list[index].copy(repPhone = it) }
                                saveBlocks()
                            },
                            label = { Text("رقم تليفون المندوب") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        buildMessage(block),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { publish(index) }) { Text("مشاركة") }
                        TextButton(onClick = { vehicleEditor = true }) { Text("دفتر العربيات", fontSize = 12.sp) }
                    }
                }
            }
        }

        if (status.isNotBlank()) {
            item { Text(status, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { resetAsk = true }) { Text("تأكيد إنهاء وتصفير البلوكات") }
            }
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("ابحث في السجل") },
                placeholder = { Text("مثال: حاتم المنصورة") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }

        val filtered = history.filter { record ->
            query.isBlank() || listOf(
                record.plate, record.driverName, record.routeFrom, record.routeTo, record.repName, record.vehicleType
            ).any { it.contains(query.trim(), ignoreCase = true) }
        }
        items(filtered.size) { index ->
            val record = filtered[index]
            Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp)).padding(12.dp)
            ) {
                Text("${record.vehicleType} · ${record.plate}", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    listOf(record.routeFrom, record.routeTo).filter { it.isNotBlank() }.joinToString(" ← "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "سائق: ${record.driverName} · ${record.driverPhone}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row {
                    TextButton(onClick = { share(record, record.message) }) { Text("إعادة مشاركة", fontSize = 12.sp) }
                    TextButton(onClick = {
                        history = history.filter { it.id != record.id }
                        book.saveHistory(history)
                    }) { Text("حذف", fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }

    duplicateAsk?.let { record ->
        AlertDialog(
            onDismissRequest = { duplicateAsk = null },
            title = { Text("تحرك مسجل بالفعل") },
            text = {
                Text("«${record.plate}» مسجل بالفعل لتجنب التكرار. هل تريد إعادة المشاركة مرة أخرى؟")
            },
            confirmButton = {
                TextButton(onClick = {
                    val message = buildMessage(record)
                    share(record, message)
                    duplicateAsk = null
                    status = "تمت إعادة مشاركة العربية ونسخ الرسالة."
                }) { Text("إعادة المشاركة", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { duplicateAsk = null }) { Text("إلغاء") } }
        )
    }

    if (resetAsk) {
        val filled = blocks.count { it.hasData }
        AlertDialog(
            onDismissRequest = { resetAsk = false },
            title = { Text("تصفير البلوكات") },
            text = {
                Text("هتصفّر ${blocks.size} بلوك تحرك سيارة ($filled منها فيها بيانات مكتوبة) وترجع بلوكين فاضيين. متأكد؟")
            },
            confirmButton = {
                TextButton(onClick = {
                    blocks = book.resetBlocks()
                    resetAsk = false
                    status = "تم إنهاء المجموعة وتصفير البلوكات بنجاح."
                }) { Text("صفّر", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { resetAsk = false }) { Text("إلغاء") } }
        )
    }

    if (vehicleEditor) {
        VehicleBookDialog(book = book, onDismiss = { vehicleEditor = false })
    }
}

@Composable
private fun VehicleBookDialog(book: DispatchBook, onDismiss: () -> Unit) {
    var vehicles by remember { mutableStateOf<List<DispatchBook.Vehicle>>(book.vehicles()) }
    var number by remember { mutableStateOf("") }
    var driver by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("دفتر العربيات") },
        text = {
            Column {
                vehicles.forEach { vehicle ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(vehicle.plate, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(
                                "${vehicle.driver} · ${vehicle.phone}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = {
                            vehicles = vehicles.filter { it.plate != vehicle.plate }
                            book.saveVehicles(vehicles)
                        }) { Text("حذف", fontSize = 11.sp, color = MaterialTheme.colorScheme.error) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = number, onValueChange = { number = it }, label = { Text("رقم العربية") }, singleLine = true)
                OutlinedTextField(value = driver, onValueChange = { driver = it }, label = { Text("اسم السائق") }, singleLine = true)
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("التليفون") }, singleLine = true)
                TextButton(onClick = {
                    if (number.isNotBlank() && driver.isNotBlank()) {
                        vehicles = (vehicles.filter { it.plate != number } + DispatchBook.Vehicle(number.trim(), driver.trim(), phone.trim()))
                        book.saveVehicles(vehicles)
                        number = ""
                        driver = ""
                        phone = ""
                    }
                }) { Text("حفظ العربية والسائق") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("تمام") } }
    )
}

private fun withLeadingZero(phone: String): String {
    val digits = phone.filter { it.isDigit() }
    return if (digits.length == 10) "0$digits" else digits
}
