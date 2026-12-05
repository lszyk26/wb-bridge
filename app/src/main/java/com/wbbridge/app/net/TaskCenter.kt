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
        /** 进度已满或上游明说完成；claimed 表示奖励已经领走。 */
        val completed: Boolean = false,
    ) {
        val done: Boolean get() = claimed || completed
        val claimable: Boolean get() = done && !claimed
        /** 已接取（上游开始计数）。没接取的任务做了也不算数。 */
        val accepted: Boolean
            get() = status == "accepted" || status == "in_progress" || status == "processing"
        /** 还没接取：现在该做的是「去完成」，不是等它自己完成。 */
        val needsAccept: Boolean
            get() = !claimed && !locked && !accepted && !done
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
     *
     * 国内版签到入口在客户端叫「Buddy 加油站」，但网页端个人中心也有一份；
     * 主域签不动时换网页域再试一次，别因为一个域没开活动就断定签不了。
     */
    fun checkin(account: Account): CheckinOutcome {
        val status = checkinStatus(account)
        val bases = buildList {
            add(billingBase(account.region))
            val web = if (account.region == Region.GLOBAL) Wire.GLOBAL_BASE else "https://www.workbuddy.cn"
            if (web != billingBase(account.region)) add(web)
        }
        var last = CheckinOutcome(CheckinState.FAILED, I18n.t("连接失败"))
        for ((index, base) in bases.withIndex()) {
            val resp = call("POST", "$base/v2/billing/meter/daily-checkin", account, "{}")
            val code = resp.body?.optInt("code", -1) ?: -1
            val text = errorText(resp)
            last = when {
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
            // 成功 / 已签 / 明确失败都不再换域重试；只有「未开放」才可能是这个域没活动。
            if (last.state != CheckinState.INACTIVE || index == bases.lastIndex) break
            sleep(600)
        }
        return last
    }


    /**
     * 任务列表。
     *
     * 国内版和国际版的任务族在不同域上各有一份，全部拉回来按 code 合并，同 code 取状态更靠后的那份。
     * 网页域也兜一份：客户端任务页为空时，网页端往往还有连登、盲盒这类入口。
     */
    private fun listTasks(account: Account): List<Task> {
        val merged = LinkedHashMap<String, Task>()
        val chat = chatBase(account.region)
        val web = if (account.region == Region.GLOBAL) Wire.GLOBAL_BASE else "https://www.workbuddy.cn"
        val sources = mutableListOf(
            chat + "/v2/activity/growth/tasks" to null,
            chat + "/activity/growth/tasks" to null,
            web + "/activity/growth/tasks" to "web",
        )
        for ((url, platform) in sources) {
            val resp = call("GET", url, account, platform = platform)
            if (resp.status !in 200..299) continue
            val data = resp.body?.data() ?: continue
            // 任务数组可能挂在 tasks / list / items 上，字段名上游改过几次。
            val rows = data.optJSONArray("tasks")
                ?: data.optJSONArray("list")
                ?: data.optJSONArray("items")
                ?: continue
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val task = parseTask(row)
                if (task.code.isBlank()) continue
                val old = merged[task.code]
                if (old == null || rank(task) > rank(old)) merged[task.code] = task
            }
        }
        return merged.values.sortedWith(compareBy({ it.claimed }, { it.done }, { it.code }))
    }

    private fun rank(task: Task): Int = when {
        task.claimed -> 50
        task.done -> 40
        task.accepted -> 30
        task.locked -> 5
        else -> 20
    }

    private fun parseTask(row: JSONObject): Task {
        val progress = row.optJSONObject("progress") ?: row.optJSONObject("task_progress")
        val code = row.optString("task_code")
            .ifBlank { row.optString("code") }
            .ifBlank { row.optString("taskCode") }
        val title = row.optString("title")
            .ifBlank { row.optString("name") }
            .ifBlank { row.optString("task_name") }
            .ifBlank { code }
        // 状态字段名上游改过：accept_status / status / task_status / state 都可能出现。
        val status = row.optString("accept_status")
            .ifBlank { row.optString("status") }
            .ifBlank { row.optString("task_status") }
            .ifBlank { row.optString("state") }
            .trim()
            .lowercase()
        val claimed = row.optBoolean("claimed", false) ||
            row.optBoolean("is_claimed", false) ||
            status == "claimed" ||
            status == "reward_claimed"
        val current = progress?.optInt("current", 0) ?: 0
        val target = progress?.optInt("target", 0) ?: 0
        val locked = row.optBoolean("locked", false) ||
            row.optBoolean("is_locked", false) ||
            status == "locked"
        // 完成判定不能只认字符串：进度满了也算完成，否则奖励永远领不到。
        val completed = status == "completed" ||
            status == "finished" ||
            status == "done" ||
            (target > 0 && current >= target)
        val credit = row.optJSONObject("reward")?.let {
            it.optString("credit").ifBlank { it.optString("credits") }
        }.orEmpty()
        return Task(
            code = code,
            title = title,
            status = status,
            current = current,
            target = target,
            claimed = claimed,
            locked = locked,
            credit = credit,
            completed = completed,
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
        //
        // 「去完成」这一步不能省：上游只在接取之后才开始计数，跳过它直接做操作等于白做。
        // 判定用 needsAccept（未领、未锁、未接取、未完成），不再精确匹配 "not_accepted"——
        // 上游状态字段改过名，精确匹配会把真实可接的任务全过滤掉。
        val tasks = runCatching { listTasks(account) }.getOrDefault(emptyList())
        if (tasks.isEmpty()) {
            log(I18n.t("上游没有下发任务"))
        } else {
            // 把状态摊开打出来：任务在但接不了的时候，一眼能看出卡在哪。
            log(I18n.t(
                "任务 %d 个：可接 %d · 已接 %d · 可领 %d · 已领 %d · 未解锁 %d",
                tasks.size,
                tasks.count { it.needsAccept },
                tasks.count { it.accepted },
                tasks.count { it.claimable },
                tasks.count { it.claimed },
                tasks.count { it.locked },
            ))
        }
        val todo = tasks.filter { it.needsAccept }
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
                // 批量接取失败就逐个接：有的任务只在单条接口上能接。
                var single = 0
                for (task in todo) {
                    val one = call(
                        "POST",
                        "$chat/v2/activity/growth/tasks/accept",
                        account,
                        JSONObject().put("task_codes", JSONArray().put(task.code)).toString(),
                    )
                    if (one.status in 200..299 && (one.body?.codeOk() ?: false)) {
                        single++
                    } else {
                        log(I18n.t("接取「%s」失败：%s", task.title, errorText(one)))
                    }
                    sleep(600)
                }
                accepted = single
                if (single == 0) failed++
            }
            sleep(800)
        } else if (tasks.isNotEmpty()) {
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

        // 5) 国际版：一次性加油包 + 每日活跃奖励
        //
        // 国际版没有国内版那种「每日签到」，它是「当天在客户端发起过至少一次对话，
        // 次日发放 30/50 积分」。所以这里真打一次最小对话（max_tokens=1）把当天的活跃点亮，
        // 顺带把上面那些活跃上报也变成真实行为——只上报不上游不认。
        if (account.region == Region.GLOBAL) {
            val trial = call("POST", "$base/billing/ide/trial", account, "{}")
            val text = errorText(trial)
            when {
                trial.status in 200..299 && (trial.body?.codeOk() ?: false) ->
                    log(I18n.t("加油包已领取"))
                text.contains("14051") -> log(I18n.t("加油包已领过"))
                else -> log(I18n.t("加油包：%s", text.ifBlank { I18n.t("暂不可领") }))
            }
            sleep(700)
            val active = runCatching { AccountProbe.probe(account) }.getOrNull()
            when (active?.health) {
                "ok" -> log(I18n.t("今日活跃已点亮，积分次日到账"))
                "credit" -> log(I18n.t("积分不足，活跃未点亮"))
                "auth", "restricted" -> log(I18n.t("账号不可用，活跃未点亮"))
                else -> log(I18n.t("活跃点亮失败：%s", active?.message?.ifBlank { I18n.t("未知错误") } ?: I18n.t("未知错误")))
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
