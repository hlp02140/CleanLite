package com.cleanlite.app.vm

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cleanlite.app.CleanLiteApp
import com.cleanlite.app.model.AppStorageEntry
import com.cleanlite.app.model.CategorySummary
import com.cleanlite.app.model.DeleteReport
import com.cleanlite.app.model.DuplicateGroup
import com.cleanlite.app.model.DuplicateScanProgress
import com.cleanlite.app.model.FileCategory
import com.cleanlite.app.model.FolderAreaSummary
import com.cleanlite.app.model.RiskLevel
import com.cleanlite.app.model.ScanProgress
import com.cleanlite.app.model.ScannedFile
import com.cleanlite.app.model.ShizukuStatus
import com.cleanlite.app.model.SortOption
import com.cleanlite.app.model.StorageStats
import com.cleanlite.app.service.ScanForegroundService
import com.cleanlite.app.util.FileDetailInfo
import com.cleanlite.app.util.FileOpener
import com.cleanlite.app.util.Formatters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface AppScreen {
    data object Home : AppScreen
    data object AllFolders : AppScreen
    data object StorageAnalysis : AppScreen
    data object SafeCleanFiles : AppScreen
    data class Duplicates(
        val scopeAppKey: String? = null,
        val scopeTitle: String? = null
    ) : AppScreen
    data object AppList : AppScreen
    data class AppDetail(val appKey: String) : AppScreen
    data class CategoryFiles(val category: FileCategory) : AppScreen
    data class FolderFiles(val areaKey: String, val areaLabel: String, val userId: Int = 0) : AppScreen
}

enum class AppFilterMode(val label: String) {
    HAS_FILES("有产生文件"),
    CLONE_APPS("应用分身"),
    USER_APPS("用户应用"),
    SYSTEM_APPS("系统应用"),
    RESIDUAL_ONLY("已卸载残留")
}

sealed interface AppActionConfirm {
    data class CleanCache(
        val app: AppStorageEntry,
        val cacheFiles: List<ScannedFile>
    ) : AppActionConfirm

    data class DeepUninstall(
        val app: AppStorageEntry,
        val externalDataFiles: List<ScannedFile>,
        val sharedMediaFiles: List<ScannedFile>,
        val includeSharedMedia: Boolean = false
    ) : AppActionConfirm
}

data class CleanerUiState(
    val screen: AppScreen = AppScreen.Home,
    val hasStoragePermission: Boolean = false,
    val shizukuStatus: ShizukuStatus = ShizukuStatus.NOT_RUNNING,
    val includeHidden: Boolean = true,
    val enableShizukuScan: Boolean = true,
    val storageStats: StorageStats = StorageStats(),
    val scanProgress: ScanProgress = ScanProgress(),
    val hasCompletedScan: Boolean = false,
    val allFiles: List<ScannedFile> = emptyList(),
    val categorySummaries: List<CategorySummary> = FileCategory.entries.map { CategorySummary(it, 0, 0L) },
    val folderSummaries: List<FolderAreaSummary> = emptyList(),
    val duplicateProgress: DuplicateScanProgress = DuplicateScanProgress(),
    val hasCompletedDuplicateScan: Boolean = false,
    val duplicateScopeKey: String? = null,
    val duplicateScopeTitle: String? = null,
    val duplicateGroups: List<DuplicateGroup> = emptyList(),
    val duplicateCategoryFilter: FileCategory? = null,
    val appInventory: List<AppStorageEntry> = emptyList(),
    val isAppListRestricted: Boolean = false,
    val isLoadingApps: Boolean = false,
    val appFilterMode: AppFilterMode = AppFilterMode.HAS_FILES,
    val searchQuery: String = "",
    val sortOption: SortOption = SortOption.SIZE_DESC,
    val groupByFolder: Boolean = true,
    val activeFilterKey: String? = null,
    val activeRiskFilter: RiskLevel? = null,
    val activeChatOnly: Boolean = false,
    val selectedPaths: Set<String> = emptySet(),
    val previewFile: ScannedFile? = null,
    val previewDetail: FileDetailInfo? = null,
    val isLoadingPreview: Boolean = false,
    val showDeleteConfirm: Boolean = false,
    val appActionConfirm: AppActionConfirm? = null,
    val isDeleting: Boolean = false,
    val deletingLabel: String = "正在永久删除选中文件...",
    val bannerMessage: String? = null,
    val lastDeleteReport: DeleteReport? = null
)

class CleanerViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as CleanLiteApp
    private val scanner = app.storageScanner
    private val duplicateScanner = app.duplicateScanner
    private val appInventoryScanner = app.appInventoryScanner
    private val shizuku = app.shizukuBridge

    private val _uiState = MutableStateFlow(CleanerUiState())
    val uiState: StateFlow<CleanerUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null
    private var duplicateJob: Job? = null
    private var previewJob: Job? = null

    init {
        refreshPermissionsAndStats()
        viewModelScope.launch {
            shizuku.status.collect { status ->
                _uiState.update { it.copy(shizukuStatus = status) }
            }
        }
    }

    fun refreshPermissionsAndStats() {
        val granted = checkStoragePermission()
        val stats = scanner.getStorageStats()
        val shizukuStatus = shizuku.refreshStatus()
        _uiState.update {
            it.copy(
                hasStoragePermission = granted,
                storageStats = stats,
                shizukuStatus = shizukuStatus
            )
        }
        val currentScreen = _uiState.value.screen
        if (currentScreen == AppScreen.AppList || currentScreen is AppScreen.AppDetail) {
            refreshAppInventory()
        }
    }

    fun requestShizukuPermission() {
        val alreadyGranted = shizuku.requestPermission()
        if (alreadyGranted) {
            _uiState.update { it.copy(bannerMessage = "Shizuku 已授权，重新扫描即可穿透 Android/data 与应用分身目录") }
        }
    }

    fun toggleIncludeHidden(enabled: Boolean) {
        _uiState.update { it.copy(includeHidden = enabled) }
    }

    fun toggleEnableShizukuScan(enabled: Boolean) {
        _uiState.update { it.copy(enableShizukuScan = enabled) }
    }

    fun startScan() {
        refreshPermissionsAndStats()
        if (!_uiState.value.hasStoragePermission) {
            _uiState.update { it.copy(bannerMessage = "请先授予「所有文件访问权限」再开始全量扫描") }
            return
        }

        scanJob?.cancel()
        duplicateJob?.cancel()
        ScanForegroundService.start(app, "全盘清 · 后台全量扫描", "正在扫描内部存储与分身目录...")

        scanJob = viewModelScope.launch {
            try {
                val includeHidden = _uiState.value.includeHidden
                val useShizuku = _uiState.value.enableShizukuScan
                val scanned = scanner.scanAll(
                    includeHidden = includeHidden,
                    enableShizukuScan = useShizuku
                ) { progress ->
                    _uiState.update { it.copy(scanProgress = progress) }
                    if (progress.isScanning) {
                        ScanForegroundService.updateProgress(
                            context = app,
                            title = "全盘清 · ${progress.phaseLabel}",
                            text = "已检出 ${progress.scannedFiles} 项 · ${Formatters.formatBytes(progress.scannedBytes)}",
                            current = 0,
                            max = 0,
                            indeterminate = true
                        )
                    }
                }
                val (categories, folders) = withContext(Dispatchers.Default) {
                    buildSummaries(scanned)
                }
                val inventory = appInventoryScanner.buildAppInventory(scanned)
                val stats = scanner.getStorageStats()
                val totalBytes = categories.sumOf { it.totalBytes }
                _uiState.update {
                    it.copy(
                        allFiles = scanned,
                        categorySummaries = categories,
                        folderSummaries = folders,
                        appInventory = inventory.entries,
                        isAppListRestricted = inventory.isAppListRestricted,
                        storageStats = stats,
                        hasCompletedScan = true,
                        hasCompletedDuplicateScan = false,
                        duplicateScopeKey = null,
                        duplicateScopeTitle = null,
                        duplicateGroups = emptyList(),
                        selectedPaths = emptySet(),
                        lastDeleteReport = null
                    )
                }
                stopForegroundIfIdle(
                    completionTitle = "全盘扫描完成",
                    completionText = "共检出 ${scanned.size} 个文件（${Formatters.formatBytes(totalBytes)}），点击查看结果"
                )
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        scanProgress = it.scanProgress.copy(isScanning = false, phaseLabel = "已停止扫描")
                    )
                }
                stopForegroundIfIdle()
            } catch (e: Throwable) {
                _uiState.update {
                    it.copy(
                        scanProgress = it.scanProgress.copy(isScanning = false, phaseLabel = "扫描中断"),
                        bannerMessage = "扫描失败：${e.message ?: "未知错误"}"
                    )
                }
                stopForegroundIfIdle()
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
    }

    // ---- Background-Persistent Duplicate Finder (Full-disk or Single-App/Clone scoped) ----

    fun openDuplicates(scopeAppKey: String? = null, scopeTitle: String? = null) {
        if (!_uiState.value.hasCompletedScan) {
            showBanner("请先点击「开始全量扫描」，完成后即可查重")
            return
        }
        val state = _uiState.value
        val sameScopeScanning = state.duplicateProgress.isScanning && state.duplicateScopeKey == scopeAppKey
        val sameScopeCompleted = state.hasCompletedDuplicateScan && state.duplicateScopeKey == scopeAppKey

        if (sameScopeScanning) {
            // Re-attach cleanly to the live background scan without resetting progress!
            _uiState.update {
                it.copy(screen = AppScreen.Duplicates(scopeAppKey, scopeTitle))
            }
            return
        }

        if (sameScopeCompleted) {
            _uiState.update {
                it.copy(
                    screen = AppScreen.Duplicates(scopeAppKey, scopeTitle),
                    duplicateCategoryFilter = null
                )
            }
            if (_uiState.value.selectedPaths.isEmpty() && state.duplicateGroups.isNotEmpty()) {
                selectAllRedundantDuplicates(null)
            }
            return
        }

        // Start fresh scan for this scope
        _uiState.update {
            it.copy(
                screen = AppScreen.Duplicates(scopeAppKey, scopeTitle),
                duplicateCategoryFilter = null,
                selectedPaths = emptySet(),
                duplicateGroups = emptyList(),
                hasCompletedDuplicateScan = false
            )
        }
        startDuplicateScan(scopeAppKey, scopeTitle)
    }

    fun resumeRunningDuplicates() {
        val state = _uiState.value
        if (state.duplicateProgress.isScanning || state.hasCompletedDuplicateScan) {
            _uiState.update {
                it.copy(screen = AppScreen.Duplicates(state.duplicateScopeKey, state.duplicateScopeTitle))
            }
        }
    }

    fun startDuplicateScan(
        scopeAppKey: String? = (_uiState.value.screen as? AppScreen.Duplicates)?.scopeAppKey,
        scopeTitle: String? = (_uiState.value.screen as? AppScreen.Duplicates)?.scopeTitle
    ) {
        val all = _uiState.value.allFiles
        val sourceFiles = if (scopeAppKey.isNullOrBlank()) {
            all
        } else {
            all.filter { it.ownerAppKey == scopeAppKey }
        }
        if (sourceFiles.isEmpty()) {
            _uiState.update {
                it.copy(
                    duplicateScopeKey = scopeAppKey,
                    duplicateScopeTitle = scopeTitle,
                    duplicateGroups = emptyList(),
                    hasCompletedDuplicateScan = true,
                    duplicateProgress = DuplicateScanProgress(isScanning = false, phaseLabel = "查重完成")
                )
            }
            return
        }

        val notifTitle = if (scopeTitle.isNullOrBlank()) {
            "全盘清 · 后台重复文件查重"
        } else {
            "全盘清 · 正在查重「$scopeTitle」"
        }

        duplicateJob?.cancel()
        ScanForegroundService.start(app, notifTitle, "正在按文件体积与 SHA-256 精确比对...")

        duplicateJob = viewModelScope.launch {
            try {
                _uiState.update {
                    it.copy(
                        duplicateScopeKey = scopeAppKey,
                        duplicateScopeTitle = scopeTitle,
                        hasCompletedDuplicateScan = false,
                        duplicateGroups = emptyList()
                    )
                }
                val groups = duplicateScanner.findDuplicates(sourceFiles) { progress ->
                    _uiState.update { it.copy(duplicateProgress = progress) }
                    if (progress.isScanning) {
                        val hasTotal = progress.totalCandidates > 0
                        val text = if (hasTotal) {
                            "${progress.phaseLabel} (${progress.processedCandidates}/${progress.totalCandidates})"
                        } else {
                            progress.phaseLabel
                        }
                        ScanForegroundService.updateProgress(
                            context = app,
                            title = notifTitle,
                            text = text,
                            current = progress.processedCandidates,
                            max = progress.totalCandidates,
                            indeterminate = !hasTotal
                        )
                    }
                }
                val defaultRedundant = groups.flatMap { g ->
                    g.files.filter { it.path != g.keepPath }.map { it.path }
                }.toSet()
                val reclaimBytes = groups.sumOf { it.reclaimableBytes }
                _uiState.update {
                    it.copy(
                        duplicateScopeKey = scopeAppKey,
                        duplicateScopeTitle = scopeTitle,
                        duplicateGroups = groups,
                        hasCompletedDuplicateScan = true,
                        selectedPaths = if (it.screen is AppScreen.Duplicates) defaultRedundant else it.selectedPaths
                    )
                }
                val doneLabel = if (groups.isEmpty()) {
                    "未发现完全相同的重复文件"
                } else {
                    "发现 ${groups.size} 组重复文件，可一键释放 ${Formatters.formatBytes(reclaimBytes)}"
                }
                stopForegroundIfIdle(
                    completionTitle = if (scopeTitle.isNullOrBlank()) "重复文件查重完成" else "「$scopeTitle」查重完成",
                    completionText = doneLabel
                )
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(duplicateProgress = it.duplicateProgress.copy(isScanning = false, phaseLabel = "已停止查重"))
                }
                stopForegroundIfIdle()
            } catch (e: Throwable) {
                _uiState.update {
                    it.copy(
                        duplicateProgress = it.duplicateProgress.copy(isScanning = false, phaseLabel = "查重中断"),
                        bannerMessage = "查重失败：${e.message ?: "未知错误"}"
                    )
                }
                stopForegroundIfIdle()
            }
        }
    }

    fun cancelDuplicateScan() {
        duplicateJob?.cancel()
    }

    fun setDuplicateCategoryFilter(category: FileCategory?) {
        _uiState.update { it.copy(duplicateCategoryFilter = category) }
    }

    fun selectAllRedundantDuplicates(categoryFilter: FileCategory?) {
        val groups = _uiState.value.duplicateGroups.let { list ->
            if (categoryFilter == null) list else list.filter { it.category == categoryFilter }
        }
        val redundant = groups.flatMap { g ->
            g.files.filter { it.path != g.keepPath }.map { it.path }
        }.toSet()
        _uiState.update { it.copy(selectedPaths = redundant) }
    }

    private fun stopForegroundIfIdle(completionTitle: String? = null, completionText: String? = null) {
        val state = _uiState.value
        val stillBusy = state.scanProgress.isScanning || state.duplicateProgress.isScanning
        if (!stillBusy) {
            ScanForegroundService.stop(app, completionTitle, completionText)
        }
    }

    // ---- Full App Scanner & Per-App / Clone Cleanup ----

    fun openAppList() {
        _uiState.update {
            it.copy(
                screen = AppScreen.AppList,
                searchQuery = "",
                selectedPaths = emptySet()
            )
        }
        refreshAppInventory()
    }

    fun refreshAppInventory() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingApps = true) }
            val inventory = appInventoryScanner.buildAppInventory(_uiState.value.allFiles)
            _uiState.update {
                it.copy(
                    appInventory = inventory.entries,
                    isAppListRestricted = inventory.isAppListRestricted,
                    isLoadingApps = false
                )
            }
        }
    }

    fun setAppFilterMode(mode: AppFilterMode) {
        _uiState.update { it.copy(appFilterMode = mode) }
    }

    fun openAppDetail(appKey: String) {
        _uiState.update {
            it.copy(
                screen = AppScreen.AppDetail(appKey),
                searchQuery = "",
                activeFilterKey = null,
                activeRiskFilter = null,
                activeChatOnly = false,
                selectedPaths = emptySet(),
                groupByFolder = true
            )
        }
    }

    fun toggleActiveChatOnly() {
        _uiState.update { it.copy(activeChatOnly = !it.activeChatOnly) }
    }

    fun requestCleanAppCache(appEntry: AppStorageEntry) {
        val cacheFiles = _uiState.value.allFiles.filter {
            it.ownerAppKey == appEntry.appKey && it.advice.level == RiskLevel.SAFE_CLEAN
        }
        _uiState.update {
            it.copy(appActionConfirm = AppActionConfirm.CleanCache(appEntry, cacheFiles))
        }
    }

    fun requestDeepUninstall(appEntry: AppStorageEntry) {
        val appFiles = _uiState.value.allFiles.filter { it.ownerAppKey == appEntry.appKey }
        val (externalData, sharedMedia) = appFiles.partition {
            it.relativeDir.startsWith("Android/data/", ignoreCase = true) ||
                it.relativeDir.startsWith("Android/obb/", ignoreCase = true) ||
                it.relativeDir.startsWith("Android/media/", ignoreCase = true)
        }
        _uiState.update {
            it.copy(
                appActionConfirm = AppActionConfirm.DeepUninstall(
                    app = appEntry,
                    externalDataFiles = externalData,
                    sharedMediaFiles = sharedMedia,
                    includeSharedMedia = false
                )
            )
        }
    }

    fun toggleDeepUninstallIncludeShared(include: Boolean) {
        _uiState.update { state ->
            val current = state.appActionConfirm
            if (current is AppActionConfirm.DeepUninstall) {
                state.copy(appActionConfirm = current.copy(includeSharedMedia = include))
            } else {
                state
            }
        }
    }

    fun dismissAppActionConfirm() {
        _uiState.update { it.copy(appActionConfirm = null) }
    }

    fun confirmAppAction() {
        val action = _uiState.value.appActionConfirm ?: return
        _uiState.update { it.copy(appActionConfirm = null) }

        when (action) {
            is AppActionConfirm.CleanCache -> executeCleanAppCache(action)
            is AppActionConfirm.DeepUninstall -> executeDeepUninstall(action)
        }
    }

    private fun executeCleanAppCache(action: AppActionConfirm.CleanCache) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(isDeleting = true, deletingLabel = "正在清理 ${action.app.appName} 的缓存文件...")
            }
            val deleteResult = scanner.deleteFiles(action.cacheFiles)
            val cacheDirCleaned = scanner.deleteAppExternalDirs(
                packageName = action.app.packageName,
                userId = action.app.userId,
                cacheOnly = true
            )
            applyPostDeletion(
                deletedPaths = deleteResult.deletedPaths,
                message = if (deleteResult.report.deletedCount > 0) {
                    "已清理 ${action.app.appName} ${deleteResult.report.deletedCount} 个缓存文件，释放 ${Formatters.formatBytes(deleteResult.report.freedBytes)}"
                } else if (cacheDirCleaned) {
                    "已清空 ${action.app.appName} 外部缓存目录（如需清理内部私有缓存，可点击「系统存储」）"
                } else {
                    "未发现可删除的外部缓存文件，可点「系统存储」清理内部缓存"
                }
            )
        }
    }

    private fun executeDeepUninstall(action: AppActionConfirm.DeepUninstall) {
        viewModelScope.launch {
            val appEntry = action.app
            val targets = if (action.includeSharedMedia) {
                action.externalDataFiles + action.sharedMediaFiles
            } else {
                action.externalDataFiles
            }

            _uiState.update {
                it.copy(
                    isDeleting = true,
                    deletingLabel = if (appEntry.isInstalled) {
                        "正在清除 ${appEntry.appName} 数据并卸载..."
                    } else {
                        "正在清理 ${appEntry.appName} 全部残留..."
                    }
                )
            }

            val deleteResult = scanner.deleteFiles(targets)
            scanner.deleteAppExternalDirs(
                packageName = appEntry.packageName,
                userId = appEntry.userId,
                cacheOnly = false
            )

            var uninstallTip = ""
            if (appEntry.isInstalled) {
                val shizukuUninstalled = if (shizuku.refreshStatus() == ShizukuStatus.READY) {
                    shizuku.uninstallPackage(appEntry.packageName, appEntry.userId)
                } else {
                    false
                }
                if (shizukuUninstalled) {
                    uninstallTip = "并已通过 Shizuku 彻底卸载 ${appEntry.appName}"
                } else if (appEntry.userId == 0) {
                    val launched = FileOpener.launchSystemUninstall(app, appEntry.packageName)
                    uninstallTip = if (launched) {
                        "已唤起系统卸载确认窗口"
                    } else {
                        "请前往系统应用信息中手动卸载"
                    }
                } else {
                    uninstallTip = "请授权 Shizuku 或在系统设置「应用分身」中关闭该分身"
                }
            }

            val freedText = Formatters.formatBytes(deleteResult.report.freedBytes)
            val msg = if (appEntry.isInstalled) {
                "已清理外部数据 ${deleteResult.report.deletedCount} 项（$freedText），$uninstallTip"
            } else {
                "已彻底清除 ${appEntry.appName} 残留 ${deleteResult.report.deletedCount} 项，释放 $freedText"
            }

            applyPostDeletion(deleteResult.deletedPaths, msg)
        }
    }

    fun openAppSystemSettings(packageName: String) {
        if (!FileOpener.openAppSystemSettings(app, packageName)) {
            showBanner("无法打开该应用的系统存储设置")
        }
    }

    fun openFolderInFileManager(relativeDir: String, userId: Int = 0) {
        val result = FileOpener.openFolderInFileManager(app, relativeDir, userId)
        result.onSuccess { showBanner(it) }
        result.onFailure { showBanner(it.message ?: "无法跳转到文件管理") }
    }

    // ---- Navigation & Filters ----

    fun openCategory(category: FileCategory) {
        _uiState.update {
            it.copy(
                screen = AppScreen.CategoryFiles(category),
                searchQuery = "",
                activeFilterKey = null,
                activeRiskFilter = null,
                activeChatOnly = false,
                selectedPaths = emptySet(),
                groupByFolder = true
            )
        }
    }

    fun openFolder(areaKey: String, areaLabel: String, userId: Int = 0) {
        _uiState.update {
            it.copy(
                screen = AppScreen.FolderFiles(areaKey, areaLabel, userId),
                searchQuery = "",
                activeFilterKey = null,
                activeRiskFilter = null,
                activeChatOnly = false,
                selectedPaths = emptySet(),
                groupByFolder = true
            )
        }
    }

    fun openAllFolders() {
        _uiState.update {
            it.copy(
                screen = AppScreen.AllFolders,
                searchQuery = ""
            )
        }
    }

    fun openStorageAnalysis() {
        _uiState.update {
            it.copy(
                screen = AppScreen.StorageAnalysis,
                selectedPaths = emptySet()
            )
        }
    }

    fun openSafeCleanFiles() {
        _uiState.update {
            it.copy(
                screen = AppScreen.SafeCleanFiles,
                searchQuery = "",
                activeFilterKey = null,
                activeRiskFilter = null,
                activeChatOnly = false,
                selectedPaths = emptySet(),
                groupByFolder = true
            )
        }
    }

    fun openAppListWithMode(mode: AppFilterMode) {
        _uiState.update {
            it.copy(
                screen = AppScreen.AppList,
                appFilterMode = mode,
                searchQuery = "",
                selectedPaths = emptySet()
            )
        }
        refreshAppInventory()
    }

    fun navigateBack(): Boolean {
        val current = _uiState.value
        if (current.previewFile != null) {
            closePreview()
            return true
        }
        if (current.appActionConfirm != null) {
            dismissAppActionConfirm()
            return true
        }
        if (current.showDeleteConfirm) {
            dismissDeleteConfirm()
            return true
        }
        if (current.selectedPaths.isNotEmpty() && current.screen !is AppScreen.Duplicates) {
            clearSelection()
            return true
        }
        // NOTE: Never cancel background duplicateJob when leaving Duplicates screen!
        if (current.screen is AppScreen.Duplicates && current.screen.scopeAppKey != null) {
            val appKey = current.screen.scopeAppKey
            _uiState.update {
                it.copy(
                    screen = AppScreen.AppDetail(appKey),
                    selectedPaths = emptySet()
                )
            }
            return true
        }
        if (current.screen is AppScreen.AppDetail) {
            _uiState.update {
                it.copy(
                    screen = AppScreen.AppList,
                    searchQuery = "",
                    activeFilterKey = null,
                    activeRiskFilter = null,
                    activeChatOnly = false,
                    selectedPaths = emptySet()
                )
            }
            return true
        }
        if (current.screen != AppScreen.Home) {
            _uiState.update {
                it.copy(
                    screen = AppScreen.Home,
                    searchQuery = "",
                    activeFilterKey = null,
                    activeRiskFilter = null,
                    activeChatOnly = false,
                    selectedPaths = emptySet()
                )
            }
            return true
        }
        return false
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun updateSortOption(option: SortOption) {
        _uiState.update { it.copy(sortOption = option) }
    }

    fun toggleGroupByFolder() {
        _uiState.update { it.copy(groupByFolder = !it.groupByFolder) }
    }

    fun setActiveFilterKey(key: String?) {
        _uiState.update { it.copy(activeFilterKey = if (it.activeFilterKey == key) null else key) }
    }

    fun setActiveRiskFilter(risk: RiskLevel?) {
        _uiState.update { it.copy(activeRiskFilter = if (it.activeRiskFilter == risk) null else risk) }
    }

    fun toggleSelect(path: String) {
        _uiState.update { state ->
            val next = state.selectedPaths.toMutableSet()
            if (!next.add(path)) next.remove(path)
            state.copy(selectedPaths = next)
        }
    }

    fun toggleSelectBatch(paths: Collection<String>) {
        if (paths.isEmpty()) return
        _uiState.update { state ->
            val next = state.selectedPaths.toMutableSet()
            val allSelected = paths.all { it in next }
            if (allSelected) {
                next.removeAll(paths.toSet())
            } else {
                next.addAll(paths)
            }
            state.copy(selectedPaths = next)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedPaths = emptySet()) }
    }

    fun openPreview(file: ScannedFile) {
        previewJob?.cancel()
        _uiState.update {
            it.copy(
                previewFile = file,
                previewDetail = null,
                isLoadingPreview = true
            )
        }
        previewJob = viewModelScope.launch {
            val detail = FileOpener.inspect(app, shizuku, file)
            _uiState.update {
                if (it.previewFile?.path == file.path) {
                    it.copy(previewDetail = detail, isLoadingPreview = false)
                } else {
                    it
                }
            }
        }
    }

    fun closePreview() {
        previewJob?.cancel()
        _uiState.update {
            it.copy(previewFile = null, previewDetail = null, isLoadingPreview = false)
        }
    }

    fun openInSystemApp(file: ScannedFile) {
        viewModelScope.launch {
            val result = FileOpener.openWithSystemApp(app, shizuku, file)
            result.onFailure { err ->
                _uiState.update { it.copy(bannerMessage = err.message ?: "无法打开该文件") }
            }
        }
    }

    fun requestDeleteSelected() {
        if (_uiState.value.selectedPaths.isEmpty()) return
        _uiState.update { it.copy(showDeleteConfirm = true) }
    }

    fun requestDeleteSingle(file: ScannedFile) {
        _uiState.update {
            it.copy(
                previewFile = null,
                previewDetail = null,
                selectedPaths = setOf(file.path),
                showDeleteConfirm = true
            )
        }
    }

    fun dismissDeleteConfirm() {
        _uiState.update { it.copy(showDeleteConfirm = false) }
    }

    fun confirmDeleteSelected() {
        val state = _uiState.value
        val targets = state.allFiles.filter { it.path in state.selectedPaths }
        if (targets.isEmpty()) {
            dismissDeleteConfirm()
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isDeleting = true,
                    deletingLabel = "正在永久删除 ${targets.size} 个文件...",
                    showDeleteConfirm = false
                )
            }
            val result = scanner.deleteFiles(targets)
            val msg = buildString {
                append("已永久删除 ${result.report.deletedCount} 个文件，释放 ${Formatters.formatBytes(result.report.freedBytes)}")
                if (result.report.failedCount > 0) {
                    append("（${result.report.failedCount} 个文件因权限或系统保护未能删除）")
                }
            }
            applyPostDeletion(result.deletedPaths, msg, result.report)
        }
    }

    private suspend fun applyPostDeletion(
        deletedPaths: Set<String>,
        message: String,
        report: DeleteReport? = null
    ) {
        val state = _uiState.value
        val remaining = withContext(Dispatchers.Default) {
            if (deletedPaths.isEmpty()) state.allFiles
            else state.allFiles.filterNot { it.path in deletedPaths }
        }
        val (categories, folders) = withContext(Dispatchers.Default) {
            buildSummaries(remaining)
        }
        val updatedDuplicates = withContext(Dispatchers.Default) {
            if (state.duplicateGroups.isEmpty() || deletedPaths.isEmpty()) {
                state.duplicateGroups
            } else {
                state.duplicateGroups.mapNotNull { group ->
                    val kept = group.files.filterNot { it.path in deletedPaths }
                    if (kept.size < 2) null
                    else group.copy(
                        files = kept,
                        keepPath = if (kept.any { it.path == group.keepPath }) group.keepPath else kept.first().path
                    )
                }
            }
        }
        val inventory = appInventoryScanner.buildAppInventory(remaining)
        val apps = inventory.entries
        val stats = scanner.getStorageStats()

        _uiState.update {
            val nextScreen = when (val cur = it.screen) {
                is AppScreen.AppDetail -> if (apps.any { a -> a.appKey == cur.appKey }) cur else AppScreen.AppList
                else -> cur
            }
            it.copy(
                screen = nextScreen,
                allFiles = remaining,
                categorySummaries = categories,
                folderSummaries = folders,
                duplicateGroups = updatedDuplicates,
                appInventory = apps,
                isAppListRestricted = inventory.isAppListRestricted,
                storageStats = stats,
                selectedPaths = it.selectedPaths - deletedPaths,
                isDeleting = false,
                lastDeleteReport = report ?: it.lastDeleteReport,
                bannerMessage = message
            )
        }
    }

    fun showBanner(message: String) {
        _uiState.update { it.copy(bannerMessage = message) }
    }

    fun consumeBannerMessage() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    private fun checkStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            val read = ContextCompat.checkSelfPermission(app, Manifest.permission.READ_EXTERNAL_STORAGE)
            val write = ContextCompat.checkSelfPermission(app, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            read == PackageManager.PERMISSION_GRANTED && write == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun buildSummaries(files: List<ScannedFile>): Pair<List<CategorySummary>, List<FolderAreaSummary>> {
        val catCounts = IntArray(FileCategory.entries.size)
        val catSizes = LongArray(FileCategory.entries.size)

        class AreaAcc(
            val areaKey: String,
            val areaLabel: String,
            val sampleDir: String,
            val ownerPackage: String?,
            val userId: Int,
            val userLabel: String,
            var count: Int = 0,
            var totalBytes: Long = 0L,
            var safeCleanBytes: Long = 0L,
            var requiresShizuku: Boolean = false
        )

        val areaMap = HashMap<String, AreaAcc>(64)

        for (file in files) {
            val idx = file.category.ordinal
            catCounts[idx]++
            catSizes[idx] += file.sizeBytes

            val acc = areaMap.getOrPut(file.areaKey) {
                AreaAcc(
                    areaKey = file.areaKey,
                    areaLabel = file.areaLabel,
                    sampleDir = file.relativeDir,
                    ownerPackage = file.ownerPackage,
                    userId = file.userId,
                    userLabel = file.userLabel,
                    requiresShizuku = file.requiresShizuku
                )
            }
            acc.count++
            acc.totalBytes += file.sizeBytes
            if (file.advice.level == RiskLevel.SAFE_CLEAN) {
                acc.safeCleanBytes += file.sizeBytes
            }
            if (file.requiresShizuku) acc.requiresShizuku = true
        }

        val categories = FileCategory.entries.map { cat ->
            CategorySummary(
                category = cat,
                count = catCounts[cat.ordinal],
                totalBytes = catSizes[cat.ordinal]
            )
        }

        val folders = areaMap.values
            .map {
                FolderAreaSummary(
                    areaKey = it.areaKey,
                    areaLabel = it.areaLabel,
                    sampleRelativeDir = it.sampleDir,
                    ownerPackage = it.ownerPackage,
                    userId = it.userId,
                    userLabel = it.userLabel,
                    count = it.count,
                    totalBytes = it.totalBytes,
                    safeCleanBytes = it.safeCleanBytes,
                    requiresShizuku = it.requiresShizuku
                )
            }
            .sortedByDescending { it.totalBytes }

        return categories to folders
    }
}
