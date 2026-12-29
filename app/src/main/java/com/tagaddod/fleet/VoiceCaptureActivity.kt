package com.tagaddod.fleet

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.tagaddod.fleet.data.MovementStore
import com.tagaddod.fleet.data.Store
import com.tagaddod.fleet.data.VoiceParser
import com.tagaddod.fleet.service.DictationForeground
import com.tagaddod.fleet.ui.FleetTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Opened by the floating bubble (or the widget). Starts listening at once, shows what it heard,
 * saves the parsed movement to the same store «تفاصيل خروج المناديب» uses, and closes itself.
 */
class VoiceCaptureActivity : ComponentActivity() {

    private var heard by mutableStateOf("")
    private var status by mutableStateOf("بتسمع… اتكلم دلوقتي")
    private var finished by mutableStateOf(false)
    private var recognizer: SpeechRecognizer? = null
    private val handler = Handler(Looper.getMainLooper())

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startListening() else {
                status = "إذن المايك مرفوض، سجّل الحركة بالكتابة."
                finishSoon(2200)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FleetTheme {
                CaptureScreen(
                    heard = heard,
                    status = status,
                    onCancel = { close() }
                )
            }
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startListening()
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status = "التسجيل بالصوت مش متاح على الجهاز ده. سجّل الحركة بالكتابة."
            finishSoon(2400)
            return
        }
        DictationForeground.start(this)
        val rec = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer = rec
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                status = "بتسمع… اتكلم دلوقتي"
            }

            override fun onBeginningOfSpeech() {
                status = "بتسمع…"
            }

            override fun onRmsChanged(rmsdB: Float) = Unit

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                status = "بيفهم اللي قلته…"
            }

            override fun onError(error: Int) {
                status = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "مسِعتش حاجة، جرّب تاني أو سجّل بالكتابة."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "إذن المايك مرفوض، سجّل الحركة بالكتابة."
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "النت واقع، والتحويل الصوتي محتاج نت."
                    else -> "تعذر تحليل الصوت، سجّل الحركة بالكتابة."
                }
                finishSoon(2600)
            }

            override fun onResults(results: Bundle?) {
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                if (text.isBlank()) {
                    status = "مسِعتش حاجة، جرّب تاني أو سجّل بالكتابة."
                    finishSoon(2200)
                    return
                }
                heard = text
                save(text)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                if (text.isNotBlank()) heard = text
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ar-EG")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        try {
            rec.startListening(intent)
        } catch (_: Exception) {
            status = "تعذر بدء التسجيل، سجّل الحركة بالكتابة."
            finishSoon(2200)
        }
        handler.postDelayed({
            if (!finished) {
                status = "خلصت؟ بيفهم…"
                runCatching { rec.stopListening() }
            }
        }, 20000)
    }

    private fun save(text: String) {
        val store = Store.get(this)
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val movement = VoiceParser.parse(
            text = text,
            day = day,
            fallbackRepName = store.name,
            fallbackRepPhone = store.phone
        )
        if (movement == null) {
            status = "مسِعتش حاجة، جرّب تاني أو سجّل بالكتابة."
            finishSoon(2200)
            return
        }
        MovementStore.add(this, movement)
        finished = true
        status = "تم حفظ الحركة: ${movement.repName.ifBlank { "بدون اسم" }}" +
                (movement.client.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
        Toast.makeText(this, "تم حفظ الحركة", Toast.LENGTH_SHORT).show()
        close()
    }

    private fun finishSoon(delayMs: Long) {
        handler.postDelayed({ close() }, delayMs)
    }

    private fun close() {
        finished = true
        runCatching { recognizer?.stopListening() }
        runCatching { recognizer?.destroy() }
        recognizer = null
        DictationForeground.stop(this)
        finishAndRemoveTask()
        overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        runCatching { recognizer?.destroy() }
        recognizer = null
        super.onDestroy()
    }
}

@Composable
private fun CaptureScreen(heard: String, status: String, onCancel: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x99000000)),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .background(Color(0xFF1E1A18), RoundedCornerShape(22.dp))
                .padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(38.dp).background(Color(0xFF6B102E), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text("🎤", fontSize = 18.sp)
                }
                Spacer(Modifier.size(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("تحويل صوتي", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(status, color = Color(0xFFE9C46A), fontSize = 12.sp)
                }
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Color(0xFFE9C46A),
                    strokeWidth = 2.dp
                )
            }
            if (heard.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(heard, color = Color(0xFFF2E6E3), style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onCancel) { Text("إلغاء", color = Color(0xFFE9A7BC)) }
                Spacer(Modifier.size(6.dp))
                Button(onClick = onCancel) { Text("إغلاق") }
            }
        }
    }
}
