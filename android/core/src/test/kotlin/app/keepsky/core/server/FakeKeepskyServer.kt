package app.keepsky.core.server

import app.keepsky.core.model.KeepskyJson
import app.keepsky.core.net.num
import app.keepsky.core.net.str
import kotlinx.serialization.json.JsonObject
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.util.Base64

/** The routes of backend/src/share.ts and api.ts that the app uses, with the same checks, codes and answers. */
class FakeKeepskyServer(private val now: () -> Long) : AutoCloseable {
    class Page(val owner: String, var blob: String, var ends: Long)
    class Doc(var version: Int, var blob: String)

    val pages = HashMap<String, Page>()
    val docs = HashMap<String, Doc>()
    val asked = ArrayList<String>()
    /** "PUT /v1/sync" to run something just before that is answered. */
    var before: Pair<String, () -> Unit>? = null
    /** A server from before live pages. */
    var isOld = false
    var refuses: Pair<Int, String>? = null
    private val web = MockWebServer().apply {
        dispatcher = object : Dispatcher() { override fun dispatch(request: RecordedRequest) = synchronized(this@FakeKeepskyServer) { answer(request) } }
        start()
    }
    val url = web.url("/").toString().trimEnd('/')

    override fun close() = web.shutdown()

    private fun say(status: Int, body: String) = MockResponse().setResponseCode(status).setHeader("content-type", "application/json; charset=utf-8").setBody(body)
    private fun no(status: Int, code: String) = say(status, """{"error":"$code"}""")

    private fun answer(r: RecordedRequest): MockResponse {
        val path = r.requestUrl!!.encodedPath
        val route = "${r.method} $path"
        asked += route
        before?.takeIf { it.first == route }?.let { before = null; it.second() }
        refuses?.let { (status, code) -> return no(status, code) }
        if (route == "GET /v1/info") return say(200, """{"api":1,"features":{"sync":true,"watch":false,"watchNeedsKey":false,"email":false${if (isOld) "" else ""","share":true"""}},"email":null}""")
        val token = r.getHeader("Authorization")?.removePrefix("Bearer ")
        if (token == null || !Regex("[0-9a-f]{64}").matches(token)) return no(401, "unauthorized")
        val text = r.body.readUtf8()
        if (r.method == "PUT" && r.getHeader("content-type")?.startsWith("application/json") != true) return no(415, "json_only")
        val body = if (text.isEmpty()) null else KeepskyJson.parseToJsonElement(text) as JsonObject
        Regex("/v1/share/([^/]+)").matchEntire(path)?.let { return share(r.method!!, it.groupValues[1], token, body) }
        return when (route) {
            "GET /v1/feed" -> say(200, """{"now":1,"sync":${docs[token]?.let { """{"version":${it.version},"updatedAt":5}""" }},"inbox":0,"statuses":[]}""")
            "GET /v1/sync" -> docs[token].let { say(200, """{"version":${it?.version ?: 0},"updatedAt":${if (it == null) null else 5},"blob":${it?.let { d -> "\"${d.blob}\"" }}}""") }
            "PUT /v1/sync" -> sync(token, body)
            "DELETE /v1/data" -> { docs -= token; say(200, """{"deleted":true}""") }
            else -> no(404, "not_found")
        }
    }

    private fun sealed(blob: String?, most: Int) = blob != null && blob.length in 1..most && runCatching { Base64.getDecoder().decode(blob).size >= 28 }.getOrDefault(false)

    private fun share(method: String, id: String, owner: String, body: JsonObject?): MockResponse {
        if (isOld || !Regex("[A-Za-z0-9_-]{22}").matches(id)) return no(404, "not_found")
        val there = pages[id]
        if (method == "DELETE") {
            val mine = there?.owner == owner
            if (mine) pages -= id
            return say(200, """{"deleted":$mine}""")
        }
        val arrival = body.num("arrival")?.toLong() ?: return no(400, "bad_arrival")
        val ends = arrival + 6 * 3600
        if (ends <= now()) return no(410, "share_ended")
        if (arrival > now() + 30 * 86400) return no(400, "bad_arrival")
        val blob = body.str("blob")
        if (!sealed(blob, 8_192)) return no(400, "bad_blob")
        if (there != null && there.owner != owner) return no(403, "not_owner")
        pages[id] = Page(owner, blob!!, ends)
        return say(200, """{"id":"$id","updatedAt":${now() * 1000},"expiresAt":${ends * 1000}}""")
    }

    private fun sync(token: String, body: JsonObject?): MockResponse {
        val base = body.num("baseVersion")?.toInt() ?: return no(400, "bad_version")
        val blob = body.str("blob")
        if (!sealed(blob, 1_000_000)) return no(400, "bad_blob")
        val doc = docs[token]
        if (base != (doc?.version ?: 0)) return say(409, """{"error":"conflict","version":${doc?.version ?: 0},"updatedAt":5,"blob":${doc?.let { "\"${it.blob}\"" }}}""")
        docs[token] = Doc(base + 1, blob!!)
        return say(200, """{"version":${base + 1},"updatedAt":5}""")
    }
}
