package com.lntano.customland.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lntano.customland.BuildConfig
import com.lntano.customland.R
import com.lntano.customland.data.prefs.AppLanguage
import com.lntano.customland.data.prefs.RunMode
import com.lntano.customland.data.prefs.ThemeMode
import com.lntano.customland.ui.common.ExpressiveCard
import com.lntano.customland.ui.common.ExpressiveSegmentedSelector
import com.lntano.customland.ui.common.SectionHeader
import com.lntano.customland.ui.common.formatByteSize
import com.lntano.customland.ui.common.openAccessibilitySettings
import com.lntano.customland.ui.common.openBatteryOptimizationSettings
import com.lntano.customland.ui.common.openNotificationListenerSettings
import com.lntano.customland.ui.common.openNotificationSettings
import com.lntano.customland.ui.common.openPromotedNotificationSettings
import com.lntano.customland.ui.theme.BuiltInAccentPalettes
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    onOpenAbout: () -> Unit,
    onOpenLogs: (String?) -> Unit,
    viewModel: SettingsViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val postNotifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshEnvironment()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshEnvironment()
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
    val isRootMode = state.settings.runMode == RunMode.ROOT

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
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // 1. Runtime Mode & Auto Silent Root Setup
            item(key = "runtime_mode") {
                Column {
                    SectionHeader(stringResource(R.string.settings_section_runtime))
                    ExpressiveCard {
                        ExpressiveSegmentedSelector(
                            options = listOf(
                                RunMode.ACCESSIBILITY to stringResource(R.string.mode_accessibility_full),
                                RunMode.ROOT to stringResource(R.string.mode_root)
                            ),
                            selected = state.settings.runMode,
                            onSelect = viewModel::selectRunMode,
                            testTagPrefix = "run_mode_selector"
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = if (isRootMode) {
                                stringResource(R.string.settings_mode_root_desc)
                            } else {
                                stringResource(R.string.settings_mode_accessibility_desc)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (isRootMode) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Button(
                                onClick = viewModel::runSilentRootPermissionSetup,
                                enabled = !state.isConfiguringPermissions && !state.isProbingRoot,
                                shape = CircleShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("root_silent_setup_btn")
                            ) {
                                if (state.isConfiguringPermissions) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.settings_root_configuring))
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.Security,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.settings_root_one_click))
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
                        )
                        Spacer(modifier = Modifier.height(6.dp))

                        PermissionStatusRow(
                            label = stringResource(R.string.settings_check_notification),
                            ready = state.permissions.postNotificationsGranted,
                            statusOverride = null,
                            testTag = "perm_row_notification",
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !state.permissions.postNotificationsGranted
                                ) {
                                    postNotifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    openNotificationSettings(context)
                                }
                            }
                        )

                        if (state.permissions.promotedSupported) {
                            PermissionStatusRow(
                                label = stringResource(R.string.settings_check_promoted),
                                ready = state.permissions.promotedNotificationsGranted,
                                statusOverride = null,
                                testTag = "perm_row_promoted",
                                onClick = { openPromotedNotificationSettings(context) }
                            )
                        }

                        PermissionStatusRow(
                            label = stringResource(R.string.settings_check_accessibility),
                            ready = isRootMode || state.permissions.accessibilityEnabled,
                            statusOverride = if (isRootMode) {
                                stringResource(R.string.settings_status_not_needed)
                            } else null,
                            testTag = "perm_row_accessibility",
                            onClick = { openAccessibilitySettings(context) }
                        )

                        PermissionStatusRow(
                            label = stringResource(R.string.settings_check_notif_listener),
                            ready = state.permissions.notificationListenerEnabled,
                            statusOverride = null,
                            testTag = "perm_row_listener",
                            onClick = { openNotificationListenerSettings(context) }
                        )

                        PermissionStatusRow(
                            label = stringResource(R.string.settings_check_battery),
                            ready = state.permissions.batteryOptimizationIgnored,
                            statusOverride = null,
                            testTag = "perm_row_battery",
                            onClick = { openBatteryOptimizationSettings(context) }
                        )
                    }
                }
            }

            // 2. Capture & Notifications
            item(key = "capture_notifications") {
                Column {
                    SectionHeader(stringResource(R.string.settings_section_capture))
                    ExpressiveCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.settings_tile_delay),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.settings_tile_delay_value,
                                        state.settings.tileCollapseDelayMs
                                    ),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Slider(
                            value = state.settings.tileCollapseDelayMs.toFloat(),
                            onValueChange = { raw ->
                                val snapped = ((raw / 10f).roundToInt() * 10).coerceIn(150, 600)
                                viewModel.setTileDelayMs(snapped)
                            },
                            valueRange = 150f..600f,
                            steps = 44,
                            modifier = Modifier.testTag("slider_tile_delay")
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
                        )

                        SettingsSwitchRow(
                            title = stringResource(R.string.settings_crop_edges),
                            subtitle = stringResource(R.string.settings_crop_edges_desc),
                            checked = state.settings.cropSystemBars,
                            testTag = "switch_crop_edges",
                            onCheckedChange = viewModel::setCropSystemBars
                        )

                        SettingsSwitchRow(
                            title = stringResource(R.string.settings_hyperos_compat),
                            subtitle = if (state.hyperOsProtocolVersion > 0) {
                                stringResource(R.string.settings_hyperos_detected, state.hyperOsProtocolVersion)
                            } else {
                                stringResource(R.string.settings_hyperos_not_detected)
                            },
                            checked = state.settings.hyperOsFocusCompat,
                            testTag = "switch_hyperos_compat",
                            onCheckedChange = viewModel::setHyperOsCompat
                        )

                        SettingsSwitchRow(
                            title = stringResource(R.string.settings_save_debug_screenshots),
                            subtitle = stringResource(R.string.settings_save_debug_screenshots_desc),
                            checked = state.settings.saveDebugScreenshots,
                            testTag = "switch_save_debug",
                            onCheckedChange = viewModel::setSaveDebugScreenshots
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("clear_cache_row")
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = viewModel::clearCacheAndLogs)
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.settings_clear_cache),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(
                                        R.string.settings_clear_cache_desc,
                                        formatByteSize(state.cacheSizeBytes)
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.Outlined.CleaningServices,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // 3. Diagnostics & Runtime Logs Entry Card
            item(key = "diagnostics_logs") {
                Column {
                    SectionHeader(stringResource(R.string.settings_section_diagnostics))
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_logs_entry")
                            .clip(RoundedCornerShape(24.dp))
                            .clickable { onOpenLogs(null) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 68.dp)
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Description,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.settings_logs_entry),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.settings_logs_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            if (state.logErrorCount > 0) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.errorContainer
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.settings_logs_error_badge,
                                            state.logErrorCount
                                        ),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                            } else {
                                Text(
                                    text = stringResource(
                                        R.string.settings_logs_count,
                                        state.logTotalCount
                                    ),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 4. Appearance (Lntano Design System Standard)
            item(key = "appearance") {
                Column {
                    SectionHeader(stringResource(R.string.settings_section_appearance))
                    ExpressiveCard {
                        Text(
                            text = stringResource(R.string.settings_theme_mode),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        ExpressiveSegmentedSelector(
                            options = listOf(
                                ThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
                                ThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
                                ThemeMode.DARK to stringResource(R.string.settings_theme_dark)
                            ),
                            selected = state.settings.themeMode,
                            onSelect = viewModel::setThemeMode,
                            testTagPrefix = "theme_mode_selector"
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        SettingsSwitchRow(
                            title = stringResource(R.string.settings_dynamic_color),
                            subtitle = stringResource(R.string.settings_dynamic_color_desc),
                            checked = state.settings.dynamicColor,
                            testTag = "switch_dynamic_color",
                            onCheckedChange = viewModel::setDynamicColor
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = stringResource(R.string.settings_color_palette),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BuiltInAccentPalettes.forEachIndexed { idx, palette ->
                                val selected = state.settings.accentPaletteIndex == idx
                                val scale by animateFloatAsState(
                                    targetValue = if (selected) 1.08f else 1.0f,
                                    animationSpec = spring(dampingRatio = 0.62f, stiffness = 380f),
                                    label = "swatch_scale_$idx"
                                )
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .scale(scale)
                                        .testTag("accent_swatch_$idx")
                                        .clip(CircleShape)
                                        .then(
                                            if (selected) {
                                                Modifier.border(
                                                    width = 2.5.dp,
                                                    color = palette.swatch,
                                                    shape = CircleShape
                                                )
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .clickable {
                                            if (state.settings.dynamicColor) {
                                                viewModel.setDynamicColor(false)
                                            }
                                            viewModel.setAccentPalette(idx)
                                        }
                                        .padding(4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(CircleShape)
                                            .background(palette.swatch),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = selected,
                                            enter = scaleIn(
                                                animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f)
                                            ),
                                            exit = scaleOut()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Text(
                            text = stringResource(R.string.settings_language),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        ExpressiveSegmentedSelector(
                            options = listOf(
                                AppLanguage.SYSTEM to stringResource(R.string.settings_lang_system),
                                AppLanguage.ZH_CN to stringResource(R.string.settings_lang_zh),
                                AppLanguage.EN to stringResource(R.string.settings_lang_en)
                            ),
                            selected = state.settings.language,
                            onSelect = viewModel::setLanguage,
                            testTagPrefix = "language_selector"
                        )
                    }
                }
            }

            // 5. Bottom About Entry Card
            item(key = "about_entry") {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_about_card")
                        .clip(RoundedCornerShape(24.dp))
                        .clickable(onClick = onOpenAbout)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Text(
                            text = stringResource(R.string.settings_about_entry),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
}

@Composable
private fun PermissionStatusRow(
    label: String,
    ready: Boolean,
    statusOverride: String?,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Surface(
            shape = CircleShape,
            color = if (ready) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.errorContainer
            }
        ) {
            Text(
                text = statusOverride ?: if (ready) {
                    stringResource(R.string.settings_status_ready)
                } else {
                    stringResource(R.string.settings_status_missing)
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (ready) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onErrorContainer
                },
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
