package com.convocraft.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.convocraft.app.ui.components.UpdateDialog
import com.convocraft.app.ui.navigation.AppTab
import com.convocraft.app.ui.screens.CoachScreen
import com.convocraft.app.ui.screens.HistoryScreen
import com.convocraft.app.ui.screens.SettingsScreen
import com.convocraft.app.ui.theme.ConvoCraftTheme
import com.convocraft.app.updater.DownloadState
import com.convocraft.app.viewmodel.CoachViewModel
import com.convocraft.app.viewmodel.CoachViewModelFactory
import com.convocraft.app.viewmodel.HistoryViewModel
import com.convocraft.app.viewmodel.HistoryViewModelFactory
import com.convocraft.app.viewmodel.ModelStatsViewModel
import com.convocraft.app.viewmodel.ChatBackupViewModel
import com.convocraft.app.viewmodel.ChatBackupViewModelFactory
import com.convocraft.app.ui.screens.ChatBackupSection
import com.convocraft.app.viewmodel.ModelStatsViewModelFactory
import com.convocraft.app.ui.screens.ModelStatsScreen
import com.convocraft.app.viewmodel.SettingsViewModel
import com.convocraft.app.viewmodel.SettingsViewModelFactory

data class IncomingShare(
    val text: String? = null,
    val imageUris: List<Uri> = emptyList(),
    val pdfUris: List<Uri> = emptyList(),
    val id: Long = System.currentTimeMillis(),
) {
    val isEmpty: Boolean get() = text.isNullOrBlank() && imageUris.isEmpty() && pdfUris.isEmpty()
}

class MainActivity : ComponentActivity() {

    private val incomingShareState = mutableStateOf<IncomingShare?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        incomingShareState.value = parseShareIntent(intent)
        setContent {
            val app = LocalContext.current.applicationContext as ConvoCraftApp
            ConvoCraftTheme {
                ConvoCraftAppRoot(
                    app = app,
                    incomingShare = incomingShareState.value,
                    onShareConsumed = { incomingShareState.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingShareState.value = parseShareIntent(intent)
    }

    private fun parseShareIntent(intent: Intent?): IncomingShare? {
        if (intent == null) return null
        val action = intent.action ?: return null
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return null

        val type = intent.type.orEmpty()
        val textParts = mutableListOf<String>()

        // Subject/title (sometimes shared by apps).
        intent.getStringExtra(Intent.EXTRA_SUBJECT)?.takeIf { it.isNotBlank() }?.let { textParts += it.trim() }

        when (action) {
            Intent.ACTION_SEND -> {
                if (type.startsWith("text/") || type == "*/*" || type.isBlank()) {
                    intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let { textParts += it.trim() }
                } else {
                    // Some apps send both text and a stream.
                    intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let { textParts += it.trim() }
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                intent.getCharSequenceArrayListExtra(Intent.EXTRA_TEXT)
                    ?.mapNotNull { it?.toString()?.trim() }
                    ?.filter { it.isNotBlank() }
                    ?.let { textParts += it }
            }
        }

        val imageUris = mutableListOf<Uri>()
        val pdfUris = mutableListOf<Uri>()

        when (action) {
            Intent.ACTION_SEND -> {
                val streamUri = getParcelableUri(intent, Intent.EXTRA_STREAM)
                if (streamUri != null) {
                    classifyUri(streamUri, type, imageUris, pdfUris)
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val streams = getParcelableUriList(intent, Intent.EXTRA_STREAM)
                streams.forEach { uri -> classifyUri(uri, type, imageUris, pdfUris) }
            }
        }

        // Also handle the case where a PDF is shared as text/plain? unlikely, but be safe.
        val combinedText = textParts.distinct().joinToString("\n\n").trim().ifBlank { null }

        val share = IncomingShare(
            text = combinedText,
            imageUris = imageUris.distinct(),
            pdfUris = pdfUris.distinct(),
        )
        return if (share.isEmpty) null else share
    }

    private fun classifyUri(uri: Uri, fallbackMime: String, images: MutableList<Uri>, pdfs: MutableList<Uri>) {
        val mime = (contentResolver.getType(uri) ?: fallbackMime).lowercase()
        when {
            mime.startsWith("image/") -> images += uri
            mime == "application/pdf" -> pdfs += uri
            mime.startsWith("text/") -> {
                // Try to read as plain text if it's a text file share.
                // We ignore here; text files are rare for this flow.
            }
            else -> {
                // Best-effort by extension.
                val name = uri.lastPathSegment.orEmpty().lowercase()
                when {
                    name.endsWith(".pdf") -> pdfs += uri
                    name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png") ||
                        name.endsWith(".webp") || name.endsWith(".heic") -> images += uri
                    else -> {
                        // Unknown binary; ignore rather than crash.
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun getParcelableUri(intent: Intent, key: String): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(key, Uri::class.java)
        } else {
            intent.getParcelableExtra(key)
        }
    }

    @Suppress("DEPRECATION")
    private fun getParcelableUriList(intent: Intent, key: String): List<Uri> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(key, Uri::class.java) ?: emptyList()
        } else {
            (intent.getParcelableArrayListExtra<Uri>(key) ?: emptyList())
        }
    }
}

@Composable
private fun ConvoCraftAppRoot(
    app: ConvoCraftApp,
    incomingShare: IncomingShare?,
    onShareConsumed: () -> Unit,
) {
    val container = app.container
    val navController = rememberNavController()
    var selectedTabRoute by remember { mutableStateOf(AppTab.COACH.route) }

    val coachViewModel: CoachViewModel = viewModel(
        factory = CoachViewModelFactory(
            appPreferences = container.appPreferences,
            documentProcessor = container.documentProcessor,
            webContextFetcher = container.webContextFetcher,
            nvidiaApiClient = container.nvidiaApiClient,
            conversationDao = container.database.conversationDao(),
            personaDao = container.database.personaDao(),
            chatStore = container.chatStore,
            usageTracker = container.usageTracker,
        ),
    )
    val historyViewModel: HistoryViewModel = viewModel(
        factory = HistoryViewModelFactory(
            conversationDao = container.database.conversationDao(),
        ),
    )
    val modelStatsViewModel: ModelStatsViewModel = viewModel(
        factory = ModelStatsViewModelFactory(statsDao = container.database.statsDao()),
    )
    val backupViewModel: ChatBackupViewModel = viewModel(
        factory = ChatBackupViewModelFactory(container.backupManager),
    )
    val settingsViewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModelFactory(
            appPreferences = container.appPreferences,
            nvidiaApiClient = container.nvidiaApiClient,
            updater = container.githubReleaseUpdater,
        ),
    )

    val context = LocalContext.current
    val settingsUiState by settingsViewModel.uiState.collectAsStateWithLifecycle()

    // Throttled automatic update check once every 24 hours on launch.
    LaunchedEffect(Unit) {
        val currentSettings = container.appPreferences.getSettings()
        val now = System.currentTimeMillis()
        val oneDayMs = 24L * 60L * 60L * 1000L
        if (container.githubReleaseUpdater.isConfigured() &&
            (now - currentSettings.lastUpdateCheckMs) >= oneDayMs
        ) {
            settingsViewModel.checkForUpdates(manual = false)
        }
    }

    if (settingsUiState.showUpdateDialog && settingsUiState.availableUpdate != null) {
        val updater = settingsViewModel.getUpdater()
        val release = settingsUiState.availableUpdate!!
        UpdateDialog(
            currentVersion = BuildConfig.VERSION_NAME,
            release = release,
            downloadState = settingsUiState.updateDownloadState,
            onDownload = settingsViewModel::downloadUpdate,
            onInstall = {
                val file = settingsUiState.downloadedApk
                    ?: (settingsUiState.updateDownloadState as? DownloadState.Completed)?.apkFile
                if (file != null) {
                    if (!updater.canInstallPackages()) {
                        context.startActivity(updater.unknownAppSourcesIntent())
                    } else {
                        context.startActivity(updater.installApk(file))
                    }
                }
            },
            onOpenReleasePage = {
                val targetUrl = release.htmlUrl.ifBlank { updater.releasesPageUrl() }
                context.startActivity(updater.openUrlIntent(targetUrl))
            },
            onDismiss = settingsViewModel::dismissUpdateDialog,
        )
    }

    // Consume share intents from the system share sheet.
    LaunchedEffect(incomingShare?.id) {
        val share = incomingShare ?: return@LaunchedEffect
        if (!share.isEmpty) {
            coachViewModel.consumeSharedContent(
                text = share.text,
                imageUris = share.imageUris,
                pdfUris = share.pdfUris,
            )
            navController.navigate(AppTab.COACH.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
            selectedTabRoute = AppTab.COACH.route
        }
        onShareConsumed()
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: AppTab.COACH.route

    Scaffold(
        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar {
                AppTab.entries.forEach { tab ->
                    val selected = currentRoute == tab.route
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            if (currentRoute != tab.route) {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                                selectedTabRoute = tab.route
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label,
                            )
                        },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = AppTab.COACH.route,
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            composable(AppTab.COACH.route) {
                val state by coachViewModel.uiState.collectAsStateWithLifecycle()
                CoachScreen(
                    state = state,
                    onModeSelected = coachViewModel::onModeSelected,
                    onInputTextChanged = coachViewModel::onInputTextChanged,
                    onContextNoteChanged = coachViewModel::onContextNoteChanged,
                    onTonePresetSelected = coachViewModel::onTonePresetSelected,
                    onWarmthChanged = coachViewModel::onWarmthChanged,
                    onDirectnessChanged = coachViewModel::onDirectnessChanged,
                    onLengthChanged = coachViewModel::onLengthChanged,
                    onPlayfulnessChanged = coachViewModel::onPlayfulnessChanged,
                    onToggleContextField = coachViewModel::toggleContextField,
                    onAddImage = coachViewModel::addImageAttachment,
                    onAddPdf = coachViewModel::addPdfAttachment,
                    onAddLink = coachViewModel::addWebLink,
                    onToggleWebSearch = coachViewModel::toggleWebSearch,
                    onWebSearchQueryChanged = coachViewModel::onWebSearchQueryChanged,
                    onRemoveAttachment = coachViewModel::removeAttachment,
                    onGenerate = coachViewModel::generateReplies,
                    onRefine = coachViewModel::refineReply,
                    onClear = coachViewModel::clearDraft,
                    onClearError = coachViewModel::clearError,
                    onClearInfo = coachViewModel::clearInfo,
                    chat = coachViewModel,
                )
            }

            composable(AppTab.HISTORY.route) {
                val historyUiState by historyViewModel.uiState.collectAsStateWithLifecycle()
                val sessions by historyViewModel.sessions.collectAsStateWithLifecycle()
                HistoryScreen(
                    uiState = historyUiState,
                    sessions = sessions,
                    onQueryChanged = historyViewModel::onQueryChanged,
                    onToggleFavoritesOnly = historyViewModel::toggleFavoritesOnly,
                    onToggleFavorite = { item -> historyViewModel.toggleFavorite(item.session) },
                    onDelete = historyViewModel::deleteSession,
                    onContinueSession = { sessionId ->
                        coachViewModel.loadSession(sessionId)
                        navController.navigate(AppTab.COACH.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }

            composable(AppTab.MODELS.route) {
                val statsState by modelStatsViewModel.uiState.collectAsStateWithLifecycle()
                ModelStatsScreen(
                    state = statsState,
                    onRangeSelected = modelStatsViewModel::selectRange,
                )
            }

            composable(AppTab.SETTINGS.route) {
                val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
                SettingsScreen(
                    settings = settings,
                    uiState = settingsUiState,
                    updater = settingsViewModel.getUpdater(),
                    onApiKeyInputChanged = settingsViewModel::onApiKeyInputChanged,
                    onToggleApiKeyVisibility = settingsViewModel::toggleApiKeyVisibility,
                    onSaveApiKey = settingsViewModel::saveApiKey,
                    onClearApiKey = settingsViewModel::clearApiKey,
                    onTestConnection = settingsViewModel::testConnection,
                    onTextModelChanged = settingsViewModel::setTextModel,
                    onVisionModelChanged = settingsViewModel::setVisionModel,
                    onFallbackModelChanged = settingsViewModel::setFallbackTextModel,
                    onModelApiKeyChanged = settingsViewModel::onModelApiKeyChanged,
                    onToggleModelApiKeyVisibility = settingsViewModel::toggleModelApiKeyVisibility,
                    onSaveModelApiKey = settingsViewModel::saveModelApiKey,
                    onTestModelConnection = settingsViewModel::testModelConnection,
                    onResetModelDefaults = settingsViewModel::resetModelDefaults,
                    onFastModeChanged = settingsViewModel::setFastMode,
                    onRedactPiiChanged = settingsViewModel::setRedactPii,
                    onCheckForUpdates = { settingsViewModel.checkForUpdates(manual = true) },
                    onOpenUpdateDialog = settingsViewModel::openUpdateDialog,
                    backupSection = {
                        val backupState by backupViewModel.uiState.collectAsStateWithLifecycle()
                        ChatBackupSection(
                            state = backupState,
                            onExport = backupViewModel::export,
                            onImport = backupViewModel::import,
                        )
                    },
                )
            }
        }
    }
}
