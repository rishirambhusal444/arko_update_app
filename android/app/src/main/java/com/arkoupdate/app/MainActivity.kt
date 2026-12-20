package com.arkoupdate.app

import android.Manifest
import android.media.MediaRecorder
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray
import java.io.File

private val Ink = Color(0xFF101923)
private val Accent = Color(0xFFFF7659)

@Composable
private fun PagePositionIndicator(feed: String) {
    val activeIndex = when(feed) {
        "all" -> 0
        "breaking" -> 1
        else -> 2
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(3) { index ->
            Box(Modifier.weight(1f).height(3.dp).background(
                if(index == activeIndex) Accent else Color.White.copy(alpha = .18f),
                androidx.compose.foundation.shape.RoundedCornerShape(2.dp)
            ))
        }
    }
}

class MainActivity : ComponentActivity() {
    private var narrator: Narrator? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Ink, surface = Color(0xFF1D2B38))) {
                Surface(Modifier.fillMaxSize()) { ArkoApp() }
            }
        }
    }
    override fun onStop() { narrator?.stop(); super.onStop() }
    override fun onDestroy() { narrator?.close(); super.onDestroy() }

    @Composable
    private fun ArkoApp() {
        val api = remember { NewsApi() }
        val scope = rememberCoroutineScope()
        val prefs = remember { getSharedPreferences("preferences", MODE_PRIVATE) }
        var screen by rememberSaveable { mutableStateOf("feed") }
        var feed by rememberSaveable { mutableStateOf("all") }
        var district by rememberSaveable { mutableStateOf(prefs.getString("district", "Kathmandu")!!) }
        var editDistrict by remember { mutableStateOf(false) }
        var districtInput by remember { mutableStateOf(district) }
        var likedIds by remember { mutableStateOf(prefs.getStringSet("liked_stories", emptySet())!!.toSet()) }
        var sound by remember { mutableStateOf(prefs.getBoolean("sound", false)) }
        var stories by remember { mutableStateOf(emptyList<Story>()) }
        var selected by remember { mutableStateOf<Story?>(null) }
        var message by remember { mutableStateOf("") }
        var loading by remember { mutableStateOf(false) }
        var reload by remember { mutableIntStateOf(0) }
        var signedIn by remember { mutableStateOf(false) }
        var loginPurpose by rememberSaveable { mutableStateOf("post") }
        var query by rememberSaveable { mutableStateOf("") }
        var results by remember { mutableStateOf(emptyList<Story>()) }
        var searched by remember { mutableStateOf(false) }
        var searching by remember { mutableStateOf(false) }
        val pager = rememberPagerState { stories.size }
        val savedScreens = rememberSaveableStateHolder()
        val reader = remember { Narrator(this@MainActivity) { text -> runOnUiThread { message = text } }.also { narrator = it } }
        DisposableEffect(Unit) { onDispose { reader.close(); narrator = null } }
        LaunchedEffect(feed, district, reload) {
            loading = true
            stories = emptyList()
            val cacheKey = "feed_cache:$feed:$district"
            val cachedJson = prefs.getString(cacheKey, null)
            if(!cachedJson.isNullOrBlank()) {
                stories = runCatching { Story.list(JSONArray(cachedJson)) }.getOrDefault(emptyList())
                if(stories.isNotEmpty()) pager.scrollToPage(0)
            }
            try {
                val response = api.feedJson(feed, district)
                val freshStories = Story.list(JSONArray(response))
                stories = freshStories
                prefs.edit().putString(cacheKey, response).apply()
                if(stories.isNotEmpty()) pager.scrollToPage(0)
                message = ""
            }
            catch(e: Exception) {
                if(e is kotlinx.coroutines.CancellationException) throw e
                message = if(stories.isNotEmpty()) "Couldn't refresh news. Showing saved headlines. ${e.message.orEmpty()}"
                    else "Cannot load news. Start the local backend and retry. ${e.message.orEmpty()}"
            }
            finally { loading = false }
        }
        LaunchedEffect(screen, pager.currentPage, stories, sound) {
            reader.stop()
            if(screen == "feed" && sound) stories.getOrNull(pager.currentPage)?.let { reader.play(it) }
        }
        BackHandler(screen != "feed") { screen = "feed" }
        if(editDistrict) AlertDialog(onDismissRequest = { editDistrict = false }, title = { Text("Your local news") },
            text = { OutlinedTextField(districtInput, { districtInput = it }, label = { Text("District") }, singleLine = true) },
            confirmButton = { TextButton(enabled = districtInput.trim().length in 2..100, onClick = {
                district = districtInput.trim(); prefs.edit().putString("district", district).apply(); editDistrict = false
            }) { Text("Show local news") } },
            dismissButton = { TextButton(onClick = { editDistrict = false }) { Text("Cancel") } })
        Column(Modifier.fillMaxSize().safeDrawingPadding().then(
            if(screen in setOf("feed", "assistant", "login", "post", "details")) Modifier.pointerInput(screen) {
                var drag = 0f
                detectHorizontalDragGestures(onDragStart = { drag = 0f }, onDragEnd = {
                    if(kotlin.math.abs(drag) > 80.dp.toPx()) {
                        when {
                            screen == "feed" && drag > 0 -> { selected = stories.getOrNull(pager.currentPage); screen = "assistant" }
                            screen == "feed" && drag < 0 -> stories.getOrNull(pager.currentPage)?.let {
                                selected = it
                                screen = "details"
                            }
                            screen in setOf("assistant", "login", "post") && drag < 0 -> screen = "feed"
                            screen == "details" && drag > 0 -> screen = "feed"
                        }
                    }
                    drag = 0f
                }, onDragCancel = { drag = 0f }) { change, amount ->
                    change.consume()
                    drag += amount
                }
            } else Modifier)) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                Text("Arko Update", fontWeight = FontWeight.ExtraBold, fontSize = 23.sp)
            }
            if(screen != "feed") {
                Button(onClick = { screen = "feed" }, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                    Text("⌂  HOME — Back to news feed", fontWeight = FontWeight.Bold)
                }
            }
            if(message.isNotEmpty()) {
                Text(message, Modifier.fillMaxWidth().background(Color(0xFF51392E)).padding(12.dp), fontSize = 12.sp)
                TextButton(onClick = { message = ""; reload++ }) { Text("Dismiss / retry feed") }
            }
            when(screen) {
                "feed" -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        listOf("all" to "All news", "breaking" to "Breaking news", "local" to "Local news").forEach { (key, label) ->
                            TextButton(onClick = { feed = key }) { Text(label, fontSize = 13.sp, color = if(feed == key) Accent else Color.LightGray, fontWeight = FontWeight.Bold) }
                        }
                    }
                    PagePositionIndicator(feed)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        if(api.role != "super_admin") {
                            OutlinedButton(onClick = {
                                loginPurpose = "post"
                                screen = if(api.token == null) "login" else "post"
                            }) { Text("+ Submit news") }
                        }
                        TextButton(onClick = {
                            loginPurpose = "newsroom"
                            screen = if(api.token == null) "login" else "newsroom"
                        }) { Text(if(api.role == "super_admin") "Admin Panel" else "Newsroom") }
                    }
                    if(feed == "local") Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(district, Modifier.weight(1f), color = Color.LightGray, fontSize = 12.sp)
                        TextButton(onClick = { districtInput = district; editDistrict = true }) { Text("Change district", fontSize = 12.sp) }
                    }
                    if(loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(stories.isEmpty() && !loading) Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(when(feed) { "breaking" -> "No active breaking news right now."; "local" -> "No published news for $district yet."; else -> "No published stories yet." })
                        TextButton(onClick = { reload++ }) { Text("Refresh") }
                    }
                    VerticalPager(pager, Modifier.weight(1f), key = { stories[it].id }) { index ->
                        val story = stories[index]
                        FeedStory(story, sound, story.id in likedIds,
                            onLike = { likedIds = if(story.id in likedIds) likedIds - story.id else likedIds + story.id; prefs.edit().putStringSet("liked_stories", likedIds).apply() },
                            onSound = { sound = !sound; prefs.edit().putBoolean("sound", sound).apply() },
                            onDetails = { selected = story; screen = "details" },
                            onAssistant = { selected = story; screen = "assistant" })
                    }
                }
                "details" -> selected?.let { ArticleDetails(it) { screen = "assistant" } }
                "assistant" -> Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    when {
                        api.role == "super_admin" -> Button(onClick = { screen = "newsroom" }, Modifier.fillMaxWidth()) { Text("⚙ Open Admin Panel") }
                        signedIn && api.token != null -> Button(onClick = { screen = "post" }, Modifier.fillMaxWidth()) { Text("+ Post news") }
                        else -> OutlinedButton(onClick = { screen = "login" }, Modifier.fillMaxWidth()) { Text("Contributor sign in to post news") }
                    }
                    Text("Your news assistant", fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    OutlinedTextField(query, { query = it }, label = { Text("Ask or search in your own words") }, modifier = Modifier.fillMaxWidth())
                    Text("Published-news search is ready. AI answers will be connected in a later step.", fontSize = 12.sp, color = Color.LightGray)
                    Button(enabled = query.isNotBlank() && !searching, onClick = {
                        searching = true
                        scope.launch {
                            try { results = api.search(query); searched = true }
                            catch(e: Exception) { message = e.message.orEmpty() }
                            finally { searching = false }
                        }
                    }) { Text(if(searching) "Searching…" else "Search news") }
                    selected?.let { Text("You were reading: ${it.title}", fontSize = 12.sp, color = Color.LightGray) }
                    if(searched && results.isEmpty()) Text("No published news matches this search.")
                    results.forEach { story ->
                        Card(onClick = { selected = story; screen = "details" }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(story.title, fontWeight = FontWeight.Bold)
                                Text(story.source + " • " + story.district, fontSize = 12.sp)
                            }
                        }
                    }
                }
                "login" -> LoginForm(
                    login = { email, password ->
                        api.login(email, password); signedIn = true; screen = loginPurpose
                    },
                    onRegister = { screen = "register" }
                )
                "register" -> ReporterRegistrationForm(api,
                    onRegistered = {
                        message = "Reporter account created. It must be verified by the newsroom before you can sign in and post."
                        screen = "login"
                    },
                    onSignIn = { screen = "login" }
                )
                "post" -> if(api.role == "super_admin") {
                    LaunchedEffect(Unit) { screen = "newsroom" }
                } else savedScreens.SaveableStateProvider("post") {
                    PostForm(api) { savedScreens.removeState("post"); message = "Submitted for editor review. It is not public yet."; screen = "assistant" }
                }
                "newsroom" -> NewsroomScreen(api)
            }
        }
    }

    @Composable
    private fun LoginForm(login: suspend (String, String) -> Unit, onRegister: () -> Unit) {
        var email by rememberSaveable { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        var error by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Newsroom sign in", fontSize = 26.sp)
            OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true)
            OutlinedTextField(password, { password = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
            if(error.isNotEmpty()) Text(error, color = Accent)
            Button(enabled = !busy, onClick = { busy = true; scope.launch {
                try { login(email, password) } catch(e: Exception) { error = e.message.orEmpty() } finally { busy = false; password = "" }
            } }) { Text(if(busy) "Signing in…" else "Sign in") }
            TextButton(onClick = onRegister) { Text("Register as a reporter") }
        }
    }

    @Composable
    private fun PostForm(api: NewsApi, submitted: () -> Unit) {
        var fieldJson by rememberSaveable { mutableStateOf("{\"title\":\"\",\"summary\":\"\",\"body\":\"\",\"district\":\"\",\"ward\":\"\",\"category\":\"Community\",\"source\":\"\",\"event_time\":\"\"}") }
        val fields = JSONObject(fieldJson)
        var id by rememberSaveable { mutableStateOf<String?>(null) }
        var language by rememberSaveable { mutableStateOf("en") }
        var langMenu by remember { mutableStateOf(false) }
        var catMenu by remember { mutableStateOf(false) }
        var images by rememberSaveable { mutableStateOf(JSONArray().toString()) }
        var references by rememberSaveable { mutableStateOf(JSONArray().toString()) }
        var imgUrl by rememberSaveable { mutableStateOf("") }
        var imgCaption by rememberSaveable { mutableStateOf("") }
        var imgAlt by rememberSaveable { mutableStateOf("") }
        var refUrl by rememberSaveable { mutableStateOf("") }
        var refTitle by rememberSaveable { mutableStateOf("") }
        var audio by remember { mutableStateOf<ByteArray?>(null) }
        var audioName by remember { mutableStateOf("voice.m4a") }
        var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
        val recordFile = remember { File(cacheDir, "narration-${java.util.UUID.randomUUID()}.m4a") }
        var busy by remember { mutableStateOf(false) }
        var info by remember { mutableStateOf("") }
        val scope = rememberCoroutineScope()
        val categories = listOf("Breaking","Community","Crime","Culture","Economy","Education",
            "Environment","Health","Infrastructure","Politics","Sports","Technology","Other")
        DisposableEffect(Unit) { onDispose { recorder?.release(); recordFile.delete() } }
        fun finishRecording() {
            try { recorder?.stop(); audio = recordFile.readBytes(); audioName = "voice.m4a"; info = "Recording attached" }
            catch(_: Exception) { info = "Recording was too short. Please try again." }
            finally { recorder?.release(); recorder = null }
        }
        DisposableEffect(lifecycle) {
            val observer = LifecycleEventObserver { _, event ->
                if(event == Lifecycle.Event.ON_STOP && recorder != null) finishRecording()
            }
            lifecycle.addObserver(observer)
            onDispose { lifecycle.removeObserver(observer) }
        }
        fun startRecording() {
            try {
                @Suppress("DEPRECATION") val r = MediaRecorder()
                recorder = r
                r.setAudioSource(MediaRecorder.AudioSource.MIC)
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setMaxFileSize(19L * 1024 * 1024)
                r.setOutputFile(recordFile.absolutePath); r.prepare(); r.start()
                info = "Recording… Tap Stop when done."
            } catch(e: Exception) { recorder?.release(); recorder = null; info = "Cannot start recording: ${e.message}" }
        }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if(granted) startRecording() else info = "Microphone permission needed to record; you can upload audio instead."
        }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if(uri != null) scope.launch {
                try {
                    val pair = withContext(Dispatchers.IO) {
                        val bytes = contentResolver.openInputStream(uri)?.use { input ->
                            val output = java.io.ByteArrayOutputStream()
                            val buffer = ByteArray(8192)
                            while(true) {
                                val count = input.read(buffer)
                                if(count < 0) break
                                require(output.size() + count <= 20 * 1024 * 1024) { "Audio must be 20 MB or smaller" }
                                output.write(buffer, 0, count)
                            }
                            output.toByteArray()
                        } ?: error("Cannot read file")
                        require(bytes.size <= 20 * 1024 * 1024) { "Audio must be 20 MB or smaller" }
                        val ext = when(contentResolver.getType(uri)) { "audio/mpeg" -> "mp3"; "audio/wav", "audio/x-wav" -> "wav"; else -> "m4a" }
                        bytes to "voice.$ext"
                    }
                    audio = pair.first; audioName = pair.second; info = "Audio attached (${pair.first.size / 1024} KB)"
                } catch(e: Exception) { info = e.message.orEmpty() }
            }
        }

        Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Post News", fontSize = 28.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            Text("Fields marked * are required. An editor reviews every submission before publication.",
                color = androidx.compose.ui.graphics.Color.LightGray, fontSize = 13.sp)

            // ── HEADLINE ─────────────────────────────────────────────
            OutlinedTextField(
                fields.optString("title"),
                { fieldJson = JSONObject(fieldJson).put("title", it).toString() },
                enabled = !busy,
                label = { Text("Headline *") },
                placeholder = { Text("Short, clear headline (5–200 characters)", color = androidx.compose.ui.graphics.Color.Gray) },
                modifier = Modifier.fillMaxWidth(), singleLine = true
            )

            // ── SUMMARY ──────────────────────────────────────────────
            OutlinedTextField(
                fields.optString("summary"),
                { fieldJson = JSONObject(fieldJson).put("summary", it).toString() },
                enabled = !busy,
                label = { Text("Summary *") },
                placeholder = { Text("One–two sentence overview (10–600 characters)", color = androidx.compose.ui.graphics.Color.Gray) },
                modifier = Modifier.fillMaxWidth(), minLines = 2
            )

            // ── FULL STORY ───────────────────────────────────────────
            OutlinedTextField(
                fields.optString("body"),
                { fieldJson = JSONObject(fieldJson).put("body", it).toString() },
                enabled = !busy,
                label = { Text("Full Story *") },
                placeholder = { Text("Detailed report — what happened, who, where, when, why (20–30 000 characters)", color = androidx.compose.ui.graphics.Color.Gray) },
                modifier = Modifier.fillMaxWidth(), minLines = 6
            )

            // ── LOCATION ─────────────────────────────────────────────
            Text("Location", fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            OutlinedTextField(
                fields.optString("district"),
                { fieldJson = JSONObject(fieldJson).put("district", it).toString() },
                enabled = !busy,
                label = { Text("District *") },
                placeholder = { Text("e.g. Kathmandu", color = androidx.compose.ui.graphics.Color.Gray) },
                modifier = Modifier.fillMaxWidth(), singleLine = true
            )
            OutlinedTextField(
                fields.optString("ward"),
                { fieldJson = JSONObject(fieldJson).put("ward", it).toString() },
                enabled = !busy,
                label = { Text("Ward (optional)") },
                placeholder = { Text("Ward number or area name", color = androidx.compose.ui.graphics.Color.Gray) },
                modifier = Modifier.fillMaxWidth(), singleLine = true
            )

            // ── CATEGORY & LANGUAGE ──────────────────────────────────
            Text("Category & Language", fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            Box {
                OutlinedButton(onClick = { catMenu = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Category: ${fields.optString("category", "Community")}")
                }
                DropdownMenu(catMenu, onDismissRequest = { catMenu = false }) {
                    categories.forEach { cat ->
                        DropdownMenuItem(text = { Text(cat) }, onClick = {
                            fieldJson = JSONObject(fieldJson).put("category", cat).toString()
                            catMenu = false
                        })
                    }
                }
            }
            Box {
                OutlinedButton(onClick = { langMenu = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Language: ${if(language == "ne") "Nepali (नेपाली)" else "English"}")
                }
                DropdownMenu(langMenu, onDismissRequest = { langMenu = false }) {
                    DropdownMenuItem(text = { Text("English") }, onClick = { language = "en"; langMenu = false })
                    DropdownMenuItem(text = { Text("Nepali (नेपाली)") }, onClick = { language = "ne"; langMenu = false })
                }
            }

            // ── SOURCE & EVENT TIME ──────────────────────────────────
            Text("Source & Time", fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            OutlinedTextField(
                fields.optString("source"),
                { fieldJson = JSONObject(fieldJson).put("source", it).toString() },
                enabled = !busy,
                label = { Text("Source / evidence links *") },
                placeholder = { Text("URL(s) or description of your source", color = androidx.compose.ui.graphics.Color.Gray) },
                modifier = Modifier.fillMaxWidth(), minLines = 2
            )
            OutlinedTextField(
                fields.optString("event_time"),
                { fieldJson = JSONObject(fieldJson).put("event_time", it).toString() },
                enabled = !busy,
                label = { Text("When did it happen? *") },
                placeholder = { Text("e.g. 2026-09-30 14:30 NPT", color = androidx.compose.ui.graphics.Color.Gray) },
                modifier = Modifier.fillMaxWidth(), singleLine = true
            )

            // ── IMAGES ───────────────────────────────────────────────
            Text("Images (optional, up to 8)", fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            val imgArray = runCatching { JSONArray(images) }.getOrDefault(JSONArray())
            repeat(imgArray.length()) { i ->
                val img = imgArray.getJSONObject(i)
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(img.optString("caption").ifBlank { img.optString("url") }, fontSize = 12.sp, maxLines = 1)
                        }
                        TextButton(onClick = {
                            val arr = JSONArray(images); val newArr = JSONArray()
                            for(j in 0 until arr.length()) { if(j != i) newArr.put(arr.getJSONObject(j)) }
                            images = newArr.toString()
                        }) { Text("Remove") }
                    }
                }
            }
            if(imgArray.length() < 8) {
                OutlinedTextField(imgUrl, { imgUrl = it }, enabled = !busy,
                    label = { Text("Image URL (https://)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(imgCaption, { imgCaption = it }, enabled = !busy,
                    label = { Text("Caption / credit") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(imgAlt, { imgAlt = it }, enabled = !busy,
                    label = { Text("Alt text for accessibility") },
                    placeholder = { Text("Describe the image for screen readers", color = androidx.compose.ui.graphics.Color.Gray) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedButton(
                    enabled = !busy && imgUrl.trim().startsWith("https://"),
                    onClick = {
                        val arr = JSONArray(images)
                        arr.put(JSONObject().put("url", imgUrl.trim()).put("caption", imgCaption.trim())
                            .put("alt", imgAlt.ifBlank { imgCaption.ifBlank { fields.optString("title") } }))
                        images = arr.toString(); imgUrl = ""; imgCaption = ""; imgAlt = ""
                    }
                ) { Text("+ Add image") }
            }

            // ── REFERENCES ───────────────────────────────────────────
            Text("References (optional, up to 12)", fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            val refArray = runCatching { JSONArray(references) }.getOrDefault(JSONArray())
            repeat(refArray.length()) { i ->
                val ref = refArray.getJSONObject(i)
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(ref.optString("title").ifBlank { ref.optString("url") }, fontSize = 12.sp, maxLines = 1)
                        }
                        TextButton(onClick = {
                            val arr = JSONArray(references); val newArr = JSONArray()
                            for(j in 0 until arr.length()) { if(j != i) newArr.put(arr.getJSONObject(j)) }
                            references = newArr.toString()
                        }) { Text("Remove") }
                    }
                }
            }
            if(refArray.length() < 12) {
                OutlinedTextField(refUrl, { refUrl = it }, enabled = !busy,
                    label = { Text("Reference URL (https://)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(refTitle, { refTitle = it }, enabled = !busy,
                    label = { Text("Reference title *") },
                    placeholder = { Text("e.g. Original government notice", color = androidx.compose.ui.graphics.Color.Gray) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedButton(
                    enabled = !busy && refUrl.trim().startsWith("https://") && refTitle.trim().isNotEmpty(),
                    onClick = {
                        val arr = JSONArray(references)
                        arr.put(JSONObject().put("url", refUrl.trim()).put("title", refTitle.trim()))
                        references = arr.toString(); refUrl = ""; refTitle = ""
                    }
                ) { Text("+ Add reference") }
            }

            // ── AUDIO NARRATION ──────────────────────────────────────
            Text("Reporter narration (optional)", fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = !busy, onClick = {
                    if(recorder == null) permission.launch(Manifest.permission.RECORD_AUDIO)
                    else finishRecording()
                }) { Text(if(recorder == null) "Record voice" else "Stop recording") }
                OutlinedButton(enabled = !busy && recorder == null, onClick = { picker.launch(arrayOf("audio/*")) }) { Text("Upload audio") }
            }
            if(audio != null) TextButton(onClick = { audio = null; info = "Audio attachment removed" }) { Text("Remove attachment") }
            if(info.isNotEmpty()) Text(info, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)

            // ── SUBMIT / SAVE ────────────────────────────────────────
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(false to "Save draft", true to "Submit for review").forEach { (submit, label) ->
                    Button(enabled = !busy && recorder == null, onClick = {
                        busy = true
                        scope.launch {
                            try {
                                val data = JSONObject(fieldJson)
                                    .put("language", language)
                                    .put("images", JSONArray(images))
                                    .put("references", JSONArray(references))
                                val result = JSONObject(api.request(
                                    if(id == null) "/contributions" else "/contributions/$id",
                                    if(id == null) "POST" else "PUT", data))
                                id = result.getString("id")
                                audio?.let { api.upload(id!!, it, audioName); audio = null }
                                if(submit) { api.request("/contributions/$id/submit", "POST"); submitted() }
                                else info = "Draft saved privately. Keep this page open to continue editing."
                            } catch(e: Exception) { info = e.message.orEmpty() }
                            finally { busy = false }
                        }
                    }) { Text(label) }
                }
            }
        }
    }
}
