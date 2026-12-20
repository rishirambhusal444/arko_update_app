package com.arkoupdate.app

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import java.text.DateFormat
import java.util.Date

private val Coral = Color(0xFFFF7659)
private val Muted = Color(0xFFB7C4CE)
private val CardInk = Color(0xFF101923)

private fun storyDate(story: Story): String = if(story.published > 0)
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(story.published * 1000))
else "Publication date unavailable"

@Composable
fun NewsPhoto(photo: StoryImage, modifier: Modifier = Modifier, showCaption: Boolean = true) {
    var failed by remember(photo.url) { mutableStateOf(false) }
    var loading by remember(photo.url) { mutableStateOf(true) }
    Column(modifier) {
        Box(Modifier.fillMaxWidth().weight(1f, fill = false).background(Color(0xFF263E4D)), contentAlignment = Alignment.Center) {
            AsyncImage(model = photo.url, contentDescription = photo.alt, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(1.65f),
                onLoading = { loading = true; failed = false }, onSuccess = { loading = false },
                onError = { loading = false; failed = true })
            if(loading) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = Coral)
            if(failed) Text("Image unavailable", color = Muted, fontSize = 12.sp)
        }
        if(showCaption && photo.caption.isNotBlank()) Text(photo.caption, Modifier.padding(top = 8.dp), fontSize = 12.sp, color = Muted)
    }
}

@Composable
private fun RailAction(icon: Int, label: String, description: String, active: Boolean = false, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(onClick = onClick, modifier = Modifier.size(48.dp).background(Color.White.copy(alpha = .07f), CircleShape)) {
            Icon(painterResource(icon), description, Modifier.size(25.dp), tint = if(active) Coral else Color.White)
        }
        Text(label, Modifier.padding(top = 3.dp), fontSize = 10.sp, color = if(active) Coral else Muted)
    }
}

@Composable
fun FeedStory(story: Story, sound: Boolean, liked: Boolean, onLike: () -> Unit, onSound: () -> Unit,
              onDetails: () -> Unit, onAssistant: () -> Unit) {
    val context = LocalContext.current
    var comments by remember { mutableStateOf(false) }
    if(comments) AlertDialog(onDismissRequest = { comments = false }, title = { Text("Comments") },
        text = { Text("Reader comments are not available yet. You can share this story or ask the news assistant about it.") },
        confirmButton = { TextButton(onClick = { comments = false }) { Text("Close") } })
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF203E50), CardInk)))) {
        val compact = maxHeight < 580.dp
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${story.district} / ${story.category}", Modifier.weight(1f), color = Coral, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 2)
                if(story.breaking) Text("BREAKING", color = Coral, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(14.dp))
            story.images.firstOrNull()?.let {
                NewsPhoto(it, Modifier.fillMaxWidth().heightIn(max = if(compact) 150.dp else 210.dp).clip(RoundedCornerShape(16.dp)), showCaption = false)
                Spacer(Modifier.height(18.dp))
            }
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(storyDate(story), color = Muted, fontSize = 11.sp)
                    if(story.demo) Text("DEMO STORY", color = Coral, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                    Text(story.title, fontSize = if(compact) 26.sp else 30.sp, lineHeight = if(compact) 31.sp else 36.sp,
                        fontWeight = FontWeight.Bold, maxLines = if(compact) 3 else 4, overflow = TextOverflow.Ellipsis)
                    Text(story.summary, fontSize = 16.sp, lineHeight = 24.sp, color = Color(0xFFE0E7EB),
                        maxLines = if(compact && story.images.isNotEmpty()) 3 else 6, overflow = TextOverflow.Ellipsis)
                }
                Column(Modifier.width(54.dp).align(Alignment.Bottom), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if(compact) 10.dp else 16.dp)) {
                    RailAction(R.drawable.ic_like, if(liked) "Liked" else "Like", "Like this story on this device", liked, onLike)
                    RailAction(R.drawable.ic_comment, "Comment", "Comments availability", onClick = { comments = true })
                    RailAction(R.drawable.ic_share, "Share", "Share this story", onClick = {
                        val text = buildString {
                            if(story.demo) append("[Fictional demo story]\n")
                            append(story.title); append("\n\n"); append(story.summary)
                            append("\n\nSource: "); append(story.source)
                            story.references.firstOrNull()?.let { append("\n"); append(it.url) }
                        }
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text)
                        }, "Share news"))
                    })
                    if(story.audio != null) RailAction(if(sound) R.drawable.ic_volume_on else R.drawable.ic_volume_off,
                        if(sound) "Sound on" else "Sound off",
                        (if(sound) "Mute " else "Play ") + "reporter narration",
                        sound, onSound)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onAssistant) { Text("Ask / search", fontSize = 12.sp) }
                TextButton(onClick = onDetails) { Text("Read article →", fontSize = 12.sp) }
            }
        }
    }
}

@Composable
fun ArticleDetails(story: Story, onAssistant: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    var linkError by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${story.district} / ${story.category}" + if(story.ward.isBlank()) "" else " • Ward ${story.ward}", color = Coral, fontSize = 13.sp)
            Text(storyDate(story), color = Muted, fontSize = 12.sp)
            if(story.breaking) Text("Breaking news", color = Coral, fontSize = 12.sp)
            if(story.demo) Text("Fictional demo story", color = Coral, fontSize = 12.sp)
        }
        story.images.firstOrNull()?.let { NewsPhoto(it, Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))) }
        Text(story.title, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
        Text(story.body, fontSize = 17.sp, lineHeight = 28.sp, color = Color(0xFFE0E7EB))
        story.images.drop(1).forEach { NewsPhoto(it, Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))) }
        Button(onClick = onAssistant) { Text("Ask about this news") }
        HorizontalDivider(color = Color.White.copy(alpha = .12f))
        Text("Sources & references", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text(story.source, color = Muted, fontSize = 14.sp)
        if(story.eventTime.isNotBlank()) Text("Event: ${story.eventTime}", color = Muted, fontSize = 12.sp)
        val references = story.references.ifEmpty {
            Regex("https://[^\\s<>]+").findAll(story.source).map { it.value.trimEnd('.', ',', ')') }
                .filter(::safeWebUrl).distinct().map { StoryReference(it, "Source link") }.toList()
        }
        references.forEach { reference ->
            OutlinedCard(onClick = { try { uriHandler.openUri(reference.url) } catch(_: Exception) { linkError = true } }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(reference.title + " ↗", color = Coral, fontWeight = FontWeight.Medium)
                    Text(reference.url, fontSize = 12.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if(linkError) Text("No browser could open this reference.", color = Coral, fontSize = 12.sp)
        Spacer(Modifier.height(16.dp))
    }
}
