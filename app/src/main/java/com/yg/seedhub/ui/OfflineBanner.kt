package com.yg.seedhub.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yg.seedhub.ui.theme.SeedHubSpacing

/** 115 离线下载进度细条（不阻塞操作）。v6.2.1：圆角胶囊 + 左右边距，与页面内容对齐。 */
@Composable
fun OfflineBanner(msg: String) {
    Row(
        Modifier.fillMaxWidth()
            .padding(horizontal = SeedHubSpacing.screen, vertical = SeedHubSpacing.xs)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(horizontal = SeedHubSpacing.sm, vertical = SeedHubSpacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onPrimaryContainer)
        Spacer(Modifier.size(8.dp))
        Text(
            msg, fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}
