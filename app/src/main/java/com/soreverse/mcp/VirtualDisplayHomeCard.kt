package com.soreverse.mcp

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.soreverse.mcp.core.VirtualDisplayJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.json.JSONObject

/**
 * 首页的「后台任务」提示条。
 *
 * 虚拟屏脚本是在后台跑的，用户很可能已经离开这个页面 —— 首页是他回到 App 时
 * 唯一一定会看到的地方。有脚本在跑就在这里显示一行（名称 + 进度），点进虚拟屏页。
 *
 * 成本为零：状态全是进程内内存（`VirtualDisplayJob.status()`），不产生任何特权调用；
 * 没有运行时整块不组合、也不起协程。
 */
@Composable
internal fun BackgroundJobCard(
    zh: Boolean,
    onOpen: () -> Unit,
) {
    val appFg = rememberAppForeground()
    var st by remember { mutableStateOf<JSONObject?>(null) }

    LaunchedEffect(appFg) {
        if (!appFg) return@LaunchedEffect
        // 之前这里是「没在跑就退出循环」，但用户从虚拟屏页返回首页时 appFg 没变、
        // 效果不会重跑 → 卡片永远不出现。改为低频常驻：跑着 1.5s、空闲 4s，
        // 读的全是进程内状态（零 IO、零特权调用），这个频率可以接受。
        while (isActive) {
            st = runCatching { VirtualDisplayJob.status() }.getOrNull()
            delay(if (st?.optBoolean("running") == true) 1500 else 4000)
        }
    }

    val s = st ?: return
    if (!s.optBoolean("running", false)) return
    val name = s.optString("name").ifBlank { s.optString("jobId") }
    val idx = s.optInt("index", 0)
    val total = s.optInt("total", 0)

    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen() },
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.PlayArrow, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (zh) "后台脚本运行中" else "Background script running",
                    style = MaterialTheme.typography.labelMedium,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    name,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "$idx/$total",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            if (total > 0) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { (idx.toFloat() / total).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.15f),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                if (zh) "点此查看进度 / 停止" else "Tap to view progress or stop",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
            )
        }
    }
}
