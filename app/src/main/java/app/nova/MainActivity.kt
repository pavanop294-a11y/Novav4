package app.nova

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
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
import java.io.File
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val MAKE_WEBHOOK_URL = "https://make.com"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val autoListen = intent?.getBooleanExtra("auto_listen", false) ?: false
        val reminderEvent = intent?.getStringExtra("reminder_event") ?: ""
        setContent { NovaApp(initialListen = autoListen, reminderEvent = reminderEvent) }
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

data class NovaBrainResponse(
    val reply: String,
    val action: String = "chat",
    val target: String = "",
    val audioUrl: String = "",
    val audioBase64: String = ""
)

fun sendToMakeBrain(userSpeech: String, currentTasks: List<Task>): NovaBrainResponse {
    return try {
        val url = URL(MAKE_WEBHOOK_URL)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            doOutput = true
            connectTimeout = 15000
            readTimeout = 25000
        }
        val payload = JSONObject().apply {
            put("query", userSpeech)
            put("todos", JSONArray(currentTasks.map { "${it.title} (${if (it.done) "Done" else "Pending"})" }))
        }
        OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }

        val responseText = conn.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(responseText)
        NovaBrainResponse(
            reply = json.optString("reply", "Sorted, bro."),
            action = json.optString("action", "chat"),
            target = json.optString("target", ""),
            audioUrl = json.optString("audioUrl", ""),
            audioBase64 = json.optString("audioBase64", "")
        )
    } catch (e: Exception) {
        NovaBrainResponse("Network scene is off right now, check Wi-Fi or Make webhook.")
    }
}

@Composable
fun NovaApp(initialListen: Boolean = false, reminderEvent: String = "") {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var orb by remember { mutableStateOf(initialListen || reminderEvent.isNotBlank()) }
    var statusText by remember { mutableStateOf("Bol bro, I'm listening...") }
    var isSpeaking by remember { mutableStateOf(false) }
    var activePlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    val tasks = remember { mutableStateListOf<Task>().apply { addAll(loadTasks(ctx)) } }
    fun persistTasks() = saveTasks(ctx, tasks.toList())

    // Fallback Female Neural TTS
    val tts = remember {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(ctx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.language = Locale("en", "IN")
                val femaleVoice = engine?.voices?.firstOrNull { v ->
                    v.locale.language == "en" &&
                    (v.name.contains("ene", ignoreCase = true) ||
                     v.name.contains("enc", ignoreCase = true) ||
                     v.name.contains("sfg", ignoreCase = true) ||
                     v.name.contains("female", ignoreCase = true))
                }
                if (femaleVoice != null) engine?.voice = femaleVoice
                engine?.setSpeechRate(1.05f)
                engine?.setPitch(1.08f)
            }
        }
        engine
    }

    fun stopAllAudio() {
        tts?.stop()
        try {
            activePlayer?.stop()
            activePlayer?.release()
        } catch (_: Exception) {}
        activePlayer = null
        isSpeaking = false
    }

    DisposableEffect(Unit) {
        onDispose {
            stopAllAudio()
            tts?.shutdown()
        }
    }

    fun speakFallbackTts(text: String, followUpListen: (() -> Unit)? = null) {
        statusText = text
        isSpeaking = true
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                scope.launch(Dispatchers.Main) {
                    isSpeaking = false
                    if (followUpListen != null) {
                        followUpListen()
                    } else {
                        delay(1400)
                        orb = false
                    }
                }
            }
            override fun onError(utteranceId: String?) {
                scope.launch(Dispatchers.Main) {
                    isSpeaking = false
                    orb = false
                }
            }
        })
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "NOVA_REPLY")
    }

    // Plays Custom Cloned Voice (URL or Base64 MP3) via MediaPlayer, falls back to TTS if empty
    fun playClonedOrTts(res: NovaBrainResponse, followUpListen: (() -> Unit)? = null) {
        stopAllAudio()
        statusText = res.reply

        val hasCustomAudio = res.audioUrl.startsWith("http") || res.audioBase64.isNotBlank()
        if (!hasCustomAudio) {
            speakFallbackTts(res.reply, followUpListen)
            return
        }

        try {
            isSpeaking = true
            val mp = MediaPlayer().apply {
                setAudioAttributes(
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