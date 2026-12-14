package com.convocraft.app

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.convocraft.app.ai.DocumentProcessor
import com.convocraft.app.ai.NvidiaApiClient
import com.convocraft.app.ai.WebContextFetcher
import com.convocraft.app.data.backup.ChatBackupManager
import com.convocraft.app.data.chat.ChatStore
import com.convocraft.app.data.db.AppDatabase
import com.convocraft.app.data.prefs.AppPreferences
import com.convocraft.app.data.stats.ModelUsageTracker
import com.convocraft.app.updater.GitHubReleaseUpdater

class ConvoCraftApp : Application() {

    lateinit var container: AppContainer
        private set

    /** For one-off background work that should outlive any screen. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)

        // Move chats saved as files by older versions into the encrypted archive.
        appScope.launch { container.chatStore.importLegacyFiles() }

        // Initialize PdfBox-Android resources early (no-op if already initialized).
        DocumentProcessor.ensurePdfBoxInitialized(this)
    }
}

/**
 * Simple service locator for app-wide dependencies.
 * Keeps wiring explicit without requiring a DI framework.
 */
class AppContainer(application: Application) {
    val appPreferences: AppPreferences = AppPreferences.getInstance(application)
    val database: AppDatabase = AppDatabase.getInstance(application)
    val documentProcessor: DocumentProcessor = DocumentProcessor(application)
    val webContextFetcher: WebContextFetcher = WebContextFetcher()
    val nvidiaApiClient: NvidiaApiClient = NvidiaApiClient()
    val githubReleaseUpdater: GitHubReleaseUpdater = GitHubReleaseUpdater(application)
    val chatStore: ChatStore = ChatStore(
        context = application,
        chatDao = database.chatDao(),
        conversationDao = database.conversationDao(),
    )
    val usageTracker: ModelUsageTracker = ModelUsageTracker(database.statsDao())
    val backupManager: ChatBackupManager = ChatBackupManager(application, database)
}
