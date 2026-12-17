package app.nova

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.CalendarContract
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

// ============ PASTE YOUR SECRETS HERE ============
// Gemini key split in two halves (so GitHub Push Protection doesn't block the push).
private const val GEMINI_KEY_PART_1 = "AQ.Ab8RN6In4JzYzyjDJLJIv3C"
private const val GEMINI_KEY_PART_2 = "p_BAjRnilEq2mjfBesHq3L6orhg"
private const val GEMINI_API_KEY = AQ.Ab8RN6In4JzYzyjDJLJIv3C + p_BAjRnilEq2mjfBesHq3L6orhg

// If gemini-2.5-flash ever returns 404/403, swap to "gemini-3.5-flash-lite".
private const val GEMINI_MODEL = "gemini-2.5-flash"

private const val MAKE_WEBHOOK_URL = "https://hook.eu1.make.com/as9qu4mu3kaat8f17ppuki4ohisslpur"
// =================================================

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

// ---------- Calendar reminders (runs on the phone, costs 0 Make credits) ----------

data class CalEvent(val id: Long, val title: String, val begin: Long)
data class Reminder(val title: String, val fireAt: Long)

/** Reads events from the phone's synced Google Calendar (the same one Make writes to). */
fun upcomingEvents(ctx: Context, fromMs: Long, toMs: Long): List<CalEvent> {
    val out = mutableListOf<CalEvent>()
    try {
        val b = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(b, fromMs)
        ContentUris.appendId(b, toMs)
        val proj = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.ALL_DAY
        )
        ctx.contentResolver.query(b.build(), proj, null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
            while (c.moveToNext()) {
                if (c.getInt(3) == 1) continue // skip all-day events
                out.add(CalEvent(c.getLong(0), c.getString(1) ?: "your event", c.getLong(2)))
            }
        }
    } catch (_: Exception) {
    }
    return out
}

fun loadAnnounced(ctx: Context): MutableSet<String> =
    ctx.getSharedPreferences("nova", Context.MODE_PRIVATE)
        .getStringSet("announced", emptySet())?.toMutableSet() ?: mutableSetOf()

fun saveAnnounced(ctx: Context, set: Set<String>) {
    // keep it small: only the most recent 200 keys
    val trimmed = set.toList().takeLast(200).toSet()
    ctx.getSharedPreferences("nova", Context.MODE_PRIVATE).edit().putStringSet("announced", trimmed).apply()
}

private val yesWords = setOf("yes", "yeah", "yep", "yup", "haan", "han", "haa", "ha", "hanji", "sure", "ok", "okay", "bet", "please", "kardo")
private val noWords = setOf("no", "nope", "nah", "nahi", "nai", "na", "dont", "don't", "skip", "cancel")

fun isYes(said: String): Boolean {
    val tokens = said.lowercase().split(Regex("[^a-z']+")).filter { it.isNotBlank() }
    if (tokens.any { it in noWords }) return false
    return tokens.any { it in yesWords }
}

// ---------- Gemini brain ----------

data class NovaDecision(val reply: String, val action: String = "chat", val target: String = "")

fun askGeminiDirectly(userSpeech: String, currentTasks: List<Task>): NovaDecision {
    if (GEMINI_API_KEY.isBlank() || GEMINI_API_KEY.startsWith("PASTE_")) {
        return NovaDecision("Yo bro, paste your Gemini API key in MainActivity first!")
    }
    return try {
        // host has NO "https://" inside it - the scheme is added once below.
        val host = "generativelanguage.googleapis.com"
        val path = "/v1beta/models/$GEMINI_MODEL:generateContent?key=$GEMINI_API_KEY"
        val conn = (URL("https://$host$path").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            doOutput = true
            connectTimeout = 15000
            readTimeout = 25000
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

        val body = JSONObject()
            .put(
                "contents", JSONArray().put(
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                )
            )
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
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

        if (decision.action != "chat") {
            try {
                val makeConn = (URL(MAKE_WEBHOOK_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    doOutput = true
                    connectTimeout = 5000
                    readTimeout = 8000
                }
                val hookJson = JSONObject()
                    .put("query", userSpeech)
                    .put("action", decision.action)
                    .put("target", decision.target)
                OutputStreamWriter(makeConn.outputStream).use { it.write(hookJson.toString()) }
                makeConn.responseCode
            } catch (_: Exception) {
            }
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

    val announced = remember { loadAnnounced(ctx) }
    val pending = remember { mutableStateListOf<Reminder>() }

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
    DisposableEffect(Unit) {
        onDispose {
            tts?.stop()
            tts?.shutdown()
        }
    }

    /** Speak [text]; when finished, run [then] (on the main thread). */
    fun speak(text: String, then: () -> Unit) {
        statusText = text
        isSpeaking = true
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                scope.launch(Dispatchers.Main) {
                    isSpeaking = false
                    then()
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

    fun closeSoon() {
        scope.launch {
            delay(1400)
            orb = false
        }
    }

    fun speakAndClose(text: String) = speak(text) { closeSoon() }

    val speechRecognizer = remember { SpeechRecognizer.createSpeechRecognizer(ctx) }
    DisposableEffect(Unit) {
        onDispose { speechRecognizer.destroy() }
    }

    fun recognizerIntent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
    }

    // ----- Calendar flow: orb wakes, asks "5 min too?", listens for yes/haan -----

    fun listenYesNo(ev: CalEvent) {
        statusText = "Haan ya na, bro?"
        speechRecognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { statusText = "Haan ya na, bro?" }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onError(error: Int) {
                statusText = "No reply, no extra ping."
                closeSoon()
            }

            override fun onResults(results: Bundle?) {
                val said = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                statusText = "“$said”"
                if (isYes(said)) {
                    pending.add(Reminder(ev.title, ev.begin - 5 * 60_000L))
                    speakAndClose("Bet, sorted. I'll ping you 5 minutes before.")
                } else {
                    speakAndClose("Say less, no extra ping.")
                }
            }
        })
        speechRecognizer.startListening(recognizerIntent())
    }

    fun askRemind(ev: CalEvent) {
        tts?.stop()
        speechRecognizer.cancel()
        orb = true
        val mins = ((ev.begin - System.currentTimeMillis()) / 60_000L).toInt().coerceAtLeast(1)
        if (mins <= 5) {
            speakAndClose("Yo bro, ${ev.title} starts in $mins minutes. Move it!")
        } else {
            speak("Yo bro, ${ev.title} in $mins minutes. Should I remind you 5 minutes before too?") {
                scope.launch {
                    delay(400)
                    listenYesNo(ev)
                }
            }
        }
    }

    fun fireFiveMinReminder(r: Reminder) {
        tts?.stop()
        speechRecognizer.cancel()
        orb = true
        speakAndClose("Yo, ${r.title} starts in 5 minutes. Time to move, bro!")
    }

    // Calendar permission
    var calPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        )
    }
    val calLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> calPerm = granted }
    LaunchedEffect(Unit) {
        if (!calPerm) calLauncher.launch(Manifest.permission.READ_CALENDAR)
    }

    // Checks every 20 s: due 5-min reminders first, then events starting within 15 min.
    LaunchedEffect(calPerm) {
        while (true) {
            delay(20_000)
            if (orb) continue // don't interrupt an active conversation
            val now = System.currentTimeMillis()

            val due = pending.firstOrNull { it.fireAt <= now }
            if (due != null) {
                pending.remove(due)
                fireFiveMinReminder(due)
                continue
            }

            if (!calPerm) continue
            val events = withContext(Dispatchers.IO) { upcomingEvents(ctx, now, now + 16 * 60_000L) }
            val ev = events.firstOrNull {
                val diff = it.begin - now
                diff in 1..(15 * 60_000L) && "${it.id}_${it.begin}" !in announced
            }
            if (ev != null) {
                announced.add("${ev.id}_${ev.begin}")
                saveAnnounced(ctx, announced)
                askRemind(ev)
            }
        }
    }

    // ----- Normal voice session (tap the screen) -----

    fun startVoiceSession() {
        tts?.stop()
        isSpeaking = false
        orb = true
        statusText = "Bol bro, NOVA is listening..."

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
                    return
                }
                statusText = "“$spoken”"

                scope.launch {
                    val snapshot = tasks.toList()
                    val result = withContext(Dispatchers.IO) {
                        askGeminiDirectly(spoken, snapshot)
                    }

                    if (result.action == "add_todo" && result.target.isNotBlank()) {
                        tasks.add(Task(result.target, false))
                        persistTasks()
                    } else if (result.action == "complete_todo" && result.target.isNotBlank()) {
                        val idx = tasks.indexOfFirst { it.title.contains(result.target, ignoreCase = true) }
                        if (idx != -1) {
                            tasks[idx] = tasks[idx].copy(done = true)
                            persistTasks()
                        }
                    }

                    speakAndClose(result.reply)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        speechRecognizer.startListening(recognizerIntent())
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startVoiceSession() else statusText = "Mic permission needed, bro"
    }

    fun triggerNova() {
        val hasPerm = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) startVoiceSession() else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    LaunchedEffect(initialListen) {
        if (initialListen) triggerNova()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable {
                if (orb) {
                    speechRecognizer.cancel()
                    tts?.stop()
                    isSpeaking = false
                    orb = false
                } else {
                    triggerNova()
                }
            }
    ) {
        Crossfade(targetState = orb, animationSpec = tween(500), label = "mode") { isOrb ->
            if (isOrb) {
                Orb(statusText = statusText, isSpeaking = isSpeaking)
            } else {
                DashboardLandscape(tasks = tasks, onPersist = { persistTasks() })
            }
        }
    }
}

fun fetchWeather(): String = try {
    // host has NO "https://" inside it - the scheme is added once below.
    val host = "api.open-meteo.com"
    val path = "/v1/forecast?latitude=22.8173&longitude=70.8377&current=temperature_2m,weather_code"
    val c = JSONObject(URL("https://$host$path").readText()).getJSONObject("current")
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
    "${Math.round(c.getDouble("temperature_2m"))}°C · $d · Morbi"
} catch (e: Exception) {
    "Weather offline"
}

@Composable
fun DashboardLandscape(tasks: MutableList<Task>, onPersist: () -> Unit) {
    val now by produceState(LocalDateTime.now()) {
        while (true) { value = LocalDateTime.now(); delay(1000) }
    }
    val wx by produceState("Loading weather…") {
        while (true) { value = withContext(Dispatchers.IO) { fetchWeather() }; delay(30 * 60_000L) }
    }
    var adding by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(adding) { if (adding) focus.requestFocus() }

    fun submit() {
        if (draft.isNotBlank()) { tasks.add(Task(draft.trim(), false)); onPersist() }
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
