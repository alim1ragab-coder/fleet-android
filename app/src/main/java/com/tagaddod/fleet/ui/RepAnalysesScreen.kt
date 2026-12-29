package com.tagaddod.fleet.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tagaddod.fleet.data.Api
import com.tagaddod.fleet.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private const val ANALYSES_OFFLINE = "الإنترنت فاصل. شاشة تحليلات المناديب بتقرأ من Google Sheets."
private const val ANALYSES_SIGNED_OUT = "سجل الدخول الأول عشان تشوف تحليلات المناديب."

/**
 * تحليلات المناديب: every analysis a rep worked in a period, shared or not, with the four numbers
 * and the deduction, plus a counter per rep. Reads from the sheet, so it needs the network.
 */
@Composable
fun RepAnalysesScreen(store: Store, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()

    var from by remember { mutableStateOf(analysesMonthStart()) }
    var to by remember { mutableStateOf(analysesToday()) }
    var rows by remember { mutableStateOf<List<Api.AnalysisRow>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var loaded by remember { mutableStateOf(false) }
    var rep by remember { mutableStateOf("") }

    fun load() {
        val token = store.token
        if (token == null) {
            error = ANALYSES_SIGNED_OUT
            loaded = true
            return
        }
        loading = true
        error = ""
        scope.launch {
            try {
                val fresh = withContext(Dispatchers.IO) { Api.listAnalyses(token, from, to) }
                rows = fresh
                if (rep.isNotBlank() && fresh.none { it.repName == rep }) rep = ""
            } catch (err: Exception) {
                rows = emptyList()
                error = ANALYSES_OFFLINE
            } finally {
                loading = false
                loaded = true
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    val reps = remember(rows) {
        rows.map { it.repName.ifBlank { it.ownerPhone } }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }
    val shown = if (rep.isBlank()) rows else rows.filter { it.repName.ifBlank { it.ownerPhone } == rep }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "رجوع")
                }
                Column(Modifier.weight(1f)) {
                    Text("تحليلات المناديب", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(
                        "كل تحليل عمله المندوب، مشارك أو مش مشارك، خلال فترة تختارها",
                        fontSize = 12.sp,
                        color = Muted
                    )
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AnalysesDateField("من", from) { from = it; load() }
                Spacer(Modifier.width(8.dp))
                AnalysesDateField("إلى", to) { to = it; load() }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { load() }) { Text("تحديث", fontSize = 12.sp) }
            }
        }

        if (loading) {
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
                        TextButton(onClick = { load() }) { Text("جرّب تاني") }
                    }
                }
            }
        }

        if (reps.isNotEmpty()) {
            item {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RepChip("كل المناديب (${rows.size})", rep.isBlank()) { rep = "" }
                    reps.forEach { name ->
                        RepChip("$name (${rows.count { it.repName.ifBlank { it.ownerPhone } == name }})", rep == name) {
                            rep = name
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    reps.forEach { name ->
                        val mine = rows.filter { it.repName.ifBlank { it.ownerPhone } == name }
                        val shared = mine.count { it.shared }
                        RepCounter(name, mine.size, shared, mine.size - shared)
                    }
                }
            }
        }

        if (loaded && error.isBlank() && shown.isEmpty() && !loading) {
            item {
                Text(
                    "مفيش تحليلات في الفترة دي.",
                    fontSize = 12.sp,
                    color = Muted,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        items(shown) { row -> AnalysisCard(row) }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun AnalysesDateField(label: String, iso: String, onChange: (String) -> Unit) {
    val context = LocalContext.current
    OutlinedButton(
        onClick = {
            val parts = iso.split("-")
            val cal = Calendar.getInstance()
            if (parts.size == 3) {
                cal.set(
                    parts[0].toIntOrNull() ?: 2026,
                    (parts[1].toIntOrNull() ?: 1) - 1,
                    parts[2].toIntOrNull() ?: 1
                )
            }
            DatePickerDialog(
                context,
                { _, year, month, day ->
                    onChange(String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day))
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            ).show()
        }
    ) {
        Text("$label: ${analysesDmy(iso)}", fontSize = 12.sp)
    }
}

@Composable
private fun RepChip(label: String, active: Boolean, onClick: () -> Unit) {
    val bg = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
    val fg = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Surface(
        color = bg,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(label, color = fg, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

@Composable
private fun RepCounter(name: String, total: Int, shared: Int, unshared: Int) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text("$total تحليل", fontSize = 12.sp, color = Muted)
            Spacer(Modifier.width(8.dp))
            Text("مشارك $shared", fontSize = 12.sp, color = Color(0xFF15803D))
            Spacer(Modifier.width(6.dp))
            Text("مش مشارك $unshared", fontSize = 12.sp, color = Color(0xFFB45309))
        }
    }
}

@Composable
private fun AnalysisCard(row: Api.AnalysisRow) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.clientName.ifBlank { "من غير اسم عميل" },
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = if (row.shared) Color(0xFFDCFCE7) else Color(0xFFFEF3C7),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        if (row.shared) "مشارك" else "مش مشارك",
                        fontSize = 11.sp,
                        color = if (row.shared) Color(0xFF166534) else Color(0xFF92400E),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                listOf(analysesDmy(row.date), row.vehicleType, row.repName)
                    .filter { it.isNotBlank() }
                    .joinToString(" · "),
                fontSize = 11.sp,
                color = Muted
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                NumberBox("مياه", analysesPct(row.waterPct), Modifier.weight(1f))
                NumberBox("رواسب", analysesPct(row.sedimentPct), Modifier.weight(1f))
                NumberBox("أحماض", analysesPct(row.acidPct), Modifier.weight(1f))
                NumberBox("الخصم", analysesPct(row.deductionPerTon), Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "الخصم ${row.deductionPerTon.roundToInt()} كجم/طن",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun NumberBox(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(Modifier.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, fontSize = 10.sp, color = Muted)
            Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

private fun analysesPct(value: Double): String {
    val rounded = (value * 10.0).roundToInt() / 10.0
    return if (rounded == rounded.toLong().toDouble()) "${rounded.toLong()}%" else "$rounded%"
}

private fun analysesToday(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

private fun analysesMonthStart(): String {
    val cal = Calendar.getInstance()
    cal.set(Calendar.DAY_OF_MONTH, 1)
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
}

private fun analysesDmy(iso: String): String {
    val parts = iso.split("-")
    if (parts.size != 3) return iso
    return "${parts[2]}/${parts[1]}/${parts[0]}"
}
