package io.github.glfrancodev.gastos.ui.home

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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import io.github.glfrancodev.gastos.settings.SetupPreferencesStore
import io.github.glfrancodev.gastos.ui.setup.startActivitySafely
import io.github.glfrancodev.gastos.ui.theme.GastosTheme

private val PrimaryActionMinHeight = 64.dp
private val SecondaryActionMinHeight = 56.dp

/**
 * Ruta de Inicio conectada a [HomeViewModel]. Refresca el estado en `ON_RESUME`, redirige a la
 * elección inicial de categorías si todavía no se completó y abre los ajustes de Android que
 * correspondan cuando se toca la acción principal.
 */
@Composable
fun HomeRoute(
    onOpenSettings: () -> Unit,
    onNeedsCategoriesOnboarding: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenExpenses: () -> Unit = {},
    readinessChecker: CaptureReadinessChecker? = null,
    setupPreferencesStore: SetupPreferencesStore? = null
) {
    val context = LocalContext.current
    val appContainer = remember(context) { context.applicationContext.appContainer }
    val resolvedReadinessChecker = readinessChecker ?: appContainer.captureReadinessChecker
    val resolvedSetupPreferencesStore = setupPreferencesStore ?: appContainer.setupPreferencesStore
    val factory =
        remember(resolvedReadinessChecker, resolvedSetupPreferencesStore) {
            HomeViewModel.factory(
                readinessChecker = resolvedReadinessChecker,
                setupPreferencesStore = resolvedSetupPreferencesStore
            )
        }
    val homeViewModel: HomeViewModel = viewModel(factory = factory)
    val state by homeViewModel.uiState.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        homeViewModel.refresh()
    }

    val currentOnNeedsCategoriesOnboarding by rememberUpdatedState(onNeedsCategoriesOnboarding)
    LaunchedEffect(state.needsCategoriesOnboarding) {
        if (state.needsCategoriesOnboarding) {
            currentOnNeedsCategoriesOnboarding()
        }
    }

    HomeScreen(
        state = state,
        onPrimaryAction = { action -> openSystemSettingsFor(context, action) },
        onOpenExpenses = onOpenExpenses,
        onOpenSettings = onOpenSettings,
        modifier = modifier
    )
}

/**
 * Pantalla de Inicio sin estado para la usuaria principal: muestra "Todo listo ✓" cuando el botón
 * flotante está activo, un aviso claro si el botón se apagó, o qué falta configurar, siempre con
 * una acción principal grande (≥ 64 dp) y acceso a Mis gastos. Lo técnico vive detrás del engranaje
 * en la barra superior.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    onPrimaryAction: (HomePrimaryAction) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenExpenses: () -> Unit = {}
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
                HomeReadiness.Loading -> Text(stringResource(R.string.home_loading))

                HomeReadiness.Ready -> ReadyContent(onOpenExpenses = onOpenExpenses)

                HomeReadiness.ServiceTurnedOff ->
                    ServiceTurnedOffContent(
                        onPrimaryAction = { onPrimaryAction(HomePrimaryAction.OPEN_ACCESSIBILITY_SETTINGS) },
                        onOpenExpenses = onOpenExpenses
                    )

                is HomeReadiness.NeedsAttention ->
                    NeedsAttentionContent(
                        readiness = readiness,
                        onPrimaryAction = { onPrimaryAction(readiness.primaryAction) },
                        onOpenExpenses = onOpenExpenses
                    )
            }
        }
    }
}

@Composable
private fun ReadyContent(onOpenExpenses: () -> Unit, modifier: Modifier = Modifier) {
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
        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = onOpenExpenses,
            modifier = Modifier.fillMaxWidth().heightIn(min = PrimaryActionMinHeight)
        ) {
            Text(
                text = stringResource(R.string.home_action_open_expenses),
                style = MaterialTheme.typography.titleLarge
            )
        }
    }
}

@Composable
private fun ServiceTurnedOffContent(
    onPrimaryAction: () -> Unit,
    onOpenExpenses: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.home_service_turned_off_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        Text(
            text = stringResource(R.string.home_service_turned_off_subtitle),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = onPrimaryAction,
            modifier = Modifier.fillMaxWidth().heightIn(min = PrimaryActionMinHeight)
        ) {
            Text(
                text = stringResource(R.string.home_action_reopen_accessibility),
                style = MaterialTheme.typography.titleLarge
            )
        }
        OutlinedButton(
            onClick = onOpenExpenses,
            modifier = Modifier.fillMaxWidth().heightIn(min = SecondaryActionMinHeight)
        ) {
            Text(
                text = stringResource(R.string.home_action_open_expenses),
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

@Composable
private fun NeedsAttentionContent(
    readiness: HomeReadiness.NeedsAttention,
    onPrimaryAction: () -> Unit,
    onOpenExpenses: () -> Unit,
    modifier: Modifier = Modifier
) {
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
            text = stringResource(R.string.home_needs_setup_title),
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
        OutlinedButton(
            onClick = onOpenExpenses,
            modifier = Modifier.fillMaxWidth().heightIn(min = SecondaryActionMinHeight)
        ) {
            Text(
                text = stringResource(R.string.home_action_open_expenses),
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

internal fun openSystemSettingsFor(
    context: Context,
    action: HomePrimaryAction,
    start: (Intent) -> Unit = context::startActivity
) {
    val intent =
        when (action) {
            HomePrimaryAction.OPEN_ACCESSIBILITY_SETTINGS -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)

            HomePrimaryAction.OPEN_APP_SETTINGS ->
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
        }
    startActivitySafely(context, intent, start = start)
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
private fun HomeScreenServiceTurnedOffPreview() {
    GastosTheme {
        HomeScreen(
            state = HomeUiState(readiness = HomeReadiness.ServiceTurnedOff),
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
