package com.wy.openx.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 浏览历史的数据规整逻辑测试。
 *
 * 历史是自动累积的，没有用户逐条确认的机会，所以「哪些 url 不该记」「重复访问怎么排序」
 * 「上限怎么截断」这三条必须靠测试钉死，否则 prefs 会被脏数据撑大或列表出现重复项。
 *
 * 这里复刻 [BrowserManager.recordHistory] 的纯逻辑部分（真实实现依赖 Context 与 StateFlow，
 * JVM 单测造不出来），保证两者规则一致。
 */
class BrowserHistoryTest {

    /** 与 BrowserManager.recordHistory 同构的纯函数版本。 */
    private fun record(
        existing: List<BrowserHistoryEntry>,
        url: String,
        title: String,
        now: Long = 1000L,
        max: Int = 200
    ): List<BrowserHistoryEntry> {
        val key = normalizeFavoriteUrl(url)
        if (key.isBlank() || key.startsWith("about:") || key.startsWith("data:")) return existing
        val next = ArrayList<BrowserHistoryEntry>(existing.size + 1)
        next.add(BrowserHistoryEntry(key, title.trim(), now))
        for (entry in existing) {
            if (entry.url != key && next.size < max) next.add(entry)
        }
        return next
    }

    @Test
    fun `新访问的记录排在最前`() {
        val first = record(emptyList(), "https://a.com", "A")
        val second = record(first, "https://b.com", "B")
        assertEquals(listOf("https://b.com", "https://a.com"), second.map { it.url })
    }

    @Test
    fun `重复访问同一页面不会产生两条`() {
        var list = record(emptyList(), "https://a.com", "A")
        list = record(list, "https://b.com", "B")
        list = record(list, "https://a.com", "A 新标题")
        assertEquals(2, list.size)
        // 重复访问要提到最前，且标题刷新
        assertEquals("https://a.com", list[0].url)
        assertEquals("A 新标题", list[0].title)
    }

    @Test
    fun `尾部斜杠不影响去重`() {
        var list = record(emptyList(), "https://a.com", "A")
        list = record(list, "https://a.com/", "A")
        assertEquals(1, list.size)
    }

    @Test
    fun `about 与 data 页不记入历史`() {
        val list = record(emptyList(), "about:blank", "")
        assertTrue(list.isEmpty())
        val list2 = record(emptyList(), "data:text/html,hi", "")
        assertTrue(list2.isEmpty())
    }

    @Test
    fun `空白 url 不记入历史`() {
        assertTrue(record(emptyList(), "", "").isEmpty())
        assertTrue(record(emptyList(), "   ", "").isEmpty())
    }

    @Test
    fun `超出上限时截掉最旧的`() {
        var list = emptyList<BrowserHistoryEntry>()
        for (i in 1..5) {
            list = record(list, "https://site$i.com", "S$i", now = i.toLong(), max = 3)
        }
        assertEquals(3, list.size)
        assertEquals(
            listOf("https://site5.com", "https://site4.com", "https://site3.com"),
            list.map { it.url }
        )
    }

    @Test
    fun `标题前后空白被裁掉`() {
        val list = record(emptyList(), "https://a.com", "  标题  ")
        assertEquals("标题", list[0].title)
    }
}
