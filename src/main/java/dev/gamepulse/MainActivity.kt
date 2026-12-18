package dev.gamepulse

import android.app.ActivityManager
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import android.provider.Settings
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val lime = Color(0xFFB5F54B)
private val muted = Color(0xFFADB7C4)
private val track = Color(0xFF303740)
private val panel = Color(0xFF181E25)
private val red = Color(0xFFFF6269)
private val amber = Color(0xFFFFC257)

private data class Metric(val label:String, val value:Int?, val unit:String,
                          val warn:Int, val high:Int, val max:Int = 100) {
    val state get() = when {
        value == null -> "Unavailable"
        label == "FPS" -> when {
            value < high -> "Low"
            value < warn -> "Reduced"
            else -> "Normal"
        }
        value >= high -> "High"
        value >= warn -> "Elevated"
        else -> "Normal"
    }
    val tint get() = when(state) {
        "Unavailable" -> muted
        "High","Low" -> red
        "Elevated","Reduced" -> amber
        else -> lime
    }
}

class MainActivity : ComponentActivity() {
    private var active by mutableStateOf(false)
    override fun onStart() { super.onStart(); active = true }
    override fun onStop() { active = false; super.onStop() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val memory = getSystemService(ActivityManager::class.java)!!
        setContent {
            var demo by remember { mutableStateOf(false) }
            val history = remember(demo) { mutableStateListOf<Int>() }
            var temp by remember(demo) { mutableStateOf<Int?>(null) }
            LaunchedEffect(active, demo) {
                if (!active) return@LaunchedEffect
                while (true) {
                    val info = ActivityManager.MemoryInfo()
                    memory.getMemoryInfo(info)
                    val ram = if (demo) 90 + (0..8).random()
                        else (100 - info.availMem * 100 / info.totalMem).toInt()
                    history.add(ram)
                    if (history.size > 60) history.removeAt(0)
                    val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    temp = if (demo) 46 else battery?.getIntExtra(
                        BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE
                    )?.takeUnless { it == Int.MIN_VALUE }?.div(10)
                    delay(1000)
                }
            }
            MaterialTheme(colorScheme = darkColorScheme(primary = lime)) {
                Column(Modifier.fillMaxSize().background(Color(0xFF0B1015))
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .verticalScroll(rememberScrollState()).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("GAMEPULSE", fontWeight = FontWeight.Black, color = lime,
                            fontSize = 19.sp, letterSpacing = 2.sp)
                        Spacer(Modifier.weight(1f))
                        Text(if (demo) "SIMULATED DATA" else "DEVICE", color = if(demo) amber else muted)
                        Spacer(Modifier.width(12.dp))
                        OutlinedButton(onClick = { demo = !demo }) {
                            Text(if(demo) "Exit demo" else "Test high load")
                        }
                    }
                    val hud = Intent(this@MainActivity,Hud::class.java)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(enabled = !demo, onClick = {
                            runCatching {
                                if(Settings.canDrawOverlays(this@MainActivity)) startForegroundService(hud)
                                else startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:$packageName")))
                            }.onFailure { Toast.makeText(this@MainActivity,"HUD unavailable",Toast.LENGTH_SHORT).show() }
                        }) { Text("Start HUD") }
                        OutlinedButton(onClick={ stopService(hud) }) { Text("Stop HUD") }
                        listOf("Display" to Settings.ACTION_DISPLAY_SETTINGS,
                            "Do not disturb" to "android.settings.ZEN_MODE_SETTINGS",
                            "Audio" to Settings.ACTION_SOUND_SETTINGS,
                            "Network" to Settings.Panel.ACTION_INTERNET_CONNECTIVITY).forEach { (label, action) ->
                            OutlinedButton(onClick={
                                runCatching { startActivity(Intent(action)) }
                                    .onFailure { startActivity(Intent(Settings.ACTION_SETTINGS)) }
                            }) { Text(label) }
                        }
                    }
                    Text("Allow display over other apps, then tap Start HUD again. Drag the strip or tap it for tools.",
                        color=muted,fontSize=12.sp)
                    val metrics = listOf(
                        Metric("CPU", if(demo) 96 else null, "%",70,90),
                        Metric("FPS", if(demo) 24 else null, "",50,30,120),
                        Metric("GPU", if(demo) 98 else null, "%",80,95),
                        Metric("RAM",history.lastOrNull(),"%",75,90),
                        Metric("Battery",temp,"°C",40,45,60)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        metrics.forEach { Gauge(it, Modifier.weight(1f)) }
                    }
                    Column(Modifier.background(panel,RoundedCornerShape(14.dp)).padding(12.dp)) {
                        Text("SYSTEM RAM   /   Last 60 samples   •   0–100%", color = muted, fontSize = 12.sp)
                        Canvas(Modifier.fillMaxWidth().height(54.dp).padding(vertical = 5.dp)) {
                            for (i in 0..4) {
                                val y = size.height * i / 4
                                drawLine(track,Offset(0f,y),Offset(size.width,y))
                            }
                            fun point(i:Int) = Offset(size.width * (60-history.size+i)/59f,
                                size.height * (1-history[i]/100f))
                            for(i in 1 until history.size)
                                drawLine(metrics[3].tint,point(i-1),point(i),2.dp.toPx())
                            if(history.isNotEmpty()) drawCircle(metrics[3].tint,3.dp.toPx(),point(history.lastIndex))
                        }
                    }
                    Text(if(demo) "Demo only • No extra load is generated."
                        else "N/A means no data source is connected. RAM includes system and cached memory.",
                        color = muted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun Gauge(metric:Metric, modifier:Modifier) {
    Column(modifier.background(panel,RoundedCornerShape(14.dp)).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(metric.label, color = Color.White, fontWeight = FontWeight.Bold)
        Box(Modifier.size(82.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(8.dp)) {
                val stroke = Stroke(5.dp.toPx(),cap = StrokeCap.Round)
                drawArc(track,135f,270f,false,style = stroke)
                metric.value?.let {
                    drawArc(metric.tint,135f,270f*(it.toFloat()/metric.max).coerceIn(0f,1f),
                        false,style = stroke)
                }
            }
            Text(metric.value?.let { "$it"+metric.unit } ?: "N/A",
                color = metric.tint, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
        Text(metric.state,color = metric.tint,fontSize = 11.sp)
    }
}
