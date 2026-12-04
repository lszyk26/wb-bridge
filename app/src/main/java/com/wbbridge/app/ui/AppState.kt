package com.wbbridge.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wbbridge.app.account.Account
import com.wbbridge.app.account.AccountJson
import com.wbbridge.app.account.AccountStore
import com.wbbridge.app.account.Region
import com.wbbridge.app.net.AccountInspector
import com.wbbridge.app.net.AccountKeeper
import com.wbbridge.app.net.LoginClient
import com.wbbridge.app.server.CallLog
import com.wbbridge.app.server.ServerService
import com.wbbridge.app.server.ServerStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class LoginPhase { IDLE, STARTING, WAITING }

/** UI 的唯一状态入口：账号、当前选中项、导入与登录流程。 */
class AppState(private val context: Context) {

    private val store = AccountStore(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var accountsState by mutableStateOf(store.all())
    val accounts: List<Account> get() = accountsState

    private var activeState by mutableStateOf(store.active())
    val active: Account? get() = activeState

    val apiKey: String = store.apiKey()

    var tab by mutableStateOf(0)
    var showSettings by mutableStateOf(false)

    var importOpen by mutableStateOf(false)
    var draft by mutableStateOf("")
    var importError by mutableStateOf<String?>(null)
    var report by mutableStateOf<ImportSummary?>(null)

    var loginOpen by mutableStateOf(false)
    var loginRegion by mutableStateOf(Region.CN)
    var loginPhase by mutableStateOf(LoginPhase.IDLE)
    var loginError by mutableStateOf<String?>(null)
    var loginUrl by mutableStateOf<String?>(null)

    var note by mutableStateOf<String?>(null)
    var pendingDelete by mutableStateOf<Account?>(null)

    /** 设置项：进 App 就自动拉起本地端点。 */
    var autoStart by mutableStateOf(store.autoStart())
        private set

    // 所有属性初始化完之后再跑：enrich 是异步的，但 refresh() 要用到上面的状态。
    init {
        CallLog.load(context)
        enrichAccounts()
        // 账号保活：App 活着的时候每半小时探一遍，掉线的能早点发现。
        AccountKeeper.onChanged = { scope.launch(Dispatchers.Main) { refresh() } }
        AccountKeeper.start(context)
        if (autoStart && store.active() != null && !ServerStatus.running) startServer()
    }

    data class ImportSummary(
        val added: Int,
        val updated: Int,
        val skipped: Int,
        /** 导入后是否还在测试账号。 */
        val testing: Boolean = false,
        val ok: Int = 0,
        val bad: Int = 0,
        val unknown: Int = 0,
        /** 当前账号不能用时，自动切到了谁。 */
        val switchedTo: String? = null,
    )

    val loginWaiting: Boolean get() = loginPhase == LoginPhase.WAITING

    fun refresh() {
        accountsState = store.all()
        activeState = store.active()
    }

    /**
     * 补账号状态和年龄。
     *
     * 导入包里带 addedAt / create_time 的账号已经有年龄，但 health 还是空的，
     * 所以按 lastChecked 判断：12 小时内检查过的跳过，其余逐个拉一次账单。
     * 顺序执行 + 间隔 250ms，避免一次导入几十个号时把上游打爆。
     */
    private fun enrichAccounts() {
        if (enriching) return
        enriching = true
        scope.launch {
            try {
                val now = System.currentTimeMillis()
                store.all().forEach { account ->
                    val fresh = account.lastChecked > 0L && now - account.lastChecked < 12 * 3600_000L
                    if (fresh) return@forEach
                    val info = runCatching { AccountInspector.inspect(account) }.getOrNull() ?: return@forEach
                    val updated = account.copy(
                        since = info.since.takeIf { it > 0L } ?: account.since,
                        health = info.health.ifBlank { account.health },
                        restricted = when (info.health) {
                            "restricted" -> true
                            "ok" -> false
                            else -> account.restricted
                        },
                        lastChecked = if (info.health.isNotEmpty()) System.currentTimeMillis() else account.lastChecked,
                    )
                    if (updated != account) {
                        store.update(updated)
                        withContext(Dispatchers.Main) { refresh() }
                    }
                    delay(250)
                }
            } finally {
                enriching = false
            }
        }
    }

    fun openImport() {
        importError = null
        importOpen = true
    }

    fun submitImport(): Boolean {
        val parsed = AccountJson.parse(draft)
        parsed.fatal?.let {
            importError = it
            return false
        }
        val merged = store.merge(parsed.accounts)
        refresh()
        report = ImportSummary(
            added = merged.added,
            updated = merged.updated,
            skipped = parsed.skipped,
            testing = parsed.accounts.isNotEmpty(),
        )
        draft = ""
        importError = null
        // 导入完立刻验一遍：能不能用、是免费还是 Pro，都在这时候定下来。
        if (parsed.accounts.isNotEmpty()) testAccounts(parsed.accounts)
        return true
    }

    /**
     * 导入后逐个测试账号：拉一次账单（不消耗积分），拿到 health / 套餐 / 账号年龄。
     * 全部测完再看当前账号还能不能用，不能用就换一个能用的。
     */
    private fun testAccounts(incoming: List<Account>) {
        scope.launch {
            var ok = 0
            var bad = 0
            var unknown = 0
            for (account in incoming) {
                val current = store.all().firstOrNull { it.id == account.id } ?: continue
                val info = runCatching { AccountInspector.inspect(current) }.getOrNull()
                when {
                    info == null -> unknown++
                    info.health == "ok" -> ok++
                    info.health.isEmpty() -> unknown++
                    else -> bad++
                }
                if (info != null) {
                    val updated = current.copy(
                        since = info.since.takeIf { it > 0L } ?: current.since,
                        health = info.health.ifBlank { current.health },
                        plan = info.plan.ifBlank { current.plan },
                        restricted = when (info.health) {
                            "restricted" -> true
                            "ok" -> false
                            else -> current.restricted
                        },
                        lastChecked = if (info.health.isNotEmpty()) System.currentTimeMillis() else current.lastChecked,
                    )
                    if (updated != current) store.update(updated)
                }
                withContext(Dispatchers.Main) { refresh() }
                delay(250)
            }

            // 当前账号明确不能用（登录失效 / 被限制 / 过期）才换，网络抖动不算。
            var switched: String? = null
            val activeNow = store.active()
            val activeUsable = activeNow != null && !activeNow.expired &&
                activeNow.health != "auth" && activeNow.health != "restricted"
            if (!activeUsable) {
                val candidate = store.all().firstOrNull {
                    !it.expired && it.health != "auth" && it.health != "restricted"
                }
                if (candidate != null) {
                    store.setActive(candidate)
                    switched = candidate.label
                }
            }

            withContext(Dispatchers.Main) {
                refresh()
                report = report?.copy(testing = false, ok = ok, bad = bad, unknown = unknown, switchedTo = switched)
                if (switched != null) note = "当前账号不可用，已切到「$switched」"
            }
        }
    }

    fun updateAutoStart(value: Boolean) {
        autoStart = value
        store.setAutoStart(value)
    }

    fun exportText(): String = AccountJson.export(accounts)

    fun openLogin() {
        loginError = null
        loginUrl = null
        loginPhase = LoginPhase.IDLE
        loginOpen = true
    }

    fun closeLogin() {
        loginOpen = false
        loginPhase = LoginPhase.IDLE
        loginUrl = null
    }

    suspend fun runLogin() {
        if (loginPhase == LoginPhase.WAITING || loginPhase == LoginPhase.STARTING) return
        loginError = null
        loginPhase = LoginPhase.STARTING
        val region = loginRegion

        val session = try {
            withContext(Dispatchers.IO) { LoginClient.start(region) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loginError = e.message ?: "无法发起授权"
            loginPhase = LoginPhase.IDLE
            return
        }

        loginUrl = session.url
        loginPhase = LoginPhase.WAITING
        openBrowser(session.url)

        val deadline = System.currentTimeMillis() + LOGIN_TIMEOUT_MS
        while (currentCoroutineContext().isActive && System.currentTimeMillis() < deadline) {
            delay(POLL_INTERVAL_MS)
            val result = try {
                withContext(Dispatchers.IO) { LoginClient.poll(session) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LoginClient.Poll.Pending
            }
            when (result) {
                is LoginClient.Poll.Pending -> Unit
                is LoginClient.Poll.Failed -> {
                    loginError = result.message
                    loginPhase = LoginPhase.IDLE
                    return
                }
                is LoginClient.Poll.Done -> {
                    addLoggedIn(region, result.credential)
                    return
                }
            }
        }

        if (currentCoroutineContext().isActive) {
            loginError = "授权超时，可以重试"
            loginPhase = LoginPhase.IDLE
        }
    }

    fun openBrowser(url: String?) {
        if (url.isNullOrBlank()) return
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure {
            loginError = "打开浏览器失败，可以复制链接手动打开"
        }
    }

    private fun addLoggedIn(region: Region, credential: LoginClient.Credential) {
        val account = Account(
            id = "${region.name}:${credential.uid.take(8).ifBlank { credential.accessToken.hashCode().toString() }}",
            region = region,
            accessToken = credential.accessToken,
            refreshToken = credential.refreshToken,
            expiresAt = credential.expiresAt,
            uid = credential.uid,
            nickname = credential.nickname,
            domain = credential.domain.ifBlank {
                if (region == Region.GLOBAL) "www.workbuddy.ai" else "https://copilot.tencent.com"
            },
            source = "oauth",
        )
        store.merge(listOf(account))
        store.setActive(account)
        refresh()
        loginPhase = LoginPhase.IDLE
        loginUrl = null
        loginOpen = false
        note = "已添加 ${account.label}"
        enrichAccounts()
    }

    fun select(account: Account) {
        store.setActive(account)
        refresh()
        note = "已切换到 ${account.label}"
    }

    fun delete(account: Account) {
        store.delete(account)
        refresh()
        note = "已删除 ${account.label}"
    }

    fun copy(label: String, text: String) {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText(label, text))
        note = "已复制$label"
    }

    fun startServer() {
        runCatching {
            context.startForegroundService(Intent(context, ServerService::class.java))
        }.onFailure {
            ServerStatus.lastError = it.message ?: "无法启动服务"
        }
    }

    fun stopServer() {
        context.stopService(Intent(context, ServerService::class.java))
        ServerStatus.running = false
    }

    companion object {
        private const val POLL_INTERVAL_MS = 2_000L
        private const val LOGIN_TIMEOUT_MS = 5 * 60_000L

        @Volatile
        private var enriching = false
    }
}
