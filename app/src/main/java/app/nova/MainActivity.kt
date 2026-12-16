
package app.nova

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// 1. private const val GEMINI_KEY_PART1 = "AQ.Ab8RN6JguBRqm50lnx4CWJjoxu_"
private const val GEMINI_KEY_PART2 = "F4awj4sJFOV0INJYj57D8tA"
private const val GEMINI_API_KEY = AQ.Ab8RN6JguBRqm50lnx4CWJjoxu_ + F4awj4sJFOV0INJYj57D8tA


// 2. YOUR MAKE.COM WEBHOOK (For Sheets, Calendar, Plug, Echo Music):
private const val MAKE_WEBHOOK_URL = "https://hook.eu1.make.com/as9qu4mu3kaat8f17ppuki4ohisslpur"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val autoListen = intent?.getBooleanExtra("auto_listen", false) ?: false
        setContent { NovaApp(initialListen = autoListen) }
    }
}

private val Violet = Color(0xFFB794F6)
private val Soft = Color(0xFFE9D8FD)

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

data class NovaDecision(val reply: String, val action: String = "chat", val target: String = "")

fun askGeminiDirectly(userSpeech: String, currentTasks: List<Task>): NovaDecision {
    if (!GEMINI_API_KEY.startsWith("AIza")) {
        return NovaDecision("Yo bro, paste your Gemini API key in MainActivity first!")
    }
    return try {
        val host = "https://googleapis.com"
        val path = "/v1beta/models/gemini-2.5-flash:generateContent?key=$GEMINI_API_KEY"
        val conn = (URL("https://$host$path").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            doOutput = true
            connectTimeout = 15000
            readTimeout = 20000
        }

        val prompt = """
            You are NOVA, an AI assistant with the personality of a Mumbai Bandra baddie mixed with an American hip-hop rapper.
            Speak naturally in Hinglish (mixing Hindi slang like bro, scene, macha, sorted, kya bolti, bas kar with American hip-hop slang like yo, bet, no cap, say less, vibe check).
            Keep replies punchy (1-2 sentences max).
            Respond ONLY in raw JSON (no markdown backticks):
            {"action":"chat","target":"","reply":"your spoken reply"}
            Valid actions: "chat", "add_todo", "complete_todo", "add_calendar", "plug_on", "plug_off", "play_music".
            Current To-Do list: ${currentTasks.joinToString { "${it.title} (${if (it.done) "Done" else "Pending"})" }}
            User said: $userSpeech
        """.trimIndent()

        val body = JSONObject().put(
            "contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            )
        )
        OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }

        val raw = conn.inputStream.bufferedReader().use { it.readText() }
        val text = JSONObject(raw)
            .getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
            .getString("text")
            .replace("```json", "").replace("```", "").trim()

        val parsed = JSONObject(text)
        val decision = NovaDecision(
            reply = parsed.optString("reply", "Sorted, bro."),
            action = parsed.optString("action", "chat"),
            target = parsed.optString("target", "")
        )

        // Fire Make.com webhook in background if an external action is triggered
        if (decision.action != "chat" && MAKE_WEBHOOK_URL.startsWith("http")) {
            try {
                val makeConn = (URL(MAKE_WEBHOOK_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    doOutput = true
                    connectTimeout = 5000
                }
                val hookJson = JSONObject()
                    .put("query", userSpeech)
                    .put("action", decision.action)
                    .put("target", decision.target)
                OutputStreamWriter(makeConn.outputStream).use { it.write(hookJson.toString()) }
                makeConn.responseCode
            } catch (_: Exception) {}
        }

        decision
    } catch (e: Exception) {
        NovaDecision("Yo, check my Gemini API key or Wi-Fi connection, bro.")
    }
}

@Composable
fun NovaApp(initialListen: Boolean = false) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var orb by remember { mutableStateOf(initialListen) }
    var statusText by remember { mutableStateOf("Bol bro, I'm listening...") }
    var isSpeaking by remember { mutableStateOf(false) }

    val tasks = remember { mutableStateListOf<Task>().apply { addAll(loadTasks(ctx)) } }
    fun persistTasks() = saveTasks(ctx, tasks.toList())

    // Best Female Neural Voice Setup
    val tts = remember {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(ctx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.language = Locale("en", "IN")
                val femaleVoice = engine?.voices
                    ?.filter { it.locale.language == "en" }
                    ?.sortedByDescending { it.quality }
                    ?.firstOrNull { v ->
                        val n = v.name.lowercase()
                        n.contains("ene") || n.contains("enc") || n.contains("sfg") || n.contains("female")
                    }
                if (femaleVoice != null) engine?.voice = femaleVoice
                engine?.setSpeechRate(1.06f)
                engine?.setPitch(1.14f)
            }
        }
        engine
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
Modifier.weight(1f).clickable { tasks[i] = t.copy(done = !t.done); onPersist() },
verticalAlignment = Alignment.CenterVertically
) {
Text(if (t.done) "●" else "○", color = Violet, fontSize = 18.sp)
Spacer(Modifier.width(12.dp))
Text(
t.title, color = if (t.done) Violet else Soft, fontSize = 16.sp,
textDecoration = if (t.done) TextDecoration.LineThrough else null
)
}
Text("✕", color = Violet, fontSize = 16.sp, modifier = Modifier.clickable { tasks.removeAt(i); onPersist() }.padding(8.dp))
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
fun Orb(statusText: String = "", isSpeaking: Boolean = false) {
val t = rememberInfiniteTransition(label = "orb")
val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(if (isSpeaking) 3000 else 8000, easing = LinearEasing)), label = "spin")
val pulse by t.animateFloat(
if (isSpeaking) 0.92f else 0.97f,
if (isSpeaking) 1.08f else 1.03f,
infiniteRepeatable(tween(if (isSpeaking) 350 else 1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse"
)
val blink by t.animateFloat(
1f, 1f,
infiniteRepeatable(keyframes { durationMillis = 4000; 1f at 0; 1f at 3700; 0.1f at 3850; 1f at 4000 }),
label = "blink"
)
Box(Modifier.fillMaxSize()) {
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
if (statusText.isNotBlank()) {
Text(
text = statusText,
color = Soft.copy(alpha = 0.85f),
fontSize = 15.sp,
textAlign = TextAlign.Center,
modifier = Modifier
.align(Alignment.BottomCenter)
.padding(bottom = 24.dp, start = 32.dp, end = 32.dp)
)
}
}
}

