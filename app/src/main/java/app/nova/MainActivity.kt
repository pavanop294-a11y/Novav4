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

// PASTE YOUR MAKE.COM WEBHOOK URL HERE
private const val MAKE_WEBHOOK_URL = "https://hook.eu1.make.com/bu78aq5vysvgzk8b195jci91a0yxlcai"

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

data class NovaBrainResponse(val reply: String, val action: String = "chat", val target: String = "")

fun sendToMakeBrain(userSpeech: String, currentTasks: List<Task>): NovaBrainResponse {
    if (!MAKE_WEBHOOK_URL.startsWith("http")) {
        return NovaBrainResponse("Yo bro, paste your Make.com webhook URL in MainActivity first!")
    }
    return try {
        val url = URL(MAKE_WEBHOOK_URL)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            doOutput = true
            connectTimeout = 15000
            readTimeout = 20000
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
            target = json.optString("target", "")
        )
    } catch (e: Exception) {
        NovaBrainResponse("Network scene is off right now, check Wi-Fi or Make webhook.")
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

    val tts = remember {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(ctx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.language = Locale("en", "IN")
                engine?.setSpeechRate(1.06f)
                engine?.setPitch(1.1f)
            }
        }
        engine
    }

    DisposableEffect(Unit) {
        onDispose {
            tts?.stop()
            tts?.shutdown()
        }
    }

    fun speakAndClose(text: String) {
        statusText = text
        isSpeaking = true
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                scope.launch(Dispatchers.Main) {
                    isSpeaking = false
                    delay(1400)
                    orb = false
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

    val speechRecognizer = remember { SpeechRecognizer.createSpeechRecognizer(ctx) }
    DisposableEffect(Unit) {
        onDispose { speechRecognizer.destroy() }
    }

    fun startVoiceSession() {
        tts?.stop()
        isSpeaking = false
        orb = true
        statusText = "Bol bro, NOVA is listening..."

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }

        speechRecognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { statusText = "Listening..." }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { statusText = "Thinking..." }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!partial.isNullOrBlank()) statusText = "“$partial”"
            }

            override fun onError(error: Int) {
                statusText = "Didn't catch that..."
                scope.launch {
                    delay(1200)
                    orb = false
                }
            }

            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                if (spoken.isBlank()) {
                    orb = false
RepeatMode.Reverse), label = "pulse"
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
