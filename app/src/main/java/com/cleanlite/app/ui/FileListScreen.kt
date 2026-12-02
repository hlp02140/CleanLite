package com.cleanlite.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.cleanlite.app.model.FileCategory
import com.cleanlite.app.model.RiskLevel
import com.cleanlite.app.model.ScannedFile
import com.cleanlite.app.model.SortOption
import com.cleanlite.app.ui.theme.categoryVisual
import com.cleanlite.app.ui.theme.riskVisual
import com.cleanlite.app.util.Formatters
import com.cleanlite.app.vm.AppScreen
import java.io.File

private data class FilterChipData(
    val key: String,
    val label: String,
    val totalBytes: Long
)

data class DirectoryGroup(
    val relativeDir: String,
    val areaLabel: String,
    val userId: Int = 0,
    val files: List<ScannedFile>,
    val totalBytes: Long
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileListScreen(
    screen: AppScreen,
    allFiles: List<ScannedFile>,
    searchQuery: String,
    sortOption: SortOption,
    groupByFolder: Boolean,
    activeFilterKey: String?,
    activeRiskFilter: RiskLevel?,
    selectedPaths: Set<String>,
    onBack: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSortChange: (SortOption) -> Unit,
    onToggleGroupByFolder: () -> Unit,
    onSelectFilterChip: (String?) -> Unit,
    onSelectRiskFilter: (RiskLevel?) -> Unit,
    onToggleSelect: (String) -> Unit,
    onToggleSelectBatch: (Collection<String>) -> Unit,
    onClearSelection: () -> Unit,
    onOpenPreview: (ScannedFile) -> Unit,
    onOpenFolderInFileManager: (String, Int) -> Unit,
    onRequestDelete: () -> Unit
) {
    val isCategoryMode = screen is AppScreen.CategoryFiles || screen is AppScreen.SafeCleanFiles
    val title = when (screen) {
        is AppScreen.CategoryFiles -> screen.category.displayName
        is AppScreen.FolderFiles -> screen.areaLabel
        is AppScreen.SafeCleanFiles -> "建议安全清理文件"
        else -> "文件列表"
    }

    val baseFiles = remember(allFiles, screen) {
        when (screen) {
            is AppScreen.CategoryFiles -> allFiles.filter { it.category == screen.category }
            is AppScreen.FolderFiles -> allFiles.filter { it.areaKey == screen.areaKey }
            is AppScreen.SafeCleanFiles -> allFiles.filter { it.advice.level == RiskLevel.SAFE_CLEAN }
            else -> allFiles
        }
    }

    val filterChips = remember(baseFiles, screen) {
        if (isCategoryMode) {
            baseFiles.groupBy { it.areaKey }
                .map { (key, list) ->
                    FilterChipData(
                        key = key,
                        label = list.first().areaLabel,
                        totalBytes = list.sumOf { it.sizeBytes }
                    )
                }
                .sortedByDescending { it.totalBytes }
                .take(15)
        } else {
            baseFiles.groupBy { it.category }
                .map { (cat, list) ->
                    FilterChipData(
                        key = cat.name,
                        label = cat.displayName,
                        totalBytes = list.sumOf { it.sizeBytes }
                    )
                }
                .sortedByDescending { it.totalBytes }
        }
    }

    val visibleFiles = remember(baseFiles, activeFilterKey, activeRiskFilter, searchQuery, sortOption) {
        val q = searchQuery.trim()
        val filtered = baseFiles.filter { file ->
            val matchChip = when {
                activeFilterKey == null -> true
                isCategoryMode -> file.areaKey == activeFilterKey
                else -> file.category.name == activeFilterKey
            }
            val matchRisk = activeRiskFilter == null || file.advice.level == activeRiskFilter
            val matchQuery = if (q.isEmpty()) {
                true
            } else {
                file.name.contains(q, ignoreCase = true) ||
                    file.relativeDir.contains(q, ignoreCase = true) ||
                    file.areaLabel.contains(q, ignoreCase = true) ||
                    (file.ownerAppName?.contains(q, ignoreCase = true) == true)
            }
            matchChip && matchRisk && matchQuery
        }
        when (sortOption) {
            SortOption.SIZE_DESC -> filtered.sortedByDescending { it.sizeBytes }
            SortOption.SIZE_ASC -> filtered.sortedBy { it.sizeBytes }
            SortOption.TIME_DESC -> filtered.sortedByDescending { it.lastModifiedMs }
            SortOption.TIME_ASC -> filtered.sortedBy { it.lastModifiedMs }
            SortOption.NAME_ASC -> filtered.sortedBy { it.name.lowercase() }
        }
    }

    val groupedDirs = remember(visibleFiles, groupByFolder) {
        if (!groupByFolder) {
            emptyList()
        } else {
            visibleFiles.groupBy { "${it.userId}:${it.relativeDir}" }
                .map { (_, list) ->
                    val first = list.first()
                    DirectoryGroup(
                        relativeDir = first.relativeDir,
                        areaLabel = first.areaLabel,
                        userId = first.userId,
                        files = list,
                        totalBytes = list.sumOf { it.sizeBytes }
                    )
                }
                .sortedByDescending { it.totalBytes }
        }
    }

    val totalVisibleBytes = remember(visibleFiles) { visibleFiles.sumOf { it.sizeBytes } }
    val selectedBytes = remember(allFiles, selectedPaths) {
        if (selectedPaths.isEmpty()) 0L
        else allFiles.asSequence().filter { it.path in selectedPaths }.sumOf { it.sizeBytes }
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
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${visibleFiles.size} 项 · ${Formatters.formatBytes(totalVisibleBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            actions = {
                if (screen is AppScreen.FolderFiles && baseFiles.isNotEmpty()) {
                    val sample = baseFiles.first()
                    IconButton(onClick = { onOpenFolderInFileManager(sample.relativeDir, sample.userId) }) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = "在文件管理中打开"
                        )
                    }
                }
                IconButton(onClick = onToggleGroupByFolder) {
                    Icon(
                        imageVector = if (groupByFolder) Icons.Rounded.FolderCopy else Icons.Rounded.ViewAgenda,
                        contentDescription = if (groupByFolder) "切换平铺列表" else "按文件夹分组",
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
                                text = {
                                    Text(
                                        text = opt.label,
                                        fontWeight = if (opt == sortOption) FontWeight.Bold else FontWeight.Normal,
                                        color = if (opt == sortOption) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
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

        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("搜索文件名、后缀或文件夹路径...") },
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

        if (filterChips.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = activeFilterKey == null,
                        onClick = { onSelectFilterChip(null) },
                        label = { Text("全部 (${baseFiles.size})") }
                    )
                }
                items(filterChips, key = { it.key }) { chip ->
                    FilterChip(
                        selected = activeFilterKey == chip.key,
                        onClick = { onSelectFilterChip(chip.key) },
                        label = {
                            Text("${chip.label} · ${Formatters.formatBytes(chip.totalBytes)}")
                        }
                    )
                }
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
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
                    label = { Text(label) }
                )
            }
        }

        if (screen != AppScreen.SafeCleanFiles) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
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

        if (visibleFiles.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "当前条件下没有匹配的文件",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(if (selectedPaths.isEmpty()) Modifier.navigationBarsPadding() else Modifier),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = 4.dp,
                    bottom = if (selectedPaths.isNotEmpty()) 16.dp else 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (groupByFolder) {
                    groupedDirs.forEach { group ->
                        item(key = "hdr:${group.userId}:${group.relativeDir}") {
                            val groupPaths = remember(group.files) { group.files.map { it.path } }
                            val allInGroupSelected = groupPaths.all { it in selectedPaths }
                            DirectoryGroupHeader(
                                group = group,
                                allSelected = allInGroupSelected,
                                onToggleSelectGroup = { onToggleSelectBatch(groupPaths) },
                                onOpenFolder = { onOpenFolderInFileManager(group.relativeDir, group.userId) }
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
        }

        if (selectedPaths.isNotEmpty()) {
            BatchDeleteBar(
                selectedCount = selectedPaths.size,
                selectedBytes = selectedBytes,
                allVisibleSelected = visibleFiles.isNotEmpty() && visibleFiles.all { it.path in selectedPaths },
                onToggleSelectAllVisible = {
                    onToggleSelectBatch(visibleFiles.map { it.path })
                },
                onClearSelection = onClearSelection,
                onDelete = onRequestDelete
            )
        }
    }
}

@Composable
fun DirectoryGroupHeader(
    group: DirectoryGroup,
    allSelected: Boolean,
    onToggleSelectGroup: () -> Unit,
    onOpenFolder: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 2.dp, start = 4.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Folder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = group.relativeDir,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${group.areaLabel} · ${group.files.size} 项 · ${Formatters.formatBytes(group.totalBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onOpenFolder != null) {
            IconButton(
                onClick = onOpenFolder,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = "在文件管理中打开目录",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
        TextButton(
            onClick = onToggleSelectGroup,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = if (allSelected) "取消本目录" else "全选此目录",
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun FileItemRow(
    file: ScannedFile,
    isSelected: Boolean,
    showDirLine: Boolean,
    onClick: () -> Unit,
    onToggleSelect: () -> Unit
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    val adviceVisual = riskVisual(file.advice.level)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onToggleSelect
            ),
        shape = RoundedCornerShape(12.dp),
        color = containerColor
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FileThumbnailBox(file = file, sizeDp = 48)
            Spacer(Modifier.width(10.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = Formatters.formatBytes(file.sizeBytes),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    MicroBadge(
                        text = file.advice.level.badgeLabel,
                        bg = adviceVisual.bg,
                        fg = adviceVisual.fg
                    )
                    if (!file.ownerAppName.isNullOrBlank()) {
                        MicroBadge(
                            text = if (file.ownerInstalled) file.ownerAppName else "${file.ownerAppName}(已卸载)",
                            bg = MaterialTheme.colorScheme.surfaceVariant,
                            fg = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (file.isChatMedia) {
                        MicroBadge(
                            text = "聊天",
                            bg = Color(0xFFE0E7FF),
                            fg = Color(0xFF3730A3)
                        )
                    }
                    if (file.userId != 0) {
                        MicroBadge(
                            text = "分身",
                            bg = Color(0xFFF3E8FF),
                            fg = Color(0xFF6B21A8)
                        )
                    }
                    if (file.detectedByMagic) {
                        MicroBadge(
                            text = "疑似${file.extension.uppercase()}",
                            bg = Color(0xFFFEF3C7),
                            fg = Color(0xFF92400E)
                        )
                    }
                }

                val subText = if (showDirLine) {
                    "${Formatters.formatShortDate(file.lastModifiedMs)} · ${file.relativeDir}"
                } else {
                    val date = Formatters.formatShortDate(file.lastModifiedMs)
                    if (date.isNotEmpty()) "$date · ${file.advice.summary}" else file.advice.summary
                }
                Text(
                    text = subText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Checkbox(
                checked = isSelected,
                onCheckedChange = { onToggleSelect() }
            )
        }
    }
}

@Composable
fun FileThumbnailBox(file: ScannedFile, sizeDp: Int) {
    val context = LocalContext.current
    val visual = categoryVisual(file.category)
    val supportsImagePreview = file.category == FileCategory.IMAGE ||
        file.category == FileCategory.VIDEO ||
        (!file.requiresShizuku && file.category == FileCategory.APK && file.extension == "apk")

    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(visual.color.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center
    ) {
        if (supportsImagePreview) {
            Icon(
                imageVector = visual.icon,
                contentDescription = null,
                tint = visual.color.copy(alpha = 0.65f),
                modifier = Modifier.size((sizeDp * 0.48f).dp)
            )
            val modelData: Any = if (file.requiresShizuku || file.category == FileCategory.APK) {
                file
            } else {
                File(file.path)
            }
            val request = remember(file.path, file.lastModifiedMs) {
                ImageRequest.Builder(context)
                    .data(modelData)
                    .memoryCacheKey("thumb:${file.path}:${file.lastModifiedMs}")
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = file.name,
                contentScale = if (file.category == FileCategory.APK) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (file.category == FileCategory.VIDEO) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayCircle,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = visual.icon,
                    contentDescription = null,
                    tint = visual.color,
                    modifier = Modifier.size(20.dp)
                )
                if (file.extension.isNotEmpty()) {
                    Text(
                        text = file.extension.uppercase().take(5),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = visual.color,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun MicroBadge(text: String, bg: Color, fg: Color) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = bg
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
        )
    }
}

@Composable
fun BatchDeleteBar(
    selectedCount: Int,
    selectedBytes: Long,
    allVisibleSelected: Boolean,
    onToggleSelectAllVisible: () -> Unit,
    onClearSelection: () -> Unit,
    onDelete: () -> Unit,
    deleteButtonLabel: String = "删除"
) {
    Surface(
        shadowElevation = 8.dp,
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            HorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "已选 $selectedCount 项",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "将释放 ${Formatters.formatBytes(selectedBytes)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                TextButton(
                    onClick = onToggleSelectAllVisible,
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Text(if (allVisibleSelected) "取消全选" else "全选当前")
                }

                TextButton(
                    onClick = onClearSelection,
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) {
                    Text("清空")
                }

                Spacer(Modifier.width(4.dp))

                Button(
                    onClick = onDelete,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(deleteButtonLabel)
                }
            }
        }
    }
}
