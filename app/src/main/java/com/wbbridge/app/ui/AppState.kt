package com.wbbridge.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wbbridge.app.account.Account
import com.wbbridge.app.account.AccountJson
import com.wbbridge.app.account.AccountStore

/** UI 的唯一状态入口：账号、当前选中项、导入流程与提示。 */
class AppState(private val context: Context) {

    private val store = AccountStore(context)

    private var accountsState by mutableStateOf(store.all())
    val accounts: List<Account> get() = accountsState

    private var activeState by mutableStateOf(store.active())
    val active: Account? get() = activeState

    val apiKey: String = store.apiKey()

    var showSettings by mutableStateOf(false)
    var importOpen by mutableStateOf(false)
    var draft by mutableStateOf("")
    var importError by mutableStateOf<String?>(null)
    var report by mutableStateOf<ImportSummary?>(null)
    var note by mutableStateOf<String?>(null)
    var pendingDelete by mutableStateOf<Account?>(null)

    data class ImportSummary(val added: Int, val updated: Int, val skipped: Int)

    fun refresh() {
        accountsState = store.all()
        activeState = store.active()
    }

    fun openImport() {
        importError = null
        importOpen = true
    }

    /** 粘贴框和文件选择器共用同一条路径：先填进 [draft]，再走这里解析。 */
    fun submitImport() {
        val parsed = AccountJson.parse(draft)
        parsed.fatal?.let {
            importError = it
            return
        }
        val merged = store.merge(parsed.accounts)
        refresh()
        report = ImportSummary(merged.added, merged.updated, parsed.skipped)
        draft = ""
        importError = null
        importOpen = false
    }

    fun exportText(): String = AccountJson.export(accounts)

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
}
