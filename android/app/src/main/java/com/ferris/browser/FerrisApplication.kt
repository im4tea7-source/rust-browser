package com.ferris.browser

import android.app.Application
import androidx.room.Room
import com.ferris.browser.data.AppDatabase
import com.ferris.browser.data.SettingsRepository
import com.ferris.browser.engine.ChromeBridge
import com.ferris.browser.engine.ExtensionEngine
import com.ferris.browser.engine.WebViewPool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

class FerrisApplication : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    lateinit var db: AppDatabase
        private set
    lateinit var settings: SettingsRepository
        private set
    lateinit var extensionEngine: ExtensionEngine
        private set
    lateinit var webViewPool: WebViewPool
        private set
    lateinit var chromeBridge: ChromeBridge
        private set

    override fun onCreate() {
        super.onCreate()
        db = Room.databaseBuilder(this, AppDatabase::class.java, "ferris.db")
            .fallbackToDestructiveMigration()
            // Ferris keeps only history/bookmarks/extensions (tiny tables) and queries them
            // directly from the UI layer, so main-thread access keeps the UI synchronous.
            .allowMainThreadQueries()
            .build()
        settings = SettingsRepository(this)
        extensionEngine = ExtensionEngine(this)
        webViewPool = WebViewPool(this)
        chromeBridge = ChromeBridge(
            extensionDao = db.extensionDao(),
            scope = appScope,
            currentUrlProvider = { "" }, // replaced per-activity via setter below
            storageDir = File(filesDir, "ext-storage").apply { mkdirs() },
        )
    }
}
