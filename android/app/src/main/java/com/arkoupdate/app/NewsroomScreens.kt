package com.arkoupdate.app

import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

// ─── Role helpers ────────────────────────────────────────────────────────────

private fun roleLabel(role: String) = when(role) {
    "super_admin"   -> "Super Admin"
    "senior_editor" -> "Senior Editor"
    "editor"        -> "Editor"
    "reporter"      -> "Reporter"
    "contributor"   -> "Contributor"
    else            -> role.replaceFirstChar { it.uppercase() }
}

private fun roleColor(role: String) = when(role) {
    "super_admin"   -> Color(0xFFD32F2F)
    "senior_editor" -> Color(0xFF7B1FA2)
    "editor"        -> Color(0xFF1976D2)
    "reporter"      -> Color(0xFF388E3C)
    else            -> Color(0xFF616161)
}

@Composable
private fun RoleBadge(role: String) {
    val color = roleColor(role)
    Text(
        roleLabel(role),
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .border(1.dp, color, RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
private fun StatusBadge(verified: Boolean, active: Boolean) {
    val label = when {
        !active   -> "Suspended"
        !verified -> "Pending"
        else      -> "Active"
    }
    val color = when {
        !active   -> Color(0xFFD32F2F)
        !verified -> Color(0xFFF57C00)
        else      -> Color(0xFF388E3C)
    }
    Text(
        label,
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .background(color.copy(alpha = 0.12f), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

// ─── Top-level newsroom router ────────────────────────────────────────────────

@Composable
fun NewsroomScreen(api: NewsApi, mode:String="news") {
    val scroll = rememberScrollState()
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when(api.role) {
            "reporter", "contributor" -> ContributorRoom(api)
            "editor", "senior_editor" -> when(mode){
                "notices" -> ReviewQueue(api, notice = true) { scroll.scrollTo(0) }
                "published", "returned" -> MyEditorialDecisions(api,mode)
                else -> ReviewQueue(api, notice = false) { scroll.scrollTo(0) }
            }
            "super_admin", "admin" -> AdminPanel(api)
            else -> Text("This account has no newsroom role. Contact a Super Admin to request access.")
        }
    }
}

// ─── Contributor workspace ────────────────────────────────────────────────────

@Composable
private fun ContributorRoom(api: NewsApi) {
    var articles by remember { mutableStateOf(emptyList<JSONObject>()) }
    var message by remember { mutableStateOf("Loading your submissions…") }
    val scope = rememberCoroutineScope()
    fun refresh() {
        scope.launch {
            try {
                val array = JSONArray(api.request("/contributions"))
                articles = (0 until array.length()).map { array.getJSONObject(it) }
                message = if(articles.isEmpty()) "You have no submissions yet." else "Your submissions"
            } catch(e: Exception) { message = e.message.orEmpty() }
        }
    }
    LaunchedEffect(Unit) { refresh() }
    Text("Reporter workspace", fontSize = 20.sp)
    TextButton(onClick = ::refresh) { Text("Refresh") }
    Text(message, color = MaterialTheme.colorScheme.primary)
    articles.forEach { article ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(article.optString("title"), fontSize = 18.sp)
                Text("${article.optString("status").replaceFirstChar { it.uppercase() }} · ${article.optString("district")}")
            }
        }
    }
}

// ─── Editorial review queue ───────────────────────────────────────────────────

@Composable
private fun ReviewQueue(api: NewsApi, notice: Boolean, showStatus: suspend () -> Unit) {
    val scope = rememberCoroutineScope()
    val route = if (notice) "/newsroom/notices" else "/editorial"
    val noun = if (notice) "notice" else "story"
    var items by remember { mutableStateOf(emptyList<JSONObject>()) }
    var selectedId by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun refresh() {
        if (busy) return
        busy = true
        problem = ""
        scope.launch {
            try {
                val data = JSONArray(api.request(route + if (notice) "/review-queue" else "/queue"))
                items = List(data.length()) { data.getJSONObject(it) }
                    .sortedBy { item ->
                        val options = item.reviewOptions(api.role, notice)
                        when {
                            options.canPublish || options.canPostOwn -> 0
                            options.canReview -> 1
                            else -> 2
                        }
                    }
            } catch (e: Exception) {
                problem = e.message ?: "Could not load the review queue."
            } finally { busy = false }
        }
    }
    LaunchedEffect(Unit) { refresh() }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(if (notice) "Notice review queue" else "News review queue", Modifier.weight(1f),
            fontSize = 21.sp, fontWeight = FontWeight.Bold)
        TextButton(enabled = !busy, onClick = { message = ""; refresh() }) { Text("Refresh") }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (message.isNotBlank()) Text(message, color = Color(0xFF146445))
    if (problem.isNotBlank()) Text(problem, color = MaterialTheme.colorScheme.error)
    if (items.isEmpty()) {
        if (!busy && problem.isBlank()) Text("The review queue is clear.")
        return
    }
    Text("Pending · ${items.size}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
    if (items.size > 1) {
        OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), enabled = !busy,
            singleLine = true, label = { Text("Search submissions") })
    }
    val rows = items.filter { item ->
        items.size == 1 || listOf("title", "district", "author", "office", "category", "scope").any {
            item.optString(it).contains(search.trim(), ignoreCase = true)
        }
    }
    if (rows.isEmpty()) {
        Text("No matching submissions.")
        return
    }
    val index = rows.indexOfFirst { it.getString("id") == selectedId }.coerceAtLeast(0)
    if (rows.size > 1 && !busy) {
        Picker(rows.map { (if (it.optBoolean("own")) "My submission · " else "") + it.optString("title") },
            index, Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))) {
            selectedId = rows[it].getString("id")
            message = ""
            problem = ""
        }
    }
    val item = rows[index]
    val id = item.getString("id")
    key(id) {
        ReviewCard(item, item.reviewOptions(api.role, notice), busy) { body ->
            if (!busy) {
                busy = true
                message = ""
                problem = ""
                scope.launch {
                    try {
                        if (item.optBoolean("own")) {
                            val base = if (notice) route else "/contributions"
                            api.request("$base/$id/publish", "POST")
                        } else api.request("$route/$id/decision", "POST", body)
                        items = items.filterNot { it.getString("id") == id }
                        selectedId = ""
                        search = ""
                        message = noun.replaceFirstChar { it.uppercase() } + when (body.getString("action")) {
                            "publish" -> " published."
                            "return" -> " returned with feedback."
                            else -> " declined with feedback."
                        }
                    } catch (e: Exception) {
                        problem = e.message ?: "Decision could not be saved. Refresh to check its status."
                    } finally { busy = false }
                    showStatus()
                }
            }
        }
    }
}

private fun JSONObject.reviewOptions(role: String?, notice: Boolean) = ReviewOptions(
    role, optBoolean("own"), notice, optBoolean("canReview"), optString("scope"), optString("district"), optString("level")
)

@Composable
private fun ReviewCard(item: JSONObject, options: ReviewOptions, busy: Boolean, send: (JSONObject) -> Unit) {
    val uri = LocalUriHandler.current
    val notice = options.notice
    val scopes = options.areas
    val durations = listOf(0, 1, 2, 3, 6, 12, 24)
    var coverage by remember { mutableIntStateOf(options.initialArea) }
    var priority by remember { mutableIntStateOf(item.optInt("importance", 1).coerceIn(1, 5) - 1) }
    var duration by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf("") }
    val canGiveFeedback = !busy && options.canSubmit("return", note)
    fun decide(action: String) {
        if (busy || !options.canSubmit(action, note)) return
        val body = JSONObject().put("action", action).put(if (notice) "note" else "reason", note.trim())
        if (!notice && action == "publish") {
            body.put("scope", scopes[coverage]).put("importance", priority + 1).put("breaking_hours", durations[duration])
        }
        send(body)
    }
    OutlinedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val fields = if (notice) listOf("level", "topic", "office", "district", "date")
                else listOf("scope", "category", "author", "district", "event_time")
            Text(fields.map { item.optString(it) }.filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(item.optString("title"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (!notice) Text(item.optString("summary"), fontWeight = FontWeight.SemiBold)
            Text(item.optString("body"))
            if (notice) {
                val link = item.optString("url")
                if (safeWebUrl(link)) TextButton(onClick = { runCatching { uri.openUri(link) } }) { Text("Verify official source ↗") }
                if (item.optBoolean("attachment")) Text("Open the web Control Room to check the attached file.")
            } else {
                val place = item.optJSONObject("place")
                val location = listOfNotNull(place?.optString("municipality"), item.optString("ward").takeIf { it.isNotBlank() }?.let { "Ward $it" })
                if (location.isNotEmpty()) Text(location.joinToString(" · "))
                Text("Source · ${item.optString("source")}", style = MaterialTheme.typography.bodySmall)
                val story = Story.from(item)
                (story.references.map { it.title to it.url } + story.images.map { it.caption.ifBlank { "Photo" } to it.url }).forEach { (title, url) ->
                    TextButton(onClick = { runCatching { uri.openUri(url) } }) { Text("$title ↗ $url") }
                }
            }
            HorizontalDivider()
            if (options.own) {
                if (options.canPostOwn) {
                    Text("Your submission is ready for direct publication.")
                    Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                        send(JSONObject().put("action", "publish"))
                    }) { Text("Publish now") }
                } else Text("This submission needs a senior editor.")
                return@Column
            }
            if (!options.canReview) {
                Text("Only a senior editor can review this notice.")
                return@Column
            }
            Text("Review decision", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (!options.canPublish) {
                Text("A senior editor must publish this story. You can return it for changes or decline it.")
            } else if (!notice) {
                if (scopes.size > 1) {
                    Text("Publish to", style = MaterialTheme.typography.labelLarge)
                    Picker(scopes.map { it.replaceFirstChar { c -> c.uppercase() } }, coverage, Modifier.fillMaxWidth()) { coverage = it }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Priority · 5 highest", style = MaterialTheme.typography.labelLarge)
                        Picker((1..5).map { it.toString() }, priority, Modifier.fillMaxWidth()) { priority = it }
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Mark as breaking", style = MaterialTheme.typography.labelLarge)
                        Picker(durations.map { if (it == 0) "Off" else "$it h" }, duration, Modifier.fillMaxWidth()) { duration = it }
                    }
                }
            }
            OutlinedTextField(note, { if (it.length <= 2000) note = it }, Modifier.fillMaxWidth(), enabled = !busy,
                label = { Text(if (notice) "Feedback" else "Review note (required)") }, minLines = 2,
                supportingText = { Text(if (notice) "Use at least 5 characters to return or decline." else
                    "Use at least 5 characters. The writer sees feedback on returns and declines.") })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { decide("return") }, enabled = canGiveFeedback, modifier = Modifier.weight(1.4f),
                    contentPadding = PaddingValues(8.dp)) { Text("Return for changes") }
                OutlinedButton(onClick = { decide("reject") }, enabled = canGiveFeedback, modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(8.dp)) { Text("Decline", color = if (canGiveFeedback) MaterialTheme.colorScheme.error else Color.Unspecified) }
            }
            if (options.canPublish) Button(onClick = { decide("publish") }, enabled = !busy && options.canSubmit("publish", note),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Approve and publish") }
        }
    }
}

@Composable
private fun MyEditorialDecisions(api:NewsApi,mode:String){
    var news by remember {mutableStateOf(emptyList<JSONObject>())}
    var notices by remember {mutableStateOf(emptyList<JSONObject>())}
    var message by remember {mutableStateOf("Loading decisions…")}
    val scope=rememberCoroutineScope()
    fun refresh(){scope.launch{
        try{
            val stories=JSONArray(api.request("/editorial/my-decisions"))
            val bulletins=JSONArray(api.request("/newsroom/notices/my-decisions"))
            news=List(stories.length()){stories.getJSONObject(it)}
            notices=List(bulletins.length()){bulletins.getJSONObject(it)}
            message=""
        }catch(e:Exception){message=e.message.orEmpty()}
    }}
    LaunchedEffect(mode){refresh()}
    val published=mode=="published"
    Text(if(published)"Published by me" else "Returned / declined by me",fontSize=21.sp,fontWeight=FontWeight.Bold)
    TextButton(onClick=::refresh){Text("Refresh")}
    if(message.isNotBlank())Text(message,color=MaterialTheme.colorScheme.primary)
    val rows=news.filter{if(published)it.optString("decision")=="publish" else it.optString("decision") in listOf("return","reject")}
        .map{"News" to it}+notices.filter{if(published)it.optString("status")=="published" else it.optString("status") in listOf("returned","rejected")}
        .map{"Notice" to it}
    if(rows.isEmpty()&&message.isBlank())Text("No items here yet.")
    rows.forEach{(type,item)->Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            val status = when (item.optString("decision")) {
                "publish" -> "published"
                "return" -> "returned"
                "reject" -> "declined"
                else -> item.optString("status")
            }
            Text("$type · $status",color=MaterialTheme.colorScheme.primary)
            Text(item.optString("title"),style=MaterialTheme.typography.titleMedium)
            if(item.optString("review_note").isNotBlank())Text("Feedback · ${item.optString("review_note")}")
        }
    }}
}

// ─── Super Admin Management Panel ────────────────────────────────────────────

@Composable
private fun AdminPanel(api: NewsApi) {
    Text("Team access", fontSize = 24.sp, fontWeight = FontWeight.Bold)
    Text(if (api.role == "super_admin") "Review role applications and agreements in the web Control Room."
        else "Manage active access for editorial staff.", style = MaterialTheme.typography.bodyMedium)
    UsersTable(api)
}

// ─── Users table ─────────────────────────────────────────────────────────────

@Composable
private fun UsersTable(api: NewsApi) {
    var users by remember { mutableStateOf(emptyList<JSONObject>()) }
    var message by remember { mutableStateOf("Loading accounts…") }
    var filterRole by remember { mutableStateOf("all") }
    var filterMenu by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("All") }
    val owner = api.role == "super_admin"
    fun statusOf(row: JSONObject) = when {
        !row.optBoolean("active") -> "Suspended"
        !row.optBoolean("verified") && row.optString("role") != "reader" -> "Pending"
        else -> "Active"
    }
    val scope = rememberCoroutineScope()

    fun refresh() {
        scope.launch {
            try {
                val array = JSONArray(api.request("/admin/users"))
                users = (0 until array.length()).map { array.getJSONObject(it) }
                message = "${users.size} account(s) in system"
            } catch(e: Exception) { message = "Error: ${e.message}" }
        }
    }
    LaunchedEffect(Unit) { refresh() }

    // ── Toolbar ──────────────────────────────────────────────────────────────
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(message, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box {
                OutlinedButton(onClick = { filterMenu = true }) {
                    Text(if(filterRole == "all") "All roles" else roleLabel(filterRole), fontSize = 12.sp)
                }
                DropdownMenu(filterMenu, onDismissRequest = { filterMenu = false }) {
                    (listOf("all") + users.map { it.optString("role") }.distinct().sorted()).forEach { r ->
                        DropdownMenuItem(text = { Text(if(r == "all") "All roles" else roleLabel(r)) }, onClick = { filterRole = r; filterMenu = false })
                    }
                }
            }
            TextButton(onClick = ::refresh) { Text("↻") }
        }
    }

    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("All", "Active", "Pending", "Suspended").forEach { label ->
            val count = users.count { label == "All" || statusOf(it) == label }
            FilterChip(selected = status == label, onClick = { status = label }, label = { Text("$label $count") })
        }
    }
    HorizontalDivider()

    // ── User rows ────────────────────────────────────────────────────────────
    var query by remember {mutableStateOf("")}
    OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),label={Text("Search people or districts")},singleLine=true)
    val filtered = users.filter { row ->
        (filterRole=="all"||row.optString("role")==filterRole) &&
        (status == "All" || statusOf(row) == status) &&
        listOf("username","display_name","email","district","organization").any{row.optString(it).contains(query.trim(),true)}
    }
    if(filtered.isEmpty()) {
        Text("No accounts match this filter.", color = Color.Gray, fontSize = 14.sp)
    } else {
        filtered.forEach { user ->
            UserRow(
                user = user,
                protectedAccount = user.optString("role") == "super_admin" || user.optString("email") == api.email ||
                    (!owner && user.optString("role") in setOf("admin", "reader")),
                editProfile = owner && user.optString("role") != "reader",
                onSave = { role, verified, active, displayName, district, organization ->
                    scope.launch {
                        try {
                            api.request("/admin/users/${user.getString("id")}", "PATCH",
                                JSONObject().put("role", role).put("verified", verified).put("active", active)
                                    .put("display_name", displayName).put("district", district).put("organization", organization))
                            message = "✓ ${user.optString("email")} updated"
                            refresh()
                        } catch(e: Exception) { message = "Error: ${e.message}" }
                    }
                }
            )
        }
    }
}

@Composable
private fun UserRow(
    user: JSONObject,
    protectedAccount: Boolean,
    editProfile: Boolean,
    onSave: (String, Boolean, Boolean, String, String, String) -> Unit
) {
    var expanded    by remember(user.optString("id")) { mutableStateOf(false) }
    val role = user.optString("role")
    var verified    by remember(user.optString("id"), user.optBoolean("verified"))    { mutableStateOf(user.optBoolean("verified")) }
    var active      by remember(user.optString("id"), user.optBoolean("active"))      { mutableStateOf(user.optBoolean("active")) }
    var displayName by remember(user.optString("id"), user.optString("display_name")) { mutableStateOf(user.optString("display_name")) }
    var district    by remember(user.optString("id"), user.optString("district"))     { mutableStateOf(user.optString("district")) }
    var organization by remember(user.optString("id"), user.optString("organization")) { mutableStateOf(user.optString("organization")) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        onClick = { if(!protectedAccount) expanded = !expanded }
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {

            // ── Summary row ──────────────────────────────────────────
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(user.optString("email"), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    if(user.optString("display_name").isNotBlank())
                        Text(user.optString("display_name"), fontSize = 12.sp, color = Color(0xFFAAAAAA))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    RoleBadge(role)
                    StatusBadge(verified || role == "reader", active)
                    if(!protectedAccount) Text(if(expanded) "▲" else "▼", fontSize = 12.sp, color = Color.Gray)
                }
            }

            if(!protectedAccount) {
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if(expanded) "Close account controls" else "Manage account")
                }
            }

            if(protectedAccount) {
                Text("This account is protected.", fontSize = 12.sp, color = Color(0xFF888888))
            }

            // ── Expanded edit panel ──────────────────────────────────
            if(expanded && !protectedAccount) {
                HorizontalDivider()

                val needsName = editProfile && role in setOf("reporter", "contributor") && verified && displayName.isBlank()
                if (editProfile) {
                    OutlinedTextField(displayName, { if (it.length <= 120) displayName = it },
                        label = { Text("Full name") }, singleLine = true, modifier = Modifier.fillMaxWidth(), isError = needsName)
                    OutlinedTextField(district, { if (it.length <= 100) district = it },
                        label = { Text("District (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(organization, { if (it.length <= 160) organization = it },
                        label = { Text("Organisation (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Switch(checked = verified, onCheckedChange = { verified = it })
                        Text("Verified")
                    }
                    if (needsName) Text("Enter a name to verify this account.", color = MaterialTheme.colorScheme.error)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Switch(checked = active, onCheckedChange = { active = it })
                    Text("Active")
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { expanded = false }, modifier = Modifier.weight(1f)) { Text("Cancel") }
                    Button(
                        enabled = !needsName,
                        onClick = { onSave(role, verified, active, displayName.trim(), district.trim(), organization.trim()); expanded = false },
                        modifier = Modifier.weight(1f)
                    ) { Text("Save changes") }
                }
            }
        }
    }
}
