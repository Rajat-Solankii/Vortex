package com.rajatsolankii.vortex.features.details.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.core.ui.nuvioHorizontalScrollBleed
import com.rajatsolankii.vortex.features.details.WatchOrderGuide
import com.rajatsolankii.vortex.features.details.WatchOrderItem
import com.rajatsolankii.vortex.features.details.WatchOrderSortMode
import com.rajatsolankii.vortex.features.home.MetaPreview
import com.rajatsolankii.vortex.features.watching.application.WatchingState

@Composable
fun WatchOrderInlineSection(
    guide: WatchOrderGuide,
    watchedKeys: Set<String>,
    fullyWatchedSeriesKeys: Set<String>,
    horizontalScrollPadding: Dp,
    onOpenFullOrder: () -> Unit,
    onItemClick: ((MetaPreview) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.nuvio.colors
    val ordered = remember(guide) { guide.ordered(WatchOrderSortMode.RELEASE) }
    val currentPos = remember(guide) { guide.currentPosition(WatchOrderSortMode.RELEASE) }
    val rowState = rememberLazyListState()

    LaunchedEffect(guide.title, currentPos) {
        if (currentPos != null && currentPos > 1) {
            rowState.scrollToItem((currentPos - 2).coerceAtLeast(0))
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // Clickable franchise / watch order link card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceCard)
                .border(1.dp, colors.accent.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                .clickable(onClick = onOpenFullOrder)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.FormatListNumbered,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = guide.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val metaText = buildString {
                    if (currentPos != null) append("#$currentPos of ${ordered.size}") else append("${ordered.size} titles")
                    if (guide.supportsTimelineToggle) append(" · Release & Timeline")
                }
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Watch order",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.accent,
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        LazyRow(
            state = rowState,
            modifier = Modifier.nuvioHorizontalScrollBleed(horizontalScrollPadding),
            contentPadding = PaddingValues(horizontal = horizontalScrollPadding),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(ordered, key = { idx, it -> "${it.id}#$idx" }) { idx, item ->
                val isWatched = WatchingState.isPosterWatched(
                    watchedKeys = watchedKeys,
                    item = item.toMetaPreview(),
                    fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
                )
                WatchOrderCompactCard(
                    number = idx + 1,
                    item = item,
                    isWatched = isWatched,
                    onClick = {
                        if (!item.isCurrent) onItemClick?.invoke(item.toMetaPreview())
                    },
                )
            }
        }
    }
}

@Composable
private fun WatchOrderCompactCard(
    number: Int,
    item: WatchOrderItem,
    isWatched: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.nuvio.colors
    val borderColor = if (item.isCurrent) colors.accent else Color.Transparent
    Column(
        modifier = Modifier
            .width(102.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceCard)
                .border(
                    width = if (item.isCurrent) 2.dp else 0.dp,
                    color = borderColor,
                    shape = RoundedCornerShape(12.dp),
                ),
        ) {
            AsyncImage(
                model = item.poster,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // Order number badge
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (item.isCurrent) colors.accent else Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "#$number",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (item.isCurrent) colors.onAccent else Color.White,
                )
            }
            if (isWatched) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Watched",
                    tint = colors.accent,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f)),
                )
            }
            if (item.isCurrent) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(colors.accent.copy(alpha = 0.90f))
                        .padding(vertical = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "NOW VIEWING",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.onAccent,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (item.isCurrent) FontWeight.Bold else FontWeight.Medium,
            color = if (item.isCurrent) colors.accent else colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val sub = listOfNotNull(item.year?.toString(), item.badge).joinToString(" · ")
        if (sub.isNotBlank()) {
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchOrderSheet(
    guide: WatchOrderGuide,
    watchedKeys: Set<String>,
    fullyWatchedSeriesKeys: Set<String>,
    onDismiss: () -> Unit,
    onItemClick: (MetaPreview) -> Unit,
) {
    val colors = MaterialTheme.nuvio.colors
    var sortMode by remember(guide.title) { mutableStateOf(WatchOrderSortMode.RELEASE) }
    val ordered = remember(guide, sortMode) { guide.ordered(sortMode) }
    val listState = rememberLazyListState()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(guide.title, sortMode) {
        val currentIdx = ordered.indexOfFirst { it.isCurrent }
        if (currentIdx > 1) {
            listState.scrollToItem((currentIdx - 1).coerceAtLeast(0))
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceElevated,
        contentColor = colors.textPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = guide.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    guide.subtitle?.let { sub ->
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = colors.textSecondary,
                    )
                }
            }

            if (guide.supportsTimelineToggle) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceCard)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    WatchOrderSortMode.entries.forEach { mode ->
                        val active = sortMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (active) colors.accent else Color.Transparent)
                                .clickable { sortMode = mode }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (active) colors.onAccent else colors.textSecondary,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(ordered, key = { idx, it -> "${it.id}#$idx" }) { idx, item ->
                    val isWatched = WatchingState.isPosterWatched(
                        watchedKeys = watchedKeys,
                        item = item.toMetaPreview(),
                        fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (item.isCurrent) colors.accent.copy(alpha = 0.14f) else colors.surfaceCard,
                            )
                            .border(
                                width = if (item.isCurrent) 1.dp else 0.dp,
                                color = if (item.isCurrent) colors.accent else Color.Transparent,
                                shape = RoundedCornerShape(14.dp),
                            )
                            .clickable {
                                onDismiss()
                                if (!item.isCurrent) onItemClick(item.toMetaPreview())
                            }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(if (item.isCurrent) colors.accent else colors.surfaceElevated),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (item.isCurrent) colors.onAccent else colors.textPrimary,
                            )
                        }
                        AsyncImage(
                            model = item.poster,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(40.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(7.dp))
                                .background(colors.surfaceElevated),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (item.isCurrent) FontWeight.ExtraBold else FontWeight.SemiBold,
                                color = if (item.isCurrent) colors.accent else colors.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val detail = listOfNotNull(
                                item.year?.toString(),
                                item.badge,
                                item.relationNote,
                                if (item.isCurrent) "Current" else null,
                            ).joinToString(" · ")
                            if (detail.isNotBlank()) {
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (item.isCurrent) colors.accent.copy(alpha = 0.85f) else colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (isWatched) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Watched",
                                tint = colors.accent,
                                modifier = Modifier.size(20.dp),
                            )
                        } else if (!item.isCurrent) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = colors.textMuted,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
