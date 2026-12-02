package com.lntano.customland.ui.engine

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lntano.customland.R
import com.lntano.customland.ui.common.ExpressiveTextField
import java.util.Locale

/**
 * Borderless M3 Expressive ModalBottomSheet for cloud model selection:
 * - Top action bar: borderless filled search filter + Fetch/Refresh button with spinner
 * - Grouped LazyColumn: Remote Models (with tnum count badge) -> Recommended Presets
 * - Bottom manual fallback: always-available borderless filled input + confirm button
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPickerBottomSheet(
    remoteModels: List<String>,
    presetModels: List<String>,
    currentModel: String,
    isFetching: Boolean,
    hasFetchedCurrentEndpoint: Boolean,
    fetchError: String?,
    onAutoFetchIfNeeded: () -> Unit,
    onRefreshModels: () -> Unit,
    onSelectModel: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember { mutableStateOf("") }
    var manualInput by remember(currentModel) { mutableStateOf(currentModel) }

    LaunchedEffect(Unit) {
        onAutoFetchIfNeeded()
    }

    val filteredRemote = remember(remoteModels, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.getDefault())
        if (q.isEmpty()) remoteModels else remoteModels.filter { it.lowercase(Locale.getDefault()).contains(q) }
    }

    val filteredPresets = remember(presetModels, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.getDefault())
        if (q.isEmpty()) presetModels else presetModels.filter { it.lowercase(Locale.getDefault()).contains(q) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
        ) {
            // Header row: title + Fetch / Refresh action
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.engine_model_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(
                    onClick = onRefreshModels,
                    enabled = !isFetching,
                    shape = CircleShape,
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .testTag("model_picker_refresh_btn")
                ) {
                    if (isFetching) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.engine_model_fetching), maxLines = 1)
                    } else {
                        Icon(
                            imageVector = if (hasFetchedCurrentEndpoint || remoteModels.isNotEmpty()) {
                                Icons.Outlined.Refresh
                            } else {
                                Icons.Outlined.CloudDownload
                            },
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (hasFetchedCurrentEndpoint || remoteModels.isNotEmpty()) {
                                stringResource(R.string.engine_model_refresh)
                            } else {
                                stringResource(R.string.engine_model_fetch)
                            },
                            maxLines = 1
                        )
                    }
                }
            }

            // Borderless filled search input
            ExpressiveTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = stringResource(R.string.engine_model_search_hint),
                leadingIcon = {
                    Icon(Icons.Outlined.Search, contentDescription = null)
                },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.action_cancel)
                            )
                        }
                    }
                } else null,
                modifier = Modifier.testTag("model_picker_search_input")
            )

            // Gentle inline failure notice (never blocks preset or manual selection)
            if (!fetchError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("model_picker_error_banner")
                ) {
                    Text(
                        text = fetchError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Grouped model list: Remote Models first, Built-in Recommended Models below
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (filteredRemote.isNotEmpty()) {
                    item(key = "header_remote") {
                        ModelGroupHeader(
                            title = stringResource(R.string.engine_model_remote_header),
                            count = filteredRemote.size
                        )
                    }
                    itemsIndexed(
                        items = filteredRemote,
                        key = { _, id -> "remote_$id" }
                    ) { idx, modelId ->
                        ModelSelectableRow(
                            modelId = modelId,
                            selected = modelId == currentModel,
                            testTag = "sheet_model_remote_$idx",
                            onClick = { onSelectModel(modelId) }
                        )
                    }
                }

                if (filteredPresets.isNotEmpty()) {
                    item(key = "header_preset") {
                        if (filteredRemote.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                        ModelGroupHeader(
                            title = stringResource(R.string.engine_model_preset_header),
                            count = filteredPresets.size
                        )
                    }
                    itemsIndexed(
                        items = filteredPresets,
                        key = { _, id -> "preset_$id" }
                    ) { idx, modelId ->
                        ModelSelectableRow(
                            modelId = modelId,
                            selected = modelId == currentModel,
                            testTag = "sheet_model_preset_$idx",
                            onClick = { onSelectModel(modelId) }
                        )
                    }
                }

                if (filteredRemote.isEmpty() && filteredPresets.isEmpty() && !isFetching) {
                    item(key = "no_match") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.engine_model_no_match),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Always-accessible bottom manual input fallback
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.engine_model_manual_entry),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    ExpressiveTextField(
                        value = manualInput,
                        onValueChange = { manualInput = it },
                        placeholder = stringResource(R.string.engine_model_manual_hint),
                        singleLine = true,
                        modifier = Modifier.testTag("input_cloud_model_manual")
                    )
                }
                Button(
                    onClick = {
                        val clean = manualInput.trim()
                        if (clean.isNotEmpty()) {
                            onSelectModel(clean)
                        }
                    },
                    enabled = manualInput.isNotBlank(),
                    shape = CircleShape,
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .testTag("confirm_cloud_model_manual")
                ) {
                    Text(stringResource(R.string.action_confirm), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ModelGroupHeader(
    title: String,
    count: Int
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun ModelSelectableRow(
    modelId: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = modelId,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Spacer(modifier = Modifier.width(10.dp))
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
