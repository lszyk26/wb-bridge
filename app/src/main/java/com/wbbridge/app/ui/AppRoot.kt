@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.wbbridge.app.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wbbridge.app.BuildConfig
import com.wbbridge.app.account.Account
import com.wbbridge.app.account.Region
import com.wbbridge.app.server.CallLog
import com.wbbridge.app.server.CallRecord
import com.wbbridge.app.server.SERVER_BASE_URL
import com.wbbridge.app.server.ServerStatus
import kotlinx.coroutines.launch


@Composable
fun AppRoot(state: AppState) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val activity = context as? Activity
    val backScope = rememberCoroutineScope()
    var lastBackAt by remember { mutableLongStateOf(0L) }
    val overlayOpen = state.importOpen || state.loginOpen || state.report != null || state.pendingDelete != null
    // 协程里不能调 @Composable，先把文案取出来。
    val exitHint = tr("再按一次退出")

    // 返回键分三级：关设置 / 回第一个 Tab / 再按一次才退出，避免误触直接杀掉。
    BackHandler(enabled = !overlayOpen) {
        when {
            state.showSettings -> state.showSettings = false
            state.tab != 0 -> state.tab = 0
            else -> {
                val now = System.currentTimeMillis()
                if (now - lastBackAt < 2000L) {
                    activity?.finish()
                } else {
                    lastBackAt = now
                    backScope.launch { snackbar.showSnackbar(exitHint) }
                }
            }
        }
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) }
        }.getOrNull()
        if (text == null) {
            state.openImport()
            state.importError = I18n.t("读取文件失败")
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
        state.note = I18n.t(if (ok) "已导出（含明文 token，注意保管）" else "导出失败")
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
            TopAppBar(
                title = {
                    Crossfade(
                        targetState = state.showSettings,
                        animationSpec = tween(240, easing = LinearOutSlowInEasing),
                        label = "title",
                    ) { settings ->
                        Text(
                            if (settings) tr("设置") else "WB Bridge",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                },
                navigationIcon = {
                    AnimatedVisibility(
                        visible = state.showSettings,
                        enter = fadeIn(tween(220)) + expandHorizontally(tween(260, easing = LinearOutSlowInEasing)),
                        exit = fadeOut(tween(140)) + shrinkHorizontally(tween(200, easing = FastOutLinearInEasing)),
                    ) {
                        IconButton(onClick = { state.showSettings = false }) {
                            Icon(Icons.Rounded.ArrowBack, contentDescription = tr("返回"))
                        }
                    }
                },
                actions = {
                    AnimatedVisibility(
                        visible = !state.showSettings,
                        enter = fadeIn(tween(220)) + expandHorizontally(tween(260, easing = LinearOutSlowInEasing)),
                        exit = fadeOut(tween(140)) + shrinkHorizontally(tween(200, easing = FastOutLinearInEasing)),
                    ) {
                        IconButton(onClick = { state.showSettings = true }) {
                            Icon(Icons.Rounded.Settings, contentDescription = tr("设置"))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        bottomBar = {
            if (!state.showSettings) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    NavigationBarItem(
                        selected = state.tab == 0,
                        onClick = { state.tab = 0 },
                        icon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                        label = { Text(tr("账号")) },
                    )
                    NavigationBarItem(
                        selected = state.tab == 1,
                        onClick = { state.tab = 1 },
                        icon = { Icon(Icons.Rounded.Dns, contentDescription = null) },
                        label = { Text(tr("接口")) },
                    )
                    NavigationBarItem(
                        selected = state.tab == 2,
                        onClick = { state.tab = 2 },
                        icon = { Icon(Icons.Rounded.History, contentDescription = null) },
                        label = { Text(tr("记录")) },
                    )
                }
            }
        },
        floatingActionButton = {
            AnimatedVisibility(
                visible = state.tab == 0 && !state.showSettings,
                enter = scaleIn(tween(280, easing = LinearOutSlowInEasing), initialScale = 0.7f) + fadeIn(tween(220)),
                exit = scaleOut(tween(180, easing = FastOutLinearInEasing), targetScale = 0.8f) + fadeOut(tween(140)),
            ) {
                ExtendedFloatingActionButton(
                    onClick = { state.openImport() },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text(tr("导入")) },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            AnimatedContent(
                targetState = state.showSettings,
                transitionSpec = {
                    if (targetState) {
                        (slideInHorizontally(tween(340, easing = LinearOutSlowInEasing)) { it / 4 } + fadeIn(tween(260))) togetherWith
                            (slideOutHorizontally(tween(220, easing = FastOutLinearInEasing)) { -it / 8 } + fadeOut(tween(180)))
                    } else {
                        (slideInHorizontally(tween(340, easing = LinearOutSlowInEasing)) { -it / 4 } + fadeIn(tween(260))) togetherWith
                            (slideOutHorizontally(tween(220, easing = FastOutLinearInEasing)) { it / 8 } + fadeOut(tween(180)))
                    }
                },
                label = "screen",
            ) { settings ->
                if (settings) {
                    SettingsScreen(state, onExport = { exporter.launch("wb-accounts.json") })
                } else {
                    Tabs(state)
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

@Composable
private fun Tabs(state: AppState) {
    AnimatedContent(
        targetState = state.tab,
        transitionSpec = {
            val forward = targetState > initialState
            val enter = slideInHorizontally(tween(320, easing = LinearOutSlowInEasing)) {
                if (forward) it / 6 else -it / 6
            } + fadeIn(tween(280))
            val exit = slideOutHorizontally(tween(220, easing = FastOutLinearInEasing)) {
                if (forward) -it / 8 else it / 8
            } + fadeOut(tween(180))
            enter togetherWith exit
        },
        label = "tab",
    ) { tab ->
        when (tab) {
            0 -> AccountsTab(state)
            1 -> EndpointScreen(state)
            else -> RecordsTab()
        }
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
                FilterChip(selected = filter == 0, onClick = { filter = 0 }, label = { Text(tr("全部")) })
                FilterChip(selected = filter == 1, onClick = { filter = 1 }, label = { Text(tr("国内版")) })
                FilterChip(selected = filter == 2, onClick = { filter = 2 }, label = { Text(tr("国际版")) })
            }
        }

        item {
            Row(
                Modifier.fillMaxWidth().padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(tr("账号"), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.width(6.dp))
                Text(
                    state.accounts.size.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { state.openLogin() }) {
                    Text(tr("授权登录"))
                }
            }
        }

        if (accounts.isEmpty()) {
            item(key = "empty") {
                EmptyAccountsCard(filtered = filter != 0 && state.accounts.isNotEmpty())
                    .let { }
            }
        } else {
            itemsIndexed(accounts, key = { _, account -> account.id }) { _, account ->
                AccountCard(
                    account = account,
                    active = state.active?.id == account.id,
                    onSelect = { state.select(account) },
                    onDelete = { state.pendingDelete = account },
                    modifier = Modifier.animateItem(
                        fadeInSpec = tween(260, easing = LinearOutSlowInEasing),
                        placementSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                        fadeOutSpec = tween(200, easing = FastOutLinearInEasing),
                    ),
                )
            }
        }
    }
}

@Composable
private fun ConnectionBar(state: AppState) {
    val running = ServerStatus.running
    val dot by animateColorAsState(
        targetValue = if (running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        animationSpec = tween(280, easing = LinearOutSlowInEasing),
        label = "connectionDot",
    )

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth().height(54.dp).clickable { state.copy(I18n.t("端点"), SERVER_BASE_URL) },
    ) {
        Row(
            Modifier.padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(12.dp))
            Text(
                SERVER_BASE_URL.removePrefix("http://"),
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                Icons.Rounded.ContentCopy,
                contentDescription = tr("复制端点"),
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
            Text(tr(if (filtered) "这个版本没有账号" else "还没有账号"), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                tr(if (filtered) "切回「全部」看看。" else "点右下角导入 JSON，或从上方授权登录。"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun Modifier.pressScale(interaction: MutableInteractionSource): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 900f),
        label = "pressScale",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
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
    val interaction = remember { MutableInteractionSource() }

    val borderColor by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = tween(280, easing = LinearOutSlowInEasing),
        label = "borderColor",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (active) 1.5.dp else 0.dp,
        animationSpec = tween(280, easing = LinearOutSlowInEasing),
        label = "borderWidth",
    )
    val checkScale by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
        label = "checkScale",
    )
    val checkAlpha by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(220),
        label = "checkAlpha",
    )

    Card(
        modifier = modifier.fillMaxWidth()
            .pressScale(interaction)
            .clip(MaterialTheme.shapes.large)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onSelect,
            ),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = if (borderWidth > 0.dp) BorderStroke(borderWidth, borderColor) else null,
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
                    AnimatedVisibility(
                        visible = active,
                        enter = fadeIn(tween(220)) + scaleIn(tween(240, easing = LinearOutSlowInEasing), initialScale = 0.8f),
                        exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.8f),
                    ) {
                        Row {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    tr("当前"),
                                    Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }
                    AgeChip(account)
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    tr(if (account.region == Region.GLOBAL) "国际版 · %s" else "国内版 · %s", account.uid.ifBlank { "—" }),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                val status = statusOf(account)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(status.second))
                    Spacer(Modifier.width(5.dp))
                    Text(status.first, style = MaterialTheme.typography.labelSmall, color = status.second)
                    if (account.expiresAtMillis > 0L) {
                        Text(
                            " · ${expiryText(account)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = if (active) tr("当前账号") else null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp).scale(checkScale).alpha(checkAlpha),
            )
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = tr("更多"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(tr("删除")) },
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

@Composable
private fun AgeChip(account: Account) {
    val days = account.ageDays
    val old = days >= 30L
    val label = when {
        days < 0L -> I18n.t("未知")
        old -> I18n.t("老号")
        else -> I18n.t("新号")
    }
    Spacer(Modifier.width(6.dp))
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (old) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            label,
            Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
            style = MaterialTheme.typography.labelSmall,
            color = if (old) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun statusOf(account: Account): Pair<String, Color> = when {
    account.expired -> I18n.t("已过期") to MaterialTheme.colorScheme.error
    account.restricted || account.health == "restricted" -> I18n.t("受限") to MaterialTheme.colorScheme.error
    account.health == "auth" -> I18n.t("登录失效") to MaterialTheme.colorScheme.error
    account.health == "credit" -> I18n.t("积分不足") to MaterialTheme.colorScheme.error
    // 「可用」只认真打通过一次对话；只拉过账单不算。
    account.health == "ok" -> I18n.t("可用") to MaterialTheme.colorScheme.primary
    else -> I18n.t("未验证") to MaterialTheme.colorScheme.onSurfaceVariant
}

// ------------------------------------------------------------------ //
// 记录
// ------------------------------------------------------------------ //

@Composable
private fun RecordsTab() {
    val context = LocalContext.current
    val records = CallLog.records
    var selected by remember { mutableStateOf<CallRecord?>(null) }
    if (records.isEmpty()) {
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
            Text(tr("还没有调用记录"), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                tr("在客户端里发一次对话，这里就会记下模型、用量和耗时。"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        return
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { RecordsSummary(records) { CallLog.clear(context) } }
        records.groupBy { dayKey(it.at) }.forEach { (day, rows) ->
            item(key = "day-$day") { DayHeader(dayLabel(day)) }
            items(rows) { record ->
                RecordCard(
                    record = record,
                    onClick = { selected = record },
                    modifier = Modifier.animateItem(
                        fadeInSpec = tween(260, easing = LinearOutSlowInEasing),
                        placementSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                        fadeOutSpec = tween(200, easing = FastOutLinearInEasing),
                    ),
                )
            }
        }
    }

    selected?.let { record ->
        RecordSheet(record) { selected = null }
    }
}

@Composable
private fun RecordsSummary(records: List<CallRecord>, onClear: () -> Unit) {
    val tokens = records.sumOf { it.totalTokens }
    // 只统计上游真的返回了积分的调用；没返回的不当 0，也不猜。
    val credits = records.mapNotNull { it.credits }
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("调用记录"), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onClear, contentPadding = PaddingValues(horizontal = 10.dp)) {
                    Text(tr("清空"))
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth().padding(end = 8.dp)) {
                RecordStat(tr("调用"), records.size.toString(), Modifier.weight(1f))
                RecordStat("tokens", formatTokens(tokens), Modifier.weight(1f))
                RecordStat(
                    tr("积分"),
                    if (credits.isEmpty()) "—" else formatCreditNumber(credits.sum()),
                    Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(Modifier.padding(end = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(10.dp))
            Text(
                tr("积分按上游返回的数字统计，没返回就显示 —，不计入合计。"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
    }
}

@Composable
private fun RecordStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        AnimatedContent(
            targetState = value,
            transitionSpec = {
                (slideInVertically(tween(220)) { it / 2 } + fadeIn(tween(200))) togetherWith
                    (slideOutVertically(tween(160)) { -it / 2 } + fadeOut(tween(140)))
            },
            label = "stat",
        ) { text ->
            Text(
                text,
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(1.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DayHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp),
    )
}

@Composable
private fun RecordCard(record: CallRecord, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Card(
        modifier = modifier.fillMaxWidth()
            .pressScale(interaction)
            .clip(MaterialTheme.shapes.large)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            // 三行两列：左边是内容，右边是数字。行距固定，左右各自对齐，
            // 不靠空格和「·」去凑位置。
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    record.model.ifBlank { tr("未知模型") },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    formatTime(record.at),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (record.ok) {
                        tr("输入 %s · 输出 %s tokens", formatTokens(record.prompt), formatTokens(record.completion))
                    } else {
                        tr("失败 · %s", record.detail.ifBlank { tr("上游错误") })
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = if (record.ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (record.ok) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        record.credits?.let { tr("%s 积分", formatCreditNumber(it)) } ?: tr("积分 —"),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    record.account.ifBlank { "—" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    formatDuration(record.durationMs),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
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
                    ListItem(
                        headlineContent = { Text(tr("语言"), style = MaterialTheme.typography.titleSmall) },
                        supportingContent = {
                            Text(
                                Lang.entries.joinToString(" / ") { it.label },
                                style = MaterialTheme.typography.bodySmall,
                            )
                        },
                    )
                    Row(
                        Modifier.fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp)
                            .padding(bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Lang.entries.forEach { lang ->
                            FilterChip(
                                selected = state.lang == lang,
                                onClick = { state.updateLang(lang) },
                                label = { Text(lang.label) },
                            )
                        }
                    }
                }
            }
        }
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Column {
                    ListItem(
                        headlineContent = { Text(tr("强调色"), style = MaterialTheme.typography.titleSmall) },
                        supportingContent = { Text(tr("固定几套，不跟系统取色"), style = MaterialTheme.typography.bodySmall) },
                    )
                    Row(
                        Modifier.fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp)
                            .padding(bottom = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Accent.entries.forEach { accent ->
                            AccentDot(accent, state.accent == accent) { state.updateAccent(accent) }
                        }
                    }
                }
            }
        }
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Column {
                    SettingSwitchRow(
                        title = tr("启动时自动开启"),
                        value = tr("打开 App 就启动本地端点"),
                        checked = state.autoStart,
                        onCheckedChange = state::updateAutoStart,
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    SettingRow(
                        title = tr("账号备份"),
                        value = tr("导出为 JSON（含明文 token）"),
                        icon = Icons.Rounded.FileDownload,
                        onAction = onExport,
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    SettingRow(tr("版本"), "${BuildConfig.VERSION_NAME} · dev")
                }
            }
        }
        item {
            Text(
                tr("只驱动自己的账号。依赖 WorkBuddy 客户端的私有接口，不是官方 API；使用可能违反服务条款，后果自负。与腾讯 / WorkBuddy 无关联。"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(4.dp),
            )
        }
    }
}

@Composable
private fun AccentDot(accent: Accent, selected: Boolean, onClick: () -> Unit) {
    val dark = isSystemInDarkTheme()
    val color = Color(if (dark) accent.dark else accent.light)
    val scale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.82f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 600f),
        label = "accentDot",
    )
    Box(
        Modifier.size(32.dp)
            .scale(scale)
            .clip(CircleShape)
            .background(color)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = tr(accent.label),
                tint = if (dark) Color(0xFF101413) else Color.White,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    value: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    ListItem(
        headlineContent = { Text(title, style = MaterialTheme.typography.titleSmall) },
        supportingContent = { Text(value, style = MaterialTheme.typography.bodySmall) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onCheckedChange) },
    )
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
    account.expiresAtMillis == 0L -> I18n.t("有效期未知")
    account.expired -> I18n.t("已过期")
    else -> {
        val days = (account.expiresAtMillis - System.currentTimeMillis()) / 86_400_000L
        if (days >= 1) I18n.t("%d 天后过期", days) else I18n.t("今天过期")
    }
}
