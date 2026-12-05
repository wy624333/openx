package com.wy.openx.browser

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * PixelCopy 截图区域的裁剪逻辑。
 *
 * PixelCopy 的 `srcRect` 必须完整落在 window 内，越界会直接返回失败——
 * 而 WebView 的位置随时可能部分滑出屏幕（键盘弹出、面板动画中）。
 * 更常见的是面板关闭时 WebView 被挂到 hiddenHost（translationX -10000），
 * 此时必须判定为「不可抓」而不是传一个越界矩形过去。
 */
class CaptureRectTest {

    private val screenW = 1080
    private val screenH = 2400

    @Test
    fun `完全可见时原样返回`() {
        val r = BrowserManager.captureRectInScreen(
            locX = 0, locY = 100, viewW = 1080, viewH = 2000,
            screenW = screenW, screenH = screenH
        )
        assertArrayEquals(intArrayOf(0, 100, 1080, 2100), r)
    }

    @Test
    fun `顶部超出时裁到 0`() {
        val r = BrowserManager.captureRectInScreen(
            locX = 0, locY = -50, viewW = 1080, viewH = 500,
            screenW = screenW, screenH = screenH
        )
        assertArrayEquals(intArrayOf(0, 0, 1080, 450), r)
    }

    @Test
    fun `底部超出时裁到屏幕高`() {
        val r = BrowserManager.captureRectInScreen(
            locX = 0, locY = 2000, viewW = 1080, viewH = 1000,
            screenW = screenW, screenH = screenH
        )
        assertArrayEquals(intArrayOf(0, 2000, 1080, 2400), r)
    }

    @Test
    fun `左右超出时双向裁剪`() {
        val r = BrowserManager.captureRectInScreen(
            locX = -100, locY = 100, viewW = 1400, viewH = 500,
            screenW = screenW, screenH = screenH
        )
        assertArrayEquals(intArrayOf(0, 100, 1080, 600), r)
    }

    @Test
    fun `完全在屏幕外时返回 null`() {
        // hiddenHost：translationX -10000
        assertNull(
            BrowserManager.captureRectInScreen(
                locX = -10000, locY = 0, viewW = 1080, viewH = 2000,
                screenW = screenW, screenH = screenH
            )
        )
    }

    @Test
    fun `在屏幕下方时返回 null`() {
        assertNull(
            BrowserManager.captureRectInScreen(
                locX = 0, locY = 2400, viewW = 1080, viewH = 500,
                screenW = screenW, screenH = screenH
            )
        )
    }

    @Test
    fun `宽高为 0 时返回 null`() {
        assertNull(
            BrowserManager.captureRectInScreen(
                locX = 0, locY = 0, viewW = 0, viewH = 2000,
                screenW = screenW, screenH = screenH
            )
        )
        assertNull(
            BrowserManager.captureRectInScreen(
                locX = 0, locY = 0, viewW = 1080, viewH = 0,
                screenW = screenW, screenH = screenH
            )
        )
    }

    @Test
    fun `屏幕尺寸非法时返回 null`() {
        assertNull(
            BrowserManager.captureRectInScreen(
                locX = 0, locY = 0, viewW = 100, viewH = 100,
                screenW = 0, screenH = 0
            )
        )
    }

    @Test
    fun `恰好贴边时仍可抓`() {
        val r = BrowserManager.captureRectInScreen(
            locX = 0, locY = 2300, viewW = 1080, viewH = 100,
            screenW = screenW, screenH = screenH
        )
        assertArrayEquals(intArrayOf(0, 2300, 1080, 2400), r)
    }
}
