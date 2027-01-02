package com.arkoupdate.app

import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable
internal fun NoticeDesk(api:NewsApi) {
    val context=LocalContext.current
    val uri=LocalUriHandler.current
    val scope=rememberCoroutineScope()
    var desk by remember {mutableStateOf<JSONObject?>(null)}
    var busy by remember {mutableStateOf(false)}
    var message by remember {mutableStateOf("")}
    var index by remember {mutableIntStateOf(0)}
    var raw by remember {mutableStateOf("")}
    var file by remember {mutableStateOf("")}
    val fields=remember {mutableStateMapOf<String,String>()}
    val path="/newsroom/notices"
    val scroll = rememberScrollState()
    var local by remember { mutableStateOf(true) }
    var headline by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf("") }
    var attachment by remember { mutableStateOf("") }
    var point by remember { mutableStateOf<EventLocation?>(null) }
    val topics = listOf("Community", "Education", "Jobs", "Health", "Agriculture", "Services", "Procurement", "Other")
    var topic by remember { mutableIntStateOf(0) }
    suspend fun reload(){desk=JSONObject(api.request(path))}
    fun task(block:suspend ()->Unit){
        if(busy)return
        busy=true
        message=""
        scope.launch {
            try {block()} catch(e:CancellationException){throw e}
            catch(e:Exception){message=e.message?:"Unable to complete request"}
            finally {busy=false; if (message.isNotBlank()) scroll.scrollTo(0)}
        }
    }
    LaunchedEffect(Unit){task{reload()}}
    val pick=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){link->
        if(link!=null)task{
            val bytes = readNoticeFile(context, link, 5 * 1024 * 1024)
            val encoded = withContext(Dispatchers.Default) { Base64.encodeToString(bytes, Base64.NO_WRAP) }
            if (local) attachment = encoded else { file = encoded; raw = "" }
        }
    }
    fun open(url:String){runCatching{uri.openUri(url)}.onFailure{message="Could not open source"}}
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Text("Notice desk",style=MaterialTheme.typography.headlineSmall)
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(message.isNotBlank())Text(message,color=MaterialTheme.colorScheme.primary)
        val data=desk
        if(data==null){TextButton({task{reload()}},enabled=!busy){Text("Retry")};return@Column}
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            FilterChip(selected=local, onClick={local=true}, enabled=!busy, label={Text("Local notice")})
            FilterChip(selected=!local, onClick={local=false}, enabled=!busy, label={Text("Official notice")})
        }
        if (local) {
            val direct = mayPostNotice(api.role, "Municipality")
            OutlinedTextField(headline, { if(it.length<=240) headline=it }, Modifier.fillMaxWidth(),enabled=!busy,label={Text("Headline")})
            OutlinedTextField(summary, { if(it.length<=20000) summary=it }, Modifier.fillMaxWidth(),enabled=!busy,label={Text("Notice or summary")},minLines=4)
            Text("Category")
            Picker(topics,topic,Modifier.fillMaxWidth()){ if (!busy) topic=it }
            OutlinedButton(enabled=!busy,onClick={
                if(attachment.isBlank()) pick.launch(arrayOf("application/pdf","image/png","image/jpeg")) else attachment=""
            }) {Text(if(attachment.isBlank()) "Attach PDF or image · up to 5 MB" else "Remove attachment")}
            EventLocationPicker(api,point,true,!busy) {point=it}
            Button(enabled=!busy && headline.trim().length>=3 && summary.trim().length>=10 && point!=null,modifier=Modifier.fillMaxWidth(),onClick={task{
                val payload=JSONObject().put("title",headline.trim()).put("body",summary.trim()).put("topic",topics[topic])
                    .put("place",requireNotNull(point).coordinates()).put("attachment",attachment)
                val action=if(direct)"publish" else "submit"
                val result=JSONObject(api.request("$path/local?action=$action","POST",payload))
                headline="";summary="";point=null;attachment="";topic=0
                message=if(result.optString("status")=="published") "Notice published." else "Notice sent for review."
                reload()
            }}){ Text(if(direct)"Publish notice" else "Send for review") }
        } else {
            val sources=data.getJSONArray("sources")
            val source=sources.getJSONObject(index)
            Picker(List(sources.length()){sources.getJSONObject(it).getString("office")},index,Modifier.fillMaxWidth()){
                if(!busy){index=it;fields.clear();file="";raw=""}
            }
            val direct = mayPostNotice(api.role, source.getString("level"))
            Text(listOf("level","district","municipality","topic").map { source.optString(it) }.filter {it.isNotBlank()}.joinToString(" · "))
            Text("Coverage comes from the issuing office.")
            TextButton({open(source.getString("url"))}){Text("Open official page ↗")}
            Text("Copy public notice text or select its PDF or image. Check the original before submitting.")
            OutlinedTextField(raw,{raw=it;file=""},Modifier.fillMaxWidth(),label={Text("Notice text")},enabled=!busy,minLines=3)
            OutlinedButton({pick.launch(arrayOf("application/pdf","image/png","image/jpeg"))},enabled=!busy){Text(if(file.isEmpty())"Choose PDF or image" else "File selected · Change")}
            Button({task{
                val draft=JSONObject(api.request(path+"/extract","POST",JSONObject().put("text",raw).put("file",file)))
                fields["title"]=draft.getString("title")
                fields["body"]=draft.getString("body")
                message="Check the title, language and dates below."
            }},enabled=!busy&&(raw.isNotBlank()||file.isNotEmpty())){Text("Extract text")}
            for((k,label) in mapOf("url" to "Exact notice link","title" to "Headline","body" to "Reader text","ne" to "Nepali headline (optional)","bodyNe" to "Nepali text (optional)","date" to "Published YYYY-MM-DD (AD)","deadline" to "Deadline YYYY-MM-DD (optional)")){
                OutlinedTextField(fields[k]?:"",{fields[k]=it},Modifier.fillMaxWidth(),enabled=!busy,label={Text(label)})
            }
            Button({task{
                val action=if(direct)"publish" else "submit"
                val result=JSONObject(api.request("$path?action=$action","POST",JSONObject(fields.toMap()).put("source",source.getString("id")).put("url",fields["url"]?:"")))
                fields.clear();raw="";file="";reload()
                message=if(result.optString("status")=="published") "Notice published." else "Sent for review."
            }},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text(if(direct)"Publish notice" else "Send for review")}
        }
        HorizontalDivider()
        TextButton({task{reload()}},enabled=!busy){Text("Refresh submissions")}
        val items=data.getJSONArray("items")
        repeat(items.length()){i->
            val n=items.getJSONObject(i)
            val state=when(n.getString("status")){
                "pending"->"Awaiting notice review"
                "returned"->"Changes requested"
                "rejected"->"Declined"
                "published"->"Published"
                else->n.getString("status")
            }
            Text(n.getString("office")+" · "+state)
            Text(n.getString("title"),style=MaterialTheme.typography.titleMedium)
            Text(n.getString("date")+" · Due "+n.optString("deadline").ifBlank{"unspecified"})
            Text(n.getString("body"))
            if(n.getString("ne")!=n.getString("title")) Text(n.getString("ne"))
            if(n.getString("bodyNe")!=n.getString("body"))Text(n.getString("bodyNe"))
            if(safeWebUrl(n.optString("url")))TextButton({open(n.getString("url"))}){Text("Check original ↗")}
            if(n.optBoolean("own")&&n.optString("status")=="pending"){
                if(mayPostNotice(api.role,n.optString("level"))) Button(enabled=!busy,onClick={task{
                    api.request(path+"/"+n.getString("id")+"/publish","POST")
                    reload();message="Notice published."
                }}){Text("Publish now")}
                else Text("Waiting for editorial review.")
            }
            if(n.optBoolean("own")&&n.optString("status") in listOf("returned","rejected")){
                Text("Editor feedback · "+n.optString("review_note"),color=MaterialTheme.colorScheme.primary)
                if(n.optString("status")=="returned"){
                    var revisedTitle by remember(n.optString("id")){mutableStateOf(n.optString("title"))}
                    var revisedBody by remember(n.optString("id")){mutableStateOf(n.optString("body"))}
                    OutlinedTextField(revisedTitle,{revisedTitle=it},Modifier.fillMaxWidth(),label={Text("Revised headline")})
                    OutlinedTextField(revisedBody,{revisedBody=it},Modifier.fillMaxWidth(),label={Text("Revised text")},minLines=3)
                    Button(enabled=!busy&&revisedTitle.trim().length>=3&&revisedBody.trim().length>=10,onClick={task{
                        api.request(path+"/"+n.getString("id")+"/resubmit","PUT",
                            JSONObject().put("title",revisedTitle.trim()).put("body",revisedBody.trim()))
                        reload();message="Notice sent for review again."
                    }}){Text("Resubmit for review")}
                }
            }
            HorizontalDivider()
        }
    }
}
