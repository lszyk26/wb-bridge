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

/** UI 的唯一状态入口：账号、当前选中项、对话框与提示。 */
class AppState(private val context: Context) {

    private val store = AccountStore(context)

    private var accountsState by mutableStateOf(store.all())
    val accounts: List<Account> get() = accountsState

    private var activeState by mutableStateOf(store.active())
    val active: Account? get() = activeState

    val apiKey: String = store.apiKey()

    var tab by mutableStateOf(0)
    var report by mutableStateOf<AccountStore.Report?>(null)
    var note by mutableStateOf<String?>(null)
    var help by mutableStateOf(false)
    var pendingDelete by mutableStateOf<Account?>(null)

    fun refresh() {
        accountsState = store.all()
        activeState = store.active()
    }

    fun importText(text: String) {
        val parsed = AccountJson.parse(text)
        parsed.fatal?.let {
            note = it
            return
        }
        if (parsed.accounts.isEmpty()) {
            note = "没有可导入的账号（${parsed.invalid} 项无效）"
            return
        }
        report = store.merge(parsed.accounts, parsed.invalid)
        refresh()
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
