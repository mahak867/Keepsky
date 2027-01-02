package app.keepsky

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.keepsky.ui.settings.AppIcon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The app has to have exactly one way in on the home screen, whichever icon is chosen. */
@RunWith(AndroidJUnit4::class)
class AppIconTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val packages = context.packageManager
    private val ways get() = packages.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName), 0).map { it.activityInfo.name }
    private fun component(icon: AppIcon) = ComponentName(context.packageName, "app.keepsky.Icon${icon.name}")

    private fun turn(icon: AppIcon, on: Int) = packages.setComponentEnabledSetting(component(icon), on, PackageManager.DONT_KILL_APP)

    @Test fun oneWayInForEachIcon() {
        assertEquals(listOf("app.keepsky.IconDay"), ways)
        try {
            for (icon in AppIcon.entries) {
                turn(icon, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
                (AppIcon.entries - icon).forEach { turn(it, PackageManager.COMPONENT_ENABLED_STATE_DISABLED) }
                assertEquals(listOf("app.keepsky.Icon${icon.name}"), ways)
                assertEquals("it opens the app", "app.keepsky.Icon${icon.name}", packages.getLaunchIntentForPackage(context.packageName)?.component?.className)
                assertNotEquals("it has a picture", 0, packages.getActivityInfo(component(icon), 0).icon)
            }
        } finally {
            AppIcon.entries.forEach { turn(it, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) }
        }
    }
}
