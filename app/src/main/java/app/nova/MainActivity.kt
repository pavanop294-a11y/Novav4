package app.nova

import android.content.Context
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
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

// One quote per day, no repeat for 30 days.
private val quotes = listOf(
    "Dream bigger. Work harder.", "Small steps, every day.", "Discipline beats motivation.",
    "Make today count.", "Progress over perfection.", "Stay hungry, stay focused.",
    "One task at a time.", "Start before you feel ready.", "Consistency builds empires.",
    "Do it tired. Do it anyway.", "Your future self is watching.", "Focus is a superpower.",
    "Earn it quietly.", "Less talk, more work.", "Good habits compound.",
    "Be so good they notice.", "Today is a fresh page.", "Hard work pays in silence.",
    "Win the morning, win the day.", "Think big, act daily.", "Effort never lies.",
    "Don't wish. Work.", "Energy follows action.", "Finish what you start.",
    "Be the hardest worker in the room.", "Show up. Every single day.",
    "Pressure makes diamonds.", "Learn something new today.", "Stay patient. Stay ready.",
    "Your only limit is you."
)

data class Task(val title: String, val done: Boolean)

fun loadTasks(ctx: Context): List<Task> {
    val s = ctx.getSharedPreferences("nova", Context.MODE_PRIVATE).getString("tasks", null)
        ?: return listOf(
            Task("Revise Eco Ch.4", false), Task("Gym – Push Day", false),
            Task("Finish BK Ledger", false), Task("Plan next week schedule", false)
        )
    return try {
        val a = JSONArray(s)
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Task(o.getString("t"), o.getBoolean("d"))
        }
    } catch (e: Exception) {
        emptyList()
    }
}

fun saveTasks(ctx: Context, list: List<Task>) {
    val a = JSONArray()
    list.forEach { a.put(JSONObject().put("t", it.title).put("d", it.done)) }
    ctx.getSharedPreferences("nova", Context.MODE_PRIVATE).edit().putString("tasks", a.toString()).apply()
}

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
fun DashboardLandscape() {
    val ctx = LocalContext.current
    val now by produceState(LocalDateTime.now()) {
        while (true) { value = LocalDateTime.now(); delay(1000) }
    }
    val wx by produceState("Loading weather…") {
        while (true) { value = withContext(Dispatchers.IO) { fetchWeather() }; delay(30 * 60_000L) }
    }
    val tasks = remember { mutableStateListOf<Task>().apply { addAll(loadTasks(ctx)) } }
    var adding by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(adding) { if (adding) focus.requestFocus() }

    fun persist() = saveTasks(ctx, tasks.toList())
    fun submit() {
        if (draft.isNotBlank()) { tasks.add(Task(draft.trim(), false)); persist() }
        draft = ""; adding = false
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("To-Do List", color = Violet, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("+", color = Violet, fontSize = 30.sp, modifier = Modifier.clickable { adding = !adding }.padding(horizontal = 12.dp))
                }
                if (adding) {
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Soft, fontSize = 16.sp),
                        cursorBrush = SolidColor(Violet),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus).padding(vertical = 8.dp),
                        decorationBox = { inner ->
                            Box {
                                if (draft.isEmpty()) Text("Type a task, then tap Done", color = Color(0x88E9D8FD), fontSize = 16.sp)
                                inner()
                            }
                        }
                    )
                }
                Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                    tasks.forEachIndexed { i, t ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Row(
                                Modifier.weight(1f).clickable { tasks[i] = t.copy(done = !t.done); persist() },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(if (t.done) "●" else "○", color = Violet, fontSize = 18.sp)
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    t.title, color = if (t.done) Violet else Soft, fontSize = 16.sp,
                                    textDecoration = if (t.done) TextDecoration.LineThrough else null
                                )
                            }
                            Text("✕", color = Violet, fontSize = 16.sp, modifier = Modifier.clickable { tasks.removeAt(i); persist() }.padding(8.dp))
                        }
                    }
                }
            }
        }
        val q = quotes[(now.toLocalDate().toEpochDay() % quotes.size).toInt()]
        Text(
            "“ $q ”", color = Soft, fontSize = 16.sp,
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
