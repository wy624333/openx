package com.wy.openx.data.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `FileContentReader.isBinary` 的判定锁定。
 *
 * ## 为什么需要
 * 附件预览会把文件按 UTF-8 解码后塞进消息正文。图片/压缩包/PDF 不做二进制判定就会变成
 * 一屏乱码（用户实际遇到：JPEG 的 Exif/ICC_PROFILE 段被当正文显示）。
 *
 * 而判定过严又会反向出事：中文源码、带 emoji 的文本被误判成二进制后预览直接消失，
 * 用户会以为附件没上传成功。所以两侧都要锁：二进制必须拦住，中文/emoji 必须放过。
 */
class FileContentReaderBinaryTest {

    private fun check(bytes: ByteArray) = FileContentReader.isBinary(bytes, bytes.size)

    @Test
    fun `JPEG 头部判为二进制`() {
        val jpeg = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10,
            0x4A, 0x46, 0x49, 0x46, 0x00, 0x01
        ) + ByteArray(512) { (it % 256).toByte() }
        assertTrue(check(jpeg))
    }

    @Test
    fun `ZIP 与 PDF 判为二进制`() {
        val zip = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00, 0x08, 0x00) +
            ByteArray(400) { (it % 200).toByte() }
        assertTrue(check(zip))

        val pdf = "%PDF-1.7\n".toByteArray() + byteArrayOf(0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte()) +
            ByteArray(400) { (it % 240).toByte() }
        assertTrue(check(pdf))
    }

    @Test
    fun `含 NUL 字节即判为二进制`() {
        assertTrue(check("hello\u0000world".toByteArray()))
    }

    @Test
    fun `中文文本不误判`() {
        val zh = "支持JPG图片吗？这是一段中文测试文本，包含标点符号。\n".repeat(20).toByteArray()
        assertFalse(check(zh))
    }

    @Test
    fun `中文加 emoji 不误判`() {
        val text = "测试😀🎉中文表情符号混排，正常文本。".repeat(20).toByteArray()
        assertFalse(check(text))
    }

    @Test
    fun `源码与 Markdown 不误判`() {
        val code = "fun main() {\n\tprintln(\"hello\")\n}\n".repeat(20).toByteArray()
        assertFalse(check(code))

        val md = "| 列1 | 列2 |\n|---|---|\n| 数据 | 值 |\n".repeat(20).toByteArray()
        assertFalse(check(md))
    }

    @Test
    fun `空内容不判为二进制`() {
        assertFalse(check(ByteArray(0)))
    }
}
