package com.wbbridge.app.net

import com.wbbridge.app.account.Account
import com.wbbridge.app.account.Region
import org.json.JSONArray
import com.wbbridge.app.ui.I18n
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 用账单接口补账号信息。
 *
 * 上游没有字面的 registerTime，但套餐的 CreateTime 就是账号第一次拿到额度的
 * 时间，用它当“账号起点”比导入时间准；同时能顺带看出账号是否被限制。
 *
 * 余额也在这里读：`CycleCapacityRemainPrecise / CycleCapacitySizePrecise` 是本期
 * 剩余与总量，`CycleEndTime` 是重置时间；Bonus Pack 这类赠送额度单独累加。
 * 对话响应里的 `usage.credit` 只代表**这一次**扣了多少，拿它当余额会一直是 0。
 */
object AccountInspector {

    data class Info(
        val since: Long,
        val health: String,
        val message: String = "",
        val plan: String = "",
        val creditKnown: Boolean = false,
        val creditRemain: Double = 0.0,
        val creditTotal: Double = 0.0,
        val creditBonus: Double = 0.0,
        val creditResetAt: Long = 0L,
    )

    fun inspect(account: Account): Info {
        val region = account.region
        val base = if (region == Region.GLOBAL) Wire.GLOBAL_BASE else "https://www.codebuddy.cn"
        val connection = (URL("$base/v2/billing/meter/get-user-resource").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8_000
            readTimeout = 12_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer ${account.accessToken}")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json")
            if (account.uid.isNotEmpty()) setRequestProperty("X-User-Id", account.uid)
            account.enterpriseId?.takeIf { it.isNotEmpty() }?.let {
                setRequestProperty("X-Enterprise-Id", it)
                setRequestProperty("X-Tenant-Id", it)
            }
            if (account.domain.isNotEmpty()) setRequestProperty("X-Domain", account.domain)
        }

        val body = JSONObject().apply {
            put("PageNumber", 1)
            put("PageSize", 100)
            put("ProductCode", "p_tcaca")
            put("Status", JSONArray().put(0).put(3))
            put("PackageEndTimeRangeBegin", format(Date()))
            put("PackageEndTimeRangeEnd", format(Date(System.currentTimeMillis() + 101L * 365 * 24 * 3600 * 1000)))
        }.toString()
        val bytes = body.toByteArray(Charsets.UTF_8)
        connection.setFixedLengthStreamingMode(bytes.size)
        connection.outputStream.use { it.write(bytes) }

        val status = connection.responseCode
        val text = try {
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        } finally {
            connection.disconnect()
        }

        if (status == 401 || text.contains("12153") || text.contains("Offline user session")) {
            return Info(0, "auth", I18n.t("登录失效"))
        }
        if (text.contains("11140") || text.contains("restricted")) {
            return Info(0, "restricted", I18n.t("受限"))
        }
        if (status !in 200..299) return Info(0, "", "HTTP $status")

        val root = runCatching { JSONObject(text) }.getOrNull() ?: return Info(0, "", I18n.t("响应不是 JSON"))
        val code = root.optInt("code", 0)
        if (code != 0) {
            return if (code == 11140) Info(0, "restricted", root.optString("msg"))
            else Info(0, "", root.optString("msg").take(80))
        }

        val data = root.optJSONObject("data")?.optJSONObject("Response")?.optJSONObject("Data")
        val accounts = data?.optJSONArray("Accounts") ?: JSONArray()
        var earliest = Long.MAX_VALUE
        var plan = ""
        // 主套餐：名字里带 Plan 的那条（Free Plan Subscription / Pro Plan …）。
        var mainRemain = 0.0
        var mainTotal = 0.0
        var mainReset = 0L
        var mainFound = false
        var bonus = 0.0
        for (i in 0 until accounts.length()) {
            val row = accounts.optJSONObject(i) ?: continue
            val create = row.optLong("CreateTime", 0L)
            if (create in MIN_TIME..(System.currentTimeMillis() + 86_400_000L)) {
                earliest = minOf(earliest, create)
            }
            val name = row.optString("PackageName").trim()
            if (name.isNotEmpty()) {
                if (plan.isEmpty()) plan = name
                else if (!plan.contains("plan", true) && name.contains("plan", true)) plan = name
            }
            val remain = row.optDoublePrecise("CycleCapacityRemainPrecise")
            val total = row.optDoublePrecise("CycleCapacitySizePrecise")
            val active = row.optInt("Status", 0) == 0
            if (name.contains("plan", true)) {
                if (!mainFound || (active && mainRemain <= 0.0)) {
                    mainFound = true
                    mainRemain = remain
                    mainTotal = total
                    mainReset = parseTime(row.optString("CycleEndTime"))
                }
            } else if (active) {
                // Bonus Pack / 赠送包：过期的不算，免得把已经用完的 30 积分算进余额。
                bonus += remain
            }
        }

        return Info(
            since = if (earliest == Long.MAX_VALUE) 0L else earliest,
            health = "ok",
            plan = plan,
            creditKnown = mainFound,
            creditRemain = mainRemain,
            creditTotal = mainTotal,
            creditBonus = bonus,
            creditResetAt = mainReset,
        )
    }

    /** 优先读 precise 字段（保留小数），没有就退回整数版本。 */
    private fun JSONObject.optDoublePrecise(key: String): Double {
        if (!has(key) || isNull(key)) return 0.0
        val raw = optString(key).trim()
        val precise = raw.toDoubleOrNull()
        if (precise != null) return precise
        return optDouble(key, 0.0)
    }

    private fun parseTime(text: String): Long {
        val value = text.trim()
        if (value.isEmpty()) return 0L
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("Asia/Shanghai")
            }.parse(value)?.time ?: 0L
        }.getOrDefault(0L)
    }

    private fun format(date: Date): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(date)

    private const val MIN_TIME = 1_577_836_800_000L // 2020-01-01
}
