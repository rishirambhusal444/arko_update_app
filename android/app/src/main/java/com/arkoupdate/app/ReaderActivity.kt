package com.arkoupdate.app

import android.content.Context
import android.location.Location
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.shape.CircleShape
import androidx.core.location.LocationManagerCompat
import androidx.core.content.ContextCompat
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class ArticleText(val title: String, val summary: String, val body: String)
private fun JSONObject.words() = ArticleText(getString("title"), getString("summary"), getString("body"))
private data class ReadItem(
    val id: String, val en: ArticleText, val np: ArticleText?, val district: String, val category: String,
    val day: LocalDate, val photo: String, val alt: String, val sources: List<StoryReference>,
    val credit: String, val photoLink: String, val licence: String, val licenceUrl: String,
    val source: String, val until: Long, val others: List<StoryImage>, val raw: JSONObject
) {
    val importance=raw.optInt("importance",1)
    val timestamp=raw.optLong("published_at",day.atStartOfDay(ZoneId.of("UTC")).toEpochSecond())
    val municipality=raw.optJSONObject("place")?.optString("municipality").orEmpty()
    val ward=raw.optString("ward")
    fun distance(origin:Location?):Float {
        val p=raw.optJSONObject("place")
        if(origin==null || p==null || p.isNull("lat") || p.isNull("lon"))return Float.POSITIVE_INFINITY
        val result=FloatArray(1)
        Location.distanceBetween(origin.latitude,origin.longitude,p.getDouble("lat"),p.getDouble("lon"),result)
        return result[0]/1000f
    }
    fun text(ne: Boolean) = if (ne && np != null) np else en
    fun date(ne: Boolean) = day.format(DateTimeFormatter.ofPattern("d MMM yyyy", if (ne) Locale.forLanguageTag("ne-NP") else Locale.ENGLISH))
    fun matches(q: String): Boolean {
        val terms = q.lowercase().trim().split(Regex("\\s+")).filterNot { it in listOf("the","in","news","समाचार","मा","को") }
        val content = listOf(en.title,en.summary,en.body,np?.title,np?.summary,np?.body,district,category,
            localName(district,true),localName(category,true),if(district=="Kathmandu") "काठमाडौँ काठमाण्डौ" else "").joinToString(" ").lowercase()
        return terms.all { smartMatch(content,it) }
    }
}

private val nepali = mapOf("Arghakhanchi" to "अर्घाखाँची","District" to "जिल्ला","Sandhikharka" to "सन्धिखर्क","Shitaganga" to "शितगंगा","Bhumikasthan" to "भूमिकास्थान","Chhatradev" to "छत्रदेव","Malarani" to "मालारानी","Panini" to "पाणिनी","Ward" to "वडा","Municipality" to "नगरपालिका","Province" to "प्रदेश","Federal" to "संघ",
    "Services" to "सेवा","Community" to "समुदाय","Procurement" to "खरिद","Jobs" to "रोजगारी","Education" to "शिक्षा",
    "Pokhara" to "पोखरा","Kirtipur" to "कीर्तिपुर","Gandaki" to "गण्डकी","Bagmati" to "बागमती","Koshi" to "कोशी","Lumbini" to "लुम्बिनी","Nepal" to "नेपाल","Environment" to "वातावरण","Business" to "अर्थ",
    "Sports" to "खेलकुद","Culture" to "संस्कृति","Travel" to "यात्रा","Science" to "विज्ञान",
    "Kathmandu" to "काठमाडौं","Kaski" to "कास्की","Chitwan" to "चितवन","Solukhumbu" to "सोलुखुम्बु",
    "Bhaktapur" to "भक्तपुर","Rupandehi" to "रुपन्देही","Mustang" to "मुस्ताङ",
    "Sankhuwasabha" to "सङ्खुवासभा","Palpa" to "पाल्पा")
private fun localName(x: String, ne: Boolean) = if (ne) nepali[x] ?: x else x
private fun Context.packagedEdition(): List<ReadItem> {
    fun asset(file: String) = assets.open(file).bufferedReader().use { it.readText() }
    val photos = JSONObject(asset("media/credits.json"))
    val items = JSONArray(asset("stories.json"))
    return List(items.length()) { i ->
        val a = items.getJSONObject(i)
        val id = a.getString("id")
        val p = photos.getJSONObject("$id.jpg")
        val refs = a.getJSONArray("references")
        ReadItem(id, a.words(), a.getJSONObject("ne").words(), a.getString("district"), a.getString("category"),
            LocalDate.parse(a.getString("date")), "file:///android_asset/media/$id.jpg", p.getString("alt"),
            List(refs.length()) { n -> refs.getJSONObject(n).run { StoryReference(getString("url"), getString("title")) } },
            p.getString("author"), p.getString("url"), p.getString("license"), p.getString("licenseUrl"), "", 0, emptyList(), a)
    }
}
private fun parseUpdates(data: String): List<ReadItem> {
    val a = JSONArray(data)
    return (0 until a.length()).mapNotNull { i ->
        val j = a.getJSONObject(i)
        if (j.optString("status") != "published" || j.optBoolean("is_demo")) return@mapNotNull null
        val s = Story.from(j)
        ReadItem(s.id, j.words(), null, s.district, s.category, Instant.ofEpochSecond(s.published).atZone(ZoneId.of("Asia/Kathmandu")).toLocalDate(),
            s.images.firstOrNull()?.url.orEmpty(), s.images.firstOrNull()?.alt.orEmpty(), s.references,
            s.images.firstOrNull()?.caption.orEmpty(), "", "", "", s.source, j.optLong("breaking_until"), s.images.drop(1),j)
    }
}
private val Light = lightColorScheme(primary=Color(0xFFD72039), background=Color.White, surface=Color.White,
    onSurface=Color(0xFF111D30),onBackground=Color(0xFF111D30),onSurfaceVariant=Color(0xFF586577),
    outlineVariant=Color(0xFFE2E6EB),surfaceVariant=Color(0xFFF3F6F9),primaryContainer=Color(0xFFFFEDF0))
private val Night = darkColorScheme(primary=Color(0xFFFF7888),background=Color(0xFF101721),surface=Color(0xFF101721),
    onSurface=Color(0xFFF3F5FA),onBackground=Color(0xFFF3F5FA),onSurfaceVariant=Color(0xFFBAC6D5),
    outlineVariant=Color(0xFF2E3D50),surfaceVariant=Color(0xFF1B2635),primaryContainer=Color(0xFF3A212B))
private val colors @Composable get() = MaterialTheme.colorScheme

private val accents=listOf(0xFFD72039,0xFF1758AE,0xFF08735F,0xFF7641AE).map{Color(it)}
private val bright=listOf(0xFFFF7888,0xFF87BDFF,0xFF69D9BF,0xFFCEA2FF).map{Color(it)}
private val groups=listOf(
 "vote votes voting voter voters election elections electoral ballot मतदान मतदाता निर्वाचन चुनाव",
 "education educational study schools school scholarship scholarships university universities शिक्षा विद्यालय छात्रवृत्ति छात्रबृति विद्यार्थी",
 "job jobs vacancy vacancies hiring recruitment employment रोजगार जागिर भर्ना दरखास्त",
 "tender procurement bid bids बोलपत्र खरिद","sports sport cricket football खेलकुद क्रिकेट",
 "passport passports राहदानी"
).map{it.split(" ")}+listOf(listOf("psc","loksewa","लोकसेवा","लोक सेवा","public service commission"))
private fun smartMatch(text:String,word:String,notice:Boolean=false):Boolean{
    if(word in listOf("government","govt","सरकारी"))return notice||listOf("government","minister","सरकार","मन्त्रालय").any{it in text}
    val aliases=groups.find{word in it}?:return word in text
    return aliases.any{v->if(v.all{it in 'a'..'z'})Regex("\\b$v\\b").containsMatchIn(text) else v in text}
}
private fun interested(tags:String,text:String)=tags.lowercase().split(",","，").map{it.trim()}.any{it.isNotEmpty()&&smartMatch(text.lowercase(),it)}

class ReaderActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val preferences=getSharedPreferences("preferences",MODE_PRIVATE)
        setContent {
            var dark by remember { mutableStateOf(preferences.getBoolean("reader_dark",false)) }
            DisposableEffect(dark) {
                val style = if(dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0,0)
                enableEdgeToEdge(statusBarStyle=style,navigationBarStyle=style)
                onDispose {}
            }
            var accent by remember {mutableIntStateOf(preferences.getInt("accent",0).coerceIn(0,3))}
            val ink=(if(dark)bright else accents)[accent]
            MaterialTheme(colorScheme=(if(dark) Night else Light).copy(primary=ink,onPrimary=if(dark) Color.Black else Color.White,primaryContainer=ink.copy(alpha=.14f))) {
                Surface(Modifier.fillMaxSize()) {
                    Reader(dark,accent,{accent=it;preferences.edit().putInt("accent",it).apply()}) { dark=!dark;preferences.edit().putBoolean("reader_dark",dark).apply() }
                }
            }
        }
    }
}

@Composable
private fun Reader(dark:Boolean,accent:Int,pickAccent:(Int)->Unit, theme: ()->Unit) {
    val context=LocalContext.current
    val prefs=remember { context.getSharedPreferences("preferences", Context.MODE_PRIVATE) }
    var ne by remember { mutableStateOf(prefs.getBoolean("reader_np",false)) }
    fun t(en:String,np:String)=if(ne) np else en
    var district by remember { mutableStateOf(prefs.getString("district","Kathmandu") ?: "Kathmandu") }
    var saved by remember { mutableStateOf(prefs.getStringSet("reader_saved", emptySet())!!.toSet()) }
    var liked by remember { mutableStateOf(prefs.getStringSet("liked_stories", emptySet())!!.toSet()) }
    var page by rememberSaveable { mutableStateOf("home") }
    var tab by rememberSaveable { mutableStateOf(0) }
    var selected by rememberSaveable { mutableStateOf("") }
    var dlg by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var favourites by rememberSaveable { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()/1000) }
    var updates by remember { mutableStateOf(emptyList<ReadItem>()) }
    val bundled=remember { context.packagedEdition() }
    val all=remember(updates) { (updates+bundled).distinctBy{it.id} }
    val item=all.find { it.id==selected }
    var municipality by remember { mutableStateOf(prefs.getString("municipality",defaultTown(district)).orEmpty()) }
    val areas=remember { JSONObject(context.assets.open("areas.json").bufferedReader().use{it.readText()}) }
    val province=areas.getJSONObject("provinces").optString(district)
    var km by remember {mutableIntStateOf(prefs.getInt("local_km",5))}
    var nearby by remember {mutableStateOf(prefs.getBoolean("distance_mode",false))}
    var interests by remember {mutableStateOf(prefs.getString("interests","").orEmpty())}
    fun setNearby(v:Boolean){nearby=v;prefs.edit().putBoolean("distance_mode",v).apply()}
    fun setKm(value:Int){km=value;prefs.edit().putInt("local_km",value).apply()}
    var ward by remember { mutableStateOf(prefs.getString("ward","").orEmpty()) }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var category by rememberSaveable { mutableStateOf("") }
    var notices by remember { mutableStateOf(emptyList<JSONObject>()) }
    var offices by remember { mutableStateOf(emptyList<OfficeEntry>()) }
    LaunchedEffect(refresh) {
        if(offices.isEmpty())offices=withContext(Dispatchers.IO) {
            context.assets.open("office-links.json").bufferedReader().use { officeEntries(it.readText()) }
        }
        launch {
            try {
                val data=JSONArray(NewsApi().request("/notices.json"))
                notices=List(data.length()){data.getJSONObject(it)}
            } catch(e:CancellationException){throw e}
            catch(_:Exception){ /* Keep only previously published records. */ }
        }
        try {
            offices=withContext(Dispatchers.IO){officeEntries(NewsApi().request("/office-links.json"))}
        } catch(e:CancellationException){throw e}
        catch(_:Exception){ /* The bundled directory works offline. */ }
    }
    val top=all.sortedWith(compareByDescending<ReadItem>{it.until>now}.thenByDescending {it.importance}.thenByDescending{it.timestamp})
    val feed=when(sort) {
        1 -> all.sortedByDescending{it.timestamp}
        2 -> top.sortedByDescending { s -> (if(interested(interests,s.category+" "+s.text(false).title+" "+s.text(true).title))3 else 0) + (if(s.district==district)2 else 0) + (if(all.any{it.id in liked && it.category==s.category})3 else 0) }
        else -> top
    }.filter {category.isBlank()||category==it.category}
    val pager=rememberPagerState { feed.size }
    val scope=rememberCoroutineScope()
    LaunchedEffect(sort,category){ if(feed.isNotEmpty())pager.scrollToPage(0) }
    val msg: (String)->Unit = { Toast.makeText(context,it,Toast.LENGTH_SHORT).show() }
    LaunchedEffect(Unit) { while(isActive){delay(30_000);now=System.currentTimeMillis()/1000} }
    LaunchedEffect(refresh) {
        busy=true
        try {
            if(refresh==0) updates=withContext(Dispatchers.IO) {
                runCatching { parseUpdates(context.openFileInput("reader-cache.json").bufferedReader().use {it.readText()}) }.getOrDefault(emptyList())
            }
            val raw=NewsApi().request("/reader-feed.json")
            updates=parseUpdates(raw)
            withContext(Dispatchers.IO) {
                context.openFileOutput("reader-cache.json",Context.MODE_PRIVATE).bufferedWriter().use {it.write(raw)}
            }
            now=System.currentTimeMillis()/1000
            if(refresh>0) msg(t("Edition refreshed","समाचार अद्यावधिक भयो"))
        } catch(e: CancellationException) {throw e}
        catch(_:Exception) { if(refresh>0) msg(t("Offline · Showing this device’s edition","अफलाइन · सुरक्षित समाचार देखाइएको छ")) }
        finally {busy=false}
    }
    fun switchTab(i: Int){
        tab=i;page="home";selected=""
        if(feed.isNotEmpty())scope.launch { pager.scrollToPage(0) }
    }
    val pending=remember { mutableStateOf<StoryPoster?>(null) }
    val saving=remember {mutableSetOf<String>()}
    val saveLock=remember {kotlinx.coroutines.sync.Mutex()}
    fun writePoster(poster:StoryPoster,uri:android.net.Uri?=null) {
        if(!saving.add(poster.id)) return
        scope.launch {
            try {
                val photo=saveLock.withLock { poster.save(context.applicationContext,uri) }
                msg(if(photo)t("Bookmarked · Image saved","समाचार र तस्बिर सुरक्षित भयो") else t("Saved without photo","फोटो बिना सुरक्षित भयो"))
            } catch(e:CancellationException){throw e}
            catch(_:Exception){msg(t("Bookmarked. Tap Save to retry the image.","समाचार सुरक्षित भयो। तस्बिरका लागि फेरि थिच्नुहोस्।"))}
            finally{saving.remove(poster.id)}
        }
    }
    val createPng=rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/png")
    ){ uri ->
        val poster=pending.value
        pending.value=null
        if(uri!=null && poster!=null)writePoster(poster,uri)
    }
    fun share(s:ReadItem){
        val link=if(BuildConfig.DEBUG)"http://localhost:8031/#story/"+android.net.Uri.encode(s.id)
                 else s.sources.firstOrNull()?.url ?: return msg(t("No public link","सार्वजनिक लिङ्क छैन"))
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,link),null))
    }
    fun openAccount(url:String) {
        try { context.startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url))) }
        catch(_:android.content.ActivityNotFoundException){ msg(t("No browser available","ब्राउजर उपलब्ध छैन")) }
    }
    fun toggle(s:ReadItem,like:Boolean) {
        val group=if(like) liked else saved
        val next=if(s.id in group) group-s.id else group+s.id
        if(like)liked=next else saved=next
        prefs.edit().putStringSet(if(like)"liked_stories" else "reader_saved",next).apply()
    }
    BackHandler(item!=null || page!="home" || tab!=0) {
        when {item!=null->selected="";page!="home"->page="home";else->switchTab(0)}
    }
    val open:(ReadItem)->Unit={ selected=it.id }
    val actions: @Composable (ReadItem)->Unit = { s ->
        ActionButtons(s.id in saved,s.id in liked,ne,{
            if(s.id !in saved)toggle(s,false)
            if(s.id !in saving){
                val poster=StoryPoster(s.id,s.text(ne).title,s.text(ne).summary,localName(s.district,ne),s.date(ne),s.photo,s.credit)
                if(android.os.Build.VERSION.SDK_INT>=29)writePoster(poster)
                else {pending.value=poster;createPng.launch("Arko-"+s.id+".png")}
            }else msg(t("Bookmarked · Image save in progress","तस्बिर सुरक्षित हुँदैछ"))
        },{toggle(s,true)},{share(s)})
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding(),horizontalAlignment=Alignment.CenterHorizontally) {
        if(item!=null) {
            key(item.id) { FullStory(item,ne,{selected=""}, {actions(item)}) }
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal=15.dp).heightIn(min=58.dp),verticalAlignment=Alignment.CenterVertically){
                Row(Modifier.weight(1f).clickable{switchTab(0)},verticalAlignment=Alignment.CenterVertically){
                    Icon(painterResource(R.drawable.au_mark),null,tint=colors.primary,modifier=Modifier.size(31.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Arko",fontWeight=FontWeight.ExtraBold,fontSize=23.sp,letterSpacing=(-1).sp,maxLines=1)
                    Text("Update",fontWeight=FontWeight.ExtraBold,fontSize=23.sp,color=colors.primary,letterSpacing=(-1).sp,maxLines=1)
                }
                MiniIcon(R.drawable.au_search,t("Search","खोज"),{page="search"})

                TextButton(onClick={ne=!ne;prefs.edit().putBoolean("reader_np",ne).apply()}) {
                    Text(t("नेपाली","English"),fontWeight=FontWeight.Bold,color=colors.onSurface,fontSize=15.sp)
                }
            }
            HorizontalDivider()
            if(page=="home"){
                Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically) {
                    listOf(t("News","समाचार"),t("Local","स्थानीय"),t("Notice Board","सूचना पाटी")).forEachIndexed { n,label ->
                        Box(Modifier.weight(1f).clickable { switchTab(n) }.padding(horizontal=3.dp),
                            contentAlignment=Alignment.Center){
                            Text(label,Modifier.padding(vertical=13.dp),color=if(tab==n)colors.primary else colors.onSurfaceVariant,fontSize=15.sp,fontWeight=FontWeight.Bold,maxLines=1)
                            if(tab==n) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth(.65f).height(3.dp).background(colors.primary))
                        }
                    }
                }
                HorizontalDivider()
                if(tab==0)Headlines(top.filter{it.raw.optString("scope","national")=="national" && (category.isEmpty()||it.category==category)}.map{it.headline(ne,open)},now,ne)
                if(tab==0) Row(Modifier.fillMaxWidth().padding(horizontal=15.dp),verticalAlignment=Alignment.CenterVertically){
                    val sections=listOf("")+all.map {it.category}.distinct()
                    val sorts=listOf(t("Top stories","प्रमुख समाचार"),t("Latest","नयाँ"),t("For you","तपाईंका लागि"))
                    Picker(sections.map {localName(it,ne).ifBlank{t("All news","सबै समाचार")}},sections.indexOf(category),Modifier.weight(1f),true){category=sections[it]}
                    Picker(sorts,sort,Modifier.widthIn(max=165.dp)){sort=it}
                }
            }
            Box(Modifier.weight(1f).widthIn(max=750.dp).fillMaxWidth()) {
                when {
                    page=="profile" -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
                        Text(t("Profile","प्रोफाइल"),fontSize=27.sp,fontWeight=FontWeight.Bold)
                        if(BuildConfig.DEBUG) {
                            Button({openAccount("http://localhost:8031/#login")}){Text(t("Sign in · Web portal","लगइन · वेब पोर्टल"))}
                            OutlinedButton({openAccount("http://127.0.0.1:8035/#login")}){Text(t("Test accounts & OTP","परीक्षण खाता र कोड"))}
                            Text(t("Opens in your browser. Connect the laptop by USB for local testing.","स्थानीय परीक्षणका लागि ल्यापटपमा USB जोड्नुहोस्।"),color=colors.onSurfaceVariant)
                        }
                        Button({dlg=true}){Text(t("Settings","सेटिङहरू"))}
                        Text(t("Color theme","रङ थिम"),fontWeight=FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            listOf(t("Red","रातो"),t("Blue","नीलो"),t("Teal","हरियो"),t("Purple","बैजनी")).forEachIndexed{i,name->
                                Box(Modifier.weight(1f).heightIn(min=48.dp).background(accents[i],RoundedCornerShape(12.dp)).clickable{pickAccent(i)},contentAlignment=Alignment.Center){
                                    Text((if(i==accent)"✓ " else "")+name,color=Color.White,fontSize=13.sp)
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Text(t("Dark mode","अँध्यारो मोड"),Modifier.weight(1f)); Switch(dark,{theme()})
                        }

                        OutlinedButton(onClick={refresh++},enabled=!busy){Text(if(busy)t("Updating…","लोड हुँदै")else t("Refresh edition","ताजा समाचार"))}
                        HorizontalDivider()
                        Text(t("Staff access","कर्मचारी प्रवेश"),fontWeight=FontWeight.Bold,fontSize=19.sp)
                        Text(t("Use your verified account or apply as a reporter.","प्रमाणित खाताबाट लगइन गर्नुहोस् वा संवाददाताका लागि आवेदन दिनुहोस्।"),color=colors.onSurfaceVariant)
                        Button(onClick={context.startActivity(Intent(context,StaffActivity::class.java))}){Text(t("Newsroom & admin","समाचार कक्ष र प्रशासन"))}
                    }
                    page!="home" -> Library(offices,notices,interests,district,page,all,ne,query,{query=it},saved,liked,favourites,{favourites=it},open,{switchTab(0)},{toggle(it,false)})
                    tab==1 -> LocalStories(top,ne,district,municipality,ward,province,now,km,::setKm,nearby,::setNearby,{dlg=true},open)
                    tab==2 -> Board(offices,notices,ne,district,municipality,ward,province,now,interests)
                    feed.isEmpty() -> TextButton(onClick={category=""}){Text(t("Show all news","सबै समाचार"))}
                    else -> VerticalPager(pager,key={feed[it].id},modifier=Modifier.fillMaxSize()) { index ->
                        val s=feed[index]
                        Box(Modifier.fillMaxSize().pointerInput(s.id) {
                            var dx=0f
                            detectHorizontalDragGestures(onDragStart={dx=0f},onDragEnd={
                                if(dx>72.dp.toPx()) open(s)
                                if(dx < -72.dp.toPx()) page="search"
                            }){ change,amount->change.consume();dx+=amount }
                        }) { Cover(s,ne,{open(s)},{actions(s)}) }
                    }
                }
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().padding(vertical=5.dp)) {
                @Composable fun RowScope.nav(icon:Int,name:String,active:Boolean,action:()->Unit){
                    val color=if(active)colors.primary else colors.onSurfaceVariant
                    Column(Modifier.weight(1f).clickable(onClick=action).padding(vertical=5.dp),horizontalAlignment=Alignment.CenterHorizontally){
                        Icon(painterResource(icon),null,tint=color,modifier=Modifier.size(23.dp))
                        Text(name,fontSize=12.sp,fontWeight=FontWeight.Bold,color=color,maxLines=1)
                    }
                }
                nav(R.drawable.au_home,t("Home","गृह"),page=="home"){if(page=="home")switchTab(0) else page="home"}
                nav(R.drawable.au_search,t("Search","खोज"),page=="search"){page="search"}
                nav(R.drawable.au_save,t("Saved","सङ्ग्रह"),page=="saved"){page="saved"}
                nav(R.drawable.au_profile,t("Profile","प्रोफाइल"),page=="profile"){page="profile"}
            }
        }
    }
    if(dlg) TownDialog(all,ne,district,municipality,ward,areas,km,nearby,interests,{dlg=false}) {d,m,w,k,byDistance,tags->
        setKm(k);setNearby(byDistance);interests=tags;prefs.edit().putString("interests",tags).apply()
        district=d;municipality=m;ward=w
        prefs.edit().putString("district",d).putString("municipality",m).putString("ward",w).apply()
        dlg=false
        if(byDistance||tab!=2||page!="home")switchTab(1)
    }
}

@Composable
private fun MiniIcon(id:Int,label:String,action:()->Unit,active:Boolean=false){
    IconButton(onClick=action) {
        Icon(painterResource(id),label,Modifier.size(22.dp),tint=if(active)colors.primary else colors.onSurface)
    }
}

@Composable
private fun ActionButtons(saved:Boolean,liked:Boolean,ne:Boolean,save:()->Unit,like:()->Unit,share:()->Unit){
    MiniIcon(if(liked)R.drawable.au_liked else R.drawable.ic_like,if(ne)"मन पर्‍यो" else if(liked)"Unlike" else "Like",like,liked)
    MiniIcon(if(saved)R.drawable.au_saved else R.drawable.au_save,if(ne)"समाचार र तस्बिर सुरक्षित गर्नुहोस्" else if(saved)"Save image again" else "Bookmark and download image",save,saved)
    MiniIcon(R.drawable.au_share2,if(ne)"साझा गर्नुहोस्" else "Share",share)
}
@Composable
private fun Picture(s:ReadItem,modifier:Modifier){
    AsyncImage(model=s.photo.ifBlank { null },contentDescription=s.alt.ifBlank { null },
        error=painterResource(R.drawable.au_mark),fallback=painterResource(R.drawable.au_mark),
        contentScale=if(s.photo.isBlank())ContentScale.Inside else ContentScale.Crop,
        modifier=modifier.clip(RoundedCornerShape(16.dp)).background(colors.surfaceVariant))
}
@Composable
private fun Meta(s:ReadItem,ne:Boolean){
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)){
        Icon(painterResource(R.drawable.au_pin),null,Modifier.size(16.dp),colors.onSurfaceVariant)
        Text(localName(s.district,ne)+"   ·   "+s.date(ne),fontSize=13.sp,color=colors.onSurfaceVariant,fontWeight=FontWeight.Medium)
    }
}
@Composable
private fun Cover(s: ReadItem, ne:Boolean, read:()->Unit, actions:@Composable ()->Unit) {
    val item=s.text(ne)
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal=18.dp)){
        val short=maxHeight<515.dp
        val photoHeight=(maxHeight * if(short).35f else .43f).coerceIn(110.dp,390.dp)
        Column(Modifier.fillMaxSize().padding(vertical=14.dp)){
            Column(Modifier.weight(1f).fillMaxWidth().clickable(onClick=read)){
                Box(Modifier.fillMaxWidth().height(photoHeight)){
                    Picture(s,Modifier.fillMaxSize())
                    Text(localName(s.category,ne).uppercase(),Modifier.padding(13.dp)
                        .background(Color(0xFFCF2039),RoundedCornerShape(5.dp)).padding(horizontal=10.dp,vertical=5.dp),
                        color=Color.White,fontWeight=FontWeight.Bold,fontSize=12.sp,letterSpacing=0.6.sp,maxLines=1)
                }
                Spacer(Modifier.height(if(short)10.dp else 17.dp))
                Meta(s,ne)
                Spacer(Modifier.height(8.dp))
                Text(item.title,fontSize=if(short)22.sp else 29.sp,lineHeight=if(short)28.sp else if(ne)39.sp else 35.sp,
                    fontWeight=FontWeight.Bold,fontFamily=FontFamily.Serif,maxLines=3,overflow=TextOverflow.Ellipsis)
                Spacer(Modifier.height(9.dp))
                Text(item.summary,fontSize=17.sp,lineHeight=26.sp,color=colors.onSurfaceVariant,overflow=TextOverflow.Ellipsis)
            }
            Row(Modifier.fillMaxWidth().padding(top=8.dp),verticalAlignment=Alignment.CenterVertically){
                Button(onClick=read,shape=RoundedCornerShape(13.dp),contentPadding=PaddingValues(horizontal=15.dp,vertical=12.dp)){
                    Text(if(ne)"पूरा पढ्नुहोस्" else "Read story",fontSize=15.sp,fontWeight=FontWeight.Bold,maxLines=1)
                    Spacer(Modifier.width(8.dp))
                    Icon(painterResource(R.drawable.au_next),null,Modifier.size(18.dp))
                }
                Spacer(Modifier.weight(1f))
                actions()
            }
        }
    }
}

@Composable
private fun Library(offices:List<OfficeEntry>,notices:List<JSONObject>,interests:String,district:String,page:String,all:List<ReadItem>,ne:Boolean,query:String,type:(String)->Unit,saved:Set<String>,
                    liked:Set<String>,favourites:Boolean,choose:(Boolean)->Unit,open:(ReadItem)->Unit,home:()->Unit,toggle:(ReadItem)->Unit) {
    fun t(en:String,np:String)=if(ne)np else en
    val search=page=="search"
    val terms=query.lowercase().split(Regex("\\s+"))
    val places=all.map {it.district}.filter { d ->
        d.lowercase() in terms || localName(d,true) in terms || (d=="Kathmandu" && terms.any{ it=="काठमाडौँ" || it=="काठमाण्डौ" })
    }
    val results=all.filter{if(search)(places.isEmpty() || it.district in places) && it.matches(query) else it.id in (if(favourites)liked else saved)}
    val links=officeMatches(offices,if(search)query else "",district)
    val matches=if(search&&query.isNotBlank()) filteredNotices(notices,query,district,"","","",interests) else emptyList()
    val uri=LocalUriHandler.current
    val context=LocalContext.current
    Column(Modifier.fillMaxSize().padding(horizontal=19.dp)){
        Text(if(search)t("Search news","समाचार खोज्नुहोस्") else t("Your library","तपाईंको सङ्ग्रह"),Modifier.padding(top=19.dp,bottom=13.dp),
            fontWeight=FontWeight.Bold,fontSize=26.sp)
        if(search){
            OutlinedTextField(query,type,Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp),singleLine=true,
                placeholder={Text(t("Search topics or districts","विषय वा जिल्ला खोज्नुहोस्"))},
                leadingIcon={Icon(painterResource(R.drawable.au_search),null,Modifier.size(22.dp))},
                trailingIcon={if(query.isNotEmpty())MiniIcon(R.drawable.au_close,t("Clear","मेटाउनुहोस्"),{type("")})})
            Text(if(query.isBlank())t("Explore stories","समाचारहरू") else t("Results","नतिजा")+"  ·  "+(results.size+matches.size),
                Modifier.padding(top=16.dp,bottom=4.dp),color=colors.onSurfaceVariant,fontWeight=FontWeight.SemiBold)
        } else {
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                FilterChip(!favourites,{choose(false)},{Text(t("Saved","सुरक्षित")+"  "+all.count{it.id in saved})})
                FilterChip(favourites,{choose(true)},{Text(t("Liked","मन परेका")+"  "+all.count{it.id in liked})})
            }
        }
        if(results.isEmpty()&&matches.isEmpty()&&links.isEmpty()){
            Column(Modifier.fillMaxWidth().padding(top=60.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)){
                Icon(painterResource(if(search)R.drawable.au_search else R.drawable.au_save),null,Modifier.size(38.dp),colors.primary)
                Text(if(search)t("No matching stories","समाचार भेटिएन") else t("Your list is empty","सूची खाली छ"),fontSize=19.sp,fontWeight=FontWeight.Bold)
                Text(if(search)t("Try a shorter phrase or a district name.","छोटो शब्द वा जिल्ला खोज्नुहोस्।") else
                    t("Save or like a story to keep it here.","समाचार सुरक्षित वा मन पराएपछि यहाँ देखिन्छ।"),color=colors.onSurfaceVariant)
                TextButton(onClick=home){Text(t("Browse all news","सबै समाचार"))}
            }
        } else key(query,favourites) {
            LazyColumn {
            items(matches){n->
                Column(Modifier.fillMaxWidth().clickable{
                    runCatching{uri.openUri(noticeDestination(n))}.onFailure{Toast.makeText(context,"Link unavailable",Toast.LENGTH_SHORT).show()}
                }.padding(vertical=12.dp)){
                    Text(n.optString("office")+" ↗",color=colors.primary)
                    Text(n.getString(if(ne)"ne" else "title"),fontWeight=FontWeight.Bold)
                }
                HorizontalDivider()
            }
                officeRows(links,ne)
                items(results,key={it.id}){s->
                    Row(Modifier.fillMaxWidth().clickable {open(s)}.padding(vertical=16.dp),verticalAlignment=Alignment.CenterVertically){
                        Picture(s,Modifier.width(99.dp).height(90.dp))
                        Spacer(Modifier.width(13.dp))
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                            Text(localName(s.category,ne).uppercase(),color=colors.primary,fontWeight=FontWeight.Bold,fontSize=12.sp)
                            Text(s.text(ne).title,maxLines=3,overflow=TextOverflow.Ellipsis,fontSize=16.sp,lineHeight=21.sp,fontWeight=FontWeight.Bold)
                            Text(localName(s.district,ne)+" · "+s.date(ne),fontSize=12.sp,color=colors.onSurfaceVariant)
                        }
                        if(!search&&!favourites) MiniIcon(R.drawable.au_saved,t("Remove bookmark","हटाउनुहोस्"),{toggle(s)},true)
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.FullStory(s:ReadItem,ne:Boolean,back:()->Unit,actions:@Composable ()->Unit) {
    val context=LocalContext.current
    val prefs=remember {context.getSharedPreferences("preferences",Context.MODE_PRIVATE)}
    var size by remember {mutableIntStateOf(prefs.getInt("reader_size",0))}
    val entry=s.text(ne)
    val uri=LocalUriHandler.current
    val scroll=rememberScrollState()
    fun t(en:String,np:String)=if(ne)np else en
    @Composable fun Source(link:String,title:String){
        if(safeWebUrl(link)) Text(title,Modifier.fillMaxWidth().clickable{
            runCatching {uri.openUri(link)}.onFailure{Toast.makeText(context,t("Link unavailable","लिङ्क उपलब्ध छैन"),Toast.LENGTH_SHORT).show()}
        }.padding(vertical=10.dp),color=colors.primary,fontWeight=FontWeight.Bold)
    }
    Row(Modifier.fillMaxWidth().padding(horizontal=10.dp).heightIn(min=55.dp),verticalAlignment=Alignment.CenterVertically){
        MiniIcon(R.drawable.au_back,t("Back","फर्कनुहोस्"),back)
        Spacer(Modifier.weight(1f))
        TextButton(onClick={size=(size+1)%3;prefs.edit().putInt("reader_size",size).apply()}){Text("Aa",fontSize=19.sp,fontWeight=FontWeight.Bold,color=colors.onSurface)}
        actions()
    }
    LinearProgressIndicator(progress={if(scroll.maxValue>0)scroll.value.toFloat()/scroll.maxValue else 0f},modifier=Modifier.fillMaxWidth().height(2.dp))
    Column(Modifier.widthIn(max=720.dp).fillMaxWidth().weight(1f).verticalScroll(scroll).padding(start=20.dp,end=20.dp,top=20.dp,bottom=44.dp)){
        Text(localName(s.category,ne).uppercase(),color=colors.primary,fontWeight=FontWeight.Bold,letterSpacing=.7.sp,fontSize=14.sp)
        Spacer(Modifier.height(8.dp))
        Text(entry.title,fontSize=31.sp,lineHeight=if(ne)43.sp else 38.sp,fontWeight=FontWeight.Bold,fontFamily=FontFamily.Serif)
        Spacer(Modifier.height(14.dp))
        Meta(s,ne)
        Spacer(Modifier.height(18.dp))
        Picture(s,Modifier.fillMaxWidth().aspectRatio(1.55f))
        if(s.credit.isNotEmpty()) Text(if(s.photoLink.isEmpty())s.credit else t("Illustrative photo · ","साङ्केतिक तस्बिर · ")+s.credit,Modifier.padding(top=8.dp),fontSize=12.sp,color=colors.onSurfaceVariant)
        Spacer(Modifier.height(19.dp))
        Text(entry.summary,fontSize=(18+size*2).sp,lineHeight=(27+size*3).sp,fontWeight=FontWeight.SemiBold)
        Spacer(Modifier.height(16.dp))
        Text(entry.body,fontSize=(18+size*2).sp,lineHeight=(30+size*3).sp,fontFamily=FontFamily.Serif)
        s.others.forEach {photo->
            Spacer(Modifier.height(15.dp))
            AsyncImage(photo.url,photo.alt,modifier=Modifier.fillMaxWidth())
            Text(photo.caption,fontSize=13.sp,color=colors.onSurfaceVariant)
        }
        HorizontalDivider(Modifier.padding(vertical=20.dp))
        Text(t("Sources","स्रोत"),fontSize=20.sp,fontWeight=FontWeight.Bold)
        if(s.source.isNotEmpty()) Text(s.source)
        s.sources.forEach{Source(it.url,it.title)}
        Source(s.photoLink,t("Photo by ","तस्बिर · ")+s.credit)
        Source(s.licenceUrl,s.licence)
        Button(onClick=back,modifier=Modifier.padding(top=23.dp).fillMaxWidth()) {Text(t("Back to news","समाचारमा फर्कनुहोस्"))}
    }
}

private fun defaultTown(d:String)=when(d) {"Kaski"->"Pokhara";"Kathmandu"->"Kathmandu";else->""}
private val distances=listOf(1,2,5,10,25)

@Composable
internal fun Picker(values:List<String>,index:Int,modifier:Modifier=Modifier,big:Boolean=false,choose:(Int)->Unit) {
    var shown by remember {mutableStateOf(false)}
    Box(modifier) {
        Row(Modifier.clickable{shown=true}.heightIn(min=42.dp).padding(horizontal=5.dp),verticalAlignment=Alignment.CenterVertically){
            Text(values.getOrNull(index)?:values.first(),Modifier.weight(1f,false),maxLines=1,overflow=TextOverflow.Ellipsis,
                fontWeight=if(big)FontWeight.Bold else FontWeight.SemiBold,color=if(big)colors.onSurface else colors.onSurfaceVariant,
                fontSize=if(big)18.sp else 14.sp)
            Text(" ▾",color=colors.onSurfaceVariant)
        }
        DropdownMenu(shown,{shown=false}) {
            values.forEachIndexed {i,x-> DropdownMenuItem(text={Text(x,color=if(i==index)colors.primary else colors.onSurface)},
                onClick={shown=false;choose(i)})}
        }
    }
}

private class StripItem(val title:String,val photo:String,val until:Long,val go:()->Unit)
private fun ReadItem.headline(ne:Boolean,open:(ReadItem)->Unit)=StripItem(text(ne).title,photo,until){open(this)}

@Composable
private fun Headlines(top:List<StripItem>,now:Long,ne:Boolean) {
    val hot=top.filter{it.until>now}
    val list=hot.ifEmpty{top.drop(1)+top.take(1)}
    if(list.isEmpty())return
    val pager=rememberPagerState{list.size}
    var paused by rememberSaveable {mutableStateOf(false)}
    LaunchedEffect(paused,pager.currentPage,list.size){
        if(!paused && list.size>1) {
            delay(5500)
            if(pager.currentPage==list.lastIndex)pager.scrollToPage(0) else pager.animateScrollToPage(pager.currentPage+1)
        }
    }
    Row(Modifier.widthIn(max=750.dp).fillMaxWidth().padding(start=13.dp,end=13.dp,top=10.dp,bottom=3.dp)
        .background(colors.primaryContainer,RoundedCornerShape(11.dp)).padding(start=7.dp,end=4.dp,top=6.dp,bottom=6.dp),
        verticalAlignment=Alignment.CenterVertically){
        val alert=hot.isNotEmpty()
        Text(if(alert)if(ne)"ब्रेकिङ" else "BREAKING" else if(ne)"शीर्ष खबर" else "HEADLINES",
            Modifier.background(if(alert)Color(0xFFCC1D36) else Color.Transparent,RoundedCornerShape(4.dp)).padding(horizontal=4.dp,vertical=4.dp),
            fontWeight=FontWeight.ExtraBold,fontSize=10.sp,color=if(alert)Color.White else colors.primary)
        HorizontalPager(pager,Modifier.weight(1f).height(50.dp),pageSpacing=8.dp){i->
            val s=list[i]
            Row(Modifier.fillMaxSize().clickable{s.go()},verticalAlignment=Alignment.CenterVertically){
                if(s.photo.isBlank()) Icon(painterResource(R.drawable.au_office),null,Modifier.size(30.dp),colors.primary)
                else AsyncImage(s.photo.ifBlank{null},null,fallback=painterResource(R.drawable.au_mark),error=painterResource(R.drawable.au_mark),
                    contentScale=ContentScale.Crop,modifier=Modifier.fillMaxWidth(.30f).fillMaxHeight().clip(RoundedCornerShape(6.dp)))
                Text(s.title,Modifier.padding(start=8.dp),fontSize=13.sp,lineHeight=16.sp,
                    fontWeight=FontWeight.Bold,maxLines=3,overflow=TextOverflow.Ellipsis)
            }
        }
        Column(Modifier.width(40.dp).height(49.dp).clickable{paused=!paused},horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
            Icon(painterResource(if(paused)R.drawable.au_play else R.drawable.au_pause),if(paused)"Play" else "Pause",Modifier.size(18.dp),colors.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){repeat(minOf(3,list.size)){i->
                Box(Modifier.size(6.dp).background(if(i==pager.currentPage%3)colors.primary else colors.onSurfaceVariant.copy(.32f),CircleShape))
            }}
        }
    }
}
@Composable
private fun TownButton(d:String,m:String,w:String,ne:Boolean,province:String,change:()->Unit){
    val names=listOf(if(w.isBlank())"" else (if(ne)"वडा " else "Ward ")+w,localName(m.ifBlank{d},ne),localName(province,ne))
    Row(Modifier.fillMaxWidth().clickable(onClick=change).heightIn(min=44.dp),verticalAlignment=Alignment.CenterVertically){
        Icon(painterResource(R.drawable.au_pin),null,Modifier.size(19.dp),colors.primary)
        Text(names.filter{it.isNotBlank()}.joinToString(" · ")+"  ▾",Modifier.padding(start=7.dp),fontWeight=FontWeight.Bold)
    }
}
@Composable
private fun TownDialog(all:List<ReadItem>,ne:Boolean,district:String,municipality:String,ward:String,areas:JSONObject,km:Int,nearby:Boolean,interests:String,close:()->Unit,save:(String,String,String,Int,Boolean,String)->Unit) {
    fun t(a:String,b:String)=if(ne)b else a
    var d by remember {mutableStateOf(district)}
    var m by remember {mutableStateOf(municipality)}
    var w by remember {mutableStateOf(ward)}
    var chosen by remember {mutableIntStateOf(km)}
    val ds=(areas.getJSONObject("provinces").keys().asSequence().toList()+all.map{it.district}).distinct().sorted()
    val known=areas.getJSONObject("towns").optJSONArray(d)?:JSONArray()
    val ms=(listOf("",defaultTown(d))+List(known.length()){known.getString(it)}+all.filter{it.district==d}.map{it.municipality}).distinct()
    var byDistance by rememberSaveable {mutableStateOf(nearby)}
    var tags by rememberSaveable {mutableStateOf(interests)}
    AlertDialog(onDismissRequest=close,title={Text(t("Settings","सेटिङहरू"))},text={
        Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(tags,{tags=it},Modifier.fillMaxWidth(),label={Text(t("Interests, comma separated","रुचि, अल्पविरामले छुट्याउनुहोस्"))},placeholder={Text("education, vote, cricket")})
            Text(t("Local news","स्थानीय समाचार"),Modifier.padding(top=12.dp))
            SwitchRow(listOf(t("Near me","मेरो नजिक"),t("My hometown","मेरो घर")),if(byDistance)0 else 1){byDistance=it==0}
            Text(t("Near me radius","नजिकको दूरी"))
            Picker(distances.map{"$it km"},distances.indexOf(chosen),Modifier.fillMaxWidth(),true){chosen=distances[it]}
            Text(t("District for local news and notices","समाचार र सूचनाका लागि जिल्ला"))
            var search by remember{mutableStateOf("")}
            OutlinedTextField(search,{search=it},Modifier.fillMaxWidth(),singleLine=true,placeholder={Text(t("Find district","जिल्ला खोज्नुहोस्"))})
            if(search.isNotBlank()){
                val matches=ds.filter{it.contains(search.trim().replace("Ragakhachi","Arghakhanchi",true),true)||localName(it,true).contains(search.trim())}
                if(matches.isEmpty())Text(t("No matching district","जिल्ला भेटिएन"))
                matches.take(6).forEach{x->TextButton(onClick={d=x;m="";w="";search=""}){Text(localName(x,ne))}}
            }
            Picker(ds.map{localName(it,ne)},ds.indexOf(d),Modifier.fillMaxWidth(),true){d=ds[it];m=defaultTown(d);w="";search=""}
            Text(t("Municipality","नगरपालिका"))
            Picker(ms.map{localName(it,ne).ifBlank{t("Whole district","पूरै जिल्ला")}},ms.indexOf(m),Modifier.fillMaxWidth(),true){m=ms[it];w=""}
            OutlinedTextField(w,{if(it.isEmpty() || it.length<=2 && (it.toIntOrNull()?:0)>0)w=it},label={Text(t("Ward (optional)","वडा (ऐच्छिक)"))},singleLine=true)
        }
    },confirmButton={TextButton(onClick={save(d,m,w.toIntOrNull()?.toString().orEmpty(),chosen,byDistance,tags.trim())}){Text(t("Save","सुरक्षित गर्नुहोस्"))}},
        dismissButton={TextButton(onClick=close){Text(t("Cancel","रद्द"))}})
}
@Composable
private fun SwitchRow(values:List<String>,index:Int,small:Boolean=false,pick:(Int)->Unit){
    Row(Modifier.fillMaxWidth().padding(vertical=5.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        values.forEachIndexed{i,value->
            val shape=RoundedCornerShape(if(small)24.dp else 10.dp)
            Box(Modifier.weight(1f).heightIn(min=if(small)34.dp else 41.dp).clip(shape)
                .background(if(i==index)colors.primary else colors.surface).border(1.dp,if(i==index)Color.Transparent else colors.outlineVariant,shape)
                .clickable{pick(i)},contentAlignment=Alignment.Center){
                Text(value,fontWeight=FontWeight.Bold,fontSize=if(small)13.sp else 15.sp,color=if(i==index)colors.onPrimary else colors.onSurfaceVariant)
            }
        }
    }
}
@Composable
private fun LocalStories(all:List<ReadItem>,ne:Boolean,d:String,m:String,w:String,province:String,now:Long,km:Int,setKm:(Int)->Unit,near:Boolean,setNear:(Boolean)->Unit,change:()->Unit,open:(ReadItem)->Unit){
    fun t(a:String,b:String)=if(ne)b else a
    val context=LocalContext.current
    val manager=remember{context.getSystemService(Context.LOCATION_SERVICE) as LocationManager}

    val radius=distances.indexOf(km).coerceAtLeast(0)
    var point by remember {mutableStateOf<Location?>(null)}
    var requesting by remember {mutableStateOf(false)}
    var request by remember {mutableIntStateOf(0)}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->
        if(granted){requesting=true;request++}else requesting=false
    }
    LaunchedEffect(near){if(near){point=null;permission.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION)}}
    DisposableEffect(request,near){
        val signal=android.os.CancellationSignal()
        if(near && requesting && request>0){
            try {
                @Suppress("DEPRECATION")
                LocationManagerCompat.getCurrentLocation(manager,LocationManager.NETWORK_PROVIDER,signal,ContextCompat.getMainExecutor(context)){
                    if(!signal.isCanceled){point=it;requesting=false}
                }
            }catch(_:SecurityException){
                point=null
                requesting=false
            }catch(_:IllegalArgumentException){requesting=false}
        }
        onDispose {signal.cancel()}
    }
    val mapped=if(near)all.filter{it.distance(point)<=distances[radius]}.sortedBy{it.distance(point)}
        else all.filter{it.district.equals(d,true)&&(m.isBlank()||it.municipality.isBlank()||m.equals(it.municipality,true))&&
            (w.isBlank()||it.ward.isBlank()||it.ward==w)}
    Column(Modifier.fillMaxSize()){
    Headlines(mapped.filter{it.raw.optString("scope","local")=="local"}.map{it.headline(ne,open)},now,ne)
    LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal=16.dp)){
        item {
            TownButton(d,m,w,ne,province,change)
            SwitchRow(listOf(t("Near me","मेरो नजिक"),t("My hometown","मेरो घर")),if(near)0 else 1){
                requesting=false;setNear(it==0)
                if(near&&it==0){point=null;permission.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION)}
            }
            if(near){
                SwitchRow(distances.map{"$it "+t("km","कि.मि.")},radius,true){setKm(distances[it])}
                Text(when{
                    requesting->t("Finding your location…","स्थान खोजिँदैछ…")
                    point==null->t("Location unavailable. Allow approximate location and retry Near me, or use My hometown.","स्थान उपलब्ध छैन। अनुमति दिनुहोस् वा मेरो घर छान्नुहोस्।")
                    else->t("Approximate distances. Your location stays on this device.","अनुमानित दूरी। तपाईंको स्थान यहीँ रहन्छ।")
                },fontSize=13.sp,color=colors.onSurfaceVariant)
            }
            if(mapped.isEmpty()&&(!near||point!=null)) Text(t("No local stories here. Try another area or radius.","समाचार छैन। क्षेत्र वा दायरा परिवर्तन गर्नुहोस्।"),Modifier.padding(vertical=22.dp))
        }
        items(mapped,key={it.id}){s->
            val first=s==mapped.first()
            val desc=if(near)"≈ %.1f ".format(Locale.ENGLISH,s.distance(point))+t("km away","कि.मि. टाढा") else localName(s.municipality.ifBlank{s.district},ne)+" · "+s.date(ne)
            Column(Modifier.fillMaxWidth().clickable{open(s)}.padding(vertical=10.dp)) {
                if(first)Picture(s,Modifier.fillMaxWidth().aspectRatio(2.25f))
                Row(Modifier.padding(top=5.dp),verticalAlignment=Alignment.CenterVertically){
                    if(!first){Picture(s,Modifier.width(108.dp).height(76.dp));Spacer(Modifier.width(12.dp))}
                    Column {
                        Text(s.text(ne).title,fontFamily=if(first)FontFamily.Serif else FontFamily.Default,fontWeight=FontWeight.Bold,
                            fontSize=if(first)23.sp else 16.sp,lineHeight=if(first)29.sp else 21.sp)
                        Text(desc,fontSize=13.sp,color=colors.onSurfaceVariant)
                    }
                }
            }
            HorizontalDivider()
        }
    }
}

}

private data class OfficeEntry(val name:String,val local:String,val area:String,val url:String,val kind:Int,val text:String)
private fun officeEntries(raw:String):List<OfficeEntry>{
    val rows=JSONArray(raw)
    return (0 until rows.length()).mapNotNull { i ->
        val a=rows.getJSONArray(i)
        val url=a.getString(5)
        val host=android.net.Uri.parse(url).host?.removePrefix("www.") ?: return@mapNotNull null
        if(!safeWebUrl(url)||!host.endsWith(".gov.np"))return@mapNotNull null
        val name=a.getString(0)
        val local=a.getString(2)=="Local"
        val tags=when(host){
            "election.gov.np"->"vote election मतदाता"
            "neb.gov.np","moest.gov.np","edd.gandaki.gov.np"->"education exam admission scholarship शिक्षा भर्ना"
            "psc.gov.np"->"loksewa लोकसेवा jobs vacancy परीक्षा"
            "nepalpolice.gov.np"->"police jobs recruitment"
            "dotm.gov.np"->"licence driving यातायात"
            else->if(local)"municipality municipal palika पालिका" else if(host.startsWith("dao"))"dao" else ""
        }
        val text=(listOf(name,a.getString(1),a.getString(2),a.getString(3),a.getString(4),host,tags).joinToString(" ")).lowercase()
        OfficeEntry(name,if(local)name else a.getString(1),a.getString(4),url,a.getInt(6),text)
    }
}
@Composable
private fun officeMatches(offices:List<OfficeEntry>,query:String,district:String):List<OfficeEntry> {
    var matches by remember {mutableStateOf(emptyList<OfficeEntry>())}
    LaunchedEffect(offices,query,district){
        matches=emptyList()
        if(query.isBlank())return@LaunchedEffect
        delay(130)
        matches=withContext(Dispatchers.Default){
            val words=query.trim().lowercase().replace("ragakhachi","arghakhanchi").replace("काठमाडौँ","kathmandu")
                .replace("काठमाडौं","kathmandu").split(Regex("[\\s,]+")).filterNot{it in listOf("","in","for","the","of","notice","notices","सूचना","को","मा","government","सरकारी","govt")}
            offices.filter{row->words.all{it in row.text || smartMatch(row.text,it,true)}}
                .sortedByDescending{(if(it.area==district)4 else 0)+(if(it.kind==1)2 else 0)+if(it.name.startsWith(query,true))8 else 0}
        }
    }
    return if(query.isBlank())emptyList() else matches
}
private fun androidx.compose.foundation.lazy.LazyListScope.officeRows(links:List<OfficeEntry>,ne:Boolean){
    if(links.isEmpty())return
    item {Text((if(ne)"सरकारी वेबसाइटहरू" else "Official websites")+" ("+links.size+")",
        Modifier.padding(vertical=14.dp),fontWeight=FontWeight.Bold,fontSize=18.sp)}
    items(links,key={it.url}){ row ->
        val uri=LocalUriHandler.current
        val context=LocalContext.current
        val label=when(row.kind){
            1->if(ne)"सूचना पृष्ठ" else "Notice page"
            0->if(ne)"गृहपृष्ठ" else "Homepage"
            else->if(ne)"वेबसाइट · अपुष्ट" else "Website · unverified"
        }
        HorizontalDivider()
        Column(Modifier.fillMaxWidth().clickable{
            runCatching{uri.openUri(row.url)}.onFailure{Toast.makeText(context,"Link unavailable",Toast.LENGTH_SHORT).show()}
        }.padding(vertical=13.dp)){
            Text((if(ne)row.local else row.name)+" ↗",color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.Bold)
            Text(listOf(row.area,android.net.Uri.parse(row.url).host.orEmpty(),label).filter{it.isNotBlank()}.joinToString(" · "),fontSize=13.sp)
        }
    }
}
private fun noticeDestination(n:JSONObject):String {
    if(!n.optBoolean("community"))return n.getString("url").also{require(safeWebUrl(it))}
    val route=if(n.optBoolean("attachment"))"/notice-files/" else "/#notice/"
    return "http://localhost:8031"+route+android.net.Uri.encode(n.getString("id"))
}

private fun filteredNotices(notices:List<JSONObject>,query:String,d:String,m:String,w:String,province:String,interests:String):List<JSONObject>{
    val levels=listOf("Ward","Municipality","District","Province","Federal")
    val terms=query.trim().lowercase().replace("ragakhachi","arghakhanchi").map{if(it in '०'..'९') '0'+(it-'०') else it}.joinToString("")
        .split(Regex("\\s+")).filterNot{it in listOf("","in","for","the","notice","notices","सूचना","को","मा")}
    val today=LocalDate.now(ZoneId.of("Asia/Kathmandu")).toString()
    val shown=notices.filter {n->
        val scope=n.getString("level")
        val due=n.getString("deadline")
        val applies=when(scope){
            "Federal"->true
            "Province"->n.getString("province")==province
            "District"->n.getString("district")==d
            else->n.getString("district")==d&&(m.isEmpty()||n.getString("municipality")==m)&&
                    (scope!="Ward"||w.isEmpty()||n.getString("ward")==w)
        }
        val tags=listOf("body","bodyNe","title","ne","office","level","district","municipality","ward","province","topic","date","dateLabel").map{n.optString(it)}
        val keywords=when(n.optString("topic")){
            "Jobs"->"job vacancy hiring employment रोजगार जागिर"
            "Procurement"->"bid tender contract बोलपत्र"
            "Education"->"study education शिक्षा"
            else->""
        }
        val expiry=when{due.isEmpty()->"unspecified अनिर्दिष्ट";due>=today->"active सक्रिय";else->"expired म्याद सकियो"}
        val text=(tags.flatMap{listOf(it,localName(it,true))}+android.net.Uri.parse(n.optString("url")).host.orEmpty()+keywords+expiry).joinToString(" ").lowercase()
        if(terms.any{it in listOf("government","govt","सरकारी")} && terms.any{it in listOf("education","शिक्षा")} && !Regex("education|शिक्षा|examination board|curriculum",RegexOption.IGNORE_CASE).containsMatchIn(n.optString("office")))return@filter false
        if(terms.isEmpty())applies else terms.all{term->
            if(term.length<=2 && term.all{it.isDigit()})term==n.optString("ward") else smartMatch(text,term,true)
        }
    }.sortedBy{levels.indexOf(it.getString("level"))}
    return shown.sortedByDescending{it.optString("district")==d}.sortedByDescending{interested(interests,it.optString("title")+" "+it.optString("ne")+" "+it.optString("topic")+" "+it.optString("office"))}
        .groupBy{android.net.Uri.parse(it.optString("url")).host}.values.flatten()
}

@Composable
private fun Board(offices:List<OfficeEntry>,notices:List<JSONObject>,ne:Boolean,d:String,m:String,w:String,province:String,now:Long,interests:String) {
    fun t(a:String,b:String)=if(ne)b else a
    var query by rememberSaveable(d,m,w){mutableStateOf("")}
    val shown=filteredNotices(notices,query,d,m,w,province,interests)
    val links=officeMatches(offices,query,d)
    val uri=LocalUriHandler.current
    val context=LocalContext.current
    var selected by rememberSaveable {mutableStateOf("")}
    notices.find{it.optString("id")==selected}?.let {n->
        androidx.compose.ui.window.Dialog(onDismissRequest={selected=""}) {
            Surface(shape=RoundedCornerShape(22.dp)) {
                LazyColumn(Modifier.fillMaxWidth().padding(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
                    item {TextButton({selected=""}){Text(t("‹ Notice board","‹ सूचना पाटी"))}}
                    item {Text(n.getString("office"),color=MaterialTheme.colorScheme.primary)}
                    item {Text(n.getString(if(ne)"ne" else "title"),fontSize=23.sp,lineHeight=31.sp,fontWeight=FontWeight.Bold)}
                    item {Text(listOf(n.optString("level"), n.optString("dateLabel"),n.optString("topic")).filter{it.isNotBlank()}.joinToString(" · "),fontSize=13.sp)}
                    item {androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(n.optString(if(ne)"bodyNe" else "body"),fontSize=18.sp,lineHeight=29.sp)
                    }}
                    if(n.optString("deadline").isNotBlank())item{Text(t("Due ","म्याद ")+n.getString("deadline"))}
                    if(!n.optBoolean("community")||n.optBoolean("attachment"))item {Button({runCatching{uri.openUri(noticeDestination(n))}.onFailure{Toast.makeText(context,"Link unavailable",Toast.LENGTH_SHORT).show()}}){Text(if(n.optBoolean("community"))t("Attachment ↗","फाइल ↗") else t("Original notice ↗","मूल सूचना ↗"))}}
                }
            }
        }
    }
    Column(Modifier.fillMaxSize()){
    if(shown.isNotEmpty()) Headlines(shown.filter{it.optString("date").isNotBlank()}.map{notice->
        StripItem(notice.getString(if(ne)"ne" else "title"),"",notice.optLong("breaking_until")){
            selected=notice.getString("id")
        }
    },now,ne)
    LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal=16.dp)){
        item {




            OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),singleLine=true,shape=RoundedCornerShape(14.dp),
                placeholder={Text(t("Search notices, places or offices","सूचना, ठाउँ वा कार्यालय खोज्नुहोस्"),maxLines=1)},
                leadingIcon={Icon(painterResource(R.drawable.au_search),null,Modifier.size(20.dp))},
                trailingIcon={if(query.isNotEmpty())MiniIcon(R.drawable.au_close,t("Clear","मेटाउनुहोस्"),{query=""})})


            if(shown.isEmpty()&&links.isEmpty())Text(
                if(query.isBlank())t("No published notices for your area yet. Search for an office above.","तपाईंको क्षेत्रमा प्रकाशित सूचना छैन। माथि कार्यालय खोज्नुहोस्।")
                else t("No matching notices or offices.","मिल्दो सूचना वा कार्यालय छैन।"),Modifier.padding(vertical=16.dp))
        }
        items(shown,key={it.getString("id")}){n->
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().clickable{
                selected=n.getString("id")
            }.padding(vertical=14.dp),verticalAlignment=Alignment.CenterVertically){
                Icon(painterResource(R.drawable.au_office),null,Modifier.size(54.dp).background(colors.primaryContainer,RoundedCornerShape(9.dp)).padding(12.dp),colors.primary)
                Column(Modifier.weight(1f).padding(start=12.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
                    Text(localName(n.getString("level"),ne)+" · "+n.getString("office"),fontSize=13.sp,lineHeight=17.sp,color=colors.onSurfaceVariant)
                    Text(n.getString(if(ne)"ne" else "title"),fontWeight=FontWeight.Bold,fontSize=16.sp,lineHeight=21.sp)
                    val due=n.getString("deadline")
                    Text(when{
                        due.isNotEmpty()->t("Due ","म्याद ")+due
                        n.getString("date").isEmpty()->t("Office directory","कार्यालय विवरण")
                        ne->n.getString("dateLabel")
                        else->LocalDate.parse(n.getString("date")).format(DateTimeFormatter.ofPattern("d MMM yyyy",Locale.ENGLISH))
                    },fontWeight=FontWeight.SemiBold,color=colors.primary,fontSize=14.sp)
                }
            Text("›")
            }
        }
        officeRows(links,ne)
    }
}

}
