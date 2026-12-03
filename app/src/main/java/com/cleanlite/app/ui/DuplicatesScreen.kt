package com.cleanlite.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cleanlite.app.model.DuplicateGroup
import com.cleanlite.app.model.DuplicateScanProgress
import com.cleanlite.app.model.FileCategory
import com.cleanlite.app.model.ScannedFile
import com.cleanlite.app.util.Formatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicatesScreen(
    scopeTitle: String? = null,
    groups: List<DuplicateGroup>,
    isScanning: Boolean,
    progress: DuplicateScanProgress,
    hasCompleted: Boolean,
    scannedAtMs: Long,
    categoryFilter: FileCategory?,
    selectedPaths: Set<String>,
    onBack: () -> Unit,
    onRescan: () -> Unit,
    onCancelScan: () -> Unit,
    onSelectCategory: (FileCategory?) -> Unit,
    onSelectAllRedundant: (FileCategory?) -> Unit,
    onToggleSelect: (String) -> Unit,
    onClearSelection: () -> Unit,
    onOpenPreview: (ScannedFile) -> Unit,
    onOpenFolder: (String, Int) -> Unit,
    onRequestDelete: () -> Unit
) {
    val visibleGroups = remember(groups, categoryFilter) {
        if (categoryFilter == null) groups else groups.filter { it.category == categoryFilter }
    }
    val categoryStats = remember(groups) {
        groups.groupBy { it.category }
            .map { (cat, list) -> Triple(cat, list.sumOf { it.redundantCount }, list.sumOf { it.reclaimableBytes }) }
            .sortedByDescending { it.third }
    }
    val totalReclaimable = remember(visibleGroups) { visibleGroups.sumOf { it.reclaimableBytes } }
    val totalRedundant = remember(visibleGroups) { visibleGroups.sumOf { it.redundantCount } }
    val selectedBytes = remember(groups, selectedPaths) {
        if (selectedPaths.isEmpty()) 0L
        else groups.asSequence()
            .flatMap { it.files.asSequence() }
            .filter { it.path in selectedPaths }
            .sumOf { it.sizeBytes }
    }
    val allVisibleRedundantPaths = remember(visibleGroups) {
        visibleGroups.flatMap { g -> g.files.filter { it.path != g.keepPath }.map { it.path } }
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
                        text = if (scopeTitle.isNullOrBlank()) "重复文件一键清理" else "$scopeTitle · 重复文件清理",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (scannedAtMs > 0L && !isScanning) {
                            "查重时间节点：${Formatters.formatTimeNode(scannedAtMs)}"
                        } else if (scopeTitle.isNullOrBlank()) {
                            "SHA-256 精确比对 · 涵盖图片/视频/文档等全部类型"
                        } else {
                            "仅在 $scopeTitle 产生的文件中检测重复图片/视频/文档"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            actions = {
                if (!isScanning) {
                    IconButton(onClick = onRescan) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "重新查重")
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )

        if (isScanning) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = progress.phaseLabel.ifBlank { "正在查重..." },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (progress.totalCandidates > 0) {
                        val ratio = (progress.processedCandidates.toFloat() / progress.totalCandidates.toFloat())
                            .coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { ratio },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                        Text(
                            text = "已校验 ${progress.processedCandidates} / ${progress.totalCandidates} 个候选文件",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Text(
                        text = "支持返回其他页面或切到后台运行，通知栏将实时显示查重进度，再次进入不会重置。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedButton(
                        onClick = onCancelScan,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("停止查重")
                    }
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            return
        }

        if (hasCompleted && groups.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = "未发现完全相同的重复文件",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (scopeTitle.isNullOrBlank()) {
                            "你的存储空间目前没有冗余的重复图片、视频或大文件。"
                        } else {
                            "$scopeTitle 目录下目前没有完全相同的重复图片、视频或文档。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (scannedAtMs > 0L) {
                        Text(
                            text = "上次查重时间：${Formatters.formatTimeNode(scannedAtMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = onRescan,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("重新查重")
                    }
                }
            }
            return
        }

        // Summary + smart one-tap select card + time node
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "发现 ${visibleGroups.size} 组重复 · $totalRedundant 个冗余副本",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "每组保留最优 1 份，预计可释放 ${Formatters.formatBytes(totalReclaimable)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton(
                        onClick = { onSelectAllRedundant(categoryFilter) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("智能全选", style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (scannedAtMs > 0L) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "上次查重：${Formatters.formatTimeNode(scannedAtMs)} · 删后自动同步，点右上角可重扫",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (categoryStats.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = categoryFilter == null,
                        onClick = { onSelectCategory(null) },
                        label = { Text("全部 (${groups.size} 组)") }
                    )
                }
                items(categoryStats, key = { it.first.name }) { (cat, count, bytes) ->
                    FilterChip(
                        selected = categoryFilter == cat,
                        onClick = { onSelectCategory(if (categoryFilter == cat) null else cat) },
                        label = { Text("重复${cat.displayName} · $count 份 (${Formatters.formatBytes(bytes)})") }
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(if (selectedPaths.isEmpty()) Modifier.navigationBarsPadding() else Modifier),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(visibleGroups, key = { it.hash }) { group ->
                DuplicateGroupCard(
                    group = group,
                    selectedPaths = selectedPaths,
                    onToggleSelect = onToggleSelect,
                    onOpenPreview = onOpenPreview,
                    onOpenFolder = onOpenFolder
                )
            }
        }

        if (selectedPaths.isNotEmpty()) {
            BatchDeleteBar(
                selectedCount = selectedPaths.size,
                selectedBytes = selectedBytes,
                allVisibleSelected = allVisibleRedundantPaths.isNotEmpty() &&
                    allVisibleRedundantPaths.all { it in selectedPaths },
                onToggleSelectAllVisible = {
                    if (allVisibleRedundantPaths.all { it in selectedPaths }) {
                        onClearSelection()
                    } else {
                        onSelectAllRedundant(categoryFilter)
                    }
                },
                onClearSelection = onClearSelection,
                onDelete = onRequestDelete,
                deleteButtonLabel = "一键清理"
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DuplicateGroupCard(
    group: DuplicateGroup,
    selectedPaths: Set<String>,
    onToggleSelect: (String) -> Unit,
    onOpenPreview: (ScannedFile) -> Unit,
    onOpenFolder: (String, Int) -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${group.category.displayName} · 每份 ${Formatters.formatBytes(group.sizeBytes)} · 共 ${group.files.size} 份",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "可省 ${Formatters.formatBytes(group.reclaimableBytes)}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            group.files.forEachIndexed { index, file ->
                if (index > 0) HorizontalDivider(thickness = 0.5.dp)
                val isKeep = file.path == group.keepPath
                val isSelected = file.path in selectedPaths

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
                            else Color.Transparent
                        )
                        .combinedClickable(
                            onClick = { onOpenPreview(file) },
                            onLongClick = { onToggleSelect(file.path) }
                        )
                        .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FileThumbnailBox(file = file, sizeDp = 44)
                    Spacer(Modifier.width(10.dp))

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = if (isKeep) Color(0xFFD1FAE5) else Color(0xFFFEF3C7)
                            ) {
                                Text(
                                    text = if (isKeep) "建议保留" else "重复副本",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isKeep) Color(0xFF047857) else Color(0xFFB45309),
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                            Text(
                                text = file.name,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            text = "${Formatters.formatShortDate(file.lastModifiedMs)} · ${file.areaLabel} · ${file.relativeDir}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = { onOpenFolder(file.relativeDir, file.userId) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = "打开所在文件夹",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onToggleSelect(file.path) }
                    )
                }
            }
        }
    }
}
