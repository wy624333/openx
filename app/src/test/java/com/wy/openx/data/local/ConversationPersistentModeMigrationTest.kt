package com.wy.openx.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.sql.Connection
import java.sql.DriverManager

/**
 * 迁移 26→27（会话级 `persistentMode`）回归。
 *
 * 为什么单独测：这一版只加了一列，看起来最"无风险"，但迁移写错的代价是这个项目
 * 出过的事故形态——**一开 APP 就崩、用户以为历史全没了**（库打不开，数据其实还在）。
 * 而且这列控制"会话会不会自己反复跑"，默认值写错（比如漏掉 DEFAULT）会让升级后
 * 老会话全部变成开启持续模式，用户一发消息就停不下来。
 *
 * 同样用 JDBC 直连 SQLite 验证真实 SQL 语义，而不是只做文本比对。
 */
class ConversationPersistentModeMigrationTest {

    private fun newDb(): Connection = DriverManager.getConnection("jdbc:sqlite::memory:")

    /** 26 版 conversations 表（没有 persistentMode），带两条老数据。 */
    private fun seedV26(c: Connection) {
        c.createStatement().execute(
            """
            CREATE TABLE conversations (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                title TEXT NOT NULL,
                meta TEXT NOT NULL,
                active INTEGER NOT NULL DEFAULT 0,
                requestCount INTEGER NOT NULL DEFAULT 0,
                lastInputTokens INTEGER NOT NULL DEFAULT 0,
                isPinned INTEGER NOT NULL DEFAULT 0,
                lastActiveAt INTEGER NOT NULL DEFAULT 0,
                isArchived INTEGER NOT NULL DEFAULT 0,
                providerId TEXT,
                model TEXT,
                fastMode INTEGER NOT NULL DEFAULT 0,
                titleFinalized INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        c.createStatement().execute(
            "INSERT INTO conversations (title, meta, fastMode) VALUES ('老会话A', 'meta', 1), ('老会话B', 'meta', 0)"
        )
    }

    /** 与 DatabaseProvider.MIGRATION_26_27 里执行的语句保持一致。 */
    private fun migrate26to27(c: Connection) {
        c.createStatement().execute("ALTER TABLE conversations ADD COLUMN persistentMode INTEGER NOT NULL DEFAULT 0")
    }

    @Test
    fun `升级后新列存在且默认关闭`() {
        val c = newDb()
        seedV26(c)
        migrate26to27(c)
        val values = c.createStatement().executeQuery("SELECT persistentMode FROM conversations ORDER BY id").use { rs ->
            buildList { while (rs.next()) add(rs.getInt(1)) }
        }
        // 老会话必须是「关」：升级不该让用户手上的会话突然开始自动续跑。
        assertEquals("老会话升级后 persistentMode 必须默认为 0（关闭）", listOf(0, 0), values)
        c.close()
    }

    @Test
    fun `升级不丢失也不改动原有数据`() {
        val c = newDb()
        seedV26(c)
        val before = c.createStatement().executeQuery(
            "SELECT id, title, meta, fastMode, titleFinalized FROM conversations ORDER BY id"
        ).use { rs ->
            buildList { while (rs.next()) add(listOf(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getInt(5))) }
        }
        migrate26to27(c)
        val after = c.createStatement().executeQuery(
            "SELECT id, title, meta, fastMode, titleFinalized FROM conversations ORDER BY id"
        ).use { rs ->
            buildList { while (rs.next()) add(listOf(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getInt(5))) }
        }
        assertEquals("迁移绝不能删行或改内容", before, after)
        c.close()
    }

    @Test
    fun `新列可以正常开关`() {
        val c = newDb()
        seedV26(c)
        migrate26to27(c)
        c.createStatement().execute("UPDATE conversations SET persistentMode = 1 WHERE id = 2")
        val v = c.createStatement().executeQuery("SELECT persistentMode FROM conversations WHERE id = 2").use { rs ->
            rs.next(); rs.getInt(1)
        }
        assertEquals(1, v)
        c.close()
    }

    /**
     * 文本一致性：实体声明了 `persistentMode`，迁移就必须真的加这一列，且迁移已注册进
     * `addMigrations`。漏注册 = 升级时找不到 26→27 直接抛异常（库打不开）。
     */
    @Test
    fun `实体字段与迁移注册一致`() {
        val root = guessProjectDir()
        val entity = java.io.File(root, "app/src/main/java/com/wy/openx/data/local/ConversationEntity.kt").readText()
        val provider = java.io.File(root, "app/src/main/java/com/wy/openx/data/local/DatabaseProvider.kt").readText()
        val database = java.io.File(root, "app/src/main/java/com/wy/openx/data/local/AppDatabase.kt").readText()

        assertTrue(
            "ConversationEntity 必须声明 persistentMode 字段（否则 Room 与迁移 schema 不一致）",
            Regex("""val\s+persistentMode\s*:\s*Boolean""").containsMatchIn(entity)
        )
        assertTrue(
            "DatabaseProvider 必须存在 26→27 且添加 persistentMode 列",
            Regex("""ALTER TABLE conversations ADD COLUMN persistentMode""").containsMatchIn(provider)
        )
        assertTrue(
            "MIGRATION_26_27 必须注册进 addMigrations，否则升级时无迁移可用直接崩溃",
            Regex("""MIGRATION_25_26\s*,\s*MIGRATION_26_27""").containsMatchIn(provider)
        )
        assertFalse(
            "AppDatabase 版本必须已升到 27（否则新列不会被写入 schema 校验）",
            Regex("""version\s*=\s*26""").containsMatchIn(database)
        )
    }

    private fun guessProjectDir(): String {
        var dir: java.io.File? = java.io.File("").absoluteFile
        while (dir != null) {
            if (java.io.File(dir, "app/build.gradle.kts").exists()) return dir.absolutePath
            dir = dir.parentFile
        }
        error("找不到项目根目录（含 app/build.gradle.kts）")
    }
}
