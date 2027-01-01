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
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when(api.role) {
            "reporter", "contributor" -> ContributorRoom(api)
            "editor", "senior_editor" -> when(mode){
                "notices" -> NoticeReviewRoom(api)
                "published", "returned" -> MyEditorialDecisions(api,mode)
                else -> EditorialRoom(api, senior = api.role == "senior_editor")
            }
            "super_admin"             -> SuperAdminPanel(api)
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
private fun EditorialRoom(api: NewsApi, senior: Boolean) {
    var articles by remember { mutableStateOf(emptyList<JSONObject>()) }
    var message by remember { mutableStateOf("Loading the review queue…") }
    val scope = rememberCoroutineScope()
    fun refresh() {
        scope.launch {
            try {
                val array = JSONArray(api.request("/editorial/queue"))
                articles = (0 until array.length()).map { array.getJSONObject(it) }
                message = if(articles.isEmpty()) "The review queue is clear." else "${articles.size} submission(s) awaiting review"
            } catch(e: Exception) { message = e.message.orEmpty() }
        }
    }
    LaunchedEffect(Unit) { refresh() }
    Text(if(senior) "Senior editor review" else "Editor review", fontSize = 20.sp)
    TextButton(onClick = ::refresh) { Text("Refresh queue") }
    Text(message, color = MaterialTheme.colorScheme.primary)
    articles.forEach { article ->
        EditorialArticleCard(article, senior) { action, reason, scopeName, importance, hours ->
            scope.launch {
                try {
                    api.request("/editorial/${article.getString("id")}/decision", "POST",
                        JSONObject().put("action", action).put("reason", reason).put("scope", scopeName).put("importance",importance).put("breaking_hours",hours))
                    message = "Decision saved."
                    refresh()
                } catch(e: Exception) { message = e.message.orEmpty() }
            }
        }
    }
}

@Composable
private fun EditorialArticleCard(
    article: JSONObject,
    senior: Boolean,
    onDecision: (String, String, String, Int, Int) -> Unit
) {
    val uri=LocalUriHandler.current
    val durations=listOf(0,1,2,3,6,12,24)
    var priority by remember(article.optString("id")) {mutableIntStateOf(0)}
    var duration by remember(article.optString("id")) {mutableIntStateOf(0)}
    var reason by remember(article.optString("id")) { mutableStateOf("") }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(article.optString("title"), fontSize = 18.sp)
            Text(article.optString("summary"))
            Text("${article.optString("district")} · ${article.optString("category")}")
            Text("Source: ${article.optString("source")}")
            Text(article.optString("author")+" · "+article.optString("event_time")+" · "+article.optString("ward"))
            Text(article.optString("body"))
            val place=article.optJSONObject("place")
            if(place!=null)Text(listOf("municipality","lat","lon").mapNotNull{if(place.isNull(it))null else place.getString(it)}.joinToString(" · "))
            val story=Story.from(article)
            (story.references.map{it.title to it.url}+story.images.map{it.caption.ifBlank{"Photo"} to it.url}).forEach{(title,url)->
                TextButton(onClick={runCatching{uri.openUri(url)}}){Text(title+" ↗ "+url)}
            }
            if(article.optBoolean("own")){
                Text("Another editor must review this story.")
                return@Column
            }
            Text("Importance • 5 is highest")
            Picker((1..5).map{it.toString()},priority,Modifier.fillMaxWidth()){priority=it}
            Text("Breaking news duration")
            Picker(durations.map{if(it==0)"Off" else "$it h"},duration,Modifier.fillMaxWidth()){duration=it}
            OutlinedTextField(reason, { reason = it }, label = { Text("Review reason (required)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(enabled = reason.trim().length >= 5, onClick = { onDecision("return", reason.trim(), "local",priority+1,durations[duration]) }) { Text("Return") }
                OutlinedButton(enabled = reason.trim().length >= 5, onClick = { onDecision("reject", reason.trim(), "local",priority+1,durations[duration]) }) { Text("Reject") }
                Button(enabled = reason.trim().length >= 5, onClick = { onDecision("publish", reason.trim(), "local",priority+1,durations[duration]) }) { Text("Publish") }
            }
            if(senior) Button(enabled = reason.trim().length >= 5, onClick = { onDecision("publish", reason.trim(), "national",priority+1,durations[duration]) }) {
                Text("Publish nationally")
            }
        }
    }
}

@Composable
private fun NoticeReviewRoom(api:NewsApi){
    var items by remember {mutableStateOf(emptyList<JSONObject>())}
    var message by remember {mutableStateOf("Loading notice review queue…")}
    val scope=rememberCoroutineScope()
    fun refresh(){scope.launch{
        try{
            val rows=JSONArray(api.request("/newsroom/notices/review-queue"))
            items=List(rows.length()){rows.getJSONObject(it)}
            message=if(items.isEmpty())"No notices awaiting review." else "${items.size} notice(s) awaiting review"
        }catch(e:Exception){message=e.message.orEmpty()}
    }}
    LaunchedEffect(Unit){refresh()}
    Text("Notice review queue",fontSize=21.sp,fontWeight=FontWeight.Bold)
    TextButton(onClick=::refresh){Text("Refresh queue")}
    Text(message,color=MaterialTheme.colorScheme.primary)
    val uri=LocalUriHandler.current
    items.forEach{notice->
        var feedback by remember(notice.optString("id")){mutableStateOf("")}
        Card(Modifier.fillMaxWidth()){
            Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(notice.optString("title"),style=MaterialTheme.typography.titleMedium)
                Text(listOf(notice.optString("office"),notice.optString("district"),notice.optString("date")).filter{it.isNotBlank()}.joinToString(" · "))
                Text(notice.optString("body"))
                val link=notice.optString("url")
                if(safeWebUrl(link))TextButton(onClick={uri.openUri(link)}){Text("Verify official source ↗")}
                if(!notice.optBoolean("canReview"))Text("An independent eligible editor must review this notice.")
                else{
                    OutlinedTextField(feedback,{feedback=it},Modifier.fillMaxWidth(),label={Text("Feedback to contributor")},minLines=2)
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)){
                        for((action,label) in listOf("publish" to "Publish","return" to "Return for changes","reject" to "Decline")){
                            val enabled=action=="publish"||feedback.trim().length>=5
                            OutlinedButton(enabled=enabled,onClick={scope.launch{
                                try{
                                    api.request("/newsroom/notices/${notice.getString("id")}/decision","POST",
                                        JSONObject().put("action",action).put("note",feedback.trim()))
                                    refresh()
                                }catch(e:Exception){message=e.message.orEmpty()}
                            }}){Text(label)}
                        }
                    }
                }
            }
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
            Text("$type · ${item.optString("status")}",color=MaterialTheme.colorScheme.primary)
            Text(item.optString("title"),style=MaterialTheme.typography.titleMedium)
            if(item.optString("review_note").isNotBlank())Text("Feedback · ${item.optString("review_note")}")
        }
    }}
}

// ─── Super Admin Management Panel ────────────────────────────────────────────

@Composable
private fun SuperAdminPanel(api: NewsApi) {
    var tab by remember { mutableStateOf(0) } // 0 = Users, 1 = Create

    Text("System Administration", fontSize = 24.sp, fontWeight = FontWeight.Bold)
    Text("Manage newsroom accounts, roles, and access. You cannot post news as a system admin.",
        color = Color(0xFFAAAAAA), fontSize = 13.sp)

    // ── Tab bar ──────────────────────────────────────────────────────────────
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("👥  Users" to 0, "➕  Create account" to 1).forEach { (label, idx) ->
            Button(
                onClick = { tab = idx },
                colors = ButtonDefaults.buttonColors(
                    contentColor = if(tab == idx) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    containerColor = if(tab == idx) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.weight(1f)
            ) { Text(label, fontSize = 13.sp) }
        }
    }

    HorizontalDivider()

    when(tab) {
        0 -> UsersTable(api)
        1 -> CreateUserForm(api) { tab = 0 }
    }
}

// ─── Users table ─────────────────────────────────────────────────────────────

@Composable
private fun UsersTable(api: NewsApi) {
    var users by remember { mutableStateOf(emptyList<JSONObject>()) }
    var message by remember { mutableStateOf("Loading accounts…") }
    var filterRole by remember { mutableStateOf("all") }
    var filterMenu by remember { mutableStateOf(false) }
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
                    listOf("all", "reporter", "contributor", "editor", "senior_editor").forEach { r ->
                        DropdownMenuItem(text = { Text(if(r == "all") "All roles" else roleLabel(r)) }, onClick = { filterRole = r; filterMenu = false })
                    }
                }
            }
            TextButton(onClick = ::refresh) { Text("↻") }
        }
    }

    // ── Stats bar ────────────────────────────────────────────────────────────
    val total   = users.size
    val pending = users.count { !it.optBoolean("verified") && it.optBoolean("active") }
    val susp    = users.count { !it.optBoolean("active") }
    if(total > 0) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatChip("$total total",   Color(0xFF455A64))
        StatChip("$pending pending", Color(0xFFF57C00))
        StatChip("$susp suspended", Color(0xFFD32F2F))
    }

    HorizontalDivider()

    // ── User rows ────────────────────────────────────────────────────────────
    var query by remember {mutableStateOf("")}
    OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),label={Text("Search people or districts")},singleLine=true)
    val filtered = users.filter { row ->
        (filterRole=="all"||row.optString("role")==filterRole) &&
        listOf("display_name","email","district","organization").any{row.optString(it).contains(query.trim(),true)}
    }
    if(filtered.isEmpty()) {
        Text("No accounts match this filter.", color = Color.Gray, fontSize = 14.sp)
    } else {
        filtered.forEach { user ->
            UserRow(
                user = user,
                isSelf = user.optString("role") == "super_admin",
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
private fun StatChip(label: String, color: Color) {
    Text(
        label,
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .background(color.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

@Composable
private fun UserRow(
    user: JSONObject,
    isSelf: Boolean,
    onSave: (String, Boolean, Boolean, String, String, String) -> Unit
) {
    var expanded    by remember(user.optString("id")) { mutableStateOf(false) }
    var role        by remember(user.optString("id"), user.optString("role"))         { mutableStateOf(user.optString("role")) }
    var verified    by remember(user.optString("id"), user.optBoolean("verified"))    { mutableStateOf(user.optBoolean("verified")) }
    var active      by remember(user.optString("id"), user.optBoolean("active"))      { mutableStateOf(user.optBoolean("active")) }
    var displayName by remember(user.optString("id"), user.optString("display_name")) { mutableStateOf(user.optString("display_name")) }
    var district    by remember(user.optString("id"), user.optString("district"))     { mutableStateOf(user.optString("district")) }
    var organization by remember(user.optString("id"), user.optString("organization")) { mutableStateOf(user.optString("organization")) }
    var roleMenu    by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        onClick = { if(!isSelf) expanded = !expanded }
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
                    StatusBadge(verified, active)
                    if(!isSelf) Text(if(expanded) "▲" else "▼", fontSize = 12.sp, color = Color.Gray)
                }
            }

            if(!isSelf) {
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if(expanded) "Close account controls" else "Manage account")
                }
            }

            if(isSelf) {
                Text("Super Admin access is protected.", fontSize = 12.sp, color = Color(0xFF888888))
            }

            // ── Expanded edit panel ──────────────────────────────────
            if(expanded && !isSelf) {
                HorizontalDivider()

                OutlinedTextField(displayName, { displayName = it },
                    label = { Text("Full name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(district, { district = it },
                    label = { Text("Reporting district") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(organization, { organization = it },
                    label = { Text("Organisation (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                // Role picker
                Text("Role", fontSize = 13.sp, color = Color.Gray)
                Box {
                    OutlinedButton(onClick = { roleMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(roleLabel(role))
                    }
                    DropdownMenu(roleMenu, onDismissRequest = { roleMenu = false }) {
                        listOf("contributor", "reporter", "editor", "senior_editor").forEach { choice ->
                            DropdownMenuItem(
                                text = { Text(roleLabel(choice)) },
                                onClick = { role = choice; roleMenu = false }
                            )
                        }
                    }
                }

                // Verified / Active toggles
                val profileReady = displayName.trim().length >= 2 && district.trim().length >= 2
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = verified,
                            onCheckedChange = { verified = it },
                            enabled = role !in setOf("reporter", "contributor") || profileReady
                        )
                        Spacer(Modifier.width(6.dp))
                        Column {
                            Text("Verified", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("Allows sign-in", fontSize = 11.sp, color = Color.Gray)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = active, onCheckedChange = { active = it })
                        Spacer(Modifier.width(6.dp))
                        Column {
                            Text("Active", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("Account enabled", fontSize = 11.sp, color = Color.Gray)
                        }
                    }
                }

                if(role in setOf("reporter", "contributor") && !profileReady) {
                    Text("⚠ Name and district are required to verify a reporter.",
                        color = Color(0xFFF57C00), fontSize = 12.sp)
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { expanded = false }, modifier = Modifier.weight(1f)) { Text("Cancel") }
                    Button(
                        onClick = { onSave(role, verified, active, displayName.trim(), district.trim(), organization.trim()); expanded = false },
                        modifier = Modifier.weight(1f)
                    ) { Text("Save changes") }
                }
            }
        }
    }
}

// ─── Create account form ──────────────────────────────────────────────────────

@Composable
private fun CreateUserForm(api: NewsApi, onCreated: () -> Unit) {
    var email        by remember { mutableStateOf("") }
    var password     by remember { mutableStateOf("") }
    var displayName  by remember { mutableStateOf("") }
    var district     by remember { mutableStateOf("") }
    var organization by remember { mutableStateOf("") }
    var role         by remember { mutableStateOf("reporter") }
    var verified     by remember { mutableStateOf(false) }
    var roleMenu     by remember { mutableStateOf(false) }
    var creating     by remember { mutableStateOf(false) }
    var message      by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    Text("Create newsroom account", fontSize = 20.sp, fontWeight = FontWeight.Bold)
    Text("Set up an account for a reporter, editor, or other newsroom member.",
        color = Color(0xFFAAAAAA), fontSize = 13.sp)

    OutlinedTextField(displayName, { displayName = it },
        label = { Text("Full name") }, placeholder = { Text("Reporter's display name") },
        singleLine = true, enabled = !creating, modifier = Modifier.fillMaxWidth())

    OutlinedTextField(district, { district = it },
        label = { Text("Reporting district") }, placeholder = { Text("e.g. Kathmandu") },
        singleLine = true, enabled = !creating, modifier = Modifier.fillMaxWidth())

    OutlinedTextField(organization, { organization = it },
        label = { Text("Organisation (optional)") }, placeholder = { Text("e.g. Arko Media") },
        singleLine = true, enabled = !creating, modifier = Modifier.fillMaxWidth())

    OutlinedTextField(email, { email = it },
        label = { Text("Email address") }, placeholder = { Text("reporter@example.com") },
        singleLine = true, enabled = !creating, modifier = Modifier.fillMaxWidth())

    OutlinedTextField(password, { password = it },
        label = { Text("Initial password (12+ characters)") },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true, enabled = !creating, modifier = Modifier.fillMaxWidth())
    if(password.isNotEmpty() && password.length < 12)
        Text("Password must be at least 12 characters.", color = Color(0xFFD32F2F), fontSize = 12.sp)

    // Role picker
    Text("Role", fontSize = 13.sp, color = Color.Gray)
    Box {
        OutlinedButton(onClick = { roleMenu = true }, enabled = !creating, modifier = Modifier.fillMaxWidth()) {
            Text(roleLabel(role))
        }
        DropdownMenu(roleMenu, onDismissRequest = { roleMenu = false }) {
            listOf("contributor", "reporter", "editor", "senior_editor").forEach { choice ->
                DropdownMenuItem(
                    text = { Column {
                        Text(roleLabel(choice), fontWeight = FontWeight.Medium)
                        Text(when(choice) {
                            "reporter"      -> "Can submit news articles"
                            "contributor"   -> "Limited submission access"
                            "editor"        -> "Reviews and publishes locally"
                            "senior_editor" -> "Can publish nationally"
                            else            -> ""
                        }, fontSize = 11.sp, color = Color.Gray)
                    } },
                    onClick = { role = choice; roleMenu = false }
                )
            }
        }
    }

    // Verified toggle
    val profileReady = displayName.trim().length >= 2 && district.trim().length >= 2
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(
            checked = verified,
            onCheckedChange = { verified = it },
            enabled = !creating && (role !in setOf("reporter", "contributor") || profileReady)
        )
        Spacer(Modifier.width(8.dp))
        Column {
            Text("Mark as verified", fontWeight = FontWeight.Medium)
            Text("Unverified accounts cannot sign in. Verify only after identity is confirmed.",
                fontSize = 11.sp, color = Color.Gray)
        }
    }
    if(role in setOf("reporter", "contributor") && !profileReady) {
        Text("⚠ Name and district are required before verifying a reporter.",
            color = Color(0xFFF57C00), fontSize = 12.sp)
    }

    if(message.isNotEmpty()) {
        val isError = message.startsWith("Error")
        Text(message, color = if(isError) Color(0xFFD32F2F) else Color(0xFF388E3C), fontSize = 13.sp)
    }

    val canCreate = !creating
            && email.contains('@')
            && password.length >= 12
            && displayName.trim().length >= 2

    Button(
        enabled = canCreate,
        onClick = {
            creating = true
            scope.launch {
                try {
                    api.request("/admin/users", "POST", JSONObject()
                        .put("email", email.trim())
                        .put("password", password)
                        .put("role", role)
                        .put("verified", verified)
                        .put("active", true)
                        .put("display_name", displayName.trim())
                        .put("district", district.trim())
                        .put("organization", organization.trim()))
                    message = "✓ Account created for ${email.trim()}. Share the password securely."
                    email = ""; password = ""; displayName = ""; district = ""; organization = ""
                    verified = false; role = "reporter"
                    onCreated()
                } catch(e: Exception) { message = "Error: ${e.message}" }
                finally { creating = false }
            }
        },
        modifier = Modifier.fillMaxWidth()
    ) { Text(if(creating) "Creating account…" else "Create account") }
}
