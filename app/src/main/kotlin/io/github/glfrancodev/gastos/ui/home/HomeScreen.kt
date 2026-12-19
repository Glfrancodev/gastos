package io.github.glfrancodev.gastos.ui.home

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.glfrancodev.gastos.R
import io.github.glfrancodev.gastos.appContainer
import io.github.glfrancodev.gastos.capture.CaptureReadinessChecker
import io.github.glfrancodev.gastos.ui.theme.GastosTheme

private val PrimaryActionMinHeight = 64.dp

@Composable
private fun rememberReadinessChecker(): CaptureReadinessChecker {
    val context = LocalContext.current.applicationContext
    return remember(context) { context.appContainer.captureReadinessChecker }
}

/**
 * Home route connected to [HomeViewModel]. Refreshes live readiness on `ON_RESUME` and opens the
 * relevant Android settings screen when the user taps the primary action.
 */
@Composable
fun HomeRoute(
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    readinessChecker: CaptureReadinessChecker = rememberReadinessChecker()
) {
    val context = LocalContext.current
    val factory = remember(readinessChecker) { HomeViewModel.factory(readinessChecker = readinessChecker) }
    val homeViewModel: HomeViewModel = viewModel(factory = factory)
    val state by homeViewModel.uiState.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        homeViewModel.refresh()
    }

    HomeScreen(
        state = state,
        onPrimaryAction = { action -> openSystemSettingsFor(context, action) },
        onOpenSettings = onOpenSettings,
        modifier = modifier
    )
}

/**
 * Stateless Home screen for the primary user: shows "Todo listo ✓" when the floating button is
 * ready, or explains what is missing with a single large primary action. Technical configuration
 * lives behind the small gear icon in the top bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    onPrimaryAction: (HomePrimaryAction) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.home_title)) },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            painter = painterResource(R.drawable.ic_settings),
                            contentDescription = stringResource(R.string.home_open_settings)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when (val readiness = state.readiness) {
                HomeReadiness.Ready -> ReadyContent()

                is HomeReadiness.NeedsAttention ->
                    NeedsAttentionContent(
                        readiness = readiness,
                        onPrimaryAction = { onPrimaryAction(readiness.primaryAction) }
                    )
            }
        }
    }
}

@Composable
private fun ReadyContent(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.home_ready_title),
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        Text(
            text = stringResource(R.string.home_ready_subtitle),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun NeedsAttentionContent(
    readiness: HomeReadiness.NeedsAttention,
    onPrimaryAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val titleRes =
        when (readiness.primaryAction) {
            HomePrimaryAction.OPEN_ACCESSIBILITY_SETTINGS -> R.string.home_needs_setup_title_accessibility
            HomePrimaryAction.OPEN_APP_SETTINGS -> R.string.home_needs_setup_title_microphone
        }
    val actionLabelRes =
        when (readiness.primaryAction) {
            HomePrimaryAction.OPEN_ACCESSIBILITY_SETTINGS -> R.string.home_action_open_accessibility
            HomePrimaryAction.OPEN_APP_SETTINGS -> R.string.home_action_open_microphone
        }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        readiness.missing.forEach { requirement ->
            val messageRes =
                when (requirement) {
                    MissingRequirement.ACCESSIBILITY_SERVICE -> R.string.home_missing_accessibility
                    MissingRequirement.MICROPHONE_PERMISSION -> R.string.home_missing_microphone
                }
            Text(
                text = stringResource(messageRes),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = onPrimaryAction,
            modifier = Modifier.fillMaxWidth().heightIn(min = PrimaryActionMinHeight)
        ) {
            Text(
                text = stringResource(actionLabelRes),
                style = MaterialTheme.typography.titleLarge
            )
        }
    }
}

private fun openSystemSettingsFor(context: Context, action: HomePrimaryAction) {
    val intent =
        when (action) {
            HomePrimaryAction.OPEN_ACCESSIBILITY_SETTINGS -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)

            HomePrimaryAction.OPEN_APP_SETTINGS ->
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
        }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(Intent(Settings.ACTION_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            // Device exposes no settings activity.
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenReadyPreview() {
    GastosTheme {
        HomeScreen(
            state = HomeUiState(readiness = HomeReadiness.Ready),
            onPrimaryAction = {},
            onOpenSettings = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenNeedsAttentionPreview() {
    GastosTheme {
        HomeScreen(
            state =
                HomeUiState(
                    readiness =
                        HomeReadiness.NeedsAttention(
                            missing =
                                listOf(
                                    MissingRequirement.ACCESSIBILITY_SERVICE,
                                    MissingRequirement.MICROPHONE_PERMISSION
                                ),
                            primaryAction = HomePrimaryAction.OPEN_ACCESSIBILITY_SETTINGS
                        )
                ),
            onPrimaryAction = {},
            onOpenSettings = {}
        )
    }
}
