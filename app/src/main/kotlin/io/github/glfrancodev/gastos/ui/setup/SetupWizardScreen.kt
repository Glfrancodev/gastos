package io.github.glfrancodev.gastos.ui.setup

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.glfrancodev.gastos.R
import io.github.glfrancodev.gastos.appContainer
import io.github.glfrancodev.gastos.ui.theme.GastosTheme

private val MinTouchTargetHeight = 48.dp

/**
 * Setup wizard route connected to [SetupWizardViewModel], Activity Result launchers for runtime
 * microphone permission and unused app restrictions, and Android settings intents.
 */
@Composable
fun SetupWizardRoute(onOpenBankApps: () -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val appContainer = remember(context) { context.applicationContext.appContainer }
    val factory =
        remember(appContainer) {
            SetupWizardViewModel.factory(
                dependencies =
                    SetupWizardDependencies(
                        readinessChecker = appContainer.captureReadinessChecker,
                        unusedAppRestrictionsChecker = appContainer.unusedAppRestrictionsChecker,
                        setupPreferencesStore = appContainer.setupPreferencesStore,
                        bankAppsRepository = appContainer.bankAppsRepository,
                        installedAppsProvider = appContainer.installedAppsProvider
                    )
            )
        }
    val wizardViewModel: SetupWizardViewModel = viewModel(factory = factory)
    val state by wizardViewModel.uiState.collectAsStateWithLifecycle()

    val shouldShowMicRationale =
        remember(context) {
            {
                val activity = context.findActivity()
                activity != null &&
                    ActivityCompat.shouldShowRequestPermissionRationale(
                        activity,
                        Manifest.permission.RECORD_AUDIO
                    )
            }
        }

    val requestMicrophoneLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            wizardViewModel.onMicrophonePermissionResult(
                granted = granted,
                shouldShowMicrophoneRationale = shouldShowMicRationale()
            )
        }

    // IntentCompat.createManageUnusedAppRestrictionsIntent requires StartActivityForResult;
    // ON_RESUME already triggers refresh() when returning from the system settings screen.
    val unusedAppRestrictionsLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        wizardViewModel.refresh(shouldShowMicrophoneRationale = shouldShowMicRationale())
    }

    SetupWizardScreen(
        state = state,
        onStepAction = { action ->
            dispatchSetupStepAction(
                action = action,
                context = context,
                requestMicrophoneLauncher = requestMicrophoneLauncher,
                unusedAppRestrictionsLauncher = unusedAppRestrictionsLauncher,
                onOpenBankApps = onOpenBankApps
            )
        },
        onBack = onBack,
        modifier = modifier
    )
}

/**
 * Stateless step-by-step installation wizard screen for the person configuring the phone.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupWizardScreen(
    state: SetupWizardUiState,
    onStepAction: (SetupStepAction) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.setup_title)) },
                navigationIcon = {
                    TextButton(
                        onClick = onBack,
                        modifier = Modifier.heightIn(min = MinTouchTargetHeight)
                    ) {
                        Text(stringResource(R.string.settings_back))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "intro") {
                Text(
                    text = stringResource(R.string.setup_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            itemsIndexed(state.steps, key = { _, step -> step.id.name }) { index, step ->
                SetupStepCard(
                    stepNumber = index + 1,
                    step = step,
                    onAction = onStepAction
                )
            }
        }
    }
}

@Composable
private fun SetupStepCard(
    stepNumber: Int,
    step: SetupStep,
    onAction: (SetupStepAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val content = resolveSetupStepCopy(step)
    OutlinedCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SetupStepHeader(
                stepNumber = stepNumber,
                title = content.title,
                status = step.status
            )
            Text(
                text = content.body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (content.helperNote != null) {
                Text(
                    text = content.helperNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            val action = step.action
            val actionLabel = content.actionLabel
            if (action != null && actionLabel != null) {
                SetupStepActionButton(
                    label = actionLabel,
                    emphasized = step.status == SetupStepStatus.Pending || content.emphasizeAction,
                    onClick = { onAction(action) }
                )
            }
        }
    }
}

@Composable
private fun SetupStepHeader(stepNumber: Int, title: String, status: SetupStepStatus, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.setup_step_numbered_title, stepNumber, title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        when (status) {
            SetupStepStatus.Done ->
                Text(
                    text = stringResource(R.string.setup_status_done),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )

            SetupStepStatus.Pending ->
                Text(
                    text = stringResource(R.string.setup_status_pending),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )

            SetupStepStatus.Instruction -> Unit
        }
    }
}

@Composable
private fun SetupStepActionButton(
    label: String,
    emphasized: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val buttonModifier = modifier.fillMaxWidth().heightIn(min = MinTouchTargetHeight)
    if (emphasized) {
        Button(onClick = onClick, modifier = buttonModifier) {
            Text(label)
        }
    } else {
        OutlinedButton(onClick = onClick, modifier = buttonModifier) {
            Text(label)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SetupWizardScreenSamsungPendingPreview() {
    GastosTheme {
        SetupWizardScreen(
            state =
                SetupWizardUiState(
                    steps =
                        buildSetupSteps(
                            accessibilityEnabled = false,
                            microphoneState = MicrophonePermissionState.CAN_REQUEST,
                            unusedAppRestrictionsStatus = UnusedAppRestrictionsStatus.RESTRICTED,
                            enabledBankAppsCount = 0,
                            deviceManufacturer = "samsung"
                        )
                ),
            onStepAction = {},
            onBack = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun SetupWizardScreenMixedPreview() {
    GastosTheme {
        SetupWizardScreen(
            state =
                SetupWizardUiState(
                    steps =
                        buildSetupSteps(
                            accessibilityEnabled = true,
                            microphoneState = MicrophonePermissionState.PERMANENTLY_DENIED,
                            unusedAppRestrictionsStatus = UnusedAppRestrictionsStatus.UNKNOWN,
                            enabledBankAppsCount = 3,
                            deviceManufacturer = "TECNO"
                        )
                ),
            onStepAction = {},
            onBack = {}
        )
    }
}
