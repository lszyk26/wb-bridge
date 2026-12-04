package com.wbbridge.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wbbridge.app.account.Region
import kotlinx.coroutines.launch

/**
 * 底部浮层：遮罩渐入、面板上滑。
 *
 * 不用 Dialog——Dialog 的窗口是瞬间出现的，没法做进退场动画。
 */
@Composable
fun SheetOverlay(
    visible: Boolean,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(140)),
        ) {
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f))
                    .clickable(interactionSource = interaction, indication = null, onClick = onDismiss),
            )
        }

        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(240)) { it } + fadeIn(tween(180)),
            exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(140)),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().imePadding().navigationBarsPadding(),
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(
                    Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    content = content,
                )
            }
        }
    }
}

@Composable
private fun SheetHeader(title: String, onClose: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(top = 2.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
    }
    Spacer(Modifier.height(14.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.weight(1f))
        Text(
            "关闭",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clickable(onClick = onClose).padding(8.dp),
        )
    }
}

@Composable
fun PrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 50.dp,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.975f else 1f, label = "press")
    Button(
        onClick = onClick,
        modifier = modifier.height(height).graphicsLayer { scaleX = scale; scaleY = scale },
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        interactionSource = interaction,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.onBackground,
            contentColor = MaterialTheme.colorScheme.background,
        ),
        contentPadding = PaddingValues(horizontal = 18.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    modifier: Modifier = Modifier,
    height: Dp = 50.dp,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.975f else 1f, label = "press")
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(height).graphicsLayer { scaleX = scale; scaleY = scale },
        shape = MaterialTheme.shapes.small,
        interactionSource = interaction,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.onBackground,
        ),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun RegionChip(text: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val background by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onBackground else Color.Transparent,
        label = "chipBg",
    )
    val foreground by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurface,
        label = "chipFg",
    )
    Surface(
        shape = MaterialTheme.shapes.small,
        color = background,
        border = BorderStroke(
            1.dp,
            if (selected) Color.Transparent else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick),
    ) {
        Text(
            text,
            Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) foreground else foreground.copy(alpha = 0.4f),
        )
    }
}

// ------------------------------------------------------------------ //
// 导入
// ------------------------------------------------------------------ //

@Composable
fun ImportSheet(state: AppState, onPickFile: () -> Unit) {
    SheetHeader("导入账号") { state.importOpen = false }
    Spacer(Modifier.height(2.dp))
    Text(
        "粘贴 JSON，或从文件读取。任意层级、纯 token 数组都能识别。",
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
        Text(message, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
    }

    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "从文件读取",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable(onClick = onPickFile).padding(vertical = 10.dp, horizontal = 2.dp),
        )
        Spacer(Modifier.weight(1f))
        Text(
            "取消",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clickable { state.importOpen = false }.padding(8.dp),
        )
        Spacer(Modifier.width(8.dp))
        PrimaryButton(
            text = "导入",
            enabled = state.draft.isNotBlank(),
            height = 44.dp,
            onClick = { state.submitImport() },
        )
    }
    Spacer(Modifier.height(6.dp))
}

// ------------------------------------------------------------------ //
// 授权登录
// ------------------------------------------------------------------ //

@Composable
fun LoginSheet(state: AppState) {
    val scope = rememberCoroutineScope()
    SheetHeader("授权登录") { state.closeLogin() }
    Spacer(Modifier.height(2.dp))
    Text(
        "在官方页面登录，回到 App 会自动继续。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(14.dp))

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RegionChip(
            text = "国内版",
            selected = state.loginRegion == Region.CN,
            enabled = !state.loginWaiting,
        ) { state.loginRegion = Region.CN }
        RegionChip(
            text = "国际版",
            selected = state.loginRegion == Region.GLOBAL,
            enabled = !state.loginWaiting,
        ) { state.loginRegion = Region.GLOBAL }
        Spacer(Modifier.weight(1f))
        Text(
            if (state.loginRegion == Region.CN) "copilot.tencent.com" else "workbuddy.ai",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterVertically),
        )
    }

    Spacer(Modifier.height(14.dp))

    state.loginError?.let { message ->
        Text(message, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(10.dp))
    }

    if (state.loginWaiting) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 2.dp,
            )
            Spacer(Modifier.width(10.dp))
            Text("等待浏览器授权", style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(8.dp))
        state.loginUrl?.let { url ->
            Text(
                url,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Text(
                    "复制链接",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { state.copy("授权链接", url) }.padding(vertical = 6.dp),
                )
                Text(
                    "重新打开",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { state.openBrowser(url) }.padding(vertical = 6.dp),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    PrimaryButton(
        text = if (state.loginWaiting) "已打开浏览器" else "打开授权页",
        modifier = Modifier.fillMaxWidth(),
        enabled = !state.loginWaiting,
        onClick = { scope.launch { state.runLogin() } },
    )
    Spacer(Modifier.height(6.dp))
}

// ------------------------------------------------------------------ //
// 对话框
// ------------------------------------------------------------------ //

@Composable
fun ReportDialog(summary: AppState.ImportSummary, onDismiss: () -> Unit) {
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
fun DeleteDialog(account: com.wbbridge.app.account.Account, onCancel: () -> Unit, onConfirm: () -> Unit) {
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
