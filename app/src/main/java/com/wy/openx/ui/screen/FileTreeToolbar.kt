package com.wy.openx.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlaylistAddCheck
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wy.openx.container.FileEntry
import com.wy.openx.ui.theme.Accent
import com.wy.openx.ui.theme.Panel
import com.wy.openx.ui.theme.TextPrimary
import com.wy.openx.ui.theme.TextSecondary

/** 文件树排序方式。目录恒排在文件之前，此枚举只决定同类之间的次序。 */
internal enum class FileTreeSortMode(val label: String) {
    NAME("按名称"),
    SIZE("按大小"),
    MODIFIED("按修改时间");

    companion object {
        fun fromName(name: String?): FileTreeSortMode =
            entries.firstOrNull { it.name == name } ?: NAME
    }
}

/**
 * 按 [mode] 生成条目比较器。
 *
 * 目录始终在前（与 [com.wy.openx.container.BrowseFileSystem] 里 listFiles 的原始次序一致），
 * 大小与修改时间都取**降序**：大文件、新文件更有可能是用户要找的那个。
 */
internal fun fileTreeComparator(mode: FileTreeSortMode): Comparator<FileEntry> =
    Comparator { a, b ->
        if (a.isDirectory != b.isDirectory) return@Comparator if (a.isDirectory) -1 else 1
        when (mode) {
            FileTreeSortMode.NAME -> a.name.compareTo(b.name, ignoreCase = true)
            FileTreeSortMode.SIZE -> b.size.compareTo(a.size)
            FileTreeSortMode.MODIFIED -> b.lastModified.compareTo(a.lastModified)
        }
    }

/**
 * 文件树顶栏：常态是「菜单 / 多选 / 刷新」，进入多选后整行切换成
 * 「已选 N 项 / 全选 / 批量操作 / 完成」。
 *
 * 多选态直接替换整行而不是并排追加按钮：侧边栏宽度有限，两套按钮并存会挤成图标海。
 * 两个下拉菜单的展开状态留在本组件内：DropdownMenu 必须锚在触发按钮上，
 * 提到调用方就丢了锚点，会飘到屏幕左上角。
 */
@Composable
internal fun FileTreeTopBar(
    selectionMode: Boolean,
    selectedCount: Int,
    allSelected: Boolean,
    showHidden: Boolean,
    sortMode: FileTreeSortMode,
    onEnterSelection: () -> Unit,
    onExitSelection: () -> Unit,
    onToggleSelectAll: () -> Unit,
    onRefresh: () -> Unit,
    onSearch: () -> Unit,
    onImport: () -> Unit,
    onToggleHidden: () -> Unit,
    onSortChange: (FileTreeSortMode) -> Unit,
    onBatchCopy: () -> Unit,
    onBatchCut: () -> Unit,
    onBatchDelete: () -> Unit,
    onBatchCompress: () -> Unit
) {
    var rootMenuExpanded by remember { mutableStateOf(false) }
    var batchMenuExpanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!selectionMode) {
            Box {
                IconButton(onClick = { rootMenuExpanded = true }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.MoreVert, "更多操作", tint = TextSecondary, modifier = Modifier.size(20.dp))
                }
                FileTreeRootMenu(
                    expanded = rootMenuExpanded,
                    showHidden = showHidden,
                    sortMode = sortMode,
                    onDismiss = { rootMenuExpanded = false },
                    onSearch = { rootMenuExpanded = false; onSearch() },
                    onImport = { rootMenuExpanded = false; onImport() },
                    onToggleHidden = { rootMenuExpanded = false; onToggleHidden() },
                    onSortChange = { rootMenuExpanded = false; onSortChange(it) }
                )
            }
            IconButton(onClick = onEnterSelection, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.PlaylistAddCheck, "多选", tint = TextSecondary, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onRefresh, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Outlined.Refresh, "刷新", tint = TextSecondary, modifier = Modifier.size(20.dp))
            }
            return@Row
        }

        Text(
            text = if (selectedCount == 0) "选择条目" else "已选 $selectedCount 项",
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp)
        )
        IconButton(onClick = onToggleSelectAll, modifier = Modifier.size(36.dp)) {
            Icon(
                Icons.Default.SelectAll,
                if (allSelected) "取消全选" else "全选",
                tint = if (allSelected) Accent else TextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
        Box {
            IconButton(
                onClick = { batchMenuExpanded = true },
                enabled = selectedCount > 0,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    Icons.Default.MoreVert,
                    "批量操作",
                    tint = if (selectedCount > 0) TextSecondary else TextSecondary.copy(alpha = 0.35f),
                    modifier = Modifier.size(20.dp)
                )
            }
            FileTreeBatchMenu(
                expanded = batchMenuExpanded,
                onDismiss = { batchMenuExpanded = false },
                onCopy = { batchMenuExpanded = false; onBatchCopy() },
                onCut = { batchMenuExpanded = false; onBatchCut() },
                onDelete = { batchMenuExpanded = false; onBatchDelete() },
                onCompress = { batchMenuExpanded = false; onBatchCompress() }
            )
        }
        IconButton(onClick = onExitSelection, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.Check, "完成", tint = Accent, modifier = Modifier.size(20.dp))
        }
    }
}

/** 多选态的批量操作下拉。 */
@Composable
private fun FileTreeBatchMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onDelete: () -> Unit,
    onCompress: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = Panel
    ) {
        DropdownMenuItem(
            text = { Text("复制", fontSize = 13.sp, color = TextPrimary) },
            leadingIcon = {
                Icon(Icons.Default.ContentCopy, null, tint = TextSecondary, modifier = Modifier.size(18.dp))
            },
            onClick = onCopy
        )
        DropdownMenuItem(
            text = { Text("剪切", fontSize = 13.sp, color = TextPrimary) },
            leadingIcon = {
                Icon(Icons.Default.ContentCut, null, tint = TextSecondary, modifier = Modifier.size(18.dp))
            },
            onClick = onCut
        )
        DropdownMenuItem(
            text = { Text("压缩为 zip", fontSize = 13.sp, color = TextPrimary) },
            leadingIcon = {
                Icon(Icons.Default.Archive, null, tint = TextSecondary, modifier = Modifier.size(18.dp))
            },
            onClick = onCompress
        )
        HorizontalDivider(color = TextSecondary.copy(alpha = 0.15f))
        DropdownMenuItem(
            text = { Text("删除", fontSize = 13.sp, color = MaterialTheme.colorScheme.error) },
            leadingIcon = {
                Icon(
                    Icons.Default.Delete,
                    null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
            },
            onClick = onDelete
        )
    }
}

/**
 * 文件树右上角的 ⋯ 菜单：搜索 / 导入 / 显示隐藏文件 / 排序。
 *
 * 排序三项并排列出而不做成二级子菜单：只有三种、切换频繁，多一层点击不划算。
 */
@Composable
internal fun FileTreeRootMenu(
    expanded: Boolean,
    showHidden: Boolean,
    sortMode: FileTreeSortMode,
    onDismiss: () -> Unit,
    onSearch: () -> Unit,
    onImport: () -> Unit,
    onToggleHidden: () -> Unit,
    onSortChange: (FileTreeSortMode) -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = Panel,
        modifier = Modifier.heightIn(max = 420.dp)
    ) {
        DropdownMenuItem(
            text = { Text("搜索", fontSize = 13.sp, color = TextPrimary) },
            leadingIcon = { Icon(Icons.Default.Search, null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
            onClick = onSearch
        )
        DropdownMenuItem(
            text = { Text("导入", fontSize = 13.sp, color = TextPrimary) },
            leadingIcon = { Icon(Icons.Outlined.FileUpload, null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
            onClick = onImport
        )
        DropdownMenuItem(
            text = { Text("显示隐藏文件", fontSize = 13.sp, color = TextPrimary) },
            leadingIcon = {
                Icon(
                    if (showHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                    null,
                    tint = if (showHidden) Accent else TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = if (showHidden) {
                { Icon(Icons.Default.Check, null, tint = Accent, modifier = Modifier.size(18.dp)) }
            } else null,
            onClick = onToggleHidden
        )
        HorizontalDivider(color = TextSecondary.copy(alpha = 0.15f))
        FileTreeSortMode.entries.forEach { mode ->
            DropdownMenuItem(
                text = {
                    Text(
                        mode.label,
                        fontSize = 13.sp,
                        color = if (mode == sortMode) Accent else TextPrimary
                    )
                },
                trailingIcon = if (mode == sortMode) {
                    { Icon(Icons.Default.Check, null, tint = Accent, modifier = Modifier.size(18.dp)) }
                } else null,
                onClick = { onSortChange(mode) }
            )
        }
    }
}

/**
 * 文件树搜索框：胶囊底 + 前置放大镜 + 清空按钮。
 *
 * 用 [BasicTextField] 而不是 OutlinedTextField：侧边栏宽度窄、行高紧，
 * OutlinedTextField 的 56dp 最小高度和描边在这条横条里显得笨重。
 */
@Composable
internal fun FileTreeSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    Surface(
        shape = RoundedCornerShape(50),
        color = Panel,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Search,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
            ) {
                if (query.isEmpty()) {
                    Text(
                        "搜索文件名",
                        color = TextSecondary.copy(alpha = 0.6f),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 9.dp)
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = TextPrimary,
                        fontSize = 13.sp
                    ),
                    cursorBrush = SolidColor(Accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 9.dp)
                        .focusRequester(focusRequester)
                )
            }
            IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Close, "关闭搜索", tint = TextSecondary, modifier = Modifier.size(16.dp))
            }
        }
    }
}
