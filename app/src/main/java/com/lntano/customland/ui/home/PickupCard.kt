package com.lntano.customland.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Fastfood
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lntano.customland.R
import com.lntano.customland.data.db.EngineType
import com.lntano.customland.data.db.PickupRecordEntity
import com.lntano.customland.data.db.RecordCategory
import com.lntano.customland.data.db.RecordStatus
import com.lntano.customland.data.db.SourceType
import com.lntano.customland.ui.common.formatTimestamp

@Composable
fun PickupCard(
    record: PickupRecordEntity,
    onClick: () -> Unit,
    onCopy: () -> Unit,
    onMarkPickedUp: () -> Unit,
    onRepost: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isActive = record.statusEnum == RecordStatus.ACTIVE
    val cardColor = if (isActive) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = cardColor,
        modifier = modifier
            .fillMaxWidth()
            .testTag("pickup_card_${record.id}")
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
        ) {
            // Top row: category icon + merchant + source badge + timestamp
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            if (isActive) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = categoryIcon(record.categoryEnum),
                        contentDescription = null,
                        tint = if (isActive) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = record.merchant,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${sourceLabel(record.sourceTypeEnum)} · ${engineLabel(record.engineUsedEnum)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = formatTimestamp(record.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Prominent tabular pickup code
            Text(
                text = record.code,
                style = MaterialTheme.typography.displaySmall,
                color = if (isActive) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (record.detailInfo.isNotBlank() && record.detailInfo != record.merchant) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = record.detailInfo,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Direct card action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onCopy,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .testTag("pickup_copy_${record.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.home_card_copy),
                        maxLines = 1
                    )
                }

                if (isActive) {
                    FilledTonalButton(
                        onClick = onRepost,
                        shape = CircleShape,
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .testTag("pickup_repost_${record.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsActive,
                            contentDescription = stringResource(R.string.home_card_repost),
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    FilledTonalButton(
                        onClick = onMarkPickedUp,
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .testTag("pickup_complete_${record.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.home_card_picked),
                            maxLines = 1
                        )
                    }
                } else {
                    FilledTonalButton(
                        onClick = onRepost,
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .testTag("pickup_repost_${record.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsActive,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.home_card_repost),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

private fun categoryIcon(category: RecordCategory): ImageVector = when (category) {
    RecordCategory.EXPRESS -> Icons.Outlined.LocalShipping
    RecordCategory.FOOD -> Icons.Outlined.Fastfood
    RecordCategory.QUEUE, RecordCategory.TICKET -> Icons.Outlined.ConfirmationNumber
    RecordCategory.OTHER -> Icons.Outlined.QrCode2
}

@Composable
fun sourceLabel(source: SourceType): String = when (source) {
    SourceType.SCREENSHOT -> stringResource(R.string.source_screenshot)
    SourceType.NOTIFICATION -> stringResource(R.string.source_notification)
    SourceType.SHARE -> stringResource(R.string.source_share)
    SourceType.PICKER -> stringResource(R.string.source_picker)
}

@Composable
fun engineLabel(engine: EngineType): String = when (engine) {
    EngineType.LOCAL_OCR -> stringResource(R.string.engine_local_ocr)
    EngineType.LOCAL_NOTIFICATION -> stringResource(R.string.engine_local_notif)
    EngineType.CLOUD_VISION -> stringResource(R.string.engine_cloud_vision)
    EngineType.CLOUD_TEXT -> stringResource(R.string.engine_cloud_text)
}
