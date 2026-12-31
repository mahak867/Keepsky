package app.keepsky.core.server

import app.keepsky.core.feed.FeedServer
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.KeepskyJson
import app.keepsky.core.net.HttpAnswer
import app.keepsky.core.net.answer
import app.keepsky.core.net.flag
import app.keepsky.core.net.num
import app.keepsky.core.net.obj
import app.keepsky.core.net.str
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** What didn't work, in words for the screen. [status] is 0 when no answer came. */
open class ServerException(message: String, val status: Int = 0, val code: String? = null) : Exception(message)

/** Another device saved first. [version] and [blob] are what the server holds now. */
class SyncConflict(val version: Int, val blob: String?) : ServerException(tr("Another device saved at the same time. Try again."), 409, "conflict")

/** The part of a Keepsky server that holds live pages and the synced flights. All of it arrives there sealed. Nothing here logs. */
interface KeepskyServer {
    /** Whether live pages can be made there. A server from before them doesn't say. */
    suspend fun hasLivePages(): Boolean
    /** Gives when the page ends, in milliseconds since 1970. [arrival] is in seconds. */
    suspend fun putPage(id: String, token: String, blob: String, arrival: Long): Long
    suspend fun deletePage(id: String, token: String)

    /** The version of the synced document there, 0 when there is none. */
    suspend fun syncVersion(token: String): Int
    suspend fun getSync(token: String): Pair<Int, String?>
    /** Gives the new version, or fails with [SyncConflict]. */
    suspend fun putSync(token: String, baseVersion: Int, blob: String): Int
    /** Forgets everything kept for this key. */
    suspend fun deleteData(token: String)
}

class HttpKeepskyServer(baseUrl: String, client: OkHttpClient) : KeepskyServer {
    private val base = requireNotNull(FeedServer.parse(baseUrl)) { "Not a server address" }
    private val http = client.newBuilder().followRedirects(false).followSslRedirects(false).cache(null).callTimeout(30, TimeUnit.SECONDS).build()

    override suspend fun hasLivePages(): Boolean {
        val info = send("GET", "info", token = null)
        if (info.num("api") != 1.0) throw unreadable()
        return info.obj("features").flag("share")
    }

    override suspend fun putPage(id: String, token: String, blob: String, arrival: Long): Long =
        send("PUT", "share/$id", token, buildJsonObject { put("arrival", arrival); put("blob", blob) }).num("expiresAt")?.toLong() ?: throw unreadable()

    override suspend fun deletePage(id: String, token: String) {
        send("DELETE", "share/$id", token)
    }

    // The same call lists what the server found out about flights since then. Asking from now on leaves that out.
    override suspend fun syncVersion(token: String): Int =
        send("GET", "feed", token, query = "since" to System.currentTimeMillis().toString()).obj("sync").num("version")?.toInt() ?: 0

    override suspend fun getSync(token: String): Pair<Int, String?> = send("GET", "sync", token).let { (it.num("version")?.toInt() ?: throw unreadable()) to it.str("blob") }

    override suspend fun putSync(token: String, baseVersion: Int, blob: String): Int =
        send("PUT", "sync", token, buildJsonObject { put("baseVersion", baseVersion); put("blob", blob) }).num("version")?.toInt() ?: throw unreadable()

    override suspend fun deleteData(token: String) {
        send("DELETE", "data", token)
    }

    private suspend fun send(method: String, path: String, token: String?, body: JsonObject? = null, query: Pair<String, String>? = null): JsonObject {
        val url = base.newBuilder().addPathSegments("v1/$path").apply { if (query != null) addQueryParameter(query.first, query.second) }.build()
        val request = Request.Builder().url(url).header("Accept", "application/json").header("User-Agent", "Keepsky-Android/1.0")
            .apply { if (token != null) header("Authorization", "Bearer $token") }
            .method(method, body?.toString()?.toRequestBody(JSON)).build()
        val answer = try {
            http.newCall(request).answer()
        } catch (_: IOException) {
            throw ServerException(tr("Couldn't reach the server."))
        }
        val json = runCatching { KeepskyJson.parseToJsonElement(answer.body) as? JsonObject }.getOrNull()
        if (answer.code in 200..299) return json ?: throw unreadable()
        throw refusal(answer, json)
    }

    private fun refusal(answer: HttpAnswer, json: JsonObject?): ServerException {
        val why = json.str("error")
        return when {
            answer.code == 409 && why == "conflict" -> SyncConflict(json.num("version")?.toInt() ?: 0, json.str("blob"))
            answer.code == 429 -> ServerException(tr("The server is busy. Try again in a minute."), 429, why)
            else -> ServerException(tr("The server answered %@ (%@).", answer.code, why ?: "error"), answer.code, why)
        }
    }

    private fun unreadable() = ServerException(tr("The server's answer couldn't be read. Is this a Keepsky server?"))

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
