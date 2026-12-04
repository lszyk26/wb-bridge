package com.wbbridge.app.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal val RECORD_TIME = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
internal val RECORD_FULL_TIME = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
internal val DAY_FORMAT = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

internal fun formatTime(at: Long): String = RECORD_TIME.format(Date(at))

internal fun formatFullTime(at: Long): String = RECORD_FULL_TIME.format(Date(at))

internal fun formatTokens(value: Int): String = String.format(Locale.US, "%,d", value)

internal fun formatDuration(ms: Long): String =
    if (ms < 1000) I18n.t("%d 毫秒", ms) else I18n.t("%.1f 秒", ms / 1000.0)

/** 0 就写 0，别写 0.00；有小数才保留两位。 */
internal fun formatCreditNumber(value: Double): String =
    if (value == 0.0) "0" else String.format(Locale.US, "%.2f", value)

internal fun dayKey(at: Long): String = DAY_FORMAT.format(Date(at))

internal fun dayLabel(key: String): String {
    val today = DAY_FORMAT.format(Date())
    val yesterday = DAY_FORMAT.format(Date(System.currentTimeMillis() - 86_400_000L))
    return when (key) {
        today -> I18n.t("今天")
        yesterday -> I18n.t("昨天")
        else -> key.substring(5)
    }
}
