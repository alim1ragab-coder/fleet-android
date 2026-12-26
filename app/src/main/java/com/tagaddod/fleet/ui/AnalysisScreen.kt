package com.tagaddod.fleet.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tagaddod.fleet.data.Api
import com.tagaddod.fleet.data.Draft
import com.tagaddod.fleet.data.FleetDatabase
import com.tagaddod.fleet.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private const val DRAFT_KEY = "analysis_draft"

@Composable
fun AnalysisScreen(store: Store, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { FleetDatabase.get(context).drafts() }

    var clientName by remember { mutableStateOf("") }
    var vehicleType by remember { mutableStateOf("") }
    var acids by remember { mutableStateOf("") }
    var emptyWeight by remember { mutableStateOf("") }
    var beforeBoil by remember { mutableStateOf("") }
    var afterBoil by remember { mutableStateOf("") }
    var sedimentWeight by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var restored by remember { mutableStateOf(false) }

    fun draftJson(): JSONObject = JSONObject()
        .put("clientName", clientName)
        .put("vehicleType", vehicleType)
        .put("acids", acids)
        .put("emptyWeight", emptyWeight)
        .put("beforeBoil", beforeBoil)
        .put("afterBoil", afterBoil)
        .put("sedimentWeight", sedimentWeight)

    fun keepDraft() {
        if (!restored) return
        val payload = draftJson().toString()
        scope.launch(Dispatchers.IO) {
            dao.save(Draft(DRAFT_KEY, "analysis", payload, System.currentTimeMillis()))
        }
    }

    LaunchedEffect(Unit) {
        val saved = withContext(Dispatchers.IO) { dao.load(DRAFT_KEY) }
        if (saved != null) {
            val json = runCatching { JSONObject(saved.payload) }.getOrNull()
            if (json != null) {
                clientName = json.optString("clientName", "")
                vehicleType = json.optString("vehicleType", "")
                acids = json.optString("acids", "")
                emptyWeight = json.optString("emptyWeight", "")
                beforeBoil = json.optString("beforeBoil", "")
                afterBoil = json.optString("afterBoil", "")
                sedimentWeight = json.optString("sedimentWeight", "")
                if (json.length() > 0) message = "رجّعت الأرقام اللي كتبتها آخر مرة."
            }
        }
        restored = true
    }

    val result = compute(acids, emptyWeight, beforeBoil, afterBoil, sedimentWeight)

    fun save() {
        if (busy) return
        val token = store.token ?: return
        val clean = result
        if (clean == null) {
            error = "راجع الأرقام: لازم وزن البيكر مليان أكبر من الفارغ."
            return
        }
        if (clientName.isBlank()) {
            error = "اكتب اسم العميل."
            return
        }
        busy = true
        error = null
        message = null
        scope.launch {
            try {
                val payload = JSONObject()
                    .put("id", "and_" + System.currentTimeMillis())
                    .put("date", todayIso())
                    .put("clientName", clientName.trim())
                    .put("vehicleType", vehicleType.trim())
                    .put("emptyWeight", clean.empty)
                    .put("beforeBoil", clean.before)
                    .put("afterBoil", clean.after)
                    .put("sedimentWeight", clean.sediment)
                    .put("waterPct", clean.waterPct)
                    .put("sedimentPct", clean.sedimentPct)
                    .put("acidPct", clean.acidPct)
                    .put("deductionPerTon", clean.deduction)
                    .put("createdAt", javaDate())
                withContext(Dispatchers.IO) { Api.saveAnalysis(token, payload) }
                withContext(Dispatchers.IO) { dao.clear(DRAFT_KEY) }
                clientName = ""
                vehicleType = ""
                acids = ""
                emptyWeight = ""
                beforeBoil = ""
                afterBoil = ""
                sedimentWeight = ""
                message = "التحليل اتحفظ وظهر للمشرف."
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
            Text("تحليل العينات", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Wine)
        }
        Text(
            "اكتب الأرقام، والنتيجة بتتحسب لوحدها، والأرقام بتتحفظ على الموبايل أول ما تكتبها.",
            fontSize = 11.sp,
            color = Muted
        )
        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = clientName,
            onValueChange = { clientName = it; keepDraft() },
            label = { Text("العميل") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = vehicleType,
            onValueChange = { vehicleType = it; keepDraft() },
            label = { Text("نوع العربية") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))

        NumberField("الأحماض (%)", acids) { acids = it; keepDraft() }
        NumberField("وزن البيكر فارغ", emptyWeight) { emptyWeight = it; keepDraft() }
        NumberField("وزن البيكر مليان", beforeBoil) { beforeBoil = it; keepDraft() }
        NumberField("وزن البيكر بعد الغليان", afterBoil) { afterBoil = it; keepDraft() }
        NumberField("وزن الرواسب في البيكر", sedimentWeight) { sedimentWeight = it; keepDraft() }

        Spacer(Modifier.height(12.dp))
        Card(
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, Line),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(14.dp)) {
                Text("النتيجة", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Wine)
                Spacer(Modifier.height(6.dp))
                if (result == null) {
                    Text("لسه محتاج وزن البيكر فارغ ومليان.", fontSize = 12.sp, color = Muted)
                } else {
                    ResultRow("المياه", fmt(result.waterPct) + "%")
                    ResultRow("الرواسب", fmt(result.sedimentPct) + "%")
                    ResultRow("الأحماض", fmt(result.acidPct) + "%")
                    ResultRow("الخصم للطن", "${result.deduction} ج.م")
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
                Text("حفظ التحليل", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun NumberField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw -> onChange(raw.filter { it.isDigit() || it == '.' || it == ',' }.replace(',', '.')) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
    )
}

@Composable
private fun ResultRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 12.sp, color = Muted)
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
    }
}

private class Result(
    val empty: Double,
    val before: Double,
    val after: Double,
    val sediment: Double,
    val waterPct: Double,
    val sedimentPct: Double,
    val acidPct: Double,
    val deduction: Int
)

private fun num(raw: String): Double = raw.trim().toDoubleOrNull() ?: 0.0

/** The same arithmetic the web app uses, kept identical on purpose. */
private fun compute(
    acids: String,
    emptyWeight: String,
    beforeBoil: String,
    afterBoil: String,
    sedimentWeight: String
): Result? {
    val empty = num(emptyWeight)
    val before = num(beforeBoil)
    if (before <= empty) return null
    val after = if (afterBoil.isBlank()) 0.0 else num(afterBoil)
    val sediment = if (sedimentWeight.isBlank()) 0.0 else num(sedimentWeight)
    val denom = before - empty
    val waterDiff = if (afterBoil.isBlank()) 0.0 else before - after
    val sedimentDiff = if (sedimentWeight.isBlank()) 0.0 else sediment - empty
    val waterPct = waterDiff / denom * 100.0
    val sedimentPct = sedimentDiff / denom * 100.0
    val acidPct = num(acids)
    val acidPenalty = if (acidPct > 3) (acidPct - 3) * 10 else 0.0
    val wsSum = waterPct + sedimentPct
    val wsPenalty = if (wsSum > 2) (wsSum - 2) * 10 else 0.0
    return Result(
        empty = empty,
        before = before,
        after = after,
        sediment = sediment,
        waterPct = waterPct,
        sedimentPct = sedimentPct,
        acidPct = acidPct,
        deduction = (acidPenalty + wsPenalty).roundToInt()
    )
}

private fun fmt(value: Double): String = String.format(Locale.US, "%.2f", value)

private fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

private fun javaDate(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).format(Date())
