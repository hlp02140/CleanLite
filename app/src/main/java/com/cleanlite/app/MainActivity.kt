package com.cleanlite.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cleanlite.app.scanner.InstalledAppResolver
import com.cleanlite.app.ui.AppActionConfirmDialog
import com.cleanlite.app.ui.AppDetailScreen
import com.cleanlite.app.ui.AppListScreen
import com.cleanlite.app.ui.DeleteConfirmDialog
import com.cleanlite.app.ui.DuplicatesScreen
import com.cleanlite.app.ui.FileListScreen
import com.cleanlite.app.ui.FilePreviewDialog
import com.cleanlite.app.ui.FolderListScreen
import com.cleanlite.app.ui.HomeScreen
import com.cleanlite.app.ui.StorageAnalysisScreen
import com.cleanlite.app.ui.theme.CleanLiteTheme
import com.cleanlite.app.vm.AppFilterMode
import com.cleanlite.app.vm.AppScreen
import com.cleanlite.app.vm.CleanerViewModel

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CleanLiteTheme {
                CleanLiteRoot(
                    onOpenAllFilesSettings = { openAllFilesAccessSettings() },
                    onOpenOwnAppSettings = { openOwnAppDetailsSettings() },
                    onOpenShizukuApp = { openShizukuManager() }
                )
            }
        }
    }

    private fun openOwnAppDetailsSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
        }
        try {
            startActivity(intent)
        } catch (_: Throwable) {
        }
    }

    private fun openAllFilesAccessSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:$packageName")
            }
            try {
                startActivity(intent)
            } catch (_: Throwable) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        }
    }

    private fun openShizukuManager(): Boolean {
        val launchIntent = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        return if (launchIntent != null) {
            startActivity(launchIntent)
            true
        } else {
            false
        }
    }
}

private const val GITHUB_REPO_URL = "https://github.com/hlp02140/CleanLite"

@Composable
private fun CleanLiteRoot(
    onOpenAllFilesSettings: () -> Unit,
    onOpenOwnAppSettings: () -> Unit,
    onOpenShizukuApp: () -> Boolean
) {
    val context = LocalContext.current
    val viewModel: CleanerViewModel = remember(context) {
        (context.applicationContext as CleanLiteApp).cleanerViewModel
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val legacyStorageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissionsAndStats()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    val appListPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.refreshAppInventory()
        } else {
            // If ROM doesn't prompt or user chose "never ask", jump directly to CleanLite permission settings
            viewModel.markPendingInventoryRefresh()
            onOpenOwnAppSettings()
        }
    }

    val ensureNotificationPermission = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissionsAndStats()
    }

    LaunchedEffect(state.bannerMessage) {
        val message = state.bannerMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            viewModel.consumeBannerMessage()
        }
    }

    BackHandler(
        enabled = state.screen != AppScreen.Home ||
            state.selectedPaths.isNotEmpty() ||
            state.previewFile != null ||
            state.showDeleteConfirm ||
            state.appActionConfirm != null
    ) {
        viewModel.navigateBack()
    }

    val requestStoragePermission = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            onOpenAllFilesSettings()
        } else {
            legacyStorageLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
            )
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (val screen = state.screen) {
                AppScreen.Home -> {
                    HomeScreen(
                        state = state,
                        onRequestStoragePermission = requestStoragePermission,
                        onRequestShizukuPermission = viewModel::requestShizukuPermission,
                        onOpenShizukuApp = {
                            if (!onOpenShizukuApp()) {
                                viewModel.refreshPermissionsAndStats()
                            }
                        },
                        onRefreshStatus = viewModel::refreshPermissionsAndStats,
                        onStartScan = {
                            ensureNotificationPermission()
                            viewModel.startScan()
                        },
                        onCancelScan = viewModel::cancelScan,
                        onToggleIncludeHidden = viewModel::toggleIncludeHidden,
                        onToggleEnableShizuku = viewModel::toggleEnableShizukuScan,
                        onOpenCategory = viewModel::openCategory,
                        onOpenFolder = viewModel::openFolder,
                        onOpenAllFolders = viewModel::openAllFolders,
                        onOpenDuplicates = {
                            ensureNotificationPermission()
                            viewModel.openDuplicates()
                        },
                        onResumeRunningDuplicates = viewModel::resumeRunningDuplicates,
                        onOpenAppList = viewModel::openAppList,
                        onOpenStorageAnalysis = viewModel::openStorageAnalysis,
                        onOpenFolderInFileManager = viewModel::openFolderInFileManager,
                        onOpenGitHub = { viewModel.openExternalUrl(GITHUB_REPO_URL) },
                        onCopyGitHub = {
                            viewModel.copyTextWithFeedback(GITHUB_REPO_URL, "已复制 GitHub 开源项目地址")
                        }
                    )
                }

                AppScreen.StorageAnalysis -> {
                    StorageAnalysisScreen(
                        state = state,
                        onBack = { viewModel.navigateBack() },
                        onStartScan = {
                            ensureNotificationPermission()
                            viewModel.startScan()
                        },
                        onOpenCategory = viewModel::openCategory,
                        onOpenFolder = viewModel::openFolder,
                        onOpenFolderInFileManager = viewModel::openFolderInFileManager,
                        onOpenApp = viewModel::openAppDetail,
                        onOpenSafeClean = viewModel::openSafeCleanFiles,
                        onOpenResiduals = { viewModel.openAppListWithMode(AppFilterMode.RESIDUAL_ONLY) },
                        onOpenDuplicates = {
                            ensureNotificationPermission()
                            viewModel.openDuplicates()
                        },
                        onOpenPreview = viewModel::openPreview
                    )
                }

                AppScreen.AllFolders -> {
                    FolderListScreen(
                        folders = state.folderSummaries,
                        searchQuery = state.searchQuery,
                        onSearchChange = viewModel::updateSearchQuery,
                        onBack = { viewModel.navigateBack() },
                        onOpenFolder = viewModel::openFolder,
                        onOpenInFileManager = viewModel::openFolderInFileManager
                    )
                }

                is AppScreen.Duplicates -> {
                    val dupSnap = state.duplicateSnapshotFor(screen.scopeAppKey)
                    val isScanningThisScope = state.duplicateProgress.isScanning &&
                        state.duplicateScopeKey.orEmpty() == screen.scopeAppKey.orEmpty()
                    DuplicatesScreen(
                        scopeTitle = screen.scopeTitle,
                        groups = dupSnap?.groups.orEmpty(),
                        isScanning = isScanningThisScope,
                        progress = state.duplicateProgress,
                        hasCompleted = dupSnap != null,
                        scannedAtMs = dupSnap?.scannedAtMs ?: 0L,
                        categoryFilter = state.duplicateCategoryFilter,
                        selectedPaths = state.selectedPaths,
                        onBack = { viewModel.navigateBack() },
                        onRescan = {
                            ensureNotificationPermission()
                            viewModel.startDuplicateScan(screen.scopeAppKey, screen.scopeTitle)
                        },
                        onCancelScan = viewModel::cancelDuplicateScan,
                        onSelectCategory = viewModel::setDuplicateCategoryFilter,
                        onSelectAllRedundant = viewModel::selectAllRedundantDuplicates,
                        onToggleSelect = viewModel::toggleSelect,
                        onClearSelection = viewModel::clearSelection,
                        onOpenPreview = viewModel::openPreview,
                        onOpenFolder = viewModel::openFolderInFileManager,
                        onRequestDelete = viewModel::requestDeleteSelected
                    )
                }

                AppScreen.AppList -> {
                    AppListScreen(
                        apps = state.appInventory,
                        isLoading = state.isLoadingApps,
                        isAppListRestricted = state.isAppListRestricted,
                        hasCompletedFullScan = state.hasCompletedScan,
                        filterMode = state.appFilterMode,
                        searchQuery = state.searchQuery,
                        onBack = { viewModel.navigateBack() },
                        onRefresh = viewModel::refreshAppInventory,
                        onRequestAppListPermission = {
                            try {
                                appListPermissionLauncher.launch(InstalledAppResolver.OEM_GET_INSTALLED_APPS_PERMISSION)
                            } catch (_: Throwable) {
                                onOpenOwnAppSettings()
                            }
                        },
                        onSelectFilter = viewModel::setAppFilterMode,
                        onSearchChange = viewModel::updateSearchQuery,
                        onOpenApp = viewModel::openAppDetail,
                        onOpenFolder = viewModel::openFolderInFileManager
                    )
                }

                is AppScreen.AppDetail -> {
                    val appEntry = state.appInventory.firstOrNull { it.appKey == screen.appKey }
                    if (appEntry != null) {
                        val isDupScanningThisApp = state.duplicateProgress.isScanning &&
                            state.duplicateScopeKey.orEmpty() == appEntry.appKey
                        val dupText = if (state.duplicateProgress.totalCandidates > 0) {
                            "${state.duplicateProgress.processedCandidates}/${state.duplicateProgress.totalCandidates}"
                        } else {
                            state.duplicateProgress.phaseLabel
                        }
                        AppDetailScreen(
                            appEntry = appEntry,
                            allFiles = state.allFiles,
                            searchQuery = state.searchQuery,
                            sortOption = state.sortOption,
                            groupByFolder = state.groupByFolder,
                            activeCategoryKey = state.activeFilterKey,
                            activeRiskFilter = state.activeRiskFilter,
                            activeChatOnly = state.activeChatOnly,
                            cachedDuplicateSnapshot = state.duplicateSnapshotFor(appEntry.appKey),
                            isDuplicateScanningThisApp = isDupScanningThisApp,
                            duplicateProgressText = dupText,
                            selectedPaths = state.selectedPaths,
                            onBack = { viewModel.navigateBack() },
                            onSearchChange = viewModel::updateSearchQuery,
                            onSortChange = viewModel::updateSortOption,
                            onToggleGroupByFolder = viewModel::toggleGroupByFolder,
                            onSelectCategoryChip = viewModel::setActiveFilterKey,
                            onSelectRiskFilter = viewModel::setActiveRiskFilter,
                            onToggleChatOnly = viewModel::toggleActiveChatOnly,
                            onToggleSelect = viewModel::toggleSelect,
                            onToggleSelectBatch = viewModel::toggleSelectBatch,
                            onClearSelection = viewModel::clearSelection,
                            onOpenPreview = viewModel::openPreview,
                            onOpenFolder = viewModel::openFolderInFileManager,
                            onCleanCache = { viewModel.requestCleanAppCache(appEntry) },
                            onOpenSystemSettings = { viewModel.openAppSystemSettings(appEntry.packageName) },
                            onDeepUninstall = { viewModel.requestDeepUninstall(appEntry) },
                            onCheckDuplicates = {
                                ensureNotificationPermission()
                                viewModel.openDuplicates(appEntry.appKey, appEntry.appName)
                            },
                            onRequestDelete = viewModel::requestDeleteSelected
                        )
                    }
                }

                is AppScreen.CategoryFiles,
                is AppScreen.FolderFiles,
                AppScreen.SafeCleanFiles -> {
                    FileListScreen(
                        screen = screen,
                        allFiles = state.allFiles,
                        searchQuery = state.searchQuery,
                        sortOption = state.sortOption,
                        groupByFolder = state.groupByFolder,
                        activeFilterKey = state.activeFilterKey,
                        activeRiskFilter = state.activeRiskFilter,
                        selectedPaths = state.selectedPaths,
                        onBack = { viewModel.navigateBack() },
                        onSearchChange = viewModel::updateSearchQuery,
                        onSortChange = viewModel::updateSortOption,
                        onToggleGroupByFolder = viewModel::toggleGroupByFolder,
                        onSelectFilterChip = viewModel::setActiveFilterKey,
                        onSelectRiskFilter = viewModel::setActiveRiskFilter,
                        onToggleSelect = viewModel::toggleSelect,
                        onToggleSelectBatch = viewModel::toggleSelectBatch,
                        onClearSelection = viewModel::clearSelection,
                        onOpenPreview = viewModel::openPreview,
                        onOpenFolderInFileManager = viewModel::openFolderInFileManager,
                        onRequestDelete = viewModel::requestDeleteSelected
                    )
                }
            }

            val previewFile = state.previewFile
            if (previewFile != null) {
                FilePreviewDialog(
                    file = previewFile,
                    detail = state.previewDetail,
                    isLoadingDetail = state.isLoadingPreview,
                    onDismiss = viewModel::closePreview,
                    onOpenExternal = { viewModel.openInSystemApp(previewFile) },
                    onOpenFolder = { viewModel.openFolderInFileManager(previewFile.relativeDir, previewFile.userId) },
                    onDeleteSingle = { viewModel.requestDeleteSingle(previewFile) },
                    onCopiedPath = {
                        viewModel.showBanner("已复制完整路径到剪贴板")
                    }
                )
            }

            val appAction = state.appActionConfirm
            if (appAction != null) {
                AppActionConfirmDialog(
                    action = appAction,
                    shizukuStatus = state.shizukuStatus,
                    onToggleIncludeShared = viewModel::toggleDeepUninstallIncludeShared,
                    onConfirm = viewModel::confirmAppAction,
                    onDismiss = viewModel::dismissAppActionConfirm
                )
            }

            if (state.showDeleteConfirm) {
                val targets = remember(state.allFiles, state.selectedPaths) {
                    state.allFiles.filter { it.path in state.selectedPaths }
                }
                if (targets.isNotEmpty()) {
                    DeleteConfirmDialog(
                        targets = targets,
                        onConfirm = viewModel::confirmDeleteSelected,
                        onDismiss = viewModel::dismissDeleteConfirm
                    )
                }
            }

            if (state.isDeleting) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(shape = MaterialTheme.shapes.medium, tonalElevation = 6.dp) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(12.dp))
                            Text(state.deletingLabel)
                        }
                    }
                }
            }
        }
    }
}
