package com.arkoupdate.app

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

internal suspend fun readNoticeFile(context: Context, uri: Uri, limit: Int): ByteArray = withContext(Dispatchers.IO) {
    requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16384)
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            require(out.size() + n <= limit) { "The selected file is too large." }
            out.write(buf, 0, n)
        }
        require(out.size() > 0) { "The selected file is empty." }
        out.toByteArray()
    }
}

@Composable
internal fun NoticeImport(api: NewsApi) {
    if (api.role !in setOf("editor", "senior_editor")) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<JSONArray?>(null) }
    var preview by remember { mutableStateOf<JSONObject?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    fun task(run: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = ""
        scope.launch {
            try { run() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { message = e.message ?: "Cannot import this file." }
            finally { busy = false }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) task {
            rows = null
            preview = null
            val bytes = readNoticeFile(context, uri, 8_000_000)
            val data = withContext(Dispatchers.Default) { JSONArray(String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")) }
            preview = api.importNotices("preview", data)
            rows = data
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Import notices", style = MaterialTheme.typography.headlineSmall)
        Text("Choose the collector JSON export (up to 8 MB). Notices use each issuing office’s area.")
        OutlinedButton(enabled = !busy, onClick = { pick.launch(arrayOf("application/json","text/plain","application/octet-stream")) }) {
            Text("Choose JSON and preview")
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message)
        val data = rows ?: return@Column
        val info = preview ?: return@Column
        val total = info.getInt("count")
        val eligible = info.optInt("eligible")
        Text("$total new · ${info.getInt("duplicates")} duplicates · ${info.getInt("expired")} expired")
        if (total == 0) return@Column
        Text("$eligible can publish now. ${total - eligible} need senior review.")
        Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = { task {
            val result = api.importNotices("publish", data)
            rows = null
            preview = null
            message = "${result.getInt("published")} published · ${result.getInt("pending")} sent for review."
        } }) { Text(if (eligible == 0) "Send for review" else "Publish eligible notices") }
        val items = info.getJSONArray("items")
        repeat(minOf(items.length(), 50)) { i ->
            val item = items.getJSONObject(i)
            HorizontalDivider()
            Text(item.optString("office")+" · "+item.optString("date"),style=MaterialTheme.typography.labelMedium)
            Text(item.getString("title"))
        }
        if (total > 50) Text("Showing the first 50 of $total notices.")
    }
}
