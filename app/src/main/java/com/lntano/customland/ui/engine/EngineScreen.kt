package com.lntano.customland.ui.engine

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lntano.customland.R
import com.lntano.customland.data.db.LogCategory
import com.lntano.customland.data.prefs.AiProviderPreset
import com.lntano.customland.data.prefs.CloudRequestMode
import com.lntano.customland.data.prefs.RecognitionStrategy
import com.lntano.customland.data.prefs.ThinkingEffort
import com.lntano.customland.ui.common.ExpressiveCard
import com.lntano.customland.ui.common.ExpressiveListRow
import com.lntano.customland.ui.common.ExpressiveOptionSheet
import com.lntano.customland.ui.common.ExpressiveTextField
import com.lntano.customland.ui.common.SectionHeader
import com.lntano.customland.ui.common.SheetOptionItem
import com.lntano.customland.ui.common.openNotificationListenerSettings

@Composable
fun EngineScreen(
    onOpenLogs: (String?) -> Unit,
    viewModel: EngineViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var showApiKey by remember { mutableStateOf(false) }
    var showStrategySheet by remember { mutableStateOf(false) }
    var showAppPickerSheet by remember { mutableStateOf(false) }
    var showProviderSheet by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }
    var showRequestModeSheet by remember { mutableStateOf(false) }
    var showThinkingSheet by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshListenerPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val watchedPreview = remember(state.settings.watchedPackages) {
        resolveWatchedPackagesPreview(context, state.settings.watchedPackages)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 12.dp,
                bottom = 104.dp + navBarBottom
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "title") {
                Text(
                    text = stringResource(R.string.engine_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // 1. Recognition Strategy Card (Single-Row + ModalBottomSheet)
            item(key = "strategy") {
                Column {
                    SectionHeader(stringResource(R.string.engine_section_strategy))
                    ExpressiveCard {
                        ExpressiveListRow(
                            title = stringResource(R.string.engine_strategy_row_title),
                            subtitle = strategyLabel(state.settings.strategy),
                            onClick = { showStrategySheet = true },
                            modifier = Modifier.testTag("row_strategy_picker")
                        )
                        Text(
                            text = strategyDescription(state.settings.strategy),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                        )
                    }
                }
            }

            // 2. Notification Auto Extraction Card (Switch + Watched Apps ModalBottomSheet)
            item(key = "notification_listener") {
                Column {
                    SectionHeader(stringResource(R.string.engine_section_notification))
                    ExpressiveCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.engine_notif_enable),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.engine_notif_enable_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = state.settings.notificationExtractionEnabled,
                                onCheckedChange = viewModel::toggleNotificationExtraction,
                                modifier = Modifier.testTag("switch_notif_extraction")
                            )
                        }

                        if (state.settings.notificationExtractionEnabled && !state.notificationListenerGranted) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.engine_notif_permission_missing),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = { openNotificationListenerSettings(context) },
                                        modifier = Modifier.testTag("grant_notif_listener_btn")
                                    ) {
                                        Text(stringResource(R.string.engine_notif_grant))
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
                        )
                        Spacer(modifier = Modifier.height(4.dp))

                        val countSubtitle = if (watchedPreview.isNotBlank()) {
                            stringResource(
                                R.string.engine_notif_packages_preview,
                                state.settings.watchedPackages.size,
                                watchedPreview
                            )
                        } else {
                            stringResource(
                                R.string.engine_notif_packages_count,
                                state.settings.watchedPackages.size
                            )
                        }
                        ExpressiveListRow(
                            title = stringResource(R.string.engine_notif_packages_title),
                            subtitle = countSubtitle,
                            onClick = { showAppPickerSheet = true },
                            modifier = Modifier.testTag("row_watched_apps_picker")
                        )
                    }
                }
            }

            // 3. Local Rule Engine Card
            item(key = "local_rules") {
                Column {
                    SectionHeader(stringResource(R.string.engine_section_local_rules))
                    ExpressiveCard {
                        RuleToggleRow(
                            label = stringResource(R.string.engine_rule_express),
                            checked = state.settings.enableExpressRule,
                            testTag = "switch_rule_express",
                            onCheckedChange = { viewModel.updateRuleToggle(express = it) }
                        )
                        RuleToggleRow(
                            label = stringResource(R.string.engine_rule_food),
                            checked = state.settings.enableFoodRule,
                            testTag = "switch_rule_food",
                            onCheckedChange = { viewModel.updateRuleToggle(food = it) }
                        )
                        RuleToggleRow(
                            label = stringResource(R.string.engine_rule_queue_ticket),
                            checked = state.settings.enableQueueTicketRule,
                            testTag = "switch_rule_queue",
                            onCheckedChange = { viewModel.updateRuleToggle(queueTicket = it) }
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        ExpressiveTextField(
                            value = state.draftCustomRegex,
                            onValueChange = viewModel::updateDraftCustomRegex,
                            label = stringResource(R.string.engine_custom_regex_title),
                            placeholder = stringResource(R.string.engine_custom_regex_hint),
                            supportingText = stringResource(R.string.engine_custom_regex_desc),
                            singleLine = false,
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.testTag("input_custom_regex")
                        )
                    }
                }
            }

            // 4. Cloud Model Configuration Card
            item(key = "cloud_model") {
                Column {
                    SectionHeader(stringResource(R.string.engine_section_cloud))
                    ExpressiveCard {
                        ExpressiveListRow(
                            title = stringResource(R.string.engine_provider_label),
                            subtitle = providerLabel(state.draftPreset),
                            onClick = { showProviderSheet = true },
                            modifier = Modifier.testTag("row_provider_picker")
                        )

                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
                        )

                        ExpressiveListRow(
                            title = stringResource(R.string.engine_model_name),
                            subtitle = state.draftModel.ifBlank {
                                stringResource(R.string.engine_model_not_set)
                            },
                            onClick = { showModelSheet = true },
                            modifier = Modifier.testTag("row_model_picker")
                        )

                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
                        )

                        ExpressiveListRow(
                            title = stringResource(R.string.engine_cloud_mode),
                            subtitle = cloudRequestModeLabel(state.draftRequestMode),
                            onClick = { showRequestModeSheet = true },
                            modifier = Modifier.testTag("row_cloud_mode_picker")
                        )

                        if (!state.draftPreset.supportsVision) {
                            Text(
                                text = stringResource(R.string.engine_deepseek_text_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
                            )
                        }

                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
                        )

                        ExpressiveListRow(
                            title = stringResource(R.string.thinking_effort_title),
                            subtitle = "${thinkingEffortLabel(state.draftThinkingEffort)} · ${stringResource(R.string.thinking_effort_desc)}",
                            onClick = { showThinkingSheet = true },
                            modifier = Modifier.testTag("row_thinking_effort_picker")
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        ExpressiveTextField(
                            value = state.draftEndpoint,
                            onValueChange = viewModel::updateDraftEndpoint,
                            label = stringResource(R.string.engine_base_url),
                            singleLine = true,
                            modifier = Modifier.testTag("input_cloud_endpoint")
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        ExpressiveTextField(
                            value = state.draftApiKey,
                            onValueChange = viewModel::updateDraftApiKey,
                            label = stringResource(R.string.engine_api_key),
                            singleLine = true,
                            visualTransformation = if (showApiKey) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(onClick = { showApiKey = !showApiKey }) {
                                    Icon(
                                        imageVector = if (showApiKey) {
                                            Icons.Outlined.VisibilityOff
                                        } else {
                                            Icons.Outlined.Visibility
                                        },
                                        contentDescription = null
                                    )
                                }
                            },
                            modifier = Modifier.testTag("input_cloud_api_key")
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        ExpressiveTextField(
                            value = state.draftCustomPrompt,
                            onValueChange = viewModel::updateDraftCustomPrompt,
                            label = stringResource(R.string.engine_custom_prompt),
                            supportingText = stringResource(R.string.engine_custom_prompt_desc),
                            singleLine = false,
                            minLines = 2,
                            maxLines = 5,
                            modifier = Modifier.testTag("input_custom_prompt")
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilledTonalButton(
                                onClick = viewModel::testCloudConnectivity,
                                enabled = !state.isTestingConnection,
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("test_cloud_connection_btn")
                            ) {
                                if (state.isTestingConnection) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.engine_testing), maxLines = 1)
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.NetworkCheck,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.engine_test_connection), maxLines = 1)
                                }
                            }

                            Button(
                                onClick = viewModel::saveAllEngineDrafts,
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("save_engine_config_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Save,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.engine_save_config), maxLines = 1)
                            }
                        }

                        state.lastTestOutcome?.let { outcome ->
                            Spacer(modifier = Modifier.height(12.dp))
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (outcome.success) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.errorContainer
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp)
                                ) {
                                    Text(
                                        text = if (outcome.success) {
                                            stringResource(R.string.engine_test_ok, outcome.latencyMs)
                                        } else {
                                            stringResource(R.string.engine_test_fail, outcome.message)
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (outcome.success) {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onErrorContainer
                                        }
                                    )
                                    if (!outcome.success) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        FilledTonalButton(
                                            onClick = { onOpenLogs(LogCategory.CLOUD_API.name) },
                                            shape = CircleShape,
                                            modifier = Modifier.testTag("engine_view_cloud_logs_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Description,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(stringResource(R.string.engine_view_cloud_logs))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 92.dp + navBarBottom)
        )
    }

    // Modal Bottom Sheets
    if (showStrategySheet) {
        ExpressiveOptionSheet(
            title = stringResource(R.string.engine_section_strategy),
            options = listOf(
                SheetOptionItem(
                    RecognitionStrategy.HYBRID_LOCAL_FIRST,
                    stringResource(R.string.strategy_hybrid),
                    stringResource(R.string.engine_strategy_hybrid_desc)
                ),
                SheetOptionItem(
                    RecognitionStrategy.LOCAL_ONLY,
                    stringResource(R.string.strategy_local_only),
                    stringResource(R.string.engine_strategy_local_desc)
                ),
                SheetOptionItem(
                    RecognitionStrategy.CLOUD_VISION,
                    stringResource(R.string.strategy_cloud_vision),
                    stringResource(R.string.engine_strategy_cloud_desc)
                )
            ),
            selected = state.settings.strategy,
            onSelect = viewModel::selectStrategy,
            onDismiss = { showStrategySheet = false },
            testTagPrefix = "sheet_strategy"
        )
    }

    if (showAppPickerSheet) {
        AppPickerBottomSheet(
            selectedPackages = state.settings.watchedPackages,
            onTogglePackage = viewModel::toggleWatchedPackage,
            onAddManualPackage = viewModel::addWatchedPackage,
            onRemovePackage = viewModel::removeWatchedPackage,
            onDismiss = { showAppPickerSheet = false }
        )
    }

    if (showProviderSheet) {
        ExpressiveOptionSheet(
            title = stringResource(R.string.engine_provider_label),
            options = AiProviderPreset.entries.map { preset ->
                SheetOptionItem(
                    value = preset,
                    title = providerLabel(preset),
                    subtitle = preset.endpoint.ifBlank { null }
                )
            },
            selected = state.draftPreset,
            onSelect = viewModel::selectProviderPreset,
            onDismiss = { showProviderSheet = false },
            testTagPrefix = "sheet_provider"
        )
    }

    if (showModelSheet) {
        ModelPickerBottomSheet(
            remoteModels = state.remoteModels,
            presetModels = state.draftPreset.presetModels,
            currentModel = state.draftModel,
            isFetching = state.isFetchingModels,
            hasFetchedCurrentEndpoint = state.hasFetchedCurrentEndpoint,
            fetchError = state.modelFetchError,
            onAutoFetchIfNeeded = viewModel::onOpenModelPicker,
            onRefreshModels = { viewModel.fetchRemoteModels(forceRefresh = true) },
            onSelectModel = { model ->
                viewModel.updateDraftModel(model)
                showModelSheet = false
            },
            onDismiss = { showModelSheet = false }
        )
    }

    if (showRequestModeSheet) {
        ExpressiveOptionSheet(
            title = stringResource(R.string.engine_cloud_mode),
            options = listOf(
                SheetOptionItem(
                    CloudRequestMode.VISION_DIRECT,
                    stringResource(R.string.cloud_mode_vision),
                    stringResource(R.string.engine_cloud_mode_vision_desc)
                ),
                SheetOptionItem(
                    CloudRequestMode.LOCAL_OCR_THEN_CLOUD_TEXT,
                    stringResource(R.string.cloud_mode_ocr_text),
                    stringResource(R.string.engine_cloud_mode_text_desc)
                )
            ),
            selected = state.draftRequestMode,
            onSelect = viewModel::selectCloudRequestMode,
            onDismiss = { showRequestModeSheet = false },
            testTagPrefix = "sheet_cloud_mode"
        )
    }

    if (showThinkingSheet) {
        ExpressiveOptionSheet(
            title = stringResource(R.string.thinking_effort_title),
            options = listOf(
                SheetOptionItem(
                    ThinkingEffort.AUTO,
                    stringResource(R.string.thinking_effort_auto),
                    stringResource(R.string.thinking_effort_auto_desc)
                ),
                SheetOptionItem(
                    ThinkingEffort.OFF,
                    stringResource(R.string.thinking_effort_off),
                    stringResource(R.string.thinking_effort_off_desc)
                ),
                SheetOptionItem(
                    ThinkingEffort.LOW,
                    stringResource(R.string.thinking_effort_low),
                    stringResource(R.string.thinking_effort_low_desc)
                ),
                SheetOptionItem(
                    ThinkingEffort.MEDIUM,
                    stringResource(R.string.thinking_effort_medium),
                    stringResource(R.string.thinking_effort_medium_desc)
                ),
                SheetOptionItem(
                    ThinkingEffort.HIGH,
                    stringResource(R.string.thinking_effort_high),
                    stringResource(R.string.thinking_effort_high_desc)
                )
            ),
            selected = state.draftThinkingEffort,
            onSelect = viewModel::selectThinkingEffort,
            onDismiss = { showThinkingSheet = false },
            testTagPrefix = "sheet_thinking_effort"
        )
    }
}

@Composable
private fun RuleToggleRow(
    label: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun strategyLabel(strategy: RecognitionStrategy): String = when (strategy) {
    RecognitionStrategy.HYBRID_LOCAL_FIRST -> stringResource(R.string.strategy_hybrid)
    RecognitionStrategy.LOCAL_ONLY -> stringResource(R.string.strategy_local_only)
    RecognitionStrategy.CLOUD_VISION -> stringResource(R.string.strategy_cloud_vision)
}

@Composable
private fun strategyDescription(strategy: RecognitionStrategy): String = when (strategy) {
    RecognitionStrategy.HYBRID_LOCAL_FIRST -> stringResource(R.string.engine_strategy_hybrid_desc)
    RecognitionStrategy.LOCAL_ONLY -> stringResource(R.string.engine_strategy_local_desc)
    RecognitionStrategy.CLOUD_VISION -> stringResource(R.string.engine_strategy_cloud_desc)
}

@Composable
private fun cloudRequestModeLabel(mode: CloudRequestMode): String = when (mode) {
    CloudRequestMode.VISION_DIRECT -> stringResource(R.string.cloud_mode_vision)
    CloudRequestMode.LOCAL_OCR_THEN_CLOUD_TEXT -> stringResource(R.string.cloud_mode_ocr_text)
}

@Composable
private fun thinkingEffortLabel(effort: ThinkingEffort): String = when (effort) {
    ThinkingEffort.AUTO -> stringResource(R.string.thinking_effort_auto)
    ThinkingEffort.OFF -> stringResource(R.string.thinking_effort_off)
    ThinkingEffort.LOW -> stringResource(R.string.thinking_effort_low)
    ThinkingEffort.MEDIUM -> stringResource(R.string.thinking_effort_medium)
    ThinkingEffort.HIGH -> stringResource(R.string.thinking_effort_high)
}

@Composable
private fun providerLabel(preset: AiProviderPreset): String = when (preset) {
    AiProviderPreset.ALIYUN_QWEN -> stringResource(R.string.engine_provider_qwen)
    AiProviderPreset.DEEPSEEK -> stringResource(R.string.engine_provider_deepseek)
    AiProviderPreset.ZHIPU -> stringResource(R.string.engine_provider_zhipu)
    AiProviderPreset.SILICONFLOW -> stringResource(R.string.engine_provider_siliconflow)
    AiProviderPreset.GEMINI -> stringResource(R.string.engine_provider_gemini)
    AiProviderPreset.CUSTOM -> stringResource(R.string.engine_provider_custom)
}
