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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.cleanlite.app.model.AppStorageEntry
import com.cleanlite.app.model.DuplicateScopeSnapshot
import com.cleanlite.app.model.FileCategory
import com.cleanlite.app.model.RiskLevel
import com.cleanlite.app.model.ScannedFile
import com.cleanlite.app.model.ShizukuStatus
import com.cleanlite.app.model.SortOption
import com.cleanlite.app.scanner.DirectoryGrouper
import com.cleanlite.app.util.AppIconKey
import com.cleanlite.app.util.Formatters
import com.cleanlite.app.vm.AppActionConfirm
import com.cleanlite.app.vm.AppFilterMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppListScreen(
    apps: List<AppStorageEntry>,
    isLoading: Boolean,
    isAppListRestricted: Boolean,
    hasCompletedFullScan: Boolean,
    filterMode: AppFilterMode,
    searchQuery: String,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onRequestAppListPermission: () -> Unit,
    onSelectFilter: (AppFilterMode) -> Unit,
    onSearchChange: (String) -> Unit,
    onOpenApp: (String) -> Unit,
    onOpenFolder: (String, Int) -> Unit
) {
    val modeCounts = remember(apps) {
        mapOf(
            AppFilterMode.HAS_FILES to apps.count { it.fileCount > 0 },
            AppFilterMode.CLONE_APPS to apps.count { it.isClone && it.isInstalled && !it.isSystemApp },
            AppFilterMode.USER_APPS to apps.count { it.isInstalled && !it.isSystemApp && !it.isClone },
            AppFilterMode.SYSTEM_APPS to apps.count { it.isInstalled && it.isSystemApp },
            AppFilterMode.RESIDUAL_ONLY to apps.count { !it.isInstalled }
        )
    }
    val filteredApps = remember(apps, filterMode, searchQuery) {
        val q = searchQuery.trim()
        apps.filter { entry ->
            val matchMode = when (filterMode) {
                AppFilterMode.HAS_FILES -> entry.fileCount > 0
                AppFilterMode.CLONE_APPS -> entry.isClone && entry.isInstalled && !entry.isSystemApp
                AppFilterMode.USER_APPS -> entry.isInstalled && !entry.isSystemApp && !entry.isClone
                AppFilterMode.SYSTEM_APPS -> entry.isInstalled && entry.isSystemApp
                AppFilterMode.RESIDUAL_ONLY -> !entry.isInstalled
            }
            val matchQuery = if (q.isEmpty()) true else {
                entry.appName.contains(q, ignoreCase = true) ||
                    entry.packageName.contains(q, ignoreCase = true) ||
                    entry.userLabel.contains(q, ignoreCase = true)
            }
            matchMode && matchQuery
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                }
            },
            title = {
                Column {
                    Text(
                        text = "全盘应用专项清理",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "按应用查看其产生的图片/视频/音频/缓存，支持彻底卸载",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            actions = {
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "刷新应用列表")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )

        if (isAppListRestricted) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFFFEF3C7)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = Color(0xFFB45309),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "系统限制了「读取应用列表」权限，部分已装应用未能完整列出；可授权或开启 Shizuku 恢复完整扫描。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF78350F),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    TextButton(
                        onClick = onRequestAppListPermission,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "去授权",
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFB45309),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        if (!hasCompletedFullScan) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "建议先在首页点击「开始全量扫描」，即可看到每个应用在全盘产生的具体文件与大小。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("搜索应用名称或包名（如 QQ、Telegram）...") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "清空", modifier = Modifier.size(18.dp))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(AppFilterMode.entries) { mode ->
                val count = modeCounts[mode] ?: 0
                FilterChip(
                    selected = filterMode == mode,
                    onClick = { onSelectFilter(mode) },
                    label = { Text("${mode.label} ($count)") }
                )
            }
        }

        if (isLoading && filteredApps.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (filteredApps.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (filterMode == AppFilterMode.HAS_FILES && !hasCompletedFullScan) {
                        "尚未执行全量文件扫描，可切换「用户应用」查看已装软件"
                    } else {
                        "当前筛选下没有匹配的应用"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredApps, key = { it.appKey }) { entry ->
                    AppEntryCard(
                        entry = entry,
                        onClick = { onOpenApp(entry.appKey) },
                        onOpenDir = entry.primaryRelativeDir?.let { dir -> { onOpenFolder(dir, entry.userId) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun AppEntryCard(
    entry: AppStorageEntry,
    onClick: () -> Unit,
    onOpenDir: (() -> Unit)?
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
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIconBox(packageName = entry.packageName, isInstalled = entry.isInstalled, sizeDp = 42)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = entry.appName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (entry.isClone) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = Color(0xFFF3E8FF)
                            ) {
                                Text(
                                    text = entry.userLabel.ifBlank { "分身" },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF6B21A8),
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                        if (!entry.isInstalled) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = Color(0xFFFEE2E2)
                            ) {
                                Text(
                                    text = "已卸载残留",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFB91C1C),
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        } else if (entry.isSystemApp) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = "系统",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = entry.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.width(8.dp))

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = Formatters.formatBytes(entry.totalFileBytes),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        color = if (entry.totalFileBytes > 0L) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${entry.fileCount} 个文件",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        softWrap = false,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (onOpenDir != null) {
                    IconButton(onClick = onOpenDir, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = "在文件管理中打开目录",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (entry.fileCount > 0) {
                val catLine = entry.categoryCounts.entries
                    .sortedByDescending { it.value }
                    .take(4)
                    .joinToString(" · ") { "${it.key.displayName} ${it.value}" }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = catLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (entry.safeCleanBytes > 0L) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFFD1FAE5)
                        ) {
                            Text(
                                text = "建议清理 ${Formatters.formatBytes(entry.safeCleanBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFF047857),
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailScreen(
    appEntry: AppStorageEntry,
    allFiles: List<ScannedFile>,
    searchQuery: String,
    sortOption: SortOption,
    groupByFolder: Boolean,
    activeCategoryKey: String?,
    activeRiskFilter: RiskLevel?,
    activeChatOnly: Boolean,
    cachedDuplicateSnapshot: DuplicateScopeSnapshot?,
    isDuplicateScanningThisApp: Boolean,
    duplicateProgressText: String,
    selectedPaths: Set<String>,
    onBack: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSortChange: (SortOption) -> Unit,
    onToggleGroupByFolder: () -> Unit,
    onSelectCategoryChip: (String?) -> Unit,
    onSelectRiskFilter: (RiskLevel?) -> Unit,
    onToggleChatOnly: () -> Unit,
    onToggleSelect: (String) -> Unit,
    onToggleSelectBatch: (Collection<String>) -> Unit,
    onClearSelection: () -> Unit,
    onOpenPreview: (ScannedFile) -> Unit,
    onOpenFolder: (String, Int) -> Unit,
    onCleanCache: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onDeepUninstall: () -> Unit,
    onCheckDuplicates: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val appFiles = remember(allFiles, appEntry.appKey) {
        allFiles.filter { it.ownerAppKey == appEntry.appKey }
    }

    val chatFilesCount = remember(appFiles) { appFiles.count { it.isChatMedia } }
    val chatFilesBytes = remember(appFiles) { appFiles.asSequence().filter { it.isChatMedia }.sumOf { it.sizeBytes } }

    val categoryChips = remember(appFiles, activeChatOnly) {
        val base = if (activeChatOnly) appFiles.filter { it.isChatMedia } else appFiles
        base.groupBy { it.category }
            .map { (cat, list) -> Triple(cat.name, cat.displayName, list.sumOf { it.sizeBytes }) }
            .sortedByDescending { it.third }
    }

    val visibleFiles = remember(appFiles, activeCategoryKey, activeRiskFilter, activeChatOnly, searchQuery, sortOption) {
        val q = searchQuery.trim()
        val filtered = appFiles.filter { file ->
            val matchChat = !activeChatOnly || file.isChatMedia
            val matchCat = activeCategoryKey == null || file.category.name == activeCategoryKey
            val matchRisk = activeRiskFilter == null || file.advice.level == activeRiskFilter
            val matchQuery = if (q.isEmpty()) true else {
                file.name.contains(q, ignoreCase = true) ||
                    file.relativeDir.contains(q, ignoreCase = true)
            }
            matchChat && matchCat && matchRisk && matchQuery
        }
        when (sortOption) {
            SortOption.SIZE_DESC -> filtered.sortedByDescending { it.sizeBytes }
            SortOption.SIZE_ASC -> filtered.sortedBy { it.sizeBytes }
            SortOption.TIME_DESC -> filtered.sortedByDescending { it.lastModifiedMs }
            SortOption.TIME_ASC -> filtered.sortedBy { it.lastModifiedMs }
            SortOption.NAME_ASC -> filtered.sortedBy { it.name.lowercase() }
        }
    }

    val groupedDirs = remember(visibleFiles, groupByFolder, sortOption) {
        if (!groupByFolder) emptyList()
        else DirectoryGrouper.groupAndSort(visibleFiles, sortOption)
    }

    val selectedBytes = remember(appFiles, selectedPaths) {
        if (selectedPaths.isEmpty()) 0L
        else appFiles.asSequence().filter { it.path in selectedPaths }.sumOf { it.sizeBytes }
    }

    var sortMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                }
            },
            title = {
                Column {
                    Text(
                        text = appEntry.appName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${appFiles.size} 项产生文件 · ${Formatters.formatBytes(appEntry.totalFileBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            actions = {
                val primaryDir = appEntry.primaryRelativeDir
                if (primaryDir != null) {
                    IconButton(onClick = { onOpenFolder(primaryDir, appEntry.userId) }) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = "在文件管理中打开目录")
                    }
                }
                IconButton(onClick = onToggleGroupByFolder) {
                    Icon(
                        imageVector = if (groupByFolder) Icons.Rounded.FolderCopy else Icons.Rounded.ViewAgenda,
                        contentDescription = "切换分组",
                        tint = if (groupByFolder) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box {
                    IconButton(onClick = { sortMenuExpanded = true }) {
                        Icon(Icons.Rounded.SwapVert, contentDescription = "排序")
                    }
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false }
                    ) {
                        SortOption.entries.forEach { opt ->
                            DropdownMenuItem(
                                text = { Text(opt.label) },
                                onClick = {
                                    sortMenuExpanded = false
                                    onSortChange(opt)
                                }
                            )
                        }
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(if (selectedPaths.isEmpty()) Modifier.navigationBarsPadding() else Modifier),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item(key = "app_header") {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppIconBox(appEntry.packageName, appEntry.isInstalled, 48)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = appEntry.appName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (appEntry.isClone) {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = Color(0xFFF3E8FF)
                                        ) {
                                            Text(
                                                text = appEntry.userLabel.ifBlank { "应用分身" },
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(0xFF6B21A8),
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                                val metaLine = when {
                                    !appEntry.isInstalled -> "${appEntry.packageName} · 已卸载残留"
                                    appEntry.versionName.isNotEmpty() -> "${appEntry.packageName} · v${appEntry.versionName}"
                                    else -> appEntry.packageName
                                }
                                Text(
                                    text = metaLine,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "外存文件 ${Formatters.formatBytes(appEntry.totalFileBytes)} · 建议清理缓存 ${Formatters.formatBytes(appEntry.safeCleanBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                        ) {
                            Text(
                                text = "清理建议：${appEntry.adviceSummary}",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = onCleanCache,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("清缓存", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }

                            if (appEntry.isInstalled) {
                                OutlinedButton(
                                    onClick = onOpenSystemSettings,
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("系统存储", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                }
                            }

                            if (!appEntry.isSystemApp) {
                                Button(
                                    onClick = onDeepUninstall,
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    ),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = if (appEntry.isInstalled) "彻底卸载" else "清除残留",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        if (appFiles.size >= 2) {
                            OutlinedButton(
                                onClick = onCheckDuplicates,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = null,
                                    tint = Color(0xFFEA580C),
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                val dupButtonText = when {
                                    isDuplicateScanningThisApp ->
                                        "后台查重进行中：$duplicateProgressText · 点击查看"
                                    cachedDuplicateSnapshot != null -> {
                                        val t = Formatters.formatCompactDate(cachedDuplicateSnapshot.scannedAtMs)
                                        val rCount = cachedDuplicateSnapshot.groups.sumOf { it.redundantCount }
                                        val rBytes = cachedDuplicateSnapshot.groups.sumOf { it.reclaimableBytes }
                                        if (rCount > 0) {
                                            "查看 ${appEntry.appName} 重复文件（$t · $rCount 份 · 省 ${Formatters.formatBytes(rBytes)}）"
                                        } else {
                                            "查看 ${appEntry.appName} 查重结果（$t · 无重复）"
                                        }
                                    }
                                    else -> "检测 ${appEntry.appName} 内的重复图片 / 视频 / 文档并清理"
                                }
                                Text(
                                    text = dupButtonText,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (appEntry.packageName == "com.tencent.mm" || appEntry.packageName == "com.tencent.mobileqq") {
                            val noteText = if (appEntry.packageName == "com.tencent.mm") {
                                "提示：微信 8.0.40+ 已将未手动「保存到手机」的部分聊天原图与文件传输助手接收文件迁移至系统 /data/user/0 加密沙盒（需 Root 方可访问）；当前已全量扫描微信及分身全部可访问的 MicroMsg、相册、视频与下载目录。如需清理内部沙盒记录，可点上方「系统存储」或在微信「设置 → 通用 → 存储空间」管理。"
                            } else {
                                "提示：已全量扫描 QQ 外部数据（chatpic/thumb/shortvideo/QQfile_recv/Pictures/Movies 等）；若好友发来的文件尚未点下载或存于系统 /data/user/0 私有沙盒（需 Root），请先在 QQ 内下载或在「设置 → 通用 → 存储空间」中查看。"
                            }
                            Text(
                                text = noteText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item(key = "app_search_filters") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = { Text("在 ${appEntry.appName} 的文件中搜索...") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "清空", modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (chatFilesCount > 0) {
                            item {
                                FilterChip(
                                    selected = activeChatOnly,
                                    onClick = onToggleChatOnly,
                                    label = {
                                        Text("聊天记录文件 ($chatFilesCount · ${Formatters.formatBytes(chatFilesBytes)})")
                                    }
                                )
                            }
                        }
                        item {
                            FilterChip(
                                selected = activeCategoryKey == null,
                                onClick = { onSelectCategoryChip(null) },
                                label = { Text("全部 (${if (activeChatOnly) chatFilesCount else appFiles.size})") }
                            )
                        }
                        items(categoryChips, key = { it.first }) { (key, label, bytes) ->
                            FilterChip(
                                selected = activeCategoryKey == key,
                                onClick = { onSelectCategoryChip(key) },
                                label = { Text("$label · ${Formatters.formatBytes(bytes)}") }
                            )
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = !groupByFolder,
                                onClick = onToggleGroupByFolder,
                                label = { Text(if (groupByFolder) "按目录分组" else "全局平铺", maxLines = 1, softWrap = false) }
                            )
                        }
                        items(
                            listOf(
                                SortOption.SIZE_DESC to "体积最大",
                                SortOption.TIME_DESC to "最新修改",
                                SortOption.TIME_ASC to "最早修改",
                                SortOption.SIZE_ASC to "体积最小"
                            )
                        ) { (opt, label) ->
                            FilterChip(
                                selected = sortOption == opt,
                                onClick = { onSortChange(opt) },
                                label = { Text(label, maxLines = 1, softWrap = false) }
                            )
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = activeRiskFilter == null,
                                onClick = { onSelectRiskFilter(null) },
                                label = { Text("全部建议") }
                            )
                        }
                        items(RiskLevel.entries) { risk ->
                            FilterChip(
                                selected = activeRiskFilter == risk,
                                onClick = { onSelectRiskFilter(risk) },
                                label = { Text(risk.filterLabel) }
                            )
                        }
                    }
                }
            }

            if (visibleFiles.isEmpty()) {
                item(key = "empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (appFiles.isEmpty()) {
                                "未在外部存储扫描到该应用产生的文件（若尚未全盘扫描或未授权 Shizuku，可返回首页扫描）"
                            } else {
                                "当前筛选条件下没有匹配文件"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (groupByFolder) {
                groupedDirs.forEach { group ->
                    item(key = "hdr:${group.userId}:${group.relativeDir}") {
                        val groupPaths = remember(group.files) { group.files.map { it.path } }
                        DirectoryGroupHeader(
                            group = group,
                            allSelected = groupPaths.all { it in selectedPaths },
                            onToggleSelectGroup = { onToggleSelectBatch(groupPaths) },
                            onOpenFolder = { onOpenFolder(group.relativeDir, group.userId) }
                        )
                    }
                    items(group.files, key = { it.path }) { file ->
                        FileItemRow(
                            file = file,
                            isSelected = file.path in selectedPaths,
                            showDirLine = false,
                            onClick = { onOpenPreview(file) },
                            onToggleSelect = { onToggleSelect(file.path) }
                        )
                    }
                }
            } else {
                items(visibleFiles, key = { it.path }) { file ->
                    FileItemRow(
                        file = file,
                        isSelected = file.path in selectedPaths,
                        showDirLine = true,
                        onClick = { onOpenPreview(file) },
                        onToggleSelect = { onToggleSelect(file.path) }
                    )
                }
            }
        }

        if (selectedPaths.isNotEmpty()) {
            BatchDeleteBar(
                selectedCount = selectedPaths.size,
                selectedBytes = selectedBytes,
                allVisibleSelected = visibleFiles.isNotEmpty() && visibleFiles.all { it.path in selectedPaths },
                onToggleSelectAllVisible = { onToggleSelectBatch(visibleFiles.map { it.path }) },
                onClearSelection = onClearSelection,
                onDelete = onRequestDelete
            )
        }
    }
}

@Composable
fun AppIconBox(packageName: String, isInstalled: Boolean, sizeDp: Int) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (isInstalled) MaterialTheme.colorScheme.surfaceVariant
                else Color(0xFFFEE2E2)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (isInstalled) {
            Icon(
                imageVector = Icons.Rounded.Android,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size((sizeDp * 0.55f).dp)
            )
            val request = remember(packageName) {
                ImageRequest.Builder(context)
                    .data(AppIconKey(packageName))
                    .memoryCacheKey("appicon:$packageName")
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = packageName,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(2.dp)
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.FolderOff,
                contentDescription = null,
                tint = Color(0xFFB91C1C),
                modifier = Modifier.size((sizeDp * 0.55f).dp)
            )
        }
    }
}

@Composable
fun AppActionConfirmDialog(
    action: AppActionConfirm,
    shizukuStatus: ShizukuStatus,
    onToggleIncludeShared: (Boolean) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    when (action) {
        is AppActionConfirm.CleanCache -> {
            val bytes = remember(action.cacheFiles) { action.cacheFiles.sumOf { it.sizeBytes } }
            AlertDialog(
                onDismissRequest = onDismiss,
                icon = { Icon(Icons.Rounded.CleaningServices, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = { Text("清理「${action.app.appName}」缓存？", fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        text = "将清理该应用的 ${action.cacheFiles.size} 个建议清理缓存/临时文件（约 ${Formatters.formatBytes(bytes)}）及外部 cache 目录，不会影响已保存的聊天记录、照片与登录状态。"
                    )
                },
                confirmButton = {
                    Button(onClick = onConfirm) { Text("确认清理") }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) { Text("取消") }
                }
            )
        }

        is AppActionConfirm.DeepUninstall -> {
            val extBytes = remember(action.externalDataFiles) { action.externalDataFiles.sumOf { it.sizeBytes } }
            val sharedBytes = remember(action.sharedMediaFiles) { action.sharedMediaFiles.sumOf { it.sizeBytes } }
            val modeText = if (!action.app.isInstalled) {
                "该应用已卸载，确认后将彻底删除其遗留在 Android/data 与 Android/obb 中的全部残留数据。"
            } else if (action.app.isClone && shizukuStatus == ShizukuStatus.READY) {
                val spaceName = action.app.userLabel.ifBlank { "应用分身" }
                "仅清理「$spaceName」空间内的外部数据缓存（${action.externalDataFiles.size} 项 · ${Formatters.formatBytes(extBytes)}），并通过 Shizuku 卸载该分身应用，不会影响主空间的主应用数据。"
            } else if (shizukuStatus == ShizukuStatus.READY) {
                "将先清空 Android/data 与 Android/obb 中的外部数据缓存（${action.externalDataFiles.size} 项 · ${Formatters.formatBytes(extBytes)}），随后通过 Shizuku 彻底卸载该应用（同时清除应用内部私有数据）。"
            } else {
                "将先清空 Android/data 与 Android/obb 中的外部数据缓存（${action.externalDataFiles.size} 项 · ${Formatters.formatBytes(extBytes)}），随后唤起系统卸载窗口彻底卸载。"
            }

            AlertDialog(
                onDismissRequest = onDismiss,
                icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                title = {
                    Text(
                        text = if (action.app.isInstalled) "彻底卸载「${action.app.appName}」？" else "彻底清除「${action.app.appName}」残留？",
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(text = modeText, style = MaterialTheme.typography.bodyMedium)
                        if (action.sharedMediaFiles.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onToggleIncludeShared(!action.includeSharedMedia) }
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = action.includeSharedMedia,
                                        onCheckedChange = onToggleIncludeShared
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "同时删除相册/下载公共目录中的关联文件",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "共 ${action.sharedMediaFiles.size} 项 · ${Formatters.formatBytes(sharedBytes)}（默认不勾选以防误删已存图片/视频）",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = onConfirm,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Text(if (action.app.isInstalled) "确认彻底卸载" else "确认清除残留")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) { Text("取消") }
                }
            )
        }
    }
}
