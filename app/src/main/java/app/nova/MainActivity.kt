package app.nova

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { NovaApp() }
    }
}

private val Violet = Color(0xFFB794F6)
private val Soft = Color(0xFFE9D8FD)
private val quotes = listOf(
    "Dream bigger. Work harder.", "Small steps, every day.",
    "Discipline beats motivation.", "Make today count.",
    "Progress over perfection.", "Stay hungry, stay focused.",
    "One task at a time."
)

@Composable
fun NovaApp() {
    var orb by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black).clickable { orb = !orb }) {
        Crossfade(targetState = orb, animationSpec = tween(500), label = "mode") {
            if (it) Orb() else DashboardLandscape()
        }
    }
}

fun fetchWeather(): String = try {
    val url = "https://api.open-meteo.com/v1/forecast?latitude=19.076&longitude=72.8777&current=temperature_2m,weather_code"
    val c = JSONObject(URL(url).readText()).getJSONObject("current")
    val d = when (c.getInt("weather_code")) {
        0 -> "Clear"
        1, 2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        in 51..67 -> "Rain"
        in 71..77 -> "Snow"
        in 80..82 -> "Showers"
        in 95..99 -> "Thunderstorm"
        else -> "—"
    }
    "${Math.round(c.getDouble("temperature_2m"))}°C · $d · Mumbai"
} catch (e: Exception) {
    "Weather offline"
}

@Composable
fun Dashboard() {
    val now by produceState(LocalDateTime.now()) {
        while (true) { value = LocalDateTime.now(); delay(1000) }
    }
    val wx by produceState("Loading weather…") {
        while (true) { value = withContext(Dispatchers.IO) { fetchWeather() }; delay(30 * 60_000L) }
    }
    val tasks = remember {
        mutableStateListOf(
            "Revise Eco Ch.4" to false, "Gym – Push Day" to false,
            "Finish BK Ledger" to false, "Plan next week schedule" to false
        )
    }
    Column(Modifier.fillMaxSize().padding(28.dp)) {
        Text("✦  N O V A", color = Violet, fontSize = 16.sp)
        Spacer(Modifier.height(40.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(now.format(DateTimeFormatter.ofPattern("hh:mm")), color = Soft, fontSize = 84.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Text(now.format(DateTimeFormatter.ofPattern("a")), color = Violet, fontSize = 22.sp, modifier = Modifier.padding(bottom = 14.dp))
        }
        Text(now.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy")), color = Soft, fontSize = 20.sp, letterSpacing = 3.sp)
        Spacer(Modifier.height(20.dp))
        Text(wx, color = Violet, fontSize = 18.sp)
        Spacer(Modifier.height(28.dp))
        Column(
            Modifier.fillMaxWidth().background(Color(0x1AB794F6), RoundedCornerShape(24.dp)).padding(20.dp)
        ) {
            Text("To-Do List", color = Violet, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            tasks.forEachIndexed { i, (title, done) ->
                Row(
                    Modifier.fillMaxWidth().clickable { tasks[i] = title to !done }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(if (done) "●" else "○", color = Violet, fontSize = 20.sp)
                    Spacer(Modifier.width(14.dp))
                    Text(
                        title, color = if (done) Violet else Soft, fontSize = 18.sp,
                        textDecoration = if (done) TextDecoration.LineThrough else null
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            "“ ${quotes[now.dayOfYear % quotes.size]} ”", color = Soft, fontSize = 18.sp,
            fontStyle = FontStyle.Italic, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun Orb() {
    val t = rememberInfiniteTransition(label = "orb")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(8000, easing = LinearEasing)), label = "spin")
    val pulse by t.animateFloat(
        0.97f, 1.03f,
        infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse"
    )
    val blink by t.animateFloat(
        1f, 1f,
        infiniteRepeatable(keyframes { durationMillis = 4000; 1f at 0; 1f at 3700; 0.1f at 3850; 1f at 4000 }),
        label = "blink"
    )
    Canvas(Modifier.fillMaxSize()) {
        val c = center
        val r = size.minDimension * 0.32f * pulse
        val cols = listOf(Color(0xFFFF4FA3), Color(0xFF8A4DFF), Color(0xFF3D6BFF), Color(0xFF22E6FF), Color(0xFFFF4FA3))
        rotate(spin, c) {
            for ((w, a) in listOf(48f to 0.08f, 28f to 0.16f, 14f to 0.32f)) {
                drawCircle(
                    brush = Brush.sweepGradient(cols.map { it.copy(alpha = a) }, c),
                    radius = r, center = c, style = Stroke(w)
                )
            }
            drawCircle(brush = Brush.sweepGradient(cols, c), radius = r, center = c, style = Stroke(5f))
        }
        drawCircle(color = Color.Black, radius = r - 3f, center = c)
        val w = r * 0.2f
        val h = r * 0.36f * blink
        for (dx in listOf(-0.28f, 0.28f)) {
            drawOval(Color.White, Offset(c.x + r * dx - w / 2, c.y - h / 2), Size(w, h))
        }
    }
}
@Composable
fun DashboardLandscape() {
    val now by produceState(LocalDateTime.now()) {
        while (true) { value = LocalDateTime.now(); delay(1000) }
    }
    val wx by produceState("Loading weather…") {
        while (true) { value = withContext(Dispatchers.IO) { fetchWeather() }; delay(30 * 60_000L) }
    }
    val tasks = remember {
        mutableStateListOf(
            "Revise Eco Ch.4" to false, "Gym – Push Day" to false,
            "Finish BK Ledger" to false, "Plan next week schedule" to false
        )
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 20.dp)) {
        Text("✦  N O V A", color = Violet, fontSize = 14.sp)
        Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(now.format(DateTimeFormatter.ofPattern("hh:mm")), color = Soft, fontSize = 72.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    Text(now.format(DateTimeFormatter.ofPattern("a")), color = Violet, fontSize = 20.sp, modifier = Modifier.padding(bottom = 12.dp))
                }
                Text(now.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy")), color = Soft, fontSize = 18.sp, letterSpacing = 3.sp)
                Spacer(Modifier.height(16.dp))
                Text(wx, color = Violet, fontSize = 16.sp)
            }
            Spacer(Modifier.width(32.dp))
            Column(
                Modifier.weight(1f).background(Color(0x1AB794F6), RoundedCornerShape(24.dp)).padding(16.dp)
            ) {
                Text("To-Do List", color = Violet, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                tasks.forEachIndexed { i, (title, done) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { tasks[i] = title to !done }.padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(if (done) "●" else "○", color = Violet, fontSize = 18.sp)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            title, color = if (done) Violet else Soft, fontSize = 16.sp,
                            textDecoration = if (done) TextDecoration.LineThrough else null
                        )
                    }
                }
            }
        }
        Text(
            "“ ${quotes[now.dayOfYear % quotes.size]} ”", color = Soft, fontSize = 16.sp,
            fontStyle = FontStyle.Italic, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
        )
    }
}
