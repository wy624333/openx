package com.wy.openx.update

import android.content.Context
import com.wy.openx.BuildConfig

/**
 * 更新检查的调度与「用户已忽略的版本」记录。
 *
 * 每天最多自动查一次：次数限制靠时间戳，不是定时任务——本应用没有常驻后台进程，
 * 用户不开软件就没有任何代码在跑，只能等他下次启动时补查。
 *
 * 弹窗提醒后用户可以选择「跳过此版本」，该 versionCode 记在本地，
 * 之后只对更高的版本再提醒，避免同一个版本天天弹。
 */
object UpdateScheduler {

    private const val PREFS = "openx_update"
    private const val KEY_LAST_CHECK_AT = "last_check_at"
    private const val KEY_LAST_FAIL_AT = "last_fail_at"
    private const val KEY_SKIPPED_CODE = "skipped_version_code"

    /** 失败后的重试退避：避免断网时每次启动都白等一次超时，又不至于锁死一整天。 */
    private const val RETRY_BACKOFF_MS = 30L * 60 * 1000

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * 今天是否还没检查过（按**自然日**，不是滚动 24 小时）。
     *
     * 旧实现是「距上次满 24 小时」，导致晚上 21 点查过一次后，第二天早上 9 点启动
     * 距上次只有 12 小时，判定为未到期——用户看到的现象就是「今天启动没查更新」。
     * 改成比自然日：只要跨天就允许再查一次。
     */
    fun isDue(context: Context): Boolean {
        val now = System.currentTimeMillis()
        val lastFail = prefs(context).getLong(KEY_LAST_FAIL_AT, 0L)
        if (lastFail > 0L && now - lastFail < RETRY_BACKOFF_MS) return false
        val last = prefs(context).getLong(KEY_LAST_CHECK_AT, 0L)
        if (last <= 0L) return true
        return dayIndex(now) > dayIndex(last)
    }

    /** 本地时区的「天序号」，用于判断是否跨天。 */
    private fun dayIndex(ms: Long): Long {
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = ms
        return cal.get(java.util.Calendar.YEAR) * 1000L + cal.get(java.util.Calendar.DAY_OF_YEAR)
    }

    /** 记录本次成功检查时间，并清掉失败退避。 */
    fun markChecked(context: Context) {
        prefs(context).edit()
            .putLong(KEY_LAST_CHECK_AT, System.currentTimeMillis())
            .remove(KEY_LAST_FAIL_AT)
            .apply()
    }

    /** 记录本次检查失败（只影响重试退避，不影响「今天已查」）。 */
    private fun markFailed(context: Context) {
        prefs(context).edit()
            .putLong(KEY_LAST_FAIL_AT, System.currentTimeMillis())
            .apply()
    }

    /** 用户主动跳过的版本，不再提醒；返回 0 表示没有跳过记录。 */
    fun skippedVersionCode(context: Context): Int =
        prefs(context).getInt(KEY_SKIPPED_CODE, 0)

    fun skipVersion(context: Context, versionCode: Int) {
        prefs(context).edit().putInt(KEY_SKIPPED_CODE, versionCode).apply()
    }

    /**
     * 到期才真正去查，返回值得提醒的新版本。
     *
     * @return 有新版本且未被用户跳过时返回它；未到期、无新版、查询失败或被跳过都返回 null。
     */
    suspend fun checkIfDue(context: Context): UpdateChecker.Release? {
        if (!isDue(context)) return null
        val release = UpdateChecker.fetchLatest()
        if (release == null) {
            // 失败不占「今天已查」的名额，只走 30 分钟退避：网络恢复后当天还能补查。
            markFailed(context)
            return null
        }
        markChecked(context)
        if (!release.isNewer) return null
        if (release.versionCode <= skippedVersionCode(context)) return null
        return release
    }

    /** 当前安装版本，弹窗文案里用。 */
    fun currentVersion(): String = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
}
