package at.designer2k2.nearscan.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import at.designer2k2.nearscan.R
import at.designer2k2.nearscan.util.LocalNetworkAccess
import at.designer2k2.nearscan.util.RequiredPermissions
import at.designer2k2.nearscan.util.TestLab
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * Shared test tag for both export/share triggers (this screen's top-bar icon and
 * [AdvancedSettingsCard]'s "Export Now" button) — resolved to a `resource-id` for UI Automator via
 * `testTagsAsResourceId` on the root [androidx.compose.material3.Surface] in `MainActivity`. Pass
 * `--robo-directives ignore:$EXPORT_ACTION_TEST_TAG` (or the equivalent Firebase console field) to
 * keep Robo's autonomous crawler from tapping into a real Android share sheet, which has stalled
 * test runs by wandering into Quick Share's account-registration flow.
 */
const val EXPORT_ACTION_TEST_TAG = "export_action"

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    viewModel: MainViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showLocationDialog by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    var advancedExpanded by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // HelpScreen is a state toggle inside this composable, not a nav destination, so system Back
    // would otherwise leave the app instead of returning to the main screen.
    BackHandler(enabled = showHelp) { showHelp = false }
    if (showHelp) {
        HelpScreen(onBack = { showHelp = false })
        return
    }

    var missingPermissions by remember { mutableStateOf(emptyList<String>()) }
    // Re-checked on every resume rather than gated behind the one-shot MainActivity prompt: a
    // user who denied the system dialog once (or revoked it later from Settings) would otherwise
    // never see an in-app signal that Doze can silently pause scanning while stationary/screen-off
    // — the app's core use case.
    var batteryOptimized by remember { mutableStateOf(false) }
    // With system Location off, WiFi/BT/BLE/cell scans silently return nothing even though every
    // permission is granted — the counters just sit at 0 with no hint why.
    var locationOff by remember { mutableStateOf(false) }
    // Bumped when the Android 17 local-network prompt is answered, to re-evaluate the banner.
    var localNetworkRefresh by remember { mutableStateOf(0) }
    val localNetworkLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { localNetworkRefresh++ }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                missingPermissions = RequiredPermissions.forScanning().filter {
                    ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                }
                val pm = context.getSystemService(android.os.PowerManager::class.java)
                batteryOptimized = pm?.isIgnoringBatteryOptimizations(context.packageName) == false
                val lm = context.getSystemService(android.location.LocationManager::class.java)
                locationOff = lm != null && !LocationManagerCompat.isLocationEnabled(lm)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // START without location permission would launch the location-type foreground service before
    // the grant is effective (ScanService.start() refuses that). Ask instead, and start once
    // granted. If the user has permanently denied it, the missing-permission banner above offers
    // the Settings shortcut.
    val startPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        missingPermissions = RequiredPermissions.forScanning().filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (RequiredPermissions.hasLocationForForegroundService(context)) viewModel.startScan()
    }
    val onStartRequested = {
        if (RequiredPermissions.hasLocationForForegroundService(context)) {
            viewModel.startScan()
        } else {
            startPermissionLauncher.launch(RequiredPermissions.forScanning().toTypedArray())
        }
    }

    LaunchedEffect(state.exportResult) {
        state.exportResult?.let { result ->
            val shared = result.success && result.filePath != null &&
                !TestLab.isRunning(context) &&
                runCatching {
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    File(result.filePath),
                )
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = result.mimeType ?: "application/octet-stream"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(
                    Intent.createChooser(sendIntent, context.getString(R.string.share_export_title)),
                )
            }.isSuccess
            if (!shared) {
                val text = if (result.success) {
                    context.getString(R.string.export_success, result.message)
                } else {
                    context.getString(R.string.export_failed, result.message)
                }
                snackbarHostState.showSnackbar(text)
            }
            viewModel.consumeExportResult()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(
                        onClick = viewModel::exportNow,
                        enabled = !state.isExporting,
                        modifier = Modifier.testTag(EXPORT_ACTION_TEST_TAG),
                    ) {
                        if (state.isExporting) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = stringResource(R.string.export_now),
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            advancedExpanded = !advancedExpanded
                            if (advancedExpanded) {
                                // AnimatedVisibility grows the card's layout height over its expand
                                // transition, so scrollState.maxValue isn't final until that finishes —
                                // reading it immediately undershoots and leaves the lower controls
                                // (MQTT fields, Deduplicate, Clear Data) out of reach.
                                coroutineScope.launch {
                                    delay(350)
                                    scrollState.animateScrollTo(scrollState.maxValue)
                                }
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = stringResource(R.string.settings),
                        )
                    }
                    IconButton(onClick = { showHelp = true }) {
                        Icon(
                            imageVector = Icons.Filled.HelpOutline,
                            contentDescription = stringResource(R.string.help),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.primary,
                ),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (missingPermissions.isNotEmpty()) {
                MissingPermissionsBanner(
                    missing = missingPermissions,
                    onOpenSettings = {
                        context.startActivity(
                            Intent(
                                AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null),
                            ),
                        )
                    },
                )
            }

            // Read localNetworkRefresh so the check re-runs once the prompt has been answered.
            val localNetworkBlocked = localNetworkRefresh >= 0 &&
                LocalNetworkAccess.needsPermission(context, state.settings.mqttEnabled, state.settings.mqttBroker)
            if (localNetworkBlocked) {
                WarningBanner(
                    text = stringResource(R.string.mqtt_local_network_warning),
                    actionLabel = stringResource(R.string.mqtt_local_network_fix),
                    onAction = { localNetworkLauncher.launch(LocalNetworkAccess.PERMISSION) },
                )
            }

            if (locationOff) {
                WarningBanner(
                    text = stringResource(R.string.location_off_warning),
                    actionLabel = stringResource(R.string.location_off_fix),
                    onAction = {
                        runCatching {
                            context.startActivity(Intent(AndroidSettings.ACTION_LOCATION_SOURCE_SETTINGS))
                        }
                    },
                )
            }

            if (batteryOptimized) {
                BatteryOptimizationBanner(
                    onRequestExemption = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${context.packageName}"),
                                ),
                            )
                        }
                    },
                )
            }

            LocationRow(
                latitude = state.latitude,
                longitude = state.longitude,
                onSetLocation = { showLocationDialog = true },
            )

            StartStopButton(
                isRunning = state.isRunning,
                onStart = onStartRequested,
                onStop = viewModel::stopScan,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CounterCard(
                    label = stringResource(R.string.counter_wifi),
                    count = state.wifiCount,
                    modifier = Modifier.weight(1f),
                )
                CounterCard(
                    label = stringResource(R.string.counter_bt),
                    count = state.btCount,
                    modifier = Modifier.weight(1f),
                )
                CounterCard(
                    label = stringResource(R.string.counter_cell),
                    count = state.cellCount,
                    modifier = Modifier.weight(1f),
                )
            }

            SessionStats(
                sessionSeconds = state.sessionSeconds,
                totalRecords = state.totalRecords,
            )

            AdvancedSettingsCard(
                settings = state.settings,
                onSettingsChange = viewModel::updateSettings,
                expanded = advancedExpanded,
                onExpandedChange = { advancedExpanded = it },
                isExporting = state.isExporting,
                onExportNow = viewModel::exportNow,
                onClearData = viewModel::clearAllData,
            )
        }
    }

    if (showLocationDialog) {
        LocationDialog(
            initialLat = state.latitude,
            initialLon = state.longitude,
            initialAlt = state.altitude,
            gpsFix = state.gpsFixResult,
            onGpsFixConsumed = viewModel::consumeGpsFix,
            isGettingFix = state.isGettingFix,
            onGetGpsFix = viewModel::getGpsFix,
            onSave = { lat, lon, alt ->
                viewModel.updateLocation(lat, lon, alt)
                showLocationDialog = false
            },
            onDismiss = { showLocationDialog = false },
        )
    }

    if (state.interruptedSessionDetected) {
        AlertDialog(
            onDismissRequest = viewModel::dismissInterruptedSession,
            title = { Text(stringResource(R.string.interrupted_session_title)) },
            text = { Text(stringResource(R.string.interrupted_session_message)) },
            confirmButton = {
                // Same path as START: resuming is just ScanService.start() picking up the
                // still-active persisted session, so it needs the same permission handling.
                TextButton(onClick = onStartRequested) {
                    Text(stringResource(R.string.interrupted_session_resume))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissInterruptedSession) {
                    Text(stringResource(R.string.interrupted_session_dismiss))
                }
            },
        )
    }
}

@Composable
private fun MissingPermissionsBanner(
    missing: List<String>,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val affected = buildList {
        if (Manifest.permission.ACCESS_FINE_LOCATION in missing) {
            add(stringResource(R.string.permission_affects_wifi))
        }
        if (Manifest.permission.BLUETOOTH_SCAN in missing || Manifest.permission.BLUETOOTH_CONNECT in missing) {
            add(stringResource(R.string.permission_affects_bluetooth))
        }
        if (Manifest.permission.READ_PHONE_STATE in missing) {
            add(stringResource(R.string.permission_affects_cell))
        }
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = stringResource(R.string.permission_warning_title, affected.joinToString(", ")),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            TextButton(onClick = onOpenSettings) {
                Text(stringResource(R.string.open_settings))
            }
        }
    }
}

@Composable
private fun BatteryOptimizationBanner(
    onRequestExemption: () -> Unit,
    modifier: Modifier = Modifier,
) {
    WarningBanner(
        text = stringResource(R.string.battery_optimization_warning),
        actionLabel = stringResource(R.string.battery_optimization_fix),
        onAction = onRequestExemption,
        modifier = modifier,
    )
}

@Composable
private fun WarningBanner(
    text: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            TextButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun LocationRow(
    latitude: Double?,
    longitude: Double?,
    onSetLocation: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val coords = if (latitude != null && longitude != null) {
                "%.5f, %.5f".format(latitude, longitude)
            } else {
                stringResource(R.string.no_location_set)
            }
            Text(text = coords, style = MaterialTheme.typography.bodyLarge)
            OutlinedButton(onClick = onSetLocation) {
                Text(stringResource(R.string.set_location))
            }
        }
    }
}

@Composable
private fun StartStopButton(
    isRunning: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    Button(
        onClick = { if (isRunning) onStop() else onStart() },
        modifier = Modifier
            .fillMaxWidth()
            .size(width = 0.dp, height = 96.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isRunning) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.primary
            },
        ),
    ) {
        Text(
            text = if (isRunning) stringResource(R.string.stop) else stringResource(R.string.start),
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun CounterCard(
    label: String,
    count: Int,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = count.toString(),
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(text = label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun SessionStats(
    sessionSeconds: Long,
    totalRecords: Long,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = stringResource(R.string.session_timer),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(text = formatDuration(sessionSeconds), style = MaterialTheme.typography.titleLarge)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = stringResource(R.string.total_records),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(text = totalRecords.toString(), style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

private fun formatDuration(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return "%02d:%02d:%02d".format(h, m, s)
}
