package com.wbbridge.app.net

import com.wbbridge.app.account.Account
import com.wbbridge.app.account.Region
import com.wbbridge.app.ui.I18n
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 任务中心：签到 + 成长任务（点亮 / 领奖）。
 *
 * 端点都按上游客户端的实测口径来，不是猜的：
 *
 *  · 签到状态 `POST {billing}/billing/meter/checkin-activity-status`
 *    （旧路径 `/v2/billing/meter/checkin-activity-status` 兜底）
 *  · 每日签到 `POST {billing}/v2/billing/meter/daily-checkin`
 *  · 任务列表 `GET {chat}/v2/activity/growth/tasks`
 *    （国际版另有一份「等级族」在 `{base}/activity/growth/tasks`，两份合并）
 *  · 接取 `POST {chat}/v2/activity/growth/tasks/accept`，body `{"task_codes":[…]}`（复数）
 *  · 领奖 `POST {chat}/activity/growth/tasks/{code}/claim`，路径带 code、无 body
 *  · 活跃上报 `POST {billing}/v2/report`，`chat_request_send` 事件，
 *    **userId 必填**，缺了服务端会 200 但静默丢弃
 *  · 领养 Buddy `POST {chat}/activity/growth/buddy/agreement` + `/buddy/first`
 *  · 国际版一次性加油包 `POST {billing}/billing/ide/trial`
 *
 * 所有写动作之间留间隔，别把一串请求拍在同一毫秒里——那是最像脚本的形态。
 */
object TaskCenter {

    data class Task(
        val code: String,
        val title: String,
        val status: String,
        val current: Int,
        val target: Int,
        val claimed: Boolean,
        val locked: Boolean,
        val credit: String,
    ) {
        val done: Boolean get() = claimed || status == "completed"
        val claimable: Boolean get() = done && !claimed
        val ratio: Float
            get() = when {
                target > 0 -> (current.toFloat() / target).coerceIn(0f, 1f)
                done -> 1f
                else -> 0f
            }
    }

    data class Snapshot(
        val checkinActive: Boolean = false,
        val checkedIn: Boolean = false,
        val streak: Int = 0,
        val tasks: List<Task> = emptyList(),
        val message: String = "",
    )

    data class RunResult(
        val ok: Boolean,
        val checkedIn: Boolean = false,
        val claimed: Int = 0,
        val done: Int = 0,
        val message: String = "",
        /** 签到的真实结论：成功 / 已签过 / 活动没开 / 失败。 */
        val checkin: CheckinState = CheckinState.UNKNOWN,
        /** 活跃上报成功次数。 */
        val reported: Int = 0,
        /** 这次接取的任务数。 */
        val accepted: Int = 0,
        /** 任务总数（done 是其中已完成数）。 */
        val total: Int = 0,
        /** 明确失败的步骤数；0 才算「一切正常」。 */
        val failed: Int = 0,
    )

    /** 签到结论。ALREADY 与 INACTIVE 必须分开：上游都用 10001 打发，但意思完全不同。 */
    enum class CheckinState { SUCCESS, ALREADY, INACTIVE, FAILED, UNKNOWN }

    data class CheckinOutcome(val state: CheckinState, val detail: String = "") {
        val ok: Boolean get() = state == CheckinState.SUCCESS || state == CheckinState.ALREADY
    }

    private data class CheckinStatus(
        val active: Boolean = false,
        val checkedIn: Boolean = false,
        val error: String = "",
    )

    // ---------------------------------------------------------------- //
    // 端点
    // ---------------------------------------------------------------- //

    private fun billingBase(region: Region): String =
        if (region == Region.GLOBAL) Wire.GLOBAL_BASE else "https://www.codebuddy.cn"

    private fun chatBase(region: Region): String =
        if (region == Region.GLOBAL) Wire.GLOBAL_BASE else Wire.CN_CHAT_BASE

    private fun headers(account: Account, platform: String? = null): Map<String, String> {
        val region = account.region
        val identity = Wire.identity(region)
        val origin = Wire.origin(region)
        val map = mutableMapOf(
            "Authorization" to "Bearer ${account.accessToken}",
            "Accept" to "application/json, text/plain, */*",
            "Content-Type" to "application/json",
            "Origin" to origin,
            "Referer" to "$origin/",
            "User-Agent" to identity.userAgent,
            "X-Product" to "SaaS",
            "X-IDE-Type" to "WorkBuddy",
            "X-IDE-Name" to "WorkBuddy",
            "X-IDE-Version" to identity.clientVersion,
        )
        if (account.uid.isNotEmpty()) map["X-User-Id"] = account.uid
        if (account.domain.isNotEmpty()) map["X-Domain"] = account.domain
        if (platform != null) map["X-Client-Platform"] = platform
        return map
    }

    private data class Resp(val status: Int, val body: JSONObject?)

    private fun call(
        method: String,
        url: String,
        account: Account,
        body: String? = null,
        platform: String? = null,
        timeout: Int = 20_000,
    ): Resp {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 10_000
                readTimeout = timeout
                headers(account, platform).forEach { (key, value) -> setRequestProperty(key, value) }
                if (body != null) {
                    doOutput = true
                    val bytes = body.toByteArray(Charsets.UTF_8)
                    setFixedLengthStreamingMode(bytes.size)
                    outputStream.use { it.write(bytes) }
                }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            Resp(status, runCatching { JSONObject(text) }.getOrNull())
        } catch (e: Exception) {
            Resp(0, null)
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun JSONObject.codeOk(): Boolean {
        if (!has("code")) return true
        val code = optInt("code", 0)
        return code == 0 || code == 200
    }

    private fun JSONObject.data(): JSONObject = optJSONObject("data") ?: JSONObject()

    // ---------------------------------------------------------------- //
    // 读状态
    // ---------------------------------------------------------------- //

    fun snapshot(account: Account): Snapshot {
        val status = checkinStatus(account)

        // 连登天数：只读，失败不影响别的。
        var streak = 0
        runCatching {
            val resp = call("GET", chatBase(account.region) + "/activity/growth/streak", account)
            if (resp.status in 200..299) {
                streak = resp.body?.data()?.optJSONObject("streak")?.optInt("days", 0) ?: 0
            }
        }

        val tasks = runCatching { listTasks(account) }.getOrElse { emptyList() }
        return Snapshot(status.active, status.checkedIn, streak, tasks, status.error)
    }

    /** 签到活动状态：新路径优先，旧路径兜底。 */
    private fun checkinStatus(account: Account): CheckinStatus {
        val base = billingBase(account.region)
        val statusPaths = listOf(
            "/billing/meter/checkin-activity-status",
            "/v2/billing/meter/checkin-activity-status",
        )
        var error = ""
        for (path in statusPaths) {
            val resp = call("POST", base + path, account, "{}")
            if (resp.status in 200..299 && resp.body != null) {
                val data = resp.body.data()
                return CheckinStatus(
                    active = data.optBoolean("active", data.optBoolean("Active", false)),
                    checkedIn = data.optBoolean("today_checked_in", data.optBoolean("todayCheckedIn", false)),
                )
            }
            if (resp.status != 404 && resp.status != 0) error = errorText(resp)
        }
        return CheckinStatus(error = error)
    }

    /**
     * 单独签到。
     *
     * 上游对「今天已经签过」和「活动没开」都回 10001，光看 code 分不出来——所以先拉一次
     * 活动状态再判定：活动开着才叫「今日已签到」，没开就是「签到未开放」，不再谎报。
     */
    fun checkin(account: Account): CheckinOutcome {
        val status = checkinStatus(account)
        val base = billingBase(account.region)
        val resp = call("POST", "$base/v2/billing/meter/daily-checkin", account, "{}")
        val code = resp.body?.optInt("code", -1) ?: -1
        val text = errorText(resp)
        return when {
            resp.status in 200..299 && code == 0 -> CheckinOutcome(CheckinState.SUCCESS)
            code == 10001 || text.contains("10001") -> when {
                // 活动明确开着：10001 就是「今天签过了」。
                status.active || status.checkedIn ->
                    CheckinOutcome(CheckinState.ALREADY)
                // 活动没开：不能签，也不该说成已签。
                else -> CheckinOutcome(CheckinState.INACTIVE, text)
            }
            else -> CheckinOutcome(CheckinState.FAILED, text)
        }
    }


    /** 任务列表；国际版把「等级族」和「桌面族」两份合并，同 code 取状态更靠后的那份。 */
    private fun listTasks(account: Account): List<Task> {
        val merged = LinkedHashMap<String, Task>()
        val base = chatBase(account.region)
        val sources = mutableListOf<Pair<String, String?>>(base + "/v2/activity/growth/tasks" to null)
        if (account.region == Region.GLOBAL) {
            sources.add(0, base + "/activity/growth/tasks" to null)
        }
        for ((url, platform) in sources) {
            val resp = call("GET", url, account, platform = platform)
            if (resp.status !in 200..299) continue
            val rows = resp.body?.data()?.optJSONArray("tasks") ?: continue
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val task = parseTask(row)
                val old = merged[task.code]
                if (old == null || rank(task) > rank(old)) merged[task.code] = task
            }
        }
        return merged.values.sortedWith(compareBy({ it.claimed }, { it.done }, { it.code }))
    }

    private fun rank(task: Task): Int = when {
        task.claimed -> 50
        task.status == "completed" -> 40
        task.status == "accepted" || task.status == "in_progress" -> 30
        task.status == "not_accepted" -> 20
        task.locked -> 5
        else -> 0
    }

    private fun parseTask(row: JSONObject): Task {
        val progress = row.optJSONObject("progress")
        val code = row.optString("task_code").ifBlank { row.optString("code") }
        val title = row.optString("title")
            .ifBlank { row.optString("name") }
            .ifBlank { row.optString("task_name") }
            .ifBlank { code }
        val claimed = row.optBoolean("claimed", false) ||
            row.optString("accept_status") == "claimed"
        val credit = row.optJSONObject("reward")?.let {
            it.optString("credit").ifBlank { it.optString("credits") }
        }.orEmpty()
        return Task(
            code = code,
            title = title,
            status = row.optString("accept_status").ifBlank { row.optString("status") },
            current = progress?.optInt("current", 0) ?: 0,
            target = progress?.optInt("target", 0) ?: 0,
            claimed = claimed,
            locked = row.optBoolean("locked", false),
            credit = credit,
        )
    }

    // ---------------------------------------------------------------- //
    // 一键执行
    // ---------------------------------------------------------------- //

    /**
     * 一键完成：签到 → 活跃上报 → 领养 Buddy → 接取任务 → 领奖 →（国际版）加油包。
     *
     * 每一步失败只记一行，不中断后面的：签到挂了不代表任务也做不了。
     * 但**结论必须按真实产出算**——一个奖励没领到就不能说「执行完成」。
     */
    fun run(account: Account, log: (String) -> Unit): RunResult {
        var claimed = 0
        var failed = 0
        var reported = 0
        var accepted = 0

        val base = billingBase(account.region)

        // 1) 签到
        log(I18n.t("签到…"))
        val outcome = checkin(account)
        when (outcome.state) {
            CheckinState.SUCCESS -> log(I18n.t("签到成功"))
            CheckinState.ALREADY -> log(I18n.t("今日已签到"))
            CheckinState.INACTIVE -> log(I18n.t("签到未开放"))
            else -> {
                failed++
                log(I18n.t("签到失败：%s", outcome.detail))
            }
        }
        sleep(700)

        // 2) 活跃上报：点亮「完成一次对话」这类任务，userId 必填。
        log(I18n.t("上报活跃…"))
        repeat(3) { index ->
            val resp = call("POST", "$base/v2/report", account, JSONArray().put(chatEvent(account)).toString())
            if (resp.status in 200..299 && (resp.body?.codeOk() ?: false)) reported++
            if (index < 2) sleep(900)
        }
        log(I18n.t("活跃上报 %d 次", reported))
        if (reported == 0) failed++
        sleep(700)

        // 3) 领养第一只 Buddy：先同意协议，再 first（幂等，重复调用只会说已领养）。
        val chat = chatBase(account.region)
        call("POST", "$chat/activity/growth/buddy/agreement", account, "{\"agree\":true}")
        sleep(700)
        val buddy = call("POST", "$chat/activity/growth/buddy/first", account, "{}")
        if (buddy.status in 200..299 && (buddy.body?.codeOk() ?: false)) {
            log(I18n.t("Buddy 已就位"))
        }
        sleep(700)

        // 4) 接取 + 领奖
        val tasks = runCatching { listTasks(account) }.getOrDefault(emptyList())
        val todo = tasks.filter { !it.claimed && !it.locked && it.status == "not_accepted" }
        if (todo.isNotEmpty()) {
            log(I18n.t("接取 %d 个任务", todo.size))
            val codes = JSONArray()
            todo.forEach { codes.put(it.code) }
            val resp = call(
                "POST",
                "$chat/v2/activity/growth/tasks/accept",
                account,
                JSONObject().put("task_codes", codes).toString(),
            )
            if (resp.status in 200..299 && (resp.body?.codeOk() ?: false)) {
                accepted = todo.size
            } else {
                failed++
                log(I18n.t("接取失败：%s", errorText(resp)))
            }
            sleep(800)
        } else {
            log(I18n.t("没有可接的任务"))
        }

        val after = runCatching { listTasks(account) }.getOrDefault(tasks)
        val ready = after.filter { it.claimable }
        if (ready.isEmpty()) log(I18n.t("没有可领的奖励"))
        for (task in ready) {
            val resp = claim(account, task.code)
            if (resp.status in 200..299 && (resp.body?.codeOk() ?: false)) {
                claimed++
                log(I18n.t("领取「%s」成功", task.title))
            } else {
                val text = errorText(resp)
                if (text.contains("already", true) || text.contains("已领")) {
                    claimed++
                    log(I18n.t("「%s」已领过", task.title))
                } else {
                    failed++
                    log(I18n.t("领取「%s」失败：%s", task.title, text))
                }
            }
            sleep(800)
        }
        val final = runCatching { listTasks(account) }.getOrDefault(after)
        val done = final.count { it.done }

        // 5) 国际版：一次性加油包
        if (account.region == Region.GLOBAL) {
            val trial = call("POST", "$base/billing/ide/trial", account, "{}")
            val text = errorText(trial)
            when {
                trial.status in 200..299 && (trial.body?.codeOk() ?: false) ->
                    log(I18n.t("加油包已领取"))
                text.contains("14051") -> log(I18n.t("加油包已领过"))
                else -> log(I18n.t("加油包：%s", text.ifBlank { I18n.t("暂不可领") }))
            }
        }

        val checkedIn = outcome.state == CheckinState.SUCCESS || outcome.state == CheckinState.ALREADY
        return RunResult(
            ok = failed == 0,
            checkedIn = checkedIn,
            claimed = claimed,
            done = done,
            message = summarize(outcome.state, claimed, failed),
            checkin = outcome.state,
            reported = reported,
            accepted = accepted,
            total = final.size,
            failed = failed,
        )
    }

    /** 结论按真实产出说：领到奖励 > 签到了 > 什么都没做成 > 有步骤失败。 */
    private fun summarize(checkin: CheckinState, claimed: Int, failed: Int): String = when {
        claimed > 0 && failed > 0 -> I18n.t("领取了 %d 个奖励，另有 %d 步失败", claimed, failed)
        claimed > 0 -> I18n.t("领取了 %d 个奖励", claimed)
        failed > 0 -> I18n.t("有 %d 步失败，没有领到奖励", failed)
        checkin == CheckinState.SUCCESS -> I18n.t("签到成功，没有可领的奖励")
        checkin == CheckinState.ALREADY -> I18n.t("今日已签到，没有可领的奖励")
        checkin == CheckinState.INACTIVE -> I18n.t("签到未开放，没有可领的奖励")
        else -> I18n.t("这次没有可做的任务")
    }

    /** 领奖：chat 域 400 时降级 web 域（部分任务只有网页入口能领）。 */
    private fun claim(account: Account, code: String): Resp {
        val path = "/activity/growth/tasks/$code/claim"
        val first = call("POST", chatBase(account.region) + path, account)
        if (first.status != 400) return first
        val web = if (account.region == Region.GLOBAL) Wire.GLOBAL_BASE else "https://www.workbuddy.cn"
        return call("POST", web + path, account, platform = "web")
    }

    private fun chatEvent(account: Account): JSONObject {
        val now = System.currentTimeMillis()
        val conversation = "wb-" + java.util.UUID.randomUUID().toString().take(8)
        return JSONObject().apply {
            put("eventCode", "chat_request_send")
            put("timestamp", now)
            put("reportDelay", 0)
            put("mode", "craft")
            put("conversationId", conversation)
            put("requestId", conversation)
            put("inputLength", 12)
            put("requestModelId", "deepseek-v4.1-flash")
            put("requestModelName", "DeepSeek V4.1 Flash")
            put("isPlan", false)
            put("isAutoExecuteTerminal", false)
            put("isAutoModify", false)
            put("codebaseEnable", false)
            put("maxToken", 0)
            put("maxSteps", 0)
            put("temperature", 0)
            put("maxRetries", 0)
            put("mentionContexts", JSONArray())
            put("knowledgeId", JSONArray())
            put("knowledgeName", JSONArray())
            put("codebaseId", "")
            put("mentionContextCount", 0)
            put("command", "")
            put("expertId", "")
            put("recommendId", "")
            put("skillId", "")
            put("skillCount", 0)
            put("totalCount", 0)
            put("fileUri", "")
            put("presentAt", now)
            put("traceId", "")
            put("rootRequestId", conversation)
            put("parentConversationId", conversation)
            put("agentName", "default")
            put("agentType", "conversation")
            // 少了这个字段，服务端 200 但静默丢弃——任务永远点不亮。
            put("userId", account.uid)
        }
    }

    private fun errorText(resp: Resp): String {
        val body = resp.body ?: return if (resp.status == 0) I18n.t("连接失败") else "HTTP ${resp.status}"
        val display = body.optJSONObject("displayMsg")?.let {
            it.optString("zh").ifBlank { it.optString("en") }
        }.orEmpty()
        if (display.isNotBlank()) return display
        val msg = body.optString("msg").ifBlank { body.optString("message") }
        val code = if (body.has("code")) body.optInt("code", 0) else 0
        return when {
            msg.isNotBlank() -> msg
            code != 0 -> "code=$code"
            else -> "HTTP ${resp.status}"
        }
    }

    private fun sleep(ms: Long) {
        runCatching { Thread.sleep(ms) }
    }
}
