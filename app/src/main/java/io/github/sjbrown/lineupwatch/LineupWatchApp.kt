package io.github.sjbrown.lineupwatch

import android.app.Application
import android.content.Context

class LineupWatchApp : Application() {
    /** Everything goes through this one object. Tests replace it. */
    lateinit var watcher: Watcher

    override fun onCreate() {
        super.onCreate()
        watcher = Watcher(this, Store(this, KeystoreVault()))
    }
}

val Context.watcher get() = (applicationContext as LineupWatchApp).watcher
