package app.keepsky

import android.app.Application
import android.content.Context
import app.keepsky.platform.Alerts
import app.keepsky.platform.Graph

class KeepskyApp : Application() {
    private val alerts by lazy { Alerts(this) }
    /** Built when something first needs it: a reminder going off doesn't. */
    val graph: Graph by lazy { Graph(this, alerts) }

    override fun onCreate() {
        super.onCreate()
        alerts.makeChannels()
    }
}

val Context.graph: Graph get() = (applicationContext as KeepskyApp).graph
