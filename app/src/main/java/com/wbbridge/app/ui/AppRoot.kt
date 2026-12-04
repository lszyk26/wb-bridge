package com.wbbridge.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
        if (text == null) {
            state.importError = "读取文件失败"
            state.openImport()
        } else {
            state.draft = text
            state.importError = null
            state.importOpen = true
        }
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

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Crossfade(
                targetState = state.showSettings,
                animationSpec = tween(240),
                label = "page",
            ) { settings ->
                Box(Modifier.fillMaxSize().padding(padding)) {
                    if (settings) {
                        SettingsScreen(state, onExport = { exporter.launch("wb-accounts.json") })
                    } else {
                        HomeScreen(state)
                    }
                }
            }
        }

        SheetOverlay(visible = state.importOpen, onDismiss = { state.importOpen = false }) {
            ImportSheet(
                state = state,
                onPickFile = { importer.launch(arrayOf("application/json", "text/plain", "*/*")) },
            )
        }

        SheetOverlay(visible = state.loginOpen, onDismiss = { state.closeLogin() }) {
            LoginSheet(state)
        }
    }

    state.report?.let { summary -> ReportDialog(summary) { state.report = null } }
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
        Column(Modifier.padding(start = 20.dp, end = 10.dp, top = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "WB BRIDGE",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 2.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "设置",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clickable { state.showSettings = true }.padding(8.dp),
                )
            }

            Spacer(Modifier.height(22.dp))

            Row {
                Box(Modifier.width(4.dp).height(46.dp).background(MaterialTheme.colorScheme.primary))
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("账号", style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        summary(state),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
        }

        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

        if (state.accounts.isEmpty()) {
            EmptyAccounts(Modifier.weight(1f))
        } else {
            LazyColumn(Modifier.weight(1f)) {
                itemsIndexed(state.accounts, key = { _, account -> account.id }) { index, account ->
                    AccountRow(
                        index = index + 1,
                        account = account,
                        active = state.active?.id == account.id,
                        onSelect = { state.select(account) },
                        onDelete = { state.pendingDelete = account },
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                }
                item { Spacer(Modifier.height(10.dp)) }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PrimaryButton("导入 JSON", Modifier.weight(1f)) { state.openImport() }
            SecondaryButton("授权登录", Modifier.weight(1f)) { state.openLogin() }
        }
    }
}

@Composable
private fun AccountRow(
    index: Int,
    account: Account,
    active: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onSelect)
            .padding(start = 20.dp, end = 12.dp, top = 15.dp, bottom = 15.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            index.toString().padStart(2, '0'),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(30.dp).padding(top = 3.dp),
        )
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(account.label, style = MaterialTheme.typography.titleMedium)
                if (active) {
                    Spacer(Modifier.width(9.dp))
                    PulsingDot()
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "使用中",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                "${account.region.label} / ${account.uid.ifBlank { "—" }}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        Box(
            Modifier.size(30.dp).clip(CircleShape).clickable(onClick = onDelete),
            contentAlignment = Alignment.Center,
        ) {
            Text("×", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PulsingDot() {
    val transition = rememberInfiniteTransition(label = "dot")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.22f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "dotAlpha",
    )
    Box(
        Modifier.size(6.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = alpha)),
    )
}

@Composable
private fun EmptyAccounts(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 34.dp)) {
        Text(
            "00",
            style = MaterialTheme.typography.displaySmall.copy(fontSize = 64.sp),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        Spacer(Modifier.height(6.dp))
        Text("还没有账号", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(
            "导入一份 JSON，或走一次浏览器授权。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "←",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.clickable { state.showSettings = false }.padding(8.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text("设置", style = MaterialTheme.typography.headlineSmall)
        }
        Spacer(Modifier.height(14.dp))
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

        Column(Modifier.verticalScroll(rememberScrollState())) {
            SettingRow(
                title = "端点",
                value = "http://127.0.0.1:8765/v1",
                mono = true,
                action = "复制",
                onAction = { state.copy("端点", "http://127.0.0.1:8765/v1") },
            )
            SettingRow(
                title = "密钥",
                value = state.apiKey,
                mono = true,
                action = "复制",
                onAction = { state.copy("密钥", state.apiKey) },
            )
            SettingRow(title = "端口", value = "8765")
            SettingRow(title = "版本", value = "0.2.0 · dev")
            SettingRow(
                title = "账号备份",
                value = "导出为 JSON（含明文 token）",
                action = "导出",
                onAction = onExport,
            )

            Spacer(Modifier.height(30.dp))
            Text(
                "只驱动自己的账号。依赖 WorkBuddy 客户端的私有接口，不是官方 API；" +
                    "使用可能违反服务条款，后果自负。与腾讯 / WorkBuddy 无关联。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(Modifier.height(30.dp))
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
                Text(
                    action,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable(onClick = onAction).padding(8.dp),
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
    }
}

// ------------------------------------------------------------------ //

private fun summary(state: AppState): String = when {
    state.accounts.isEmpty() -> "把 WorkBuddy 接到任意 OpenAI 客户端"
    state.active == null -> "${state.accounts.size} 个 · 未选择"
    else -> "${state.accounts.size} 个 · 当前 ${state.active?.label.orEmpty()}"
}

private fun expiryText(account: Account): String = when {
    account.expiresAtMillis == 0L -> "有效期未知"
    account.expired -> "已过期"
    else -> {
        val days = (account.expiresAtMillis - System.currentTimeMillis()) / 86_400_000L
        if (days >= 1) "$days 天后过期" else "今天过期"
    }
}
