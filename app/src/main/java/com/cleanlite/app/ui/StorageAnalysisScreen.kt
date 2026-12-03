package com.cleanlite.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cleanlite.app.model.FileCategory
import com.cleanlite.app.model.RiskLevel
import com.cleanlite.app.model.ScannedFile
import com.cleanlite.app.ui.theme.categoryVisual
import com.cleanlite.app.ui.theme.riskVisual
import com.cleanlite.app.util.Formatters
import com.cleanlite.app.vm.CleanerUiState
import java.util.Locale

private data class StorageSlice(
    val label: String,
    val bytes: Long,
    val color: Color,
    val category: FileCategory? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageAnalysisScreen(
    state: CleanerUiState,
    onBack: () -> Unit,
    onStartScan: () -> Unit,
    onOpenCategory: (FileCategory) -> Unit,
    onOpenFolder: (String, String, Int) -> Unit,
    onOpenFolderInFileManager: (String, Int) -> Unit,
    onOpenApp: (String) -> Unit,
    onOpenSafeClean: () -> Unit,
    onOpenResiduals: () -> Unit,
    onOpenDuplicates: () -> Unit,
    onOpenPreview: (ScannedFile) -> Unit
) {
    val stats = state.storageStats
    val totalBytes = stats.totalBytes.coerceAtLeast(1L)
    val usedBytes = stats.usedBytes.coerceAtLeast(0L)
    val scannedExternalBytes = remember(state.categorySummaries) {
        state.categorySummaries.sumOf { it.totalBytes }
    }
    val systemAndInternalBytes = (usedBytes - scannedExternalBytes).coerceAtLeast(0L)

    val slices = remember(state.categorySummaries, systemAndInternalBytes) {
        val list = ArrayList<StorageSlice>(8)
        state.categorySummaries
            .filter { it.totalBytes > 0L }
            .sortedByDescending { it.totalBytes }
            .forEach { summary ->
                list.add(
                    StorageSlice(
                        label = summary.category.displayName,
                        bytes = summary.totalBytes,
                        color = categoryVisual(summary.category).color,
                        category = summary.category
                    )
                )
            }
        if (systemAndInternalBytes > 0L) {
            list.add(
                StorageSlice(
                    label = "系统与应用内部",
                    bytes = systemAndInternalBytes,
                    color = Color(0xFF94A3B8),
                    category = null
                )
            )
        }
        list
    }

    val safeCleanStats = remember(state.allFiles) {
        var count = 0
        var bytes = 0L
        var highRiskCount = 0
        var highRiskBytes = 0L
        for (f in state.allFiles) {
            when (f.advice.level) {
                RiskLevel.SAFE_CLEAN -> {
                    count++
                    bytes += f.sizeBytes
                }
                RiskLevel.HIGH_RISK -> {
                    highRiskCount++
                    highRiskBytes += f.sizeBytes
                }
                else -> Unit
            }
        }
        longArrayOf(count.toLong(), bytes, highRiskCount.toLong(), highRiskBytes)
    }

    val residualApps = remember(state.appInventory) {
        state.appInventory.filter { !it.isInstalled && it.fileCount > 0 }
    }
    val residualBytes = remember(residualApps) { residualApps.sumOf { it.totalFileBytes } }

    val topApps = remember(state.appInventory) {
        state.appInventory.filter { it.totalFileBytes > 0L }.take(10)
    }
    val topFolders = remember(state.folderSummaries) {
        state.folderSummaries.take(10)
    }
    val giantFiles = remember(state.allFiles) {
        state.allFiles.filter { it.sizeBytes >= 5L * 1024L * 1024L }.take(20)
    }

    var selectedTab by remember { mutableIntStateOf(0) }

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
                        text = "存储空间智能分析",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (state.lastFullScanAtMs > 0L) {
                            "数据时间节点：${Formatters.formatTimeNode(state.lastFullScanAtMs)}"
                        } else {
                            "一眼看清手机空间都用到了哪里"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )

        if (!state.hasCompletedScan) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(28.dp)
                ) {
                    Text(
                        text = "当前尚未完成全量扫描",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "先扫描全盘文件后，即可生成完整的空间占用环形图、清理潜力诊断与大户排行。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = {
                        onBack()
                        onStartScan()
                    }) {
                        Text("去首页开始全量扫描")
                    }
                }
            }
            return
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Donut Chart + Stacked Breakdown Card
            item(key = "overview_donut") {
                val usedPct = ((usedBytes.toDouble() / totalBytes.toDouble()) * 100.0).coerceIn(0.0, 100.0)
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StorageDonutChart(
                                slices = slices,
                                totalBytes = totalBytes,
                                usedPercentText = String.format(Locale.US, "%.0f%%", usedPct),
                                modifier = Modifier.size(116.dp)
                            )
                            Spacer(Modifier.width(16.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "已用 ${Formatters.formatBytes(usedBytes)} / ${Formatters.formatBytes(stats.totalBytes)}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "可用剩余：${Formatters.formatBytes(stats.freeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "本次检出外存文件：${Formatters.formatBytes(scannedExternalBytes)}（${state.allFiles.size} 项）",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "系统及应用内部数据：${Formatters.formatBytes(systemAndInternalBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Stacked horizontal color bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            slices.forEach { slice ->
                                val weight = (slice.bytes.toFloat() / totalBytes.toFloat()).coerceAtLeast(0.004f)
                                Box(
                                    modifier = Modifier
                                        .weight(weight)
                                        .fillMaxHeight()
                                        .background(slice.color)
                                )
                            }
                            val freeWeight = (stats.freeBytes.toFloat() / totalBytes.toFloat()).coerceAtLeast(0.001f)
                            Box(
                                modifier = Modifier
                                    .weight(freeWeight)
                                    .fillMaxHeight()
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            )
                        }

                        // Interactive 2-column legend
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            slices.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    pair.forEach { slice ->
                                        val pct = (slice.bytes.toDouble() / totalBytes.toDouble()) * 100.0
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable(enabled = slice.category != null) {
                                                    slice.category?.let(onOpenCategory)
                                                }
                                                .padding(vertical = 4.dp, horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .clip(CircleShape)
                                                    .background(slice.color)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = slice.label,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${Formatters.formatBytes(slice.bytes)} (${String.format(Locale.US, "%.1f%%", pct)})",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }

                        Text(
                            text = "说明：「系统与应用内部」为 Android 系统镜像、已装软件本体及受保护的 /data/data 内部私有数据；点击上方任意文件类型可直接进入清理。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 2. Smart Cleanup Potential Diagnosis Card
            item(key = "diagnosis") {
                val safeCount = safeCleanStats[0].toInt()
                val safeBytes = safeCleanStats[1]
                val highRiskCount = safeCleanStats[2].toInt()
                val highRiskBytes = safeCleanStats[3]
                val globalDup = state.globalDuplicateSnapshot
                val dupKnown = globalDup != null
                val dupReclaim = globalDup?.groups?.sumOf { it.reclaimableBytes } ?: 0L

                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "清理潜力诊断",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )

                        DiagnosisRow(
                            icon = Icons.Rounded.CleaningServices,
                            accent = riskVisual(RiskLevel.SAFE_CLEAN).fg,
                            title = "建议安全清理（缓存/安装包/残留）",
                            subtitle = "$safeCount 项 · 共 ${Formatters.formatBytes(safeBytes)}",
                            actionText = "去清理",
                            onClick = onOpenSafeClean
                        )
                        HorizontalDivider(thickness = 0.5.dp)

                        DiagnosisRow(
                            icon = Icons.Rounded.ContentCopy,
                            accent = Color(0xFFEA580C),
                            title = "重复文件冗余空间",
                            subtitle = if (globalDup != null) {
                                val t = Formatters.formatCompactDate(globalDup.scannedAtMs)
                                if (dupReclaim > 0L) "$t 查重 · 可一键释放 ${Formatters.formatBytes(dupReclaim)}"
                                else "$t 查重 · 未发现重复文件"
                            } else {
                                "尚未运行全盘查重，点击立即检测重复图片/视频"
                            },
                            actionText = if (dupKnown) "查看" else "去查重",
                            onClick = onOpenDuplicates
                        )

                        if (residualApps.isNotEmpty()) {
                            HorizontalDivider(thickness = 0.5.dp)
                            DiagnosisRow(
                                icon = Icons.Rounded.FolderOff,
                                accent = Color(0xFFDC2626),
                                title = "已卸载软件残留目录",
                                subtitle = "${residualApps.size} 个已卸载应用残留 · ${Formatters.formatBytes(residualBytes)}",
                                actionText = "去清除",
                                onClick = onOpenResiduals
                            )
                        }

                        if (highRiskCount > 0) {
                            HorizontalDivider(thickness = 0.5.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = null,
                                    tint = riskVisual(RiskLevel.HIGH_RISK).fg,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "核心个人数据保护区：${Formatters.formatBytes(highRiskBytes)}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "含 $highRiskCount 项高风险文件（如相机原片、数据库等），建议先备份到电脑或网盘再腾空间。",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Top Space Consumers Switcher
            item(key = "top_tabs") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "空间占用大户排行",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                label = { Text("应用 Top 10", maxLines = 1, softWrap = false) }
                            )
                        }
                        item {
                            FilterChip(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                label = { Text("目录 Top 10", maxLines = 1, softWrap = false) }
                            )
                        }
                        item {
                            FilterChip(
                                selected = selectedTab == 2,
                                onClick = { selectedTab = 2 },
                                label = { Text("超大文件 Top 20", maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }
            }

            when (selectedTab) {
                0 -> {
                    val maxBytes = topApps.firstOrNull()?.totalFileBytes?.coerceAtLeast(1L) ?: 1L
                    items(topApps, key = { "app:${it.appKey}" }) { entry ->
                        val ratio = (entry.totalFileBytes.toFloat() / maxBytes.toFloat()).coerceIn(0.03f, 1f)
                        val sharePct = (entry.totalFileBytes.toDouble() / usedBytes.coerceAtLeast(1L).toDouble()) * 100.0
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onOpenApp(entry.appKey) },
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    AppIconBox(entry.packageName, entry.isInstalled, 36)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.appName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${entry.fileCount} 项 · 占已用空间 ${String.format(Locale.US, "%.1f%%", sharePct)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = Formatters.formatBytes(entry.totalFileBytes),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            }
                        }
                    }
                }

                1 -> {
                    val maxBytes = topFolders.firstOrNull()?.totalBytes?.coerceAtLeast(1L) ?: 1L
                    items(topFolders, key = { "dir:${it.areaKey}" }) { folder ->
                        val ratio = (folder.totalBytes.toFloat() / maxBytes.toFloat()).coerceIn(0.03f, 1f)
                        val sharePct = (folder.totalBytes.toDouble() / usedBytes.coerceAtLeast(1L).toDouble()) * 100.0
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onOpenFolder(folder.areaKey, folder.areaLabel, folder.userId) },
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.Folder,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = folder.areaLabel,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${folder.sampleRelativeDir} · 占已用 ${String.format(Locale.US, "%.1f%%", sharePct)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = Formatters.formatBytes(folder.totalBytes),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    IconButton(
                                        onClick = { onOpenFolderInFileManager(folder.sampleRelativeDir, folder.userId) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.FolderOpen,
                                            contentDescription = "打开目录",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            }
                        }
                    }
                }

                else -> {
                    if (giantFiles.isEmpty()) {
                        item(key = "no_giants") {
                            Text(
                                text = "未发现大于 5 MB 的单个大文件",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        items(giantFiles, key = { "giant:${it.path}" }) { file ->
                            val adviceVisual = riskVisual(file.advice.level)
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onOpenPreview(file) },
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    FileThumbnailBox(file = file, sizeDp = 44)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = file.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Text(
                                                text = Formatters.formatBytes(file.sizeBytes),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = adviceVisual.bg
                                            ) {
                                                Text(
                                                    text = file.advice.level.badgeLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = adviceVisual.fg,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = "${file.areaLabel} · ${file.relativeDir}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun StorageDonutChart(
    slices: List<StorageSlice>,
    totalBytes: Long,
    usedPercentText: String,
    modifier: Modifier = Modifier
) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 15.dp.toPx()
            val diameter = size.minDimension - strokePx
            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            val arcSize = Size(diameter, diameter)

            // Background full ring (free space)
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx)
            )

            var startAngle = -90f
            val total = totalBytes.coerceAtLeast(1L).toFloat()
            for (slice in slices) {
                val sweep = (slice.bytes.toFloat() / total) * 360f
                if (sweep >= 0.8f) {
                    drawArc(
                        color = slice.color,
                        startAngle = startAngle,
                        sweepAngle = (sweep - 0.6f).coerceAtLeast(0.5f),
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Butt)
                    )
                    startAngle += sweep
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = usedPercentText,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "已使用",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DiagnosisRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    actionText: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = actionText,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            softWrap = false
        )
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
    }
}
