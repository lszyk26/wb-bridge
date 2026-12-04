package com.wbbridge.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wbbridge.app.R
import com.wbbridge.app.account.Account

@Composable
fun AppRoot(state: AppState) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    // 文件选择只负责把内容填进粘贴框，后面和手输走同一条解析路径。
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) }
        }.getOrNull()
        if (text == null) state.importError = "读取文件失败" else state.draft = text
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

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (state.showSettings) {
                SettingsScreen(state, onExport = { exporter.launch("wb-accounts.json") })
            } else {
                HomeScreen(state)
            }
        }
    }

    if (state.importOpen) {
        ImportDialog(
            state = state,
            onPickFile = { importer.launch(arrayOf("application/json", "text/plain", "*/*")) },
            onDismiss = { state.importOpen = false },
        )
    }

    state.report?.let { summary ->
        ReportDialog(summary) { state.report = null }
    }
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

// ------------------------------------------------------------------ //
// 首页
// ------------------------------------------------------------------ //

@Composable
private fun HomeScreen(state: AppState) {
    Column(Modifier.fillMaxSize()) {
        Header(state)

        if (state.accounts.isEmpty()) {
            EmptyAccounts(Modifier.weight(1f)) { state.openImport() }
        } else {
            LazyColumn(Modifier.weight(1f)) {
                items(state.accounts, key = { it.id }) { account ->
                    AccountRow(
                        account = account,
                        active = state.active?.id == account.id,
                        onSelect = { state.select(account) },
                        onDelete = { state.pendingDelete = account },
                    )
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
                item { Spacer(Modifier.height(8.dp)) }
            }
        }

        Box(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            Button(
                onClick = { state.openImport() },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = MaterialTheme.shapes.medium,
            ) {
                Text("导入账号", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun Header(state: AppState) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onPrimary),
                )
            }
            Spacer(Modifier.width(10.dp))
            Text("WB Bridge", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { state.showSettings = true }) {
                Text("设置", style = MaterialTheme.typography.labelLarge)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            summary(state),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun AccountRow(
    account: Account,
    active: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onSelect).padding(horizontal = 20.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(account.label, style = MaterialTheme.typography.titleMedium)
                if (active) {
                    Spacer(Modifier.width(9.dp))
                    Box(
                        Modifier.size(6.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        "当前",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                "${account.region.label} · ${account.uid.ifBlank { "—" }}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = FontFamily.Monospace,
            )
            if (account.expiresAtMillis > 0L) {
                Spacer(Modifier.height(2.dp))
                Text(
                    expiryText(account),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (account.expired) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
        Text(
            "删除",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clickable(onClick = onDelete).padding(8.dp),
        )
    }
}

@Composable
private fun EmptyAccounts(modifier: Modifier = Modifier, onImport: () -> Unit) {
    Column(
        modifier.fillMaxSize().padding(horizontal = 36.dp).clickable(onClick = onImport),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text("+", fontSize = 30.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Spacer(Modifier.height(18.dp))
        Text("还没有账号", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            "导入一份 JSON，或者直接粘贴内容。\n任意层级里的 accessToken / token 都会被识别。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

// ------------------------------------------------------------------ //
// 设置
// ------------------------------------------------------------------ //

@Composable
private fun SettingsScreen(state: AppState, onExport: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("设置", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { state.showSettings = false }) {
                Text("完成", style = MaterialTheme.typography.labelLarge)
            }
        }

        Column(Modifier.verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(12.dp))
            SettingRow(
                title = "端点地址",
                value = "http://127.0.0.1:8765/v1",
                mono = true,
                action = "复制",
                onAction = { state.copy("端点地址", "http://127.0.0.1:8765/v1") },
            )
            SettingRow(
                title = "密钥",
                value = state.apiKey,
                mono = true,
                action = "复制",
                onAction = { state.copy("密钥", state.apiKey) },
            )
            SettingRow(title = "端口", value = "8765")
            SettingRow(title = "版本", value = "0.1.0 · dev")
            SettingRow(
                title = "账号备份",
                value = "导出为 JSON（含明文 token）",
                action = "导出",
                onAction = onExport,
            )

            Spacer(Modifier.height(28.dp))
            Text(
                "只驱动自己的账号；依赖 WorkBuddy 客户端的私有接口，不是官方 API。" +
                    "使用可能违反服务条款，后果自负。与腾讯 / WorkBuddy 无关联。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun SettingRow(
    title: String,
    value: String,
    mono: Boolean = false,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    value,
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
                )
            }
            if (action != null && onAction != null) {
                TextButton(onClick = onAction) { Text(action) }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
    }
}

// ------------------------------------------------------------------ //
// 导入与对话框
// ------------------------------------------------------------------ //

@Composable
private fun ImportDialog(state: AppState, onPickFile: () -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.padding(20.dp)) {
                Text("导入账号", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(4.dp))
                Text(
                    "粘贴 JSON，或者从文件读取。字段只要有 accessToken / token，任何层级都行。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))

                OutlinedTextField(
                    value = state.draft,
                    onValueChange = {
                        state.draft = it
                        state.importError = null
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 170.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    shape = MaterialTheme.shapes.medium,
                    isError = state.importError != null,
                    placeholder = {
                        Text(
                            "{\n  \"accounts\": [ … ]\n}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                )

                state.importError?.let { message ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        message,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onPickFile) { Text("从文件读取") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("取消") }
                    Spacer(Modifier.width(6.dp))
                    Button(
                        onClick = { state.submitImport() },
                        enabled = state.draft.isNotBlank(),
                        shape = MaterialTheme.shapes.small,
                    ) { Text("导入") }
                }
            }
        }
    }
}

@Composable
private fun ReportDialog(summary: AppState.ImportSummary, onDismiss: () -> Unit) {
    val text = buildString {
        append("新增 ${summary.added} 个，更新 ${summary.updated} 个")
        if (summary.skipped > 0) append("，跳过 ${summary.skipped} 个重复项")
        append("。")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导入完成") },
        text = { Text(text) },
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
            TextButton(onClick = onConfirm) {
                Text("删除", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("取消") } },
    )
}

// ------------------------------------------------------------------ //

private fun summary(state: AppState): String = when {
    state.accounts.isEmpty() -> "把 WorkBuddy 接到任意 OpenAI 客户端"
    state.active == null -> "${state.accounts.size} 个账号 · 未选择"
    else -> "${state.accounts.size} 个账号 · 当前 ${state.active?.label.orEmpty()}"
}

private fun expiryText(account: Account): String = when {
    account.expiresAtMillis == 0L -> "有效期未知"
    account.expired -> "已过期"
    else -> {
        val days = (account.expiresAtMillis - System.currentTimeMillis()) / 86_400_000L
        if (days >= 1) "$days 天后过期" else "今天过期"
    }
}
