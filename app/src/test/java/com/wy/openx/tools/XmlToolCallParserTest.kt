package com.wy.openx.tools

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `XmlToolCallParser` 的两种标签写法都要能解析。
 *
 * ## 为什么两种都要锁
 * 模型把工具调用写成 XML 正文时，OpenX 靠这个解析器把它还原成结构化调用。解析不出来时
 * 用户看到的是整段 `<function=browser>` / `<parameter=action>` 原文刷在气泡里，且工具
 * 根本不会执行（表现为「AI 跑到一半停住」）。
 *
 * 两种写法实际都出现过：
 * - 属性式 `<invoke name="terminal">`：Anthropic 风格网关；
 * - 等号直连式 `<function=browser>`：本地小模型（qwen4-35b-a3b-ud-iq4_xs 实测）。
 * 后者此前完全不匹配，是用户报「回复里有 <什么> 英文」的直接原因。
 */
class XmlToolCallParserTest {

    /** 实测样本：qwen4-35b-a3b-ud-iq4_xs 的真实输出（截短了 script 内容）。 */
    private val equalsStyle = """
        长脚本触发连接断开。用一次短脚本做最后验证。
        <tool_call>
        <function=browser>
        <parameter=action>
        evaluate
        </parameter>
        <parameter=script>
        (() => { const c = document.querySelector('canvas'); return JSON.stringify({ok:true}); })()
        </parameter>
        <parameter=tabId>
        tab-6
        </parameter>
        </function>
        </tool_call>
    """.trimIndent()

    /** Anthropic 风格：属性式。 */
    private val attrStyle = """
        <tool_calls>
        <invoke name="terminal">
        <parameter name="command">ls -la</parameter>
        <parameter name="timeout">300</parameter>
        </invoke>
        </tool_calls>
    """.trimIndent()

    @Test
    fun `等号直连式能解析出工具名与参数`() {
        val calls = XmlToolCallParser.parse(equalsStyle)
        assertEquals("应解析出 1 个调用: $calls", 1, calls.size)
        val c = calls[0]
        assertEquals("browser", c.name)
        val args = JsonParser.parseString(c.arguments).asJsonObject
        assertEquals("evaluate", args.get("action").asString)
        assertEquals("tab-6", args.get("tabId").asString)
        assertTrue("script 应保留为字符串", args.get("script").asString.contains("querySelector"))
    }

    @Test
    fun `属性式仍能解析（不能回归）`() {
        val calls = XmlToolCallParser.parse(attrStyle)
        assertEquals(1, calls.size)
        assertEquals("terminal", calls[0].name)
        val args = JsonParser.parseString(calls[0].arguments).asJsonObject
        assertEquals("ls -la", args.get("command").asString)
        assertEquals(300L, args.get("timeout").asLong)
    }

    @Test
    fun `等号直连式能被 strip 干净`() {
        val stripped = XmlToolCallParser.strip(equalsStyle)
        assertTrue("不应残留 <function=", !stripped.contains("<function="))
        assertTrue("不应残留 <parameter=", !stripped.contains("<parameter="))
        assertTrue("不应残留 <tool_call>", !stripped.contains("<tool_call>"))
        assertTrue("应保留正文", stripped.contains("长脚本触发连接断开"))
    }

    @Test
    fun `无外壳的等号直连式也能被检测到`() {
        // 没有 <tool_call> 外壳，只有 <function=...>，也要触发流式抑制
        val bare = "<function=browser>\n<parameter=action>\nevaluate\n</parameter>\n</function>"
        assertTrue(XmlToolCallParser.hasMarker(bare))
        assertTrue("firstMarkerIndex 应能定位", XmlToolCallParser.firstMarkerIndex(bare) >= 0)
        assertEquals(1, XmlToolCallParser.parse(bare).size)
    }

    @Test
    fun `普通正文不会被误判成工具调用`() {
        val plain = "这段文字里提到了 function 和 parameter 两个单词，但没有尖括号标签。"
        assertTrue(!XmlToolCallParser.hasMarker(plain))
        assertTrue(XmlToolCallParser.parse(plain).isEmpty())
    }

    @Test
    fun `参数值类型推断保持一致`() {
        val xml = """
            <tool_call>
            <function=terminal>
            <parameter=command>echo hi</parameter>
            <parameter=timeout>120</parameter>
            <parameter=enabled>true</parameter>
            </function>
            </tool_call>
        """.trimIndent()
        val args = JsonParser.parseString(XmlToolCallParser.parse(xml)[0].arguments).asJsonObject
        assertEquals("echo hi", args.get("command").asString)
        assertEquals(120L, args.get("timeout").asLong)
        assertEquals(true, args.get("enabled").asBoolean)
    }

    @Test
    fun `普通正文末尾无需暂扣`() {
        assertEquals(0, XmlToolCallParser.trailingMarkerPrefixLength("现在写入文件，然后检查"))
        assertEquals(0, XmlToolCallParser.trailingMarkerPrefixLength("a < b"))
        assertEquals(0, XmlToolCallParser.trailingMarkerPrefixLength(""))
    }

    @Test
    fun `仅暂扣末尾可能是标记前缀的字符`() {
        assertEquals(1, XmlToolCallParser.trailingMarkerPrefixLength("正文<"))
        assertEquals(5, XmlToolCallParser.trailingMarkerPrefixLength("正文<tool"))
        assertEquals(5, XmlToolCallParser.trailingMarkerPrefixLength("正文<TOOL"))
        assertEquals(5, XmlToolCallParser.trailingMarkerPrefixLength("正文<｜｜DS"))
        assertEquals(0, XmlToolCallParser.trailingMarkerPrefixLength("正文<toolx"))
        assertEquals(0, XmlToolCallParser.trailingMarkerPrefixLength("正文<tool_calls>"))
    }
}
