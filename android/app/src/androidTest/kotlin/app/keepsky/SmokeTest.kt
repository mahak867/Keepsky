package app.keepsky

import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.keepsky.platform.SkyWeb
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File

/**
 * The real app on an emulator, with sample trips and the sample feed, so it needs no server and no key. Every step
 * leaves a picture in the app's external files, in "shots".
 */
@RunWith(AndroidJUnit4::class)
class SmokeTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    /** The samples have to be on before the activity opens, so they go around it. */
    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(SampleTrips()).around(compose)

    @Test
    fun walkThroughTheApp() {
        waitFor(showing("My flights"))
        waitFor(showing(IN_THE_AIR) and hasClickAction())
        shot("1-home")

        press(showing(IN_THE_AIR) and hasClickAction())
        waitFor(back)
        waitFor(showing(IN_THE_AIR))
        shot("2-flight")

        goBack()
        waitFor(showing("My flights"))
        waitFor(tab("Flights") and isSelected())
        shot("3-home-again")

        press(tab("Feed"))
        waitFor(openPost)
        shot("4-feed")

        press(openPost)
        waitFor(back)
        waitFor(showing("Comments"))
        shot("5-post")

        // As when the system closes the app for room and brings it back.
        compose.activityRule.scenario.recreate()
        waitFor(back)
        waitFor(showing("Comments"))
        shot("6-post-after-recreate")

        goBack()
        waitFor(tab("Feed") and isSelected())
        press(tab("Passport"))
        waitFor(tab("Passport") and isSelected())
        shot("7-passport")

        press(showing("Year in review") and hasClickAction())
        waitFor(showing("2 of") or showing("Page 1") or hasContentDescription("Close") or back)
        shot("10-year")
        goBack()
        press(showing("Year card") and hasClickAction())
        waitFor(showing("Share year card"))
        shot("11-year-card")
        goBack()
        sky()
        waitFor(tab("Feed"))
        press(tab("Feed"))
        press(hasContentDescription("Friends") and hasClickAction())
        waitFor(showing("Your friends"))
        shot("12-friends")
    }

    /** The 3D sky, which is a page of the website: it says that its planes are made up, and Back closes a plane before it leaves. */
    private fun sky() {
        waitFor(tab("Sky"))
        press(tab("Sky"))
        waitForPage("Nearest first")
        waitForPage("Live positions aren't switched on yet.")
        // Without a graphics card the land, the clouds and the planes come one after the other.
        letTheScreenMove(25_000)
        shot("8-sky")
        check(onPage("Use my location") == null) { "the app has no location to give" }

        val plane = waitForPage("a plane in the list") { it.isClickable && LIST_ROW.containsMatchIn(said(it)) }
        plane.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        letTheScreenMove(12_000)
        shot("9-sky-plane")
        // With a plane open, Back closes it. Were none open, this would leave the sky.
        goBack()
        letTheScreenMove(3_000)
        waitForPage("Nearest first")
        waitFor(tab("Sky") and isSelected())
        goBack()
        waitFor(tab("Flights") and isSelected())
    }

    private fun said(node: AccessibilityNodeInfo): String = listOfNotNull(node.text, node.contentDescription).joinToString(" ")

    private fun onPage(words: String, what: (AccessibilityNodeInfo) -> Boolean = { said(it).contains(words) }): AccessibilityNodeInfo? {
        fun find(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null) return null
            if (what(node)) return node
            for (i in 0 until node.childCount) find(node.getChild(i))?.let { return it }
            return null
        }
        return find(InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow)
    }

    /** The test holds the clock of the app's screens, so they stand still while it only sleeps. */
    private fun letTheScreenMove(millis: Long) {
        val until = SystemClock.uptimeMillis() + millis
        do { compose.waitForIdle(); SystemClock.sleep(250) } while (SystemClock.uptimeMillis() < until)
    }

    private fun waitForPage(words: String, what: (AccessibilityNodeInfo) -> Boolean = { said(it).contains(words) }): AccessibilityNodeInfo {
        val until = SystemClock.uptimeMillis() + 200_000
        while (SystemClock.uptimeMillis() < until) {
            onPage(words, what)?.let { return it }
            // Another app's "isn't responding" would hide the page until someone answers it.
            onPage("Wait") { said(it) == "Wait" && it.isClickable }?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            letTheScreenMove(500)
        }
        shot("sky-missing")
        error("The sky page never showed: $words")
    }

    private val back = hasContentDescription("Back") and hasClickAction()
    /** The comment button on a post card, which opens the post. */
    private val openPost = hasContentDescription("comment", substring = true, ignoreCase = true) and hasClickAction()

    /** On screen as text, or only as what TalkBack says. */
    private fun showing(words: String): SemanticsMatcher = hasText(words, substring = true) or hasContentDescription(words, substring = true)

    private fun tab(name: String): SemanticsMatcher = hasText(name) and isSelectable()

    private fun waitFor(what: SemanticsMatcher) = compose.waitUntil(20_000) { compose.onAllNodes(what).fetchSemanticsNodes().isNotEmpty() }

    /** Presses the thing itself, wherever it lies: a sheet or the tab bar may cover the point a finger would hit. */
    private fun press(what: SemanticsMatcher) {
        waitFor(what)
        compose.onAllNodes(what).onFirst().performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun goBack() {
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        android.util.Log.i("KeepskyWalk", "at $name")
        compose.waitForIdle()
        // Photos and the globe are drawn off the main thread.
        SystemClock.sleep(2_500)
        val picture = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        val folder = File(app.getExternalFilesDir(null), "shots").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private class SampleTrips : ExternalResource() {
        override fun before() {
            // The app then stops everything that loops, such as a turning globe, which the test would wait for.
            shell("settings put global animator_duration_scale 0")
            InstrumentationRegistry.getArguments().getString("sky")?.let { SkyWeb.home = it }
            val flights = app.graph.flights
            flights.updateSettings { it.copy(onboarded = true, sampleTrips = true) }
            runBlocking {
                withTimeout(30_000) { flights.state.first { it.loaded && it.settings.onboarded && it.flights.isNotEmpty() } }
            }
        }

        override fun after() = shell("settings put global animator_duration_scale 1")

        private fun shell(command: String) {
            val answer = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
            ParcelFileDescriptor.AutoCloseInputStream(answer).use { it.readBytes() }
        }
    }

    private companion object {
        /** The sample trip that is always on its way. */
        const val IN_THE_AIR = "XX 12"
        /** A plane in the sky's list says how far away it is. */
        val LIST_ROW = Regex("""\d (km|mi)\b""")
        val app: KeepskyApp get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as KeepskyApp
    }
}
