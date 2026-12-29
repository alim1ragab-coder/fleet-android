package com.tagaddod.fleet.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.tagaddod.fleet.service.BubbleService

/**
 * Turns the floating dictation bubble on or off. The overlay permission is asked once, with a
 * plain explanation, and refusing simply leaves the bubble off.
 */
@Composable
fun BubbleCard(context: Context) {
    var enabled by remember { mutableStateOf(BubbleService.isEnabled(context)) }
    var permitted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var explain by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permitted = Settings.canDrawOverlays(context)
                if (permitted && BubbleService.isEnabled(context)) BubbleService.start(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFDF2F6))
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(
                "الزر العائم للتحويل الصوتي",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = Color(0xFF6B102E)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "زر مايك صغير بيقعد فوق أي تطبيق. تدوس عليه وانت في واتساب، تتكلم، والحركة بتتحفظ وتترجع لواتساب على طول — من غير ما تفتح البرنامج.",
                fontSize = 12.sp,
                color = Color(0xFF6B625C)
            )
            Spacer(Modifier.height(10.dp))
            Row {
                Button(onClick = {
                    if (enabled) {
                        BubbleService.stop(context)
                        BubbleService.setEnabled(context, false)
                        enabled = false
                    } else if (!permitted) {
                        explain = true
                    } else {
                        BubbleService.setEnabled(context, true)
                        BubbleService.start(context)
                        enabled = true
                    }
                }) {
                    Text(if (enabled) "إيقاف الزر العائم" else "تشغيل الزر العائم")
                }
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = { explain = true }) { Text("ليه محتاج إذن؟", fontSize = 12.sp) }
            }
            if (!permitted) {
                Text(
                    "الإذن لسه مش متفعّل، فالزر مش هيظهر.",
                    fontSize = 11.sp,
                    color = Color(0xFF9A3412)
                )
            }
        }
    }

    if (explain) {
        AlertDialog(
            onDismissRequest = { explain = false },
            title = { Text("إذن الظهور فوق التطبيقات") },
            text = {
                Text(
                    "عشان الزر يفضل ظاهر وانت شغال في واتساب، أندرويد محتاج إذن «الظهور فوق التطبيقات». " +
                        "الإذن ده بيدي البرنامج القدرة إنه يرسم زر صغير فوق الشاشة وبس — مش بيقرا رسايلك " +
                        "ولا بيلمس حاجة تانية. لو مش عايز، اقفل النافذة والزر مش هيظهر وخليك على الودجت."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    explain = false
                    try {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + context.packageName)
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (_: Exception) {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }) { Text("افتح الإعدادات", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { explain = false }) { Text("مش دلوقتي") } }
        )
    }
}
