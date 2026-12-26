package com.ferris.browser

import android.app.Application
import androidx.room.Room
import com.ferris.browser.data.AppDatabase
import com.ferris.browser.data.SettingsRepository
import com.ferris.browser.engine.ChromeBridge
import com.ferris.browser.engine.ExtensionEngine
import com.ferris.browser.engine.ExtensionStorage
import com.ferris.browser.engine.FilterLists
import com.ferris.browser.engine.RequestBlocker
import com.ferris.browser.engine.WebViewPool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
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
    lateinit var extensionStorage: ExtensionStorage
        private set
    lateinit var requestBlocker: RequestBlocker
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
        // Never leave the app without a launcher entry after an icon switch.
        com.ferris.browser.engine.LauncherIcon.ensureLaunchable(this)
        extensionEngine = ExtensionEngine(this)
        requestBlocker = RequestBlocker(File(filesDir, "dnr-rules").apply { mkdirs() })
        webViewPool = WebViewPool(this)
        extensionStorage = ExtensionStorage(
            dir = File(filesDir, "ext-storage").apply { mkdirs() },
            scope = appScope,
        )
        requestBlocker.load()
        // Built-in EasyList subset: compiled once at startup by the Rust core.
        appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val started = System.currentTimeMillis()
            val st = FilterLists.load(this@FerrisApplication, enabled = true)
            requestBlocker.noteFilterRules(st.networkRules)
            android.util.Log.i(
                "RRF",
                "filters: ${st.networkRules} network / ${st.cosmeticRules} cosmetic " +
                    "(${st.source}) in ${System.currentTimeMillis() - started}ms",
            )
        }
        chromeBridge = ChromeBridge(
            scope = appScope,
            currentUrlProvider = { "" }, // replaced per-activity via setter below
            storage = extensionStorage,
        )
    }
}
