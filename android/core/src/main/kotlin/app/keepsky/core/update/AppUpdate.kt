package app.keepsky.core.update

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A newer test version, as its little file on the web describes it. */
@Serializable
data class AppUpdate(val versionCode: Long, val versionName: String, val apk: String, val size: Long, val sha256: String) {
    /** Where the app itself is: always next to the file that told of it. */
    fun address(feed: String): String = feed.substringBeforeLast('/') + "/" + apk
}

object AppUpdates {
    /** Ten times today's size: more than this isn't the app. */
    const val LARGEST = 150_000_000L
    private val json = Json { ignoreUnknownKeys = true }
    private val name = Regex("keepsky-[0-9]{1,9}\\.apk")
    private val hash = Regex("[0-9a-f]{64}")

    /**
     * What [text] offers, or null when it is no newer than [installed]. Throws when it isn't what it should be. It can
     * only name a file beside itself, so it can't send the app anywhere else.
     */
    fun read(text: String, installed: Long): AppUpdate? {
        val u = json.decodeFromString<AppUpdate>(text)
        require(name.matches(u.apk) && hash.matches(u.sha256) && u.size in 1..LARGEST && u.versionCode > 0 && u.versionName.length in 1..40) { "Not an update" }
        return u.takeIf { it.versionCode > installed }
    }
}
