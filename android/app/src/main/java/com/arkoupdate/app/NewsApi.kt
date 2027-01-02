package com.arkoupdate.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder

data class StoryImage(val url: String, val caption: String, val alt: String)
data class StoryReference(val url: String, val title: String)

data class Story(val id: String, val title: String, val summary: String, val body: String,
                 val district: String, val category: String, val source: String, val language: String,
                 val audio: String?, val demo: Boolean, val published: Long,
                 val images: List<StoryImage> = emptyList(), val references: List<StoryReference> = emptyList(),
                 val breaking: Boolean = false, val ward: String = "", val eventTime: String = "") {
    companion object {
        fun from(j: JSONObject) = Story(j.getString("id"), j.getString("title"), j.getString("summary"),
            j.getString("body"), j.getString("district"), j.getString("category"), j.getString("source"),
            j.optString("language", "en"), if(j.isNull("audio_url")) null else j.getString("audio_url"),
            j.optBoolean("is_demo"), j.optLong("published_at"),
            (j.optJSONArray("images") ?: JSONArray()).let { a -> (0 until a.length()).mapNotNull {
                val item = a.getJSONObject(it)
                val raw=item.optString("url")
                val url=if(Regex("/story-images/[0-9a-f-]{36}").matches(raw)) ApiEndpoint.baseUrl+raw else if(safeWebUrl(raw))raw else ""
                if(url.isNotEmpty()) StoryImage(url, item.optString("caption"), item.optString("alt", "News photograph")) else null
            } },
            (j.optJSONArray("references") ?: JSONArray()).let { a -> (0 until a.length()).mapNotNull {
                val item = a.getJSONObject(it)
                if(safeWebUrl(item.optString("url"))) StoryReference(item.getString("url"), item.optString("title", "Original source")) else null
            } }, j.optBoolean("is_breaking"), j.optString("ward"), j.optString("event_time"))
        fun list(a: JSONArray) = (0 until a.length()).map { from(a.getJSONObject(it)) }
    }
}

fun safeWebUrl(url: String) = runCatching {
    val parsed = URI(url)
    parsed.scheme == "https" && !parsed.host.isNullOrBlank() && parsed.userInfo == null
}.getOrDefault(false)

class NewsApi {
    // Short-lived session intentionally stays in memory; no plaintext token on disk.
    var token: String? = null
    var role: String? = null
    var email: String? = null
    private var googleChallenge: String? = null
    private var googleTransfer: String? = null
    private var readerCookie: String? = null
    private fun rememberReaderCookie(connection: HttpURLConnection) {
        connection.headerFields.entries.firstOrNull { it.key?.equals("Set-Cookie", true) == true }
            ?.value.orEmpty().forEach { header ->
                val pair = header.substringBefore(';')
                if (pair.startsWith("arko_reader=")) readerCookie = pair
            }
    }
    private suspend fun googleRequest(path: String, body: JSONObject = JSONObject()): JSONObject = withContext(Dispatchers.IO) {
        val connection = URI(ApiEndpoint.baseUrl + path).toURL().openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 10000
            connection.readTimeout = 15000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("X-Arko-Reader", "1")
            val cookie = if(path == "/auth/claim") googleTransfer else googleChallenge
            cookie?.let { connection.setRequestProperty("Cookie", it) }
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val setCookies = connection.headerFields.entries.firstOrNull {
                it.key?.equals("Set-Cookie", ignoreCase = true) == true
            }?.value.orEmpty()
            for (header in setCookies) {
                val pair = header.substringBefore(';')
                when (pair.substringBefore('=')) {
                    "arko_google_challenge" -> googleChallenge = pair
                    "arko_transfer" -> googleTransfer = pair
                }
            }
            rememberReaderCookie(connection)
            val code = connection.responseCode
            val text = (if(code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if(code !in 200..299) throw IllegalStateException(
                runCatching { JSONObject(text).getString("detail") }.getOrDefault("Google sign-in failed ($code)"))
            JSONObject(text)
        } finally { connection.disconnect() }
    }
    suspend fun googleStart(): JSONObject = googleRequest("/reader-auth/google/start")
    suspend fun googleVerify(idToken: String): JSONObject {
        val result = googleRequest("/reader-auth/google/verify", JSONObject().put("credential", idToken))
        if(result.optBoolean("control")) completeGoogleAccount(result)
        return result
    }
    suspend fun googleFinish(username: String?, password: String?): JSONObject {
        val result = googleRequest("/reader-auth/google/finish",
            JSONObject().put("username", username).put("password", password))
        completeGoogleAccount(result)
        return result
    }
    private suspend fun completeGoogleAccount(result: JSONObject) {
        val account = if(result.optBoolean("control")) googleRequest("/auth/claim") else result
        role = account.optString("role", "reader")
        email = account.optString("email")
        token = account.optString("token").takeIf { it.isNotEmpty() }
        googleChallenge = null
        googleTransfer = null
    }
    suspend fun request(path: String, method: String = "GET", body: JSONObject? = null): String =
        requestJson(path, method, body?.toString())

    suspend fun importNotices(mode: String, rows: JSONArray): JSONObject {
        require(mode in setOf("preview", "publish", "submit"))
        return JSONObject(requestJson("/newsroom/import-notices/$mode", "POST", rows.toString()))
    }

    private suspend fun requestJson(path: String, method: String, body: String?): String = withContext(Dispatchers.IO) {
        val c = URI(ApiEndpoint.baseUrl + path).toURL().openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10000; c.readTimeout = if(method!="GET") 60000 else 20000; c.requestMethod = method
            token?.let { c.setRequestProperty("Authorization", "Bearer $it") }
            if(body != null) {
                c.doOutput = true; c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val text = (if(code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if(code !in 200..299) {
                if(code == 401) { token = null; role = null; email = null }
                val detail = runCatching { JSONObject(text).get("detail").toString() }.getOrDefault("Request failed ($code)")
                throw IllegalStateException(detail)
            }
            text
        } finally { c.disconnect() }
    }
    suspend fun feedJson(feed: String, district: String): String =
        request("/articles?feed=$feed&district=${encode(district)}")
    suspend fun feed(feed: String, district: String): List<Story> = Story.list(JSONArray(feedJson(feed, district)))
    suspend fun search(query: String): List<Story> = Story.list(JSONObject(request("/assistant/search", "POST", JSONObject().put("query", query))).getJSONArray("articles"))
    suspend fun login(email: String, password: String) {
        val j = JSONObject(request("/auth/login", "POST", JSONObject().put("email", email).put("password", password)))
        check(j.getBoolean("verified")) { "This account is awaiting newsroom verification." }
        token = j.getString("token"); role = j.getString("role"); this.email = j.getString("email")
    }
    suspend fun loginReader(identifier: String, password: String) {
        val response = withContext(Dispatchers.IO) {
            val connection = URI(ApiEndpoint.baseUrl + "/reader-auth/login").toURL().openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = 10000
                connection.readTimeout = 15000
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("X-Arko-Reader", "1")
                val data = JSONObject().put("email", identifier).put("password", password).toString()
                connection.outputStream.use { it.write(data.toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                rememberReaderCookie(connection)
                val text = (if(code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                if(code !in 200..299) throw IllegalStateException(
                    runCatching { JSONObject(text).getString("detail") }.getOrDefault("Sign in failed ($code)"))
                JSONObject(text)
            } finally { connection.disconnect() }
        }
        role = "reader"
        email = response.optString("email", identifier)
    }
    suspend fun registerReporter(email: String, password: String, displayName: String, district: String, organization: String) {
        request("/auth/register", "POST", JSONObject().put("email", email).put("password", password)
            .put("display_name", displayName).put("district", district).put("organization", organization))
    }
    suspend fun readerRequest(path: String): JSONObject = withContext(Dispatchers.IO) {
        val connection = URI(ApiEndpoint.baseUrl + path).toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10000; connection.readTimeout = 15000
            connection.setRequestProperty("X-Arko-Reader", "1")
            readerCookie?.let { connection.setRequestProperty("Cookie", it) }
            val code = connection.responseCode
            val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("Request failed ($code)")
            JSONObject(body)
        } finally { connection.disconnect() }
    }
    suspend fun roleAgreement(roleName: String): JSONObject = withContext(Dispatchers.IO) {
        val connection = URI(ApiEndpoint.baseUrl + "/agreements/role/en?role=${encode(roleName)}")
            .toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10000; connection.readTimeout = 15000
            check(connection.responseCode == 200) { "Could not load agreement" }
            JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally { connection.disconnect() }
    }
    suspend fun applyForRole(roleName: String, address: String, purpose: String,
                             photo: ByteArray, filename: String, version: String): JSONObject = withContext(Dispatchers.IO) {
        require(photo.isNotEmpty() && photo.size <= 5 * 1024 * 1024) { "Document must be 5 MB or smaller" }
        val boundary = "Arko" + java.util.UUID.randomUUID()
        val connection = URI(ApiEndpoint.baseUrl + "/reader-auth/apply").toURL().openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"; connection.doOutput = true
            connection.connectTimeout = 10000; connection.readTimeout = 30000
            connection.setRequestProperty("X-Arko-Reader", "1")
            readerCookie?.let { connection.setRequestProperty("Cookie", it) }
            connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            connection.outputStream.use { out ->
                fun field(name: String, value: String) {
                    out.write("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n".toByteArray())
                }
                field("role", roleName); field("address", address); field("purpose", purpose)
                field("accepted", "yes"); field("terms_language", "en"); field("terms_version", version)
                val safeName = filename.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
                val mime = when (safeName.substringAfterLast('.', "").lowercase()) {
                    "pdf" -> "application/pdf"; "png" -> "image/png"; else -> "image/jpeg"
                }
                out.write("--$boundary\r\nContent-Disposition: form-data; name=\"photo\"; filename=\"$safeName\"\r\nContent-Type: $mime\r\n\r\n".toByteArray())
                out.write(photo); out.write("\r\n--$boundary--\r\n".toByteArray())
            }
            val code = connection.responseCode
            val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException(
                runCatching { JSONObject(body).getString("detail") }.getOrDefault("Application failed ($code)"))
            JSONObject(body)
        } finally { connection.disconnect() }
    }
    suspend fun upload(id: String, bytes: ByteArray, filename: String) = withContext(Dispatchers.IO) {
        require(bytes.size <= 20 * 1024 * 1024) { "Audio must be 20 MB or smaller" }
        val c = URI(ApiEndpoint.baseUrl + "/contributions/$id/audio").toURL().openConnection() as HttpURLConnection
        val boundary = "Arko" + java.util.UUID.randomUUID().toString()
        try {
            c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 10000; c.readTimeout = 30000
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            c.outputStream.use {
                it.write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$filename\"\r\nContent-Type: application/octet-stream\r\n\r\n".toByteArray())
                it.write(bytes); it.write("\r\n--$boundary--\r\n".toByteArray())
            }
            check(c.responseCode in 200..299) { "Audio upload failed (${c.responseCode}); your draft is saved" }
        } finally { c.disconnect() }
    }
    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")
}
