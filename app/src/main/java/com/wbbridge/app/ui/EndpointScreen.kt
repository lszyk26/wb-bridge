@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.wbbridge.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.wbbridge.app.server.SERVER_BASE_URL
import com.wbbridge.app.server.SERVER_PORT
import com.wbbridge.app.server.ServerStatus

/** 接口页：启停本地端点，给出客户端要填的两个值。 */
@Composable
fun EndpointScreen(state: AppState) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // 通知被拒也照常启动：前台服务仍会运行，只是通知栏不显示。
        state.startServer()
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            StatusCard(
                state = state,
                onEnable = {
                    val needsPermission = Build.VERSION.SDK_INT >= 33 &&
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    if (needsPermission) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else state.startServer()
                },
                onDisable = state::stopServer,
            )
        }

        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Column {
                    InfoRow(tr("端点"), SERVER_BASE_URL, mono = true) { state.copy(I18n.t("端点"), SERVER_BASE_URL) }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    InfoRow(tr("密钥"), state.apiKey, mono = true) { state.copy(I18n.t("密钥"), state.apiKey) }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    InfoRow(tr("端口"), SERVER_PORT.toString())
                }
            }
        }

        item {
            Text(
                tr("客户端里填上面的端点与密钥。服务是前台进程，通知栏会常驻一条；如果系统仍然把它清掉，到电池设置里允许后台运行。"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun StatusCard(state: AppState, onEnable: () -> Unit, onDisable: () -> Unit) {
    val running = ServerStatus.running
    val dot by animateColorAsState(
        targetValue = if (running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        animationSpec = tween(260),
        label = "statusDot",
    )

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 16.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (running) tr("运行中") else tr("已停止"),
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    if (running) SERVER_BASE_URL else tr("打开开关后，客户端就能连上"),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (running) {
                    Text(
                        tr("已处理 %d 次请求", ServerStatus.requests),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    ServerStatus.lastError?.let { message ->
                        Text(message, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                    if (state.active == null) {
                        Text(
                            tr("还没有选中账号，先到「账号」页选一个"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            Switch(
                checked = running,
                onCheckedChange = { on -> if (on) onEnable() else onDisable() },
            )
        }
    }
}

@Composable
private fun InfoRow(
    title: String,
    value: String,
    mono: Boolean = false,
    onCopy: (() -> Unit)? = null,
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
            if (onCopy != null) {
                IconButton(onClick = onCopy) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = tr("复制%s", title))
                }
            }
        },
    )
}
