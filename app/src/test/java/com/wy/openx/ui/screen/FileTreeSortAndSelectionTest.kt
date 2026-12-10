package com.wy.openx.ui.screen

import com.wy.openx.container.FileEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 文件树顶栏三件事的纯逻辑测试：排序比较器、批量操作前的路径去嵌套、以及
 * 「已选 N 项」所依赖的可见性语义。
 *
 * 这些逻辑都是纯函数，抽出来测比在 Compose 里靠肉眼点更可靠——尤其是排序，
 * 目录恒在前这一条一旦写反，整个树的结构感就没了。
 */
class FileTreeSortAndSelectionTest {

    private fun dir(name: String, modified: Long = 0) =
        FileEntry(name = name, isDirectory = true, size = 0, lastModified = modified)

    private fun file(name: String, size: Long = 0, modified: Long = 0) =
        FileEntry(name = name, isDirectory = false, size = size, lastModified = modified)

    // ===== 排序 =====

    @Test
    fun `按名称排序时目录恒在文件之前`() {
        val items = listOf(file("aaa.txt"), dir("zzz"), file("bbb.txt"), dir("yyy"))
        val sorted = items.sortedWith(fileTreeComparator(FileTreeSortMode.NAME))
        assertEquals(listOf("yyy", "zzz", "aaa.txt", "bbb.txt"), sorted.map { it.name })
    }

    @Test
    fun `按名称排序忽略大小写`() {
        val items = listOf(file("Banana.txt"), file("apple.txt"), file("Cherry.txt"))
        val sorted = items.sortedWith(fileTreeComparator(FileTreeSortMode.NAME))
        assertEquals(listOf("apple.txt", "Banana.txt", "Cherry.txt"), sorted.map { it.name })
    }

    @Test
    fun `按大小排序是降序且目录仍在前`() {
        val items = listOf(
            file("small.txt", size = 10),
            dir("dirA"),
            file("big.txt", size = 9000),
            file("mid.txt", size = 500)
        )
        val sorted = items.sortedWith(fileTreeComparator(FileTreeSortMode.SIZE))
        assertEquals(listOf("dirA", "big.txt", "mid.txt", "small.txt"), sorted.map { it.name })
    }

    @Test
    fun `按修改时间排序是降序且目录仍在前`() {
        val items = listOf(
            file("old.txt", modified = 100),
            dir("dirA"),
            file("new.txt", modified = 900),
            file("mid.txt", modified = 500)
        )
        val sorted = items.sortedWith(fileTreeComparator(FileTreeSortMode.MODIFIED))
        assertEquals(listOf("dirA", "new.txt", "mid.txt", "old.txt"), sorted.map { it.name })
    }

    @Test
    fun `排序枚举名可往返解析且未知值退回按名称`() {
        FileTreeSortMode.entries.forEach { mode ->
            assertEquals(mode, FileTreeSortMode.fromName(mode.name))
        }
        assertEquals(FileTreeSortMode.NAME, FileTreeSortMode.fromName(null))
        assertEquals(FileTreeSortMode.NAME, FileTreeSortMode.fromName("NO_SUCH_MODE"))
    }

    // ===== 批量操作的路径去嵌套 =====

    @Test
    fun `父子同时选中时只保留父目录`() {
        val paths = listOf("/root/workspace/a/b/c", "/root/workspace/a", "/root/workspace/a/b")
        assertEquals(listOf("/root/workspace/a"), collapseNestedPaths(paths))
    }

    @Test
    fun `同前缀的兄弟目录不会被误判为父子`() {
        // /a/bc 不是 /a/b 的子路径，只差一个字符
        val paths = listOf("/a/b", "/a/bc", "/a/bcd")
        assertEquals(listOf("/a/b", "/a/bc", "/a/bcd"), collapseNestedPaths(paths))
    }

    @Test
    fun `互不包含的路径全部保留且顺序稳定`() {
        val paths = listOf("/x/one", "/y/two", "/z/three")
        assertEquals(paths, collapseNestedPaths(paths))
    }

    @Test
    fun `重复路径只保留一份`() {
        val paths = listOf("/a", "/a", "/a")
        assertEquals(listOf("/a"), collapseNestedPaths(paths))
    }

    @Test
    fun `空输入返回空列表`() {
        assertEquals(emptyList<String>(), collapseNestedPaths(emptyList()))
    }

    // ===== 批量粘贴的自嵌套保护 =====

    /** 与 [pasteBatch] 里判断同构：目标就是源自己，或落在源内部，都必须跳过。 */
    private fun isSelfNested(src: String, dstParent: String): Boolean {
        val name = src.substringAfterLast('/')
        val target = if (dstParent == "/") "/$name" else "$dstParent/$name"
        return target == src || target.startsWith("$src/")
    }

    @Test
    fun `粘到自己所在目录算自嵌套`() {
        assertTrue(isSelfNested("/root/a.txt", "/root"))
    }

    @Test
    fun `把目录粘到它自己内部算自嵌套`() {
        assertTrue(isSelfNested("/root/dir", "/root/dir/sub"))
    }

    @Test
    fun `粘到兄弟目录不算自嵌套`() {
        assertFalse(isSelfNested("/root/a.txt", "/root/other"))
    }

    @Test
    fun `同名兄弟目录不算自嵌套`() {
        // /root/dir2 不是 /root/dir 的内部
        assertFalse(isSelfNested("/root/dir", "/root/dir2"))
    }

    // ===== 批量粘贴计划：冲突与非法项分类 =====

    @Test
    fun `无冲突时计划里全部可执行`() {
        val plan = buildBatchPastePlan(
            sources = listOf("/src/a.txt", "/src/b.txt"),
            dstParent = "/dst",
            isCut = false,
            exists = { false }
        )
        assertEquals(listOf("a.txt", "b.txt"), plan.items.map { it.name })
        assertEquals(emptyList<String>(), plan.conflicts)
        assertEquals(emptyList<String>(), plan.skipped)
        assertEquals(listOf("/dst/a.txt", "/dst/b.txt"), plan.items.map { it.target })
    }

    @Test
    fun `目标已存在的项进 conflicts 但仍可执行`() {
        val plan = buildBatchPastePlan(
            sources = listOf("/src/a.txt", "/src/b.txt"),
            dstParent = "/dst",
            isCut = true,
            exists = { it == "/dst/a.txt" }
        )
        // 冲突项不排除出 items：用户选「覆盖」时它要被执行
        assertEquals(listOf("a.txt", "b.txt"), plan.items.map { it.name })
        assertEquals(listOf("a.txt"), plan.conflicts)
    }

    @Test
    fun `自嵌套项被排除出执行列表并计入 skipped`() {
        val plan = buildBatchPastePlan(
            sources = listOf("/dst/dir"),
            dstParent = "/dst/dir/sub",
            isCut = false,
            exists = { false }
        )
        assertEquals(emptyList<BatchPasteItem>(), plan.items)
        assertEquals(1, plan.skipped.size)
        assertTrue(plan.skipped.first().contains("自身内部"))
    }

    @Test
    fun `粘到源所在目录的同名目标算冲突而非自嵌套`() {
        // 剪切 /a/x.txt 到 /a 本身：目标等于源，属于非法
        val plan = buildBatchPastePlan(
            sources = listOf("/a/x.txt"),
            dstParent = "/a",
            isCut = true,
            exists = { true }
        )
        assertEquals(emptyList<BatchPasteItem>(), plan.items)
        assertEquals(1, plan.skipped.size)
    }

    @Test
    fun `根目录下粘贴的路径拼接正确`() {
        val plan = buildBatchPastePlan(
            sources = listOf("/src/a.txt"),
            dstParent = "/",
            isCut = false,
            exists = { false }
        )
        assertEquals(listOf("/a.txt"), plan.items.map { it.target })
    }
}
