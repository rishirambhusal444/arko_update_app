package com.arkoupdate.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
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
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

class StaffActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme=lightColorScheme(primary=Color(0xFFBC1630),surface=Color.White,
                surfaceVariant=Color(0xFFF1F4F8),onSurface=Color(0xFF111D30),background=Color.White)){
                Surface(Modifier.fillMaxSize()){ StaffDesk { finish() } }
            }
        }
    }
}

@Composable
private fun StaffDesk(exit:()->Unit) {
    val api=remember { NewsApi() }
    var page by remember { mutableStateOf("login") }
    var message by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf<JSONObject?>(null) }
    var busy by remember {mutableStateOf(false)}
    var googleNext by remember { mutableStateOf("") }
    var googleEmail by remember { mutableStateOf("") }
    val context=androidx.compose.ui.platform.LocalContext.current
    val scope=rememberCoroutineScope()
    val role=api.role.orEmpty()
    fun open(name:String){page=name;message=""}
    fun back(){when(page){
        "write" -> open("mine")
        "apply" -> open("reader")
        "register", "google_finish" -> open("login")
        else -> exit()
    }}
    BackHandler{back()}
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()){
        Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically){
            TextButton(onClick={back()}){Text(if(page=="write"||page=="register")"‹ Back" else "‹ Reader")}
            Text(if(page=="login"||page=="google_finish") "Sign in" else if(page=="reader") "Profile" else "Control room",Modifier.weight(1f),fontWeight=FontWeight.Bold,fontSize=17.sp)
            if(page!="login"&&page!="register"&&page!="google_finish")TextButton(enabled=!busy,onClick={
                busy=true
                scope.launch {
                    runCatching{api.request("/auth/logout","POST")}
                    api.token=null;api.role=null;api.email=null;draft=null;open("login");busy=false
                }
            }){Text("Sign out")}
        }
        HorizontalDivider()
        if(role.isNotEmpty()){
            Text(role.replace('_',' ').uppercase()+"  ·  "+api.email,Modifier.padding(horizontal=18.dp,vertical=7.dp),fontSize=13.sp)
            if(role!="reader" && role!="super_admin" && page!="write") Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=10.dp),horizontalArrangement=Arrangement.spacedBy(7.dp)){
                if(role.endsWith("editor")) {
                    FilterChip(page=="review",{open("review")},{Text("News review")})
                    FilterChip(page=="noticeReview",{open("noticeReview")},{Text("Notice review")})
                    FilterChip(page=="publishedMine",{open("publishedMine")},{Text("Published by me")})
                    FilterChip(page=="returnedMine",{open("returnedMine")},{Text("Returned / declined")})
                }
                FilterChip(page=="notices",{open("notices")},{Text("Notices")})
                FilterChip(page=="mine",{open("mine")},{Text("My stories")})
                FilterChip(false,{draft=null;open("write")},{Text("+ New story")})
            }
        }
        if(message.isNotBlank())Text(message,Modifier.padding(14.dp),color=MaterialTheme.colorScheme.primary)
        Box(Modifier.fillMaxWidth().weight(1f)){
            when(page){
                "notices" -> NoticeDesk(api)
                "login"->{
                    var email by remember {mutableStateOf("")}
                    var password by remember {mutableStateOf("")}
                    var passwordMode by remember {mutableStateOf(false)}
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),verticalArrangement=Arrangement.spacedBy(15.dp)){
                        Text("Arko Update",fontSize=26.sp,fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.primary)
                        Text("Sign in to your account")
                        OutlinedButton(enabled=!busy,modifier=Modifier.fillMaxWidth(),onClick={
                            busy=true
                            scope.launch {
                                try {
                                    val challenge=api.googleStart()
                                    val option=GetSignInWithGoogleOption.Builder(challenge.getString("client_id"))
                                        .setNonce(challenge.getString("nonce")).build()
                                    val request=GetCredentialRequest.Builder().addCredentialOption(option).build()
                                    val credential=CredentialManager.create(context).getCredential(context,request).credential
                                    require(credential is CustomCredential &&
                                        credential.type==GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                                        "Google did not return an ID token"
                                    }
                                    val idToken=GoogleIdTokenCredential.createFrom(credential.data).idToken
                                    val result=api.googleVerify(idToken)
                                    googleNext=result.optString("next")
                                    googleEmail=result.optString("email")
                                    open(if(googleNext.isNotEmpty()) "google_finish" else if(api.role=="reader") "reader"
                                        else if(api.role=="super_admin"||api.role.orEmpty().endsWith("editor")) "review" else "mine")
                                } catch(e:Exception) { message=e.message ?: "Google sign-in was cancelled" }
                                finally { busy=false }
                            }
                        }) { Text("Continue with Google") }
                        TextButton(onClick = { passwordMode = !passwordMode }) {
                            Text(if(passwordMode) "Hide password sign-in" else "Existing staff password sign-in")
                        }
                        if (passwordMode) {
                            OutlinedTextField(email,{email=it},Modifier.fillMaxWidth(),label={Text("Username or email")},singleLine=true)
                            OutlinedTextField(password,{password=it},Modifier.fillMaxWidth(),label={Text("Password")},singleLine=true,visualTransformation=PasswordVisualTransformation())
                            Button(enabled=!busy && email.isNotBlank()&&password.isNotEmpty(),modifier=Modifier.fillMaxWidth(),onClick={
                                busy=true
                                scope.launch {
                                    try{
                                        try { api.login(email.trim(),password) }
                                        catch (e: IllegalStateException) {
                                            if(e.message?.contains("Invalid credentials") != true) throw e
                                            api.loginReader(email.trim(),password)
                                        }
                                        open(if(api.role=="reader") "reader" else if(api.role=="super_admin"||api.role.orEmpty().endsWith("editor"))"review" else "mine")
                                    }catch(e:java.io.IOException){message="Cannot reach the newsroom. Check your internet connection."}
                                    catch(e:Exception){message=e.message.orEmpty()}
                                    finally{busy=false;password=""}
                                }
                            }){Text(if(busy)"Signing in…" else "Sign in")}
                        }
                    }
                }
                "google_finish" -> {
                    var value by remember(googleNext) { mutableStateOf("") }
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
                        verticalArrangement=Arrangement.spacedBy(15.dp)) {
                        Text(if(googleNext=="link") "Link your existing account" else "Choose a username",
                            fontSize=24.sp,fontWeight=FontWeight.Bold)
                        Text(googleEmail)
                        if(googleNext=="link") Text("Enter your Arko Update password to link this Google account.")
                        OutlinedTextField(value,{value=it},Modifier.fillMaxWidth(),
                            label={Text(if(googleNext=="link") "Arko Update password" else "Username")},
                            singleLine=true,visualTransformation=if(googleNext=="link") PasswordVisualTransformation()
                                else androidx.compose.ui.text.input.VisualTransformation.None)
                        Button(enabled=!busy&&value.isNotBlank(),modifier=Modifier.fillMaxWidth(),onClick={
                            busy=true
                            scope.launch {
                                try {
                                    api.googleFinish(if(googleNext=="username") value.trim() else null,
                                        if(googleNext=="link") value else null)
                                    open(if(api.role=="reader") "reader" else if(api.role=="super_admin"||
                                        api.role.orEmpty().endsWith("editor")) "review" else "mine")
                                } catch(e:Exception) { message=e.message.orEmpty() }
                                finally { busy=false }
                            }
                        }) { Text("Continue") }
                    }
                }
                "register"->Column(Modifier.verticalScroll(rememberScrollState())){
                    ReporterRegistrationForm(api,{open("login");message="Application received. Wait for administrator verification."},{open("login")})
                }
        "reader" -> ReaderRoleEntry(api, { open("apply") })
        "apply" -> RoleApplicationForm(api, { open("reader") })
                "review"->NewsroomScreen(api,"news")
                "noticeReview"->NewsroomScreen(api,"notices")
                "publishedMine"->NewsroomScreen(api,"published")
                "returnedMine"->NewsroomScreen(api,"returned")
                "write"->DraftDesk(api,draft){draft=null;open("mine");message="Draft saved. Send it for review when ready."}
                "mine"->MyStories(api){draft=it;open("write")}
            }
        }
    }
}

@Composable
private fun ReaderRoleEntry(api: NewsApi, apply: () -> Unit) {
    var application by remember { mutableStateOf<JSONObject?>(null) }
    var message by remember { mutableStateOf("") }
    LaunchedEffect(api.email) {
        try { application = api.readerRequest("/reader-auth/me").optJSONObject("application") }
        catch (e: Exception) { message = e.message.orEmpty() }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Signed in as ${api.email.orEmpty()}", fontWeight = FontWeight.Bold)
        Text("Reader account", color = MaterialTheme.colorScheme.onSurfaceVariant)
        val pending = application?.optString("status") == "pending"
        if (pending) {
            Text("Your ${application?.optString("role")?.replace('_',' ')} application is awaiting Super Admin review.")
        } else {
            Text("Apply for a newsroom role to submit news or notices. A Super Admin reviews your identity before giving access.")
            Button(onClick = apply, modifier = Modifier.fillMaxWidth()) { Text("Request a newsroom role") }
        }
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun RoleApplicationForm(api: NewsApi, done: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val roles = listOf("contributor", "reporter", "editor", "senior_editor")
    var roleName by remember { mutableStateOf("contributor") }
    var roleMenu by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf("") }
    var purpose by remember { mutableStateOf("") }
    var document by remember { mutableStateOf<android.net.Uri?>(null) }
    var agreement by remember { mutableStateOf<JSONObject?>(null) }
    var showAgreement by remember { mutableStateOf(false) }
    var accepted by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { document = it }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Text("Request a newsroom role", fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Text("A Super Admin reviews your application before Control Room access is granted.")
        Box {
            OutlinedButton(onClick = { roleMenu = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Role: ${roleName.replace('_',' ')}")
            }
            DropdownMenu(roleMenu, onDismissRequest = { roleMenu = false }) {
                roles.forEach { choice -> DropdownMenuItem(text = { Text(choice.replace('_',' ')) }, onClick = {
                    roleName = choice; agreement = null; accepted = false; roleMenu = false
                }) }
            }
        }
        OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(),
            label = { Text("Address") }, singleLine = true)
        OutlinedButton(onClick = { picker.launch("*/*") }, modifier = Modifier.fillMaxWidth()) {
            Text(if (document == null) "Choose citizenship document (PDF, JPG or PNG)" else "Document selected")
        }
        Text("Only a Super Admin can review this document. Maximum 5 MB.", fontSize = 12.sp)
        OutlinedTextField(purpose, { purpose = it }, Modifier.fillMaxWidth(),
            label = { Text("Purpose") }, minLines = 3)
        OutlinedButton(enabled = !busy, onClick = {
            busy = true
            scope.launch {
                try { agreement = api.roleAgreement(roleName); showAgreement = true }
                catch (e: Exception) { message = e.message.orEmpty() }
                finally { busy = false }
            }
        }) { Text("Read role agreement") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = accepted, onCheckedChange = { if (it) showAgreement = true else accepted = false })
            Text("I have read and agree to the terms")
        }
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
        Button(enabled = !busy && accepted && agreement != null && document != null &&
            address.trim().length >= 3 && purpose.trim().length >= 3,
            onClick = {
                busy = true
                scope.launch {
                    try {
                        val uri = document ?: error("Choose a document")
                        val mime = context.contentResolver.getType(uri).orEmpty()
                        require(mime in listOf("application/pdf", "image/jpeg", "image/png")) {
                            "Choose a PDF, JPG or PNG file"
                        }
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: error("Could not read document")
                        val extension = when (mime) { "application/pdf" -> "pdf"; "image/png" -> "png"; else -> "jpg" }
                        api.applyForRole(roleName, address.trim(), purpose.trim(), bytes,
                            "citizenship.$extension", agreement?.getString("version") ?: error("Read agreement"))
                        done()
                    } catch (e: Exception) { message = e.message.orEmpty() }
                    finally { busy = false }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Sending…" else "Send application") }
    }
    if (showAgreement && agreement != null) {
        val terms = agreement?.optJSONArray("text") ?: JSONArray()
        AlertDialog(onDismissRequest = { showAgreement = false },
            title = { Text("Role agreement") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                for (i in 0 until terms.length()) Text(terms.optString(i) + "\n")
            } },
            confirmButton = { TextButton(onClick = { accepted = true; showAgreement = false }) { Text("I agree") } },
            dismissButton = { TextButton(onClick = { showAgreement = false }) { Text("Back") } })
    }
}

@Composable
private fun MyStories(api:NewsApi,edit:(JSONObject)->Unit) {
    var articles by remember {mutableStateOf(listOf<JSONObject>())}
    var message by remember {mutableStateOf("")}
    var reload by remember {mutableIntStateOf(0)}
    val scope=rememberCoroutineScope()
    LaunchedEffect(reload){
        try{
            val a=JSONArray(api.request("/contributions"))
            articles=List(a.length()){a.getJSONObject(it)}
            message=if(articles.isEmpty())"No stories yet. Start with New story." else ""
        }catch(e:Exception){message=e.message.orEmpty()}
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        TextButton(onClick={reload++}){Text("Refresh submissions")}
        if(message.isNotBlank())Text(message)
        articles.forEach{s->
            OutlinedCard(Modifier.fillMaxWidth()){
                Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    val status=when(s.getString("status")){
                        "submitted"->"Awaiting editor review"
                        "returned"->"Changes requested"
                        "rejected"->"Declined"
                        "published"->"Published"
                        else->"Draft"
                    }
                    Text(status+" · "+s.getString("district"),color=MaterialTheme.colorScheme.primary)
                    Text(s.getString("title"),fontWeight=FontWeight.Bold,fontSize=18.sp)
                    Text(s.getString("summary"))
                    if(s.getString("status")=="submitted")Text("In the News review queue. An editor will check facts and sources before deciding.")
                    if(s.optString("review_note").isNotBlank())Text("Editor feedback · "+s.getString("review_note"))
                    if(s.getString("status") in listOf("draft","returned")){
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            OutlinedButton(onClick={edit(s)}){Text("Edit")}
                            Button(onClick={scope.launch{
                                try{api.request("/contributions/"+s.getString("id")+"/submit","POST");reload++}
                                catch(e:Exception){message=e.message.orEmpty()}
                            }}){Text("Send for review")}
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DraftDesk(api:NewsApi,story:JSONObject?,done:()->Unit){
    val fields=linkedMapOf("title" to "Headline","summary" to "Summary","body" to "Full story","category" to "Category",
        "district" to "District","municipality" to "Municipality (optional)","ward" to "Ward (optional)",
        "lat" to "Public event latitude (optional)","lon" to "Public event longitude (optional)",
        "event_time" to "Event date or time","source" to "Public source or attribution",
        "references" to "Links · HTTPS URL | title","images" to "Photos · HTTPS URL | caption | alt text")
    val places=listOf("municipality","lat","lon")
    val data=remember{
        mutableStateMapOf<String,String>().apply{
            fields.keys.forEach{k->
                val obj=if(k in places)story?.optJSONObject("place") else story
                val a=story?.optJSONArray(k)
                this[k]=if(a!=null)List(a.length()){i->
                    val row=a.getJSONObject(i)
                    val keys=if(k=="images")listOf("url","caption","alt")else listOf("url","title")
                    keys.joinToString(" | "){row.optString(it)}
                }.joinToString("\n") else if(obj==null||obj.isNull(k))"" else obj.optString(k)
            }
        }
    }
    var ne by remember{mutableStateOf(story?.optString("language")=="ne")}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    val scope=rememberCoroutineScope()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Text(if(story==null)"New story" else "Edit draft",fontSize=22.sp,fontWeight=FontWeight.Bold)
        Text("Add coordinates only for public places. Use one link per line. Optional links and images must use HTTPS.")
        if(!story?.optString("review_note").isNullOrBlank())Text("Editor · "+story?.optString("review_note"))
        Row(verticalAlignment=Alignment.CenterVertically){Switch(ne,{ne=it});Text(if(ne)" Nepali" else " English")}
        fields.forEach{(k,label)->
            OutlinedTextField(data[k].orEmpty(),{data[k]=it},Modifier.fillMaxWidth(),label={Text(label)},enabled=!busy,
                minLines=when(k){"body"->5;"summary","images","references"->2;else->1})
        }
        if(message.isNotEmpty())Text(message,color=MaterialTheme.colorScheme.error)
        Button(enabled=!busy,modifier=Modifier.fillMaxWidth(),onClick={
            busy=true
            scope.launch{
                try{
                    val payload=JSONObject().put("language",if(ne)"ne" else "en")
                    val place=JSONObject()
                    data.forEach{(k,v)->
                        when(k){
                            "lat","lon"-> if(v.isNotBlank())place.put(k,v.trim().toDouble())
                            "municipality"->place.put(k,v)
                            "images","references"->{
                                val list=JSONArray()
                                v.lines().filter{it.isNotBlank()}.forEach{line->
                                    val parts=line.split('|').map{it.trim()}
                                    val obj=JSONObject().put("url",parts.first())
                                    if(k=="images")obj.put("caption",parts.getOrNull(1).orEmpty()).put("alt",parts.getOrNull(2)?:"News photograph")
                                    else obj.put("title",parts.getOrNull(1)?:"Source")
                                    list.put(obj)
                                }
                                payload.put(k,list)
                            }
                            else->payload.put(k,v)
                        }
                    }
                    payload.put("place",place)
                    api.request(if(story==null)"/contributions" else "/contributions/"+story.getString("id"),if(story==null)"POST" else "PUT",payload)
                    done()
                }catch(e:Exception){message=e.message.orEmpty()}finally{busy=false}
            }
        }){Text(if(busy)"Saving…" else "Save draft")}
    }
}
