package com.wbbridge.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wbbridge.app.account.Account
import com.wbbridge.app.account.AccountStore

private val TAB_TITLES = listOf("账号", "接口", "记录")

@Composable
fun AppRoot(state: AppState) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) }
        }.getOrNull()
        if (text == null) state.note = "读取文件失败" else state.importText(text)
    }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val ok = runCatching {
            context.contentResolver.openOutputStream(uri)?.use { it.write(state.exportText().toByteArray()) }
        }.isSuccess
        state.note = if (ok) "已导出（含明文 token，注意保管）" else "导出失败"
    }

    LaunchedEffect(state.note) {
        val message = state.note ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        state.note = null
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Header(state)
            TabRow(selectedTabIndex = state.tab) {
                TAB_TITLES.forEachIndexed { index, title ->
                    Tab(
                        selected = state.tab == index,
                        onClick = { state.tab = index },
                        text = { Text(title) },
                    )
                }
            }
            when (state.tab) {
                0 -> AccountsTab(
                    state = state,
                    onImport = { importer.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    onExport = { exporter.launch("wb-accounts.json") },
                )
                1 -> EndpointTab(state, onCopy = state::copy)
                else -> RecordsTab()
            }
        }
    }

    state.report?.let { report -> ReportDialog(report) { state.report = null } }
    if (state.help) HelpDialog { state.help = false }
    state.pendingDelete?.let { account ->
        DeleteDialog(
            account = account,
            onCancel = { state.pendingDelete = null },
            onConfirm = {
                state.delete(account)
                state.pendingDelete = null
            },
        )
    }
}

@Composable
private fun Header(state: AppState) {
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("WB Bridge", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text(
                "0.1.0 开发中",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            state.active?.let { "当前：${it.label}（${it.region.label}）" } ?: "还没有账号",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun AccountsTab(state: AppState, onImport: () -> Unit, onExport: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onImport) { Text("导入 JSON") }
            OutlinedButton(onClick = { state.help = true }) { Text("格式") }
            TextButton(onClick = onExport, enabled = state.accounts.isNotEmpty()) { Text("导出") }
        }
        if (state.accounts.isEmpty()) {
            Empty(
                title = "还没有账号",
                body = "准备一个 JSON 文件后点「导入 JSON」。支持导出包、裸数组和单个账号对象；缺 uid 时会从 JWT 里补。",
            )
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.accounts, key = { it.id }) { account ->
                    AccountRow(
                        account = account,
                        active = state.active?.id == account.id,
                        onUse = { state.select(account) },
                        onDelete = { state.pendingDelete = account },
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun AccountRow(account: Account, active: Boolean, onUse: () -> Unit, onDelete: () -> Unit) {
    Card {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(account.label, fontWeight = FontWeight.SemiBold)
                    if (active) {
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Text(
                                "当前",
                                Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
                Text(
                    "${account.region.label} · ${account.uid.ifBlank { "uid 未知" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    expiryText(account),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (account.expired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = onUse, enabled = !active) { Text(if (active) "使用中" else "切换") }
                TextButton(onClick = onDelete) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun EndpointTab(state: AppState, onCopy: (String, String) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        InfoCard("端点地址", "http://127.0.0.1:8765/v1") { onCopy("端点地址", "http://127.0.0.1:8765/v1") }
        InfoCard("密钥", state.apiKey) { onCopy("密钥", state.apiKey) }
        Card {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("服务状态", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "未启动 · 桥接服务将在下一个里程碑接入",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "账号可以先导入；端点参数固定，客户端配置不会随版本变化。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun InfoCard(title: String, value: String, onCopy: () -> Unit) {
    Card {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onCopy, contentPadding = PaddingValues(0.dp)) { Text("复制") }
        }
    }
}

@Composable
private fun RecordsTab() {
    Empty(
        title = "还没有调用记录",
        body = "桥接服务接入后，这里会列出每次调用的模型、tokens 与积分消耗。",
    )
}

@Composable
private fun Empty(title: String, body: String) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(
            body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ReportDialog(report: AccountStore.Report, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导入完成") },
        text = { Text("新增 ${report.added} 个，更新 ${report.updated} 个，跳过 ${report.invalid} 个。") },
        confirmButton = { TextButton(onClick = onDismiss) { Text("好") } },
    )
}

@Composable
private fun DeleteDialog(account: Account, onCancel: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("删除账号") },
        text = { Text("将从本机移除「${account.label}」，需要时可以重新导入。") },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("删除", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("取消") } },
    )
}

private const val SAMPLE_JSON = """
{
  "version": 1,
  "accounts": [
    {
      "region": "cn",
      "nickname": "演示号",
      "accessToken": "eyJhbGciOi...",
      "refreshToken": "...",
      "expiresAt": 1760000000
    },
    {
      "region": "global",
      "nickname": "demo",
      "accessToken": "eyJhbGciOi..."
    }
  ]
}
"""

@Composable
private fun HelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("账号 JSON 格式") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "支持三种：导出包、裸数组、单账号对象。也接受纯 token 数组。缺 uid 和过期时间时从 JWT 里补。",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    SAMPLE_JSON.trim(),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                )
                Text(
                    "导入文件是明文 token：不要提交到 git、不要发给别人。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("知道了") } },
    )
}

private fun expiryText(account: Account): String = when {
    account.expiresAtMillis == 0L -> "有效期未知"
    account.expired -> "已过期"
    else -> {
        val days = (account.expiresAtMillis - System.currentTimeMillis()) / 86_400_000L
        when {
            days >= 1 -> "$days 天后过期"
            else -> "今天过期"
        }
    }
}
