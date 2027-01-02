package app.keepsky.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class AppUpdateTest {
    private fun text(code: Int = 1020, apk: String = "keepsky-1020.apk", size: Long = 12_000_000, sha: String = "ab".repeat(32)) =
        """{"versionCode":$code,"versionName":"0.1.0","apk":"$apk","size":$size,"sha256":"$sha","later":"ignored"}"""

    @Test fun `only a higher number is an update`() {
        assertEquals(1020, AppUpdates.read(text(), 1019)!!.versionCode)
        assertNull(AppUpdates.read(text(), 1020))
        assertNull("Never back", AppUpdates.read(text(), 1021))
    }

    @Test fun `the app comes from beside the file that names it, and from nowhere else`() {
        assertEquals("https://example.com/a/keepsky-1020.apk", AppUpdates.read(text(), 1)!!.address("https://example.com/a/update.json"))
        for (bad in listOf("https://evil.example/keepsky-1020.apk", "../keepsky-1020.apk", "keepsky-1020.apk?x", "other.apk", ""))
            assertThrows(bad, IllegalArgumentException::class.java) { AppUpdates.read(text(apk = bad), 1) }
    }

    @Test fun `what isn't an update is refused`() {
        assertThrows(IllegalArgumentException::class.java) { AppUpdates.read(text(size = 0), 1) }
        assertThrows(IllegalArgumentException::class.java) { AppUpdates.read(text(size = AppUpdates.LARGEST + 1), 1) }
        assertThrows(IllegalArgumentException::class.java) { AppUpdates.read(text(sha = "zz"), 1) }
        assertThrows(IllegalArgumentException::class.java) { AppUpdates.read("<html>Not found</html>", 1) }
        assertThrows(IllegalArgumentException::class.java) { AppUpdates.read("{}", 1) }
    }
}
