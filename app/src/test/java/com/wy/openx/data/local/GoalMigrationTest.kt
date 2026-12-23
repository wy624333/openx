package com.wy.openx.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.sql.Connection
import java.sql.DriverManager

/**
 * 迁移 27→28（会话持续目标 `/goal`）回归。
 *
 * 用 JDBC 直连内存 SQLite 跑真实 SQL，而不是只做文本比对：
 * `ALTER TABLE ADD COLUMN` 的默认值语义（尤其 NOT NULL 列能否给既有行回填）
 * 只有真引擎能证明。这一版加错列会让升级后打不开库——表现为「一开 APP 就崩、
 * 用户以为历史全没了」。
 */
class GoalMigrationTest {

    private fun newDb(): Connection = DriverManager.getConnection("jdbc:sqlite::memory:")

    /** 27 版 conversations 表（有 persistentMode，无 goal 系列列）。 */
    private fun seedV27(c: Connection) {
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
                persistentMode INTEGER NOT NULL DEFAULT 0,
                titleFinalized INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        c.createStatement().execute(
            "INSERT INTO conversations (title, meta, persistentMode) VALUES ('会话A', 'm', 1), ('会话B', 'm', 0)"
        )
    }

    /** 与 DatabaseProvider.MIGRATION_27_28 保持一致。 */
    private fun migrate27to28(c: Connection) {
        c.createStatement().execute("ALTER TABLE conversations ADD COLUMN `goal` TEXT")
        c.createStatement().execute("ALTER TABLE conversations ADD COLUMN `goalStatus` TEXT")
        c.createStatement().execute("ALTER TABLE conversations ADD COLUMN `goalTurnCount` INTEGER NOT NULL DEFAULT 0")
        c.createStatement().execute("ALTER TABLE conversations ADD COLUMN `goalTokensUsed` INTEGER NOT NULL DEFAULT 0")
    }

    @Test
    fun `老会话升级后无目标且计数为零`() {
        val c = newDb()
        seedV27(c)
        migrate27to28(c)
        c.createStatement().executeQuery(
            "SELECT goal, goalStatus, goalTurnCount, goalTokensUsed FROM conversations ORDER BY id"
        ).use { rs ->
            while (rs.next()) {
                // goal/goalStatus 必须是 NULL（不是空串）：空串会被 isNullOrBlank 判为无目标，
                // 但语义上「未设定」与「设定了空目标」应统一为 NULL，避免状态歧义。
                assertNull("goal 应为 NULL", rs.getString("goal"))
                assertNull("goalStatus 应为 NULL", rs.getString("goalStatus"))
                assertEquals(0, rs.getInt("goalTurnCount"))
                assertEquals(0, rs.getInt("goalTokensUsed"))
            }
        }
        c.close()
    }

    @Test
    fun `计数列可累加且互不干扰`() {
        val c = newDb()
        seedV27(c)
        migrate27to28(c)
        c.createStatement().execute("UPDATE conversations SET goal='做完 X', goalStatus='ACTIVE' WHERE id=1")
        // 轮数与 token 是两条独立 UPDATE：token 每轮记、轮数只在真起续跑时记。
        c.createStatement().execute("UPDATE conversations SET goalTurnCount = goalTurnCount + 1 WHERE id=1")
        c.createStatement().execute("UPDATE conversations SET goalTokensUsed = goalTokensUsed + 5000 WHERE id=1")
        c.createStatement().execute("UPDATE conversations SET goalTurnCount = goalTurnCount + 1 WHERE id=1")
        c.createStatement().execute("UPDATE conversations SET goalTokensUsed = goalTokensUsed + 3000 WHERE id=1")
        c.createStatement().executeQuery("SELECT goal, goalStatus, goalTurnCount, goalTokensUsed FROM conversations WHERE id=1")
            .use { rs ->
                assertTrue(rs.next())
                assertEquals("做完 X", rs.getString("goal"))
                assertEquals("ACTIVE", rs.getString("goalStatus"))
                assertEquals(2, rs.getInt("goalTurnCount"))
                assertEquals(8000, rs.getInt("goalTokensUsed"))
            }
        c.close()
    }

    @Test
    fun `设定新目标会重置预算计数`() {
        val c = newDb()
        seedV27(c)
        migrate27to28(c)
        c.createStatement().execute("UPDATE conversations SET goalTurnCount=9, goalTokensUsed=99999 WHERE id=1")
        // 复用 updateGoal 的 SQL 语义（覆盖目标即清零计数）
        c.createStatement().execute(
            "UPDATE conversations SET goal='新目标', goalStatus='ACTIVE', goalTurnCount=0, goalTokensUsed=0 WHERE id=1"
        )
        c.createStatement().executeQuery("SELECT goalTurnCount, goalTokensUsed FROM conversations WHERE id=1").use { rs ->
            assertTrue(rs.next())
            assertEquals("换目标必须重新计预算", 0, rs.getInt(1))
            assertEquals(0, rs.getInt(2))
        }
        c.close()
    }

    @Test
    fun `清除目标同时清状态`() {
        val c = newDb()
        seedV27(c)
        migrate27to28(c)
        c.createStatement().execute("UPDATE conversations SET goal='X', goalStatus='ACTIVE' WHERE id=2")
        c.createStatement().execute("UPDATE conversations SET goal=NULL, goalStatus=NULL, goalTurnCount=0, goalTokensUsed=0 WHERE id=2")
        c.createStatement().executeQuery("SELECT goal, goalStatus FROM conversations WHERE id=2").use { rs ->
            assertTrue(rs.next())
            assertNull(rs.getString(1))
            assertNull(rs.getString(2))
        }
        c.close()
    }

    /** 文本一致性：实体字段、迁移语句、迁移注册、库版本四者必须齐备。 */
    @Test
    fun `实体与迁移注册一致`() {
        val root = guessProjectDir()
        val entity = java.io.File(root, "app/src/main/java/com/wy/openx/data/local/ConversationEntity.kt").readText()
        val provider = java.io.File(root, "app/src/main/java/com/wy/openx/data/local/DatabaseProvider.kt").readText()
        val database = java.io.File(root, "app/src/main/java/com/wy/openx/data/local/AppDatabase.kt").readText()

        listOf("goal", "goalStatus", "goalTurnCount", "goalTokensUsed").forEach { col ->
            assertTrue("ConversationEntity 缺少字段 $col", Regex("""val\s+$col\s*:""").containsMatchIn(entity))
            assertTrue("迁移缺少 ADD COLUMN $col", Regex("ADD COLUMN `$col`").containsMatchIn(provider))
        }
        assertTrue(
            "MIGRATION_27_28 必须注册进 addMigrations，否则升级时崩溃",
            Regex("""MIGRATION_26_27\s*,\s*MIGRATION_27_28""").containsMatchIn(provider)
        )
        assertTrue("AppDatabase 版本必须为 28", Regex("""version\s*=\s*28""").containsMatchIn(database))
    }

    private fun guessProjectDir(): String {
        var dir: java.io.File? = java.io.File("").absoluteFile
        while (dir != null) {
            if (java.io.File(dir, "app/build.gradle.kts").exists()) return dir.absolutePath
            dir = dir.parentFile
        }
        error("找不到项目根目录")
    }
}
