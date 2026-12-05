package com.wbbridge.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wbbridge.app.account.Account
import com.wbbridge.app.account.Region
import com.wbbridge.app.net.TaskCenter

/**
 * 任务页：签到、成长任务、一次性加油包，一键跑完。
 *
 * 只做**幂等**动作：签到（重复签到上游回「已签到」）、接取、领奖、领养 Buddy、
 * 领加油包。不做那些要伪造活跃行为的点亮（造画布、批量假对话之类）——
 * 那类操作风险最高，也不是这个 App 该替用户决定的事。
 */
@Composable
fun TaskScreen(state: AppState) {
    val active = state.active
    val snapshot = state.taskSnapshot
    val running = state.taskRunning
    var expanded by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "hero") {
            TaskHero(
                account = active,
                snapshot = snapshot,
                running = running,
                onRun = { state.runTasks() },
                onRefresh = { state.loadTaskSnapshot() },
            )
        }

        if (state.taskLog.isNotEmpty()) {
            item(key = "log-title") {
                Text(
                    tr("执行日志"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 6.dp),
                )
            }
            item(key = "log") {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        state.taskLog.takeLast(24).forEach { line ->
                            Text(
                                line,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 1.dp),
                            )
                        }
                    }
                }
            }
        }

        if (snapshot != null && snapshot.tasks.isEmpty()) {
            item(key = "no-tasks") {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.fillMaxWidth().padding(18.dp)) {
                        Text(tr("这个账号没有可做的任务"), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            tr("国际版的成长任务要看账号本身有没有下发；点上面的刷新再试一次。"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (snapshot != null && snapshot.tasks.isNotEmpty()) {
            item(key = "tasks-title") {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp)) {
                    Text(tr("任务"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "${snapshot.tasks.count { it.done }}/${snapshot.tasks.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(snapshot.tasks, key = { it.code }) { task ->
                val open = expanded == task.code
                TaskRow(
                    task = task,
                    open = open,
                    onToggle = { expanded = if (open) null else task.code },
                )
            }
        }
    }
}

@Composable
private fun TaskHero(
    account: Account?,
    snapshot: TaskCenter.Snapshot?,
    running: Boolean,
    onRun: () -> Unit,
    onRefresh: () -> Unit,
) {
    // 运行中让按钮的光带一直动：这是唯一能表示「在干活」的地方。
    val glow by animateFloatAsState(
        targetValue = if (running) 1f else 0f,
        animationSpec = tween(320, easing = LinearOutSlowInEasing),
        label = "glow",
    )

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("一键做任务"), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onRefresh, enabled = !running) {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = tr("刷新"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                tr("签到、领奖、Buddy、加油包一起做。只做重复执行也安全的动作，不伪造活跃。"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))

            if (account == null) {
                Text(
                    tr("还没有选中账号，先到「账号」页选一个"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }

            // 当前账号 + 签到状态
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        account.label.take(1).uppercase(),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        account.label,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        tr(if (account.region == Region.GLOBAL) "国际版 · %s" else "国内版 · %s", account.domain.ifBlank { "—" }),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (snapshot != null) {
                    CheckinBadge(snapshot)
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatPill(tr("连登"), if (snapshot != null) tr("%d 天", snapshot.streak) else "—")
                StatPill(
                    tr("已完成"),
                    snapshot?.let { "${it.tasks.count { task -> task.done }}/${it.tasks.size}" } ?: "—",
                )
                StatPill(
                    tr("可领"),
                    snapshot?.let { it.tasks.count { task -> task.claimable }.toString() } ?: "—",
                )
            }

            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onRun,
                enabled = !running,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                ),
            ) {
                if (running) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(tr("正在执行…"))
                } else {
                    Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr("一键执行"))
                }
            }
            // 运行中的一条细光带：比转圈更安静，但一眼能看出没卡住。
            AnimatedVisibility(
                visible = glow > 0.02f,
                enter = fadeIn(tween(200)) + slideInVertically(tween(240)) { -it / 3 },
                exit = fadeOut(tween(160)) + slideOutVertically(tween(180)) { -it / 3 },
            ) {
                Box(
                    Modifier.fillMaxWidth().padding(top = 10.dp).height(3.dp).clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                ),
                            ),
                        ),
                )
            }
        }
    }
}

@Composable
private fun CheckinBadge(snapshot: TaskCenter.Snapshot) {
    val (label, color) = when {
        !snapshot.checkinActive -> tr("签到未开放") to MaterialTheme.colorScheme.onSurfaceVariant
        snapshot.checkedIn -> tr("今日已签") to MaterialTheme.colorScheme.primary
        else -> tr("待签到") to MaterialTheme.colorScheme.tertiary
    }
    Surface(shape = MaterialTheme.shapes.small, color = color.copy(alpha = 0.12f)) {
        Text(
            label,
            Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun StatPill(label: String, value: String) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                value,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TaskRow(task: TaskCenter.Task, open: Boolean, onToggle: () -> Unit) {
    val scale by animateFloatAsState(
        targetValue = if (open) 1f else 0.985f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "taskScale",
    )
    Card(
        modifier = Modifier.fillMaxWidth().scale(scale).clickable(onClick = onToggle),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = if (open) 3.dp else 1.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (task.done) Icons.Rounded.CheckCircle else Icons.Rounded.Bolt,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = if (task.done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    task.title,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                    maxLines = if (open) 3 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (task.credit.isNotBlank()) {
                    Text(
                        task.credit,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            val fill by animateFloatAsState(
                targetValue = task.ratio,
                animationSpec = tween(560, easing = LinearOutSlowInEasing),
                label = "taskFill",
            )
            LinearProgressIndicator(
                progress = { fill },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                color = if (task.claimable) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            AnimatedVisibility(
                visible = open,
                enter = fadeIn(tween(180)) + scaleIn(tween(200, easing = FastOutLinearInEasing), initialScale = 0.97f),
                exit = fadeOut(tween(120)) + scaleOut(tween(140), targetScale = 0.97f),
            ) {
                Column {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        buildString {
                            append(task.status.ifBlank { "unknown" })
                            if (task.target > 0) append(" · ${task.current}/${task.target}")
                            if (task.claimed) append(" · ").append(tr("已领取"))
                            else if (task.claimable) append(" · ").append(tr("可领取"))
                            if (task.locked) append(" · ").append(tr("未解锁"))
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        task.code,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
            }
        }
    }
}
