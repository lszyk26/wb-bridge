@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.wbbridge.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wbbridge.app.account.Account
import com.wbbridge.app.account.Region

private const val ENDPOINT = "http://127.0.0.1:8765/v1"
private val TABS = listOf("账号", "接口", "记录")

@Composable
fun AppRoot(state: AppState) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) }
        }.getOrNull()
        if (text == null) {
            state.openImport()
            state.importError = "读取文件失败"
        } else {
            state.openImport()
            state.draft = text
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

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            if (state.showSettings) {
                TopAppBar(
                    title = { Text("设置", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) },
                    navigationIcon = {
                        IconButton(onClick = { state.showSettings = false }) {
                            Icon(Icons.Rounded.ArrowBack, contentDescription = "返回")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                )
            } else {
                TopAppBar(
                    title = { Text("WB Bridge", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) },
                    actions = {
                        IconButton(onClick = { state.showSettings = true }) {
                            Icon(Icons.Rounded.Settings, contentDescription = "设置")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                )
            }
        },
        bottomBar = {
            if (!state.showSettings) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    NavigationBarItem(
                        selected = state.tab == 0,
                        onClick = { state.tab = 0 },
                        icon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                        label = { Text(TABS[0]) },
                    )
                    NavigationBarItem(
                        selected = state.tab == 1,
                        onClick = { state.tab = 1 },
                        icon = { Icon(Icons.Rounded.Dns, contentDescription = null) },
                        label = { Text(TABS[1]) },
                    )
                    NavigationBarItem(
                        selected = state.tab == 2,
                        onClick = { state.tab = 2 },
                        icon = { Icon(Icons.Rounded.History, contentDescription = null) },
                        label = { Text(TABS[2]) },
                    )
                }
            }
        },
        floatingActionButton = {
            AnimatedVisibility(
                visible = state.tab == 0 && !state.showSettings,
                enter = scaleIn(tween(180)) + fadeIn(tween(180)),
                exit = scaleOut(tween(120)) + fadeOut(tween(120)),
            ) {
                ExtendedFloatingActionButton(
                    onClick = { state.openImport() },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("导入") },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (state.showSettings) {
                SettingsScreen(state, onExport = { exporter.launch("wb-accounts.json") })
            } else {
                AnimatedContent(
                    targetState = state.tab,
                    transitionSpec = {
                        (scaleIn(initialScale = 0.97f, animationSpec = tween(200)) + fadeIn(tween(160))) togetherWith
                            (scaleOut(targetScale = 1.01f, animationSpec = tween(140)) + fadeOut(tween(120)))
                    },
                    label = "tab",
                ) { tab ->
                    when (tab) {
                        0 -> AccountsTab(state)
                        1 -> EndpointTab(state)
                        else -> RecordsTab()
                    }
                }
            }
        }
    }

    if (state.importOpen) {
        ImportSheet(
            state = state,
            onPickFile = { importer.launch(arrayOf("application/json", "text/plain", "*/*")) },
            onDismiss = { state.importOpen = false },
        )
    }

    if (state.loginOpen) {
        LoginSheet(state, onDismiss = { state.closeLogin() })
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
// 账号
// ------------------------------------------------------------------ //

@Composable
private fun AccountsTab(state: AppState) {
    var filter by remember { mutableStateOf(0) }
    val accounts = when (filter) {
        1 -> state.accounts.filter { it.region == Region.CN }
        2 -> state.accounts.filter { it.region == Region.GLOBAL }
        else -> state.accounts
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { ConnectionBar(state) }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = filter == 0, onClick = { filter = 0 }, label = { Text("全部") })
                FilterChip(selected = filter == 1, onClick = { filter = 1 }, label = { Text("国内版") })
                FilterChip(selected = filter == 2, onClick = { filter = 2 }, label = { Text("国际版") })
            }
        }

        item {
            Row(
                Modifier.fillMaxWidth().padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("账号", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.width(6.dp))
                Text(
                    state.accounts.size.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { state.openLogin() }) {
                    Text("授权登录")
                }
            }
        }

        if (accounts.isEmpty()) {
            item {
                EmptyAccountsCard(
                    filtered = filter != 0 && state.accounts.isNotEmpty(),
                )
            }
        } else {
            itemsIndexed(accounts, key = { _, account -> account.id }) { _, account ->
                AccountCard(
                    account = account,
                    active = state.active?.id == account.id,
                    onSelect = { state.select(account) },
                    onDelete = { state.pendingDelete = account },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

/** 长得像搜索框的连接条：一个圆角白底长条，点一下复制端点。 */
@Composable
private fun ConnectionBar(state: AppState) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth().height(54.dp).clickable { state.copy("端点", ENDPOINT) },
    ) {
        Row(
            Modifier.padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(8.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.outline),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                "127.0.0.1:8765/v1",
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                Icons.Rounded.ContentCopy,
                contentDescription = "复制端点",
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmptyAccountsCard(filtered: Boolean) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Rounded.Person,
                contentDescription = null,
                modifier = Modifier.size(40.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Text(if (filtered) "这个版本没有账号" else "还没有账号", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                if (filtered) "切回「全部」看看。" else "点右下角导入 JSON，或从上方授权登录。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun AccountCard(
    account: Account,
    active: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Card(
        modifier = modifier.fillMaxWidth().clickable(onClick = onSelect),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = if (active) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Row(
            Modifier.padding(start = 14.dp, top = 13.dp, bottom = 13.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    account.label.take(1).uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        account.label,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (active) {
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                "当前",
                                Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    "${account.region.label} · ${account.uid.ifBlank { "—" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (account.expiresAtMillis > 0L) {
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
            if (active) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = "当前账号",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = "更多",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("删除") },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------ //
// 接口
// ------------------------------------------------------------------ //

@Composable
private fun EndpointTab(state: AppState) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Column {
                    SettingRow("端点", ENDPOINT, mono = true) {
                        state.copy("端点", ENDPOINT)
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    SettingRow("密钥", state.apiKey, mono = true) {
                        state.copy("密钥", state.apiKey)
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    SettingRow("端口", "8765")
                }
            }
        }
        item {
            Text(
                "客户端填 baseUrl 和 apiKey 即可。本地转发端点还没接入，下一版可调用。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

// ------------------------------------------------------------------ //
// 记录
// ------------------------------------------------------------------ //

@Composable
private fun RecordsTab() {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Rounded.History,
            contentDescription = null,
            modifier = Modifier.size(44.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        Text("还没有调用记录", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            "端点接入后，这里会列出模型、tokens 与积分消耗。",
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
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Column {
                    SettingRow(
                        title = "账号备份",
                        value = "导出为 JSON（含明文 token）",
                        icon = Icons.Rounded.FileDownload,
                        onAction = onExport,
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    SettingRow("版本", "0.4.1 · dev")
                }
            }
        }
        item {
            Text(
                "只驱动自己的账号。依赖 WorkBuddy 客户端的私有接口，不是官方 API；" +
                    "使用可能违反服务条款，后果自负。与腾讯 / WorkBuddy 无关联。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(4.dp),
            )
        }
    }
}

@Composable
private fun SettingRow(
    title: String,
    value: String,
    mono: Boolean = false,
    icon: ImageVector = Icons.Rounded.ContentCopy,
    onAction: (() -> Unit)? = null,
) {
    ListItem(
        headlineContent = { Text(title, style = MaterialTheme.typography.titleSmall) },
        supportingContent = {
            Text(
                value,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            )
        },
        trailingContent = {
            if (onAction != null) {
                IconButton(onClick = onAction) {
                    Icon(icon, contentDescription = title)
                }
            }
        },
    )
}

private fun expiryText(account: Account): String = when {
    account.expiresAtMillis == 0L -> "有效期未知"
    account.expired -> "已过期"
    else -> {
        val days = (account.expiresAtMillis - System.currentTimeMillis()) / 86_400_000L
        if (days >= 1) "$days 天后过期" else "今天过期"
    }
}
