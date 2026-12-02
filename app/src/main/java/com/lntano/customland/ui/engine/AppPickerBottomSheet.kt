package com.lntano.customland.ui.engine

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.lntano.customland.R
import com.lntano.customland.data.prefs.AppSettings
import com.lntano.customland.ui.common.ExpressiveTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

data class WatchedAppItem(
    val packageName: String,
    val displayName: String,
    val isInstalled: Boolean,
    val iconBitmap: ImageBitmap?
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPickerBottomSheet(
    selectedPackages: Set<String>,
    onTogglePackage: (String, Boolean) -> Unit,
    onAddManualPackage: (String) -> Unit,
    onRemovePackage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var allApps by remember { mutableStateOf<List<WatchedAppItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }
    var showEnabledOnly by remember { mutableStateOf(false) }
    var showManualDialog by remember { mutableStateOf(false) }

    // Reload whenever selectedPackages gains a newly added custom package not yet in allApps
    LaunchedEffect(selectedPackages) {
        val loaded = withContext(Dispatchers.IO) {
            loadCandidateApps(context, selectedPackages)
        }
        allApps = loaded
        isLoading = false
    }

    val displayedApps = remember(allApps, selectedPackages, searchQuery, showEnabledOnly) {
        val q = searchQuery.trim().lowercase(Locale.getDefault())
        allApps
            .filter { item ->
                val enabledMatch = !showEnabledOnly || item.packageName in selectedPackages
                val queryMatch = q.isEmpty() ||
                    item.displayName.lowercase(Locale.getDefault()).contains(q) ||
                    item.packageName.lowercase(Locale.getDefault()).contains(q)
                enabledMatch && queryMatch
            }
            .sortedWith(
                compareByDescending<WatchedAppItem> { it.packageName in selectedPackages }
                    .thenByDescending { it.isInstalled }
                    .thenBy { it.displayName.lowercase(Locale.getDefault()) }
                    .thenBy { it.packageName }
            )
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
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.engine_notif_packages_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.engine_notif_packages_count, selectedPackages.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(
                    onClick = { showManualDialog = true },
                    shape = CircleShape,
                    modifier = Modifier.testTag("app_picker_add_manual_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.engine_notif_add_package), maxLines = 1)
                }
            }

            // Borderless filled search bar
            ExpressiveTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = stringResource(R.string.app_picker_search_hint),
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
                modifier = Modifier.testTag("app_picker_search_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Filter chips: Enabled vs All (zero BorderStroke)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = showEnabledOnly,
                    onClick = { showEnabledOnly = true },
                    label = {
                        Text(
                            text = "${stringResource(R.string.app_picker_filter_enabled)} ${selectedPackages.size}",
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    shape = CircleShape,
                    border = null,
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer
                    ),
                    modifier = Modifier.testTag("app_picker_filter_enabled")
                )
                FilterChip(
                    selected = !showEnabledOnly,
                    onClick = { showEnabledOnly = false },
                    label = {
                        Text(
                            text = "${stringResource(R.string.app_picker_filter_all)} ${allApps.size}",
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    shape = CircleShape,
                    border = null,
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer
                    ),
                    modifier = Modifier.testTag("app_picker_filter_all")
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.app_picker_loading),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (displayedApps.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.app_picker_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        items = displayedApps,
                        key = { it.packageName }
                    ) { item ->
                        val checked = item.packageName in selectedPackages
                        val isCustomUninstalled = !item.isInstalled &&
                            item.packageName !in AppSettings.DEFAULT_WATCHED_PACKAGES

                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (checked) {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("app_picker_item_${item.packageName}")
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onTogglePackage(item.packageName, !checked) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 64.dp)
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (item.iconBitmap != null) {
                                    Image(
                                        bitmap = item.iconBitmap,
                                        contentDescription = item.displayName,
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Android,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = item.displayName,
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (!item.isInstalled) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.app_picker_uninstalled_tag),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = item.packageName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (isCustomUninstalled) {
                                    IconButton(
                                        onClick = { onRemovePackage(item.packageName) },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = stringResource(R.string.action_delete),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { onTogglePackage(item.packageName, it) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showManualDialog) {
        var pkgInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showManualDialog = false },
            title = { Text(stringResource(R.string.engine_notif_add_package)) },
            text = {
                ExpressiveTextField(
                    value = pkgInput,
                    onValueChange = { pkgInput = it },
                    placeholder = stringResource(R.string.engine_notif_package_hint),
                    modifier = Modifier.testTag("input_add_package")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = pkgInput.trim()
                        if (clean.isNotEmpty()) {
                            onAddManualPackage(clean)
                        }
                        showManualDialog = false
                    },
                    modifier = Modifier.testTag("confirm_add_package")
                ) {
                    Text(stringResource(R.string.action_add))
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

/**
 * Resolves display labels for selected packages so the single-row entry on EngineScreen
 * shows real Chinese names (e.g. "已选 13 个应用（菜鸟、微信、美团等）").
 */
fun resolveWatchedPackagesPreview(context: Context, packages: Set<String>): String {
    if (packages.isEmpty()) return ""
    val pm = context.packageManager
    val names = packages.take(3).map { pkg ->
        resolvePackageDisplayName(pm, pkg)
    }
    return if (packages.size > 3) {
        "${names.joinToString("、")}等"
    } else {
        names.joinToString("、")
    }
}

private fun resolvePackageDisplayName(pm: PackageManager, pkg: String): String {
    val systemLabel = runCatching {
        val info = pm.getApplicationInfo(pkg, 0)
        pm.getApplicationLabel(info)?.toString()?.trim()
    }.getOrNull()
    if (!systemLabel.isNullOrBlank() && systemLabel != pkg) {
        return systemLabel
    }
    return AppSettings.KNOWN_PACKAGE_LABELS[pkg] ?: pkg
}

private fun loadCandidateApps(
    context: Context,
    selectedPackages: Set<String>
): List<WatchedAppItem> {
    val pm = context.packageManager
    val iconPx = (40 * context.resources.displayMetrics.density).toInt().coerceIn(48, 128)
    val byPackage = LinkedHashMap<String, WatchedAppItem>()

    // 1. Collect installed launcher & user apps
    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val launcherPackages = runCatching {
        pm.queryIntentActivities(launcherIntent, 0)
            .mapNotNull { it.activityInfo?.packageName }
            .toSet()
    }.getOrDefault(emptySet())

    val installedApps = runCatching {
        pm.getInstalledApplications(PackageManager.GET_META_DATA)
    }.getOrDefault(emptyList())

    for (appInfo in installedApps) {
        val pkg = appInfo.packageName
        if (pkg == context.packageName) continue
        val isUserApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) == 0
        val include = isUserApp ||
            pkg in launcherPackages ||
            pkg in AppSettings.DEFAULT_WATCHED_PACKAGES ||
            pkg in selectedPackages
        if (!include || byPackage.containsKey(pkg)) continue

        val label = pm.getApplicationLabel(appInfo)?.toString()?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: AppSettings.KNOWN_PACKAGE_LABELS[pkg]
            ?: pkg
        val bitmap = runCatching {
            pm.getApplicationIcon(appInfo).toBitmap(width = iconPx, height = iconPx).asImageBitmap()
        }.getOrNull()

        byPackage[pkg] = WatchedAppItem(
            packageName = pkg,
            displayName = label,
            isInstalled = true,
            iconBitmap = bitmap
        )
    }

    // 2. Ensure all preset & user-selected packages appear even if not currently installed
    val guaranteedPackages = LinkedHashSet<String>().apply {
        addAll(AppSettings.DEFAULT_WATCHED_PACKAGES)
        addAll(selectedPackages)
    }
    for (pkg in guaranteedPackages) {
        if (byPackage.containsKey(pkg)) continue
        val appInfo = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
        if (appInfo != null) {
            val label = pm.getApplicationLabel(appInfo)?.toString()?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: AppSettings.KNOWN_PACKAGE_LABELS[pkg]
                ?: pkg
            val bitmap = runCatching {
                pm.getApplicationIcon(appInfo).toBitmap(width = iconPx, height = iconPx).asImageBitmap()
            }.getOrNull()
            byPackage[pkg] = WatchedAppItem(
                packageName = pkg,
                displayName = label,
                isInstalled = true,
                iconBitmap = bitmap
            )
        } else {
            byPackage[pkg] = WatchedAppItem(
                packageName = pkg,
                displayName = AppSettings.KNOWN_PACKAGE_LABELS[pkg] ?: pkg,
                isInstalled = false,
                iconBitmap = null
            )
        }
    }

    return byPackage.values.toList()
}
