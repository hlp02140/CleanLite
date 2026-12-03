package com.cleanlite.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cleanlite.app.BuildConfig
import com.cleanlite.app.model.CategorySummary
import com.cleanlite.app.model.FileCategory
import com.cleanlite.app.model.FolderAreaSummary
import com.cleanlite.app.model.ShizukuStatus
import com.cleanlite.app.ui.theme.categoryVisual
import com.cleanlite.app.util.Formatters
import com.cleanlite.app.vm.CleanerUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: CleanerUiState,
    onRequestStoragePermission: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onRefreshStatus: () -> Unit,
    onStartScan: () -> Unit,
    onCancelScan: () -> Unit,
    onToggleIncludeHidden: (Boolean) -> Unit,
    onToggleEnableShizuku: (Boolean) -> Unit,
    onOpenCategory: (FileCategory) -> Unit,
    onOpenFolder: (String, String, Int) -> Unit,
    onOpenAllFolders: () -> Unit,
    onOpenDuplicates: () -> Unit,
    onResumeRunningDuplicates: () -> Unit,
    onOpenAppList: () -> Unit,
    onOpenStorageAnalysis: () -> Unit,
    onOpenFolderInFileManager: (String, Int) -> Unit,
    onOpenGitHub: () -> Unit,
    onCopyGitHub: () -> Unit
) {
    val primaryCategories = state.categorySummaries.filter { it.category != FileCategory.OTHER }
    val otherSummary = state.categorySummaries.firstOrNull { it.category == FileCategory.OTHER }
    val topFolders = state.folderSummaries.take(8)
    val maxFolderBytes = state.folderSummaries.firstOrNull()?.totalBytes?.coerceAtLeast(1L) ?: 1L

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            title = {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "全盘清",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = "全量目录检索 · 无视 .nomedia 盲区",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                StorageScanCard(
                    state = state,
                    onStartScan = onStartScan,
                    onCancelScan = onCancelScan,
                    onToggleIncludeHidden = onToggleIncludeHidden,
                    onToggleEnableShizuku = onToggleEnableShizuku,
                    onOpenStorageAnalysis = onOpenStorageAnalysis
                )
            }

            if (!state.hasStoragePermission) {
                item {
                    PermissionAlertCard(
                        title = "需要「所有文件访问权限」",
                        subtitle = "用于直接遍历手机全部文件夹，检索系统垃圾清理漏掉的第三方下载文件与 .nomedia 目录。",
                        actionLabel = "去授权",
                        onAction = onRequestStoragePermission
                    )
                }
            }

            item {
                ShizukuStatusCard(
                    status = state.shizukuStatus,
                    onRequestPermission = onRequestShizukuPermission,
                    onOpenShizukuApp = onOpenShizukuApp,
                    onRefreshStatus = onRefreshStatus
                )
            }

            if (state.duplicateProgress.isScanning) {
                item {
                    val dupTitle = state.duplicateScopeTitle?.let { "正在后台查重「$it」" } ?: "正在后台查重全盘重复文件"
                    val dp = state.duplicateProgress
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onResumeRunningDuplicates),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = dupTitle,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "点击查看进度 →",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (dp.totalCandidates > 0) {
                                val ratio = (dp.processedCandidates.toFloat() / dp.totalCandidates.toFloat()).coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                )
                                Text(
                                    text = "${dp.phaseLabel} (${dp.processedCandidates} / ${dp.totalCandidates})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(4.dp))
                                Text(
                                    text = dp.phaseLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }

            item {
                val globalDup = state.globalDuplicateSnapshot
                val dupRedundant = globalDup?.groups?.sumOf { it.redundantCount } ?: 0
                val dupReclaim = globalDup?.groups?.sumOf { it.reclaimableBytes } ?: 0L
                val isGlobalDupScanning = state.duplicateProgress.isScanning &&
                    state.duplicateScopeKey.isNullOrEmpty()
                val dupSubtitle = when {
                    isGlobalDupScanning ->
                        "后台查重中 (${state.duplicateProgress.processedCandidates}/${state.duplicateProgress.totalCandidates})"
                    globalDup != null && dupRedundant > 0 ->
                        "${Formatters.formatCompactDate(globalDup.scannedAtMs)} · $dupRedundant 份 · 省 ${Formatters.formatBytes(dupReclaim)}"
                    globalDup != null ->
                        "${Formatters.formatCompactDate(globalDup.scannedAtMs)} · 未发现重复"
                    state.hasCompletedScan -> "图片/视频/文档一键查重"
                    else -> "先扫描后一键查重"
                }
                val cloneCount = state.appInventory.count { it.isClone }
                val residualCount = state.appInventory.count { !it.isInstalled }
                val activeApps = state.appInventory.count { it.fileCount > 0 }
                val appSubtitle = when {
                    cloneCount > 0 -> "$activeApps 应用 · 含 $cloneCount 个分身"
                    residualCount > 0 -> "$activeApps 个应用有文件 · $residualCount 残留"
                    activeApps > 0 -> "$activeApps 个应用产生文件"
                    else -> "按软件查文件 · 清缓存/卸载"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FeatureEntryCard(
                        icon = Icons.Rounded.ContentCopy,
                        accent = Color(0xFFEA580C),
                        title = "重复文件清理",
                        subtitle = dupSubtitle,
                        onClick = onOpenDuplicates,
                        modifier = Modifier.weight(1f)
                    )
                    FeatureEntryCard(
                        icon = Icons.Rounded.Apps,
                        accent = Color(0xFF0D9488),
                        title = "全盘应用专项",
                        subtitle = appSubtitle,
                        onClick = onOpenAppList,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                val liveTotalBytes = state.categorySummaries.sumOf { it.totalBytes }
                SectionHeader(
                    title = "按文件类型查看",
                    trailing = if (state.hasCompletedScan) {
                        "共 ${state.allFiles.size} 项 · ${Formatters.formatBytes(liveTotalBytes)}"
                    } else {
                        "点击扫描开始分类"
                    }
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    primaryCategories.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { summary ->
                                CategoryCard(
                                    summary = summary,
                                    enabled = state.hasCompletedScan && !state.scanProgress.isScanning,
                                    onClick = { onOpenCategory(summary.category) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }

                    if (otherSummary != null) {
                        OtherCategoryBar(
                            summary = otherSummary,
                            enabled = state.hasCompletedScan && !state.scanProgress.isScanning,
                            onClick = { onOpenCategory(FileCategory.OTHER) }
                        )
                    }
                }
            }

            if (topFolders.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "按文件夹 / 来源归属",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (state.folderSummaries.size > topFolders.size) {
                            TextButton(onClick = onOpenAllFolders) {
                                Text("全部 ${state.folderSummaries.size} 个目录")
                            }
                        }
                    }
                }

                items(topFolders, key = { it.areaKey }) { folder ->
                    FolderAreaCard(
                        folder = folder,
                        ratio = (folder.totalBytes.toFloat() / maxFolderBytes.toFloat()).coerceIn(0.03f, 1f),
                        onClick = { onOpenFolder(folder.areaKey, folder.areaLabel, folder.userId) },
                        onOpenInFileManager = { onOpenFolderInFileManager(folder.sampleRelativeDir, folder.userId) }
                    )
                }
            }

            item {
                AboutProjectCard(
                    onOpenGitHub = onOpenGitHub,
                    onCopyGitHub = onCopyGitHub
                )
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun StorageScanCard(
    state: CleanerUiState,
    onStartScan: () -> Unit,
    onCancelScan: () -> Unit,
    onToggleIncludeHidden: (Boolean) -> Unit,
    onToggleEnableShizuku: (Boolean) -> Unit,
    onOpenStorageAnalysis: () -> Unit
) {
    val stats = state.storageStats
    val usedRatio = if (stats.totalBytes > 0L) {
        (stats.usedBytes.toFloat() / stats.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "内部存储空间",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "剩余 ${Formatters.formatBytes(stats.freeBytes)}",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "已用 ${Formatters.formatBytes(stats.usedBytes)} / ${Formatters.formatBytes(stats.totalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(
                    onClick = onOpenStorageAnalysis,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.DonutLarge, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("智能分析", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
            }

            LinearProgressIndicator(
                progress = { usedRatio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = if (usedRatio > 0.88f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )

            if (state.isRestoringSnapshot && !state.scanProgress.isScanning) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                    Text(
                        text = "正在恢复上次本地扫描快照...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (state.scanProgress.isScanning) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                    Text(
                        text = "${state.scanProgress.phaseLabel} 已发现 ${state.scanProgress.scannedFiles} 项（${Formatters.formatBytes(state.scanProgress.scannedBytes)}）",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                    if (state.scanProgress.currentPath.isNotEmpty()) {
                        Text(
                            text = state.scanProgress.currentPath,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onCancelScan,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("停止扫描")
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = state.includeHidden,
                        onClick = { onToggleIncludeHidden(!state.includeHidden) },
                        label = { Text("含隐藏目录", style = MaterialTheme.typography.labelMedium) }
                    )
                    FilterChip(
                        selected = state.enableShizukuScan,
                        onClick = { onToggleEnableShizuku(!state.enableShizukuScan) },
                        label = { Text("穿透 Android/data", style = MaterialTheme.typography.labelMedium) }
                    )
                }

                Button(
                    onClick = onStartScan,
                    enabled = state.hasStoragePermission && !state.isDeleting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (state.hasCompletedScan) "重新全量扫描" else "开始全量扫描",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (state.hasCompletedScan) {
                    if (state.lastFullScanAtMs > 0L) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "上次全盘扫描：${Formatters.formatTimeNode(state.lastFullScanAtMs)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val syncHint = if (state.deletedSinceScanCount > 0) {
                                        "已同步清理 ${state.deletedSinceScanCount} 项 · 切后台或重启无需重扫，按需手动更新"
                                    } else {
                                        "结果已本地持久化 · 切后台或重启直接复用，按需手动重扫"
                                    }
                                    Text(
                                        text = syncHint,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    val scopeTip = when {
                        state.scanProgress.clonedUsersScanned > 0 ->
                            "已包含 Shizuku 穿透 Android/data 及 ${state.scanProgress.clonedUsersScanned} 个应用分身空间"
                        state.scanProgress.shizukuIncluded ->
                            "已包含 Shizuku 穿透 Android/data 目录"
                        else ->
                            "已扫描内部存储全部常规与隐藏目录"
                    }
                    Text(
                        text = scopeTip,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionAlertCard(
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun ShizukuStatusCard(
    status: ShizukuStatus,
    onRequestPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onRefreshStatus: () -> Unit
) {
    val containerColor = when (status) {
        ShizukuStatus.READY -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surface
    }
    val iconColor = when (status) {
        ShizukuStatus.READY -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (status == ShizukuStatus.READY) Icons.Rounded.CheckCircle else Icons.Rounded.Security,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                val (title, desc) = when (status) {
                    ShizukuStatus.READY ->
                        "Shizuku 深度穿透已就绪" to "可完整扫描并清理 Android/data 与 Android/obb 中的应用下载文件"
                    ShizukuStatus.CONNECTING ->
                        "正在连接 Shizuku 服务..." to "请稍候"
                    ShizukuStatus.PERMISSION_REQUIRED ->
                        "Shizuku 未授权" to "授权后即可穿透 Android 11+ 的 Android/data 目录"
                    ShizukuStatus.NOT_RUNNING ->
                        "Shizuku 服务未启动" to "请先打开 Shizuku 并通过无线调试启动，再回来刷新"
                    ShizukuStatus.NOT_INSTALLED ->
                        "未检测到 Shizuku（可选）" to "当前仍可全盘扫描常规目录；安装 Shizuku 后可额外穿透 Android/data"
                    ShizukuStatus.UNSUPPORTED_VERSION ->
                        "Shizuku 版本过低" to "请升级到 Shizuku v11 以上版本"
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (status == ShizukuStatus.READY) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (status == ShizukuStatus.READY) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            when (status) {
                ShizukuStatus.PERMISSION_REQUIRED -> {
                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton(
                        onClick = onRequestPermission,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("去授权")
                    }
                }
                ShizukuStatus.NOT_RUNNING -> {
                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton(
                        onClick = onOpenShizukuApp,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text("启动")
                    }
                }
                ShizukuStatus.NOT_INSTALLED -> {
                    Spacer(Modifier.width(4.dp))
                    TextButton(onClick = onRefreshStatus) {
                        Text("刷新")
                    }
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, trailing: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = trailing,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CategoryCard(
    summary: CategorySummary,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visual = categoryVisual(summary.category)
    Card(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(visual.color.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = visual.icon,
                    contentDescription = null,
                    tint = visual.color,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = summary.category.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    text = if (enabled) {
                        Formatters.formatBytes(summary.totalBytes)
                    } else {
                        "--"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = visual.color
                )
                Text(
                    text = if (enabled) "${summary.count} 个文件" else summary.category.shortHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun OtherCategoryBar(
    summary: CategorySummary,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val visual = categoryVisual(summary.category)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(visual.color.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = visual.icon,
                    contentDescription = null,
                    tint = visual.color,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = summary.category.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (enabled) {
                        "${summary.count} 个未归类/特殊格式文件（全量兜底，不遗漏）"
                    } else {
                        summary.category.shortHint
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = if (enabled) Formatters.formatBytes(summary.totalBytes) else "--",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FeatureEntryCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun FolderAreaCard(
    folder: FolderAreaSummary,
    ratio: Float,
    onClick: () -> Unit,
    onOpenInFileManager: (() -> Unit)? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = folder.areaLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (folder.requiresShizuku) {
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "Shizuku",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = Formatters.formatBytes(folder.totalBytes),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold
                )
                if (onOpenInFileManager != null) {
                    IconButton(
                        onClick = onOpenInFileManager,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = "在文件管理中打开",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = folder.sampleRelativeDir,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (folder.safeCleanBytes > 0L) {
                        "可清 ${Formatters.formatBytes(folder.safeCleanBytes)} · ${folder.count} 项"
                    } else {
                        "${folder.count} 个文件"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LinearProgressIndicator(
                progress = { ratio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }
    }
}

@Composable
private fun AboutProjectCard(
    onOpenGitHub: () -> Unit,
    onCopyGitHub: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Code,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "全盘清 CleanLite · v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Build ${BuildConfig.VERSION_CODE} · 纯离线无广告 · MIT 开源协议",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenGitHub),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "GitHub 开源项目主页",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "https://github.com/hlp02140/CleanLite",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onCopyGitHub,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "复制项目地址",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.OpenInNew,
                        contentDescription = "打开 GitHub 主页",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
