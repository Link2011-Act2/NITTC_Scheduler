package jp.linkserver.nittcsc

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import jp.linkserver.nittcsc.data.AppDatabase
import jp.linkserver.nittcsc.data.SchedulerRepository
import jp.linkserver.nittcsc.data.UiDesignPreferences
import jp.linkserver.nittcsc.sync.LocalSyncManager
import jp.linkserver.nittcsc.sync.NearbySyncManager
import jp.linkserver.nittcsc.ui.NittcSchedulerApp
import jp.linkserver.nittcsc.ui.theme.AppTheme
import jp.linkserver.nittcsc.update.createAppUpdates
import jp.linkserver.nittcsc.viewmodel.SchedulerViewModel
import jp.linkserver.nittcsc.viewmodel.SchedulerViewModelFactory
import jp.linkserver.nittcsc.widget.WidgetUpdateWorker
import jp.linkserver.nittcsc.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val transferOpen = kotlinx.coroutines.flow.MutableStateFlow(0L)
    private val resumeRequests = kotlinx.coroutines.flow.MutableStateFlow(0L)
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == jp.linkserver.nittcsc.update.ApkUpdateProfile.ACTION_VIEW_TRANSFER) transferOpen.value++
    }

    private val viewModel: SchedulerViewModel by viewModels {
        val database = AppDatabase.getInstance(this)
        val repository = SchedulerRepository(database, UiDesignPreferences(this), applicationContext)
        val syncManager = LocalSyncManager(this, repository, database)
        val nearbySyncManager = NearbySyncManager(this, repository)
        SchedulerViewModelFactory(repository, syncManager, nearbySyncManager, if (BuildConfig.LEGACY) null else createAppUpdates(this))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A preserved Android 15 decor can otherwise fit system bars again on recreation.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        enableEdgeToEdge()
        if (savedInstanceState == null && intent.action == jp.linkserver.nittcsc.update.ApkUpdateProfile.ACTION_VIEW_TRANSFER) transferOpen.value++
        setContent {
            val uiDesignMode by viewModel.uiDesignMode.collectAsStateWithLifecycle()
            AppTheme(uiDesignMode = uiDesignMode) {
                val request by transferOpen.collectAsStateWithLifecycle()
                val resumed by resumeRequests.collectAsStateWithLifecycle()
                NittcSchedulerApp(viewModel = viewModel, openTransferRequest = request, resumeRequest = resumed)
            }
        }
        lifecycleScope.launch {
            val database = AppDatabase.getInstance(this@MainActivity)
            val store = jp.linkserver.nittcsc.data.AttachmentStore(this@MainActivity)
            database.invalidationTracker.createFlow("tasks", "plans").collect {
                store.collectGarbage(database)
            }
        }
        // WorkManager による定期ウィジェット更新をスケジュール
        WidgetUpdateWorker.schedule(this)
    }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        // Deliver preserved insets before Compose's first measure can clamp restored scroll.
        val content = findViewById<android.view.View>(android.R.id.content)
        ViewCompat.getRootWindowInsets(content)?.let { ViewCompat.dispatchApplyWindowInsets(content, it) }
    }

    override fun onStop() {
        if (BuildConfig.LEGACY) viewModel.stopNearbySync()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        resumeRequests.value++
        viewModel.checkForAppUpdates()
        // 年度切替を先に反映してから、ウィジェットと同期を更新する
        lifecycleScope.launch {
            viewModel.refreshAcademicYear()
            jp.linkserver.nittcsc.reminder.NotificationScheduleCoordinator.refresh(this@MainActivity)
            withContext(Dispatchers.IO) { WidgetUpdater.updateAll(this@MainActivity) }
            if (!BuildConfig.LEGACY) viewModel.runAutoSync()
        }
    }
}
