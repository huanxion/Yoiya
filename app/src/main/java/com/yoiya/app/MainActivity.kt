package com.yoiya.app

import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.yoiya.app.ai.AiTranslateService
import com.yoiya.app.data.LocalDb
import com.yoiya.app.dict.DictionaryService
import com.yoiya.app.dict.FushiBlobReader
import com.yoiya.app.repo.YoiyaRepository
import com.yoiya.app.scrape.LyricsScraperService
import com.yoiya.ui.YoiyaApp
import com.yoiya.ui.platform.initYoiyaImageLoader
import com.yoiya.ui.state.AppStore
import com.yoiya.ui.state.NavTab
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : AppCompatActivity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var localDb: LocalDb
    private lateinit var blobReader: FushiBlobReader
    private lateinit var dictService: DictionaryService
    private lateinit var scraper: LyricsScraperService
    private lateinit var ai: AiTranslateService
    private lateinit var repository: YoiyaRepository
    private lateinit var appStore: AppStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initYoiyaImageLoader()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = AndroidColor.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = AndroidColor.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }

        val dataDir = File(filesDir, "data")
        localDb = LocalDb(dataDir)
        blobReader = FushiBlobReader(localDb.fushiDictsDir, localDb.dictsDir)
        dictService = DictionaryService(localDb, blobReader)
        scraper = LyricsScraperService(localDb)
        ai = AiTranslateService()
        repository = YoiyaRepository(
            localDb = localDb,
            blobReader = blobReader,
            dictService = dictService,
            scraper = scraper,
            ai = ai,
            runtimeLabel = "Android 原生 (CMP)"
        )
        appStore = AppStore(
            repository = repository,
            scope = scope
        )
        // Kick off atomic SQLite read on IO immediately in parallel with first Compose frame
        appStore.loadInitial()
        scope.launch(Dispatchers.IO) {
            com.yoiya.ui.platform.preloadAndroidLxgwFont(applicationContext)
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (appStore.overlayBackHandler?.invoke() == true) {
                    return
                }
                if (appStore.newSongOpen) {
                    val handled = appStore.newSongBackHandler?.invoke() ?: false
                    if (!handled) {
                        appStore.setNewSongModalOpen(false)
                    }
                    return
                }
                if (appStore.editorTarget != null) {
                    val handled = appStore.editorActions?.handleBack() ?: false
                    if (!handled) appStore.closeEditor()
                    return
                }
                if (appStore.tab != NavTab.Projects) {
                    appStore.selectTab(NavTab.Projects)
                    return
                }
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
                isEnabled = true
            }
        })

        setContent {
            YoiyaApp(
                store = appStore,
                onSystemBarStyleChanged = { surfaceColor, isDark ->
                    try {
                        window.decorView.setBackgroundColor(surfaceColor.toArgb())
                        val ctrl = WindowInsetsControllerCompat(window, window.decorView)
                        ctrl.isAppearanceLightStatusBars = !isDark
                        ctrl.isAppearanceLightNavigationBars = !isDark
                    } catch (_: Throwable) {
                    }
                }
            )
        }
    }

    override fun onDestroy() {
        scope.cancel()
        repository.stopLanHostServer()
        dictService.dictPool.closeAll()
        blobReader.closeAll()
        localDb.close()
        super.onDestroy()
    }
}
