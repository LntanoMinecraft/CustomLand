package com.lntano.customland.ui.engine

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.lntano.customland.data.prefs.AiProviderPreset
import com.lntano.customland.data.prefs.CloudRequestMode
import com.lntano.customland.data.prefs.RecognitionStrategy
import com.lntano.customland.ui.common.ExpressiveCard
import com.lntano.customland.ui.common.ExpressiveSegmentedSelector
import com.lntano.customland.ui.common.SectionHeader
import com.lntano.customland.ui.common.openNotificationListenerSettings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EngineScreen(
    viewModel: EngineViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var showApiKey by remember { mutableStateOf(false) }
    var showAddPackageDialog by remember { mutableStateOf(false) }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "title") {
                Text(
                    text = stringResource(R.string.engine_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // 1. Recognition Strategy
            item(key = "strategy") {
                SectionHeader(stringResource(R.string.engine_section_strategy))
                ExpressiveCard {
                    ExpressiveSegmentedSelector(
                        options = listOf(
                            RecognitionStrategy.HYBRID_LOCAL_FIRST to stringResource(R.string.strategy_hybrid),
                            RecognitionStrategy.LOCAL_ONLY to stringResource(R.string.strategy_local_only),
                            RecognitionStrategy.CLOUD_VISION to stringResource(R.string.strategy_cloud_vision)
                        ),
                        selected = state.settings.strategy,
                        onSelect = viewModel::selectStrategy,
                        testTagPrefix = "strategy_selector"
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = when (state.settings.strategy) {
                            RecognitionStrategy.HYBRID_LOCAL_FIRST -> stringResource(R.string.engine_strategy_hybrid_desc)
                            RecognitionStrategy.LOCAL_ONLY -> stringResource(R.string.engine_strategy_local_desc)
                            RecognitionStrategy.CLOUD_VISION -> stringResource(R.string.engine_strategy_cloud_desc)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 2. Direct Notification Extraction
            item(key = "notification_listener") {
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

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.engine_notif_packages_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(
                                    R.string.engine_notif_packages_count,
                                    state.settings.watchedPackages.size
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(
                            onClick = { showAddPackageDialog = true },
                            shape = CircleShape,
                            modifier = Modifier.testTag("add_watched_package_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.engine_notif_add_package))
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        state.settings.watchedPackages.sorted().forEach { pkg ->
                            InputChip(
                                selected = false,
                                onClick = { viewModel.removeWatchedPackage(pkg) },
                                label = {
                                    Text(
                                        text = pkg.substringAfterLast('.'),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = stringResource(R.string.action_delete),
                                        modifier = Modifier.size(14.dp)
                                    )
                                },
                                shape = CircleShape,
                                border = null,
                                colors = InputChipDefaults.inputChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                )
                            )
                        }
                    }
                }
            }

            // 3. Local Rule Engine
            item(key = "local_rules") {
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

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = state.draftCustomRegex,
                        onValueChange = viewModel::updateDraftCustomRegex,
                        label = { Text(stringResource(R.string.engine_custom_regex_title)) },
                        placeholder = { Text(stringResource(R.string.engine_custom_regex_hint)) },
                        supportingText = { Text(stringResource(R.string.engine_custom_regex_desc)) },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_custom_regex")
                    )
                }
            }

            // 4. Cloud Model Configuration
            item(key = "cloud_model") {
                SectionHeader(stringResource(R.string.engine_section_cloud))
                ExpressiveCard {
                    Text(
                        text = stringResource(R.string.engine_provider_label),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AiProviderPreset.entries.forEach { preset ->
                            val selected = state.draftPreset == preset
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.selectProviderPreset(preset) },
                                label = { Text(providerLabel(preset), maxLines = 1) },
                                leadingIcon = if (selected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                shape = CircleShape,
                                border = null,
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer
                                ),
                                modifier = Modifier.testTag("provider_preset_${preset.id}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    OutlinedTextField(
                        value = state.draftEndpoint,
                        onValueChange = viewModel::updateDraftEndpoint,
                        label = { Text(stringResource(R.string.engine_base_url)) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_cloud_endpoint")
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = state.draftApiKey,
                        onValueChange = viewModel::updateDraftApiKey,
                        label = { Text(stringResource(R.string.engine_api_key)) },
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
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_cloud_api_key")
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = state.draftModel,
                        onValueChange = viewModel::updateDraftModel,
                        label = { Text(stringResource(R.string.engine_model_name)) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_cloud_model")
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = stringResource(R.string.engine_cloud_mode),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    ExpressiveSegmentedSelector(
                        options = listOf(
                            CloudRequestMode.VISION_DIRECT to stringResource(R.string.cloud_mode_vision),
                            CloudRequestMode.LOCAL_OCR_THEN_CLOUD_TEXT to stringResource(R.string.cloud_mode_ocr_text)
                        ),
                        selected = state.draftRequestMode,
                        onSelect = viewModel::selectCloudRequestMode,
                        testTagPrefix = "cloud_mode_selector"
                    )

                    if (!state.draftPreset.supportsVision) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.engine_deepseek_text_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = state.draftCustomPrompt,
                        onValueChange = viewModel::updateDraftCustomPrompt,
                        label = { Text(stringResource(R.string.engine_custom_prompt)) },
                        supportingText = { Text(stringResource(R.string.engine_custom_prompt_desc)) },
                        minLines = 2,
                        maxLines = 5,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_custom_prompt")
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
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (outcome.success) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            },
                            modifier = Modifier.fillMaxWidth()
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
                                },
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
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

    if (showAddPackageDialog) {
        var pkgInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddPackageDialog = false },
            title = { Text(stringResource(R.string.engine_notif_add_package)) },
            text = {
                OutlinedTextField(
                    value = pkgInput,
                    onValueChange = { pkgInput = it },
                    placeholder = { Text(stringResource(R.string.engine_notif_package_hint)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_add_package")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.addWatchedPackage(pkgInput)
                        showAddPackageDialog = false
                    },
                    modifier = Modifier.testTag("confirm_add_package")
                ) {
                    Text(stringResource(R.string.action_add))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddPackageDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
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
private fun providerLabel(preset: AiProviderPreset): String = when (preset) {
    AiProviderPreset.ALIYUN_QWEN -> stringResource(R.string.engine_provider_qwen)
    AiProviderPreset.DEEPSEEK -> stringResource(R.string.engine_provider_deepseek)
    AiProviderPreset.ZHIPU -> stringResource(R.string.engine_provider_zhipu)
    AiProviderPreset.SILICONFLOW -> stringResource(R.string.engine_provider_siliconflow)
    AiProviderPreset.GEMINI -> stringResource(R.string.engine_provider_gemini)
    AiProviderPreset.CUSTOM -> stringResource(R.string.engine_provider_custom)
}
