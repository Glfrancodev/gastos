package io.github.glfrancodev.gastos.ui.categories

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.glfrancodev.gastos.R
import io.github.glfrancodev.gastos.appContainer
import io.github.glfrancodev.gastos.data.Category
import io.github.glfrancodev.gastos.data.CategoryRepository
import io.github.glfrancodev.gastos.data.DefaultCategories
import io.github.glfrancodev.gastos.settings.SetupPreferencesStore
import io.github.glfrancodev.gastos.ui.theme.GastosTheme

private val PrimaryActionMinHeight = 64.dp
private val OnboardingRowMinHeight = 64.dp

/**
 * Ruta de la elección inicial de categorías conectada a [CategoryOnboardingViewModel].
 * Cuando la usuaria toca "Listo" y se persiste la marca de onboarding, dispara [onComplete].
 */
@Composable
fun CategoryOnboardingRoute(
    onComplete: () -> Unit,
    modifier: Modifier = Modifier,
    categoryRepository: CategoryRepository? = null,
    setupPreferencesStore: SetupPreferencesStore? = null
) {
    val context = LocalContext.current.applicationContext
    val appContainer = remember(context) { context.appContainer }
    val resolvedRepository = categoryRepository ?: appContainer.categoryRepository
    val resolvedPreferences = setupPreferencesStore ?: appContainer.setupPreferencesStore
    val factory =
        remember(resolvedRepository, resolvedPreferences) {
            CategoryOnboardingViewModel.factory(
                categoryRepository = resolvedRepository,
                setupPreferencesStore = resolvedPreferences,
                processingTrigger = appContainer.processingScheduler
            )
        }
    val viewModel: CategoryOnboardingViewModel = viewModel(factory = factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val currentOnComplete by rememberUpdatedState(onComplete)
    LaunchedEffect(state.completed) {
        if (state.completed) {
            currentOnComplete()
        }
    }

    CategoryOnboardingScreen(
        state = state,
        onToggleCategory = viewModel::onToggleCategory,
        onConfirm = viewModel::onConfirm,
        modifier = modifier
    )
}

/**
 * Pantalla inicial de categorías para la usuaria principal (D6 y D12): lista simple con las
 * categorías sugeridas premarcadas, objetivos táctiles grandes (≥ 64 dp), texto grande y un único
 * botón principal "Listo" (≥ 64 dp).
 */
@Composable
fun CategoryOnboardingScreen(
    state: CategoryOnboardingUiState,
    onToggleCategory: (id: String, enabled: Boolean) -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier,
        bottomBar = {
            OnboardingBottomBar(
                enabled = !state.isLoading && !state.isSaving,
                isSaving = state.isSaving,
                saveError = state.saveError,
                onConfirm = onConfirm
            )
        }
    ) { padding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = stringResource(R.string.categories_loading),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(top = 24.dp, bottom = 16.dp)
            ) {
                item(key = "header") {
                    OnboardingHeader()
                }
                items(state.categories, key = { it.id }) { category ->
                    OnboardingCategoryRow(
                        category = category,
                        onToggle = { enabled -> onToggleCategory(category.id, enabled) }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp))
                }
            }
        }
    }
}

@Composable
private fun OnboardingHeader(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.categories_onboarding_title),
            style = MaterialTheme.typography.headlineMedium
        )
        Text(
            text = stringResource(R.string.categories_onboarding_subtitle),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun OnboardingCategoryRow(category: Category, onToggle: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val fixedStateDescription = stringResource(R.string.categories_fixed_state_description)
    val rowModifier =
        if (category.isFixed) {
            modifier.semantics(mergeDescendants = true) {
                stateDescription = fixedStateDescription
                disabled()
            }
        } else {
            modifier.toggleable(
                value = category.enabled,
                role = Role.Checkbox,
                onValueChange = onToggle
            )
        }

    Row(
        modifier =
            rowModifier
                .fillMaxWidth()
                .heightIn(min = OnboardingRowMinHeight)
                .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = category.name,
                style = MaterialTheme.typography.titleLarge
            )
            if (category.isFixed) {
                Text(
                    text = stringResource(R.string.categories_onboarding_fixed_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (category.isFixed) {
            Text(
                text = stringResource(R.string.categories_fixed_badge),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        } else {
            Checkbox(
                checked = category.enabled,
                onCheckedChange = null
            )
        }
    }
}

@Composable
private fun OnboardingBottomBar(
    enabled: Boolean,
    isSaving: Boolean,
    saveError: Boolean,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        tonalElevation = 2.dp
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (saveError) {
                Text(
                    text = stringResource(R.string.categories_onboarding_save_error),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Button(
                onClick = onConfirm,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = PrimaryActionMinHeight)
            ) {
                val label =
                    if (isSaving) {
                        R.string.categories_onboarding_saving
                    } else {
                        R.string.categories_onboarding_done
                    }
                Text(
                    text = stringResource(label),
                    style = MaterialTheme.typography.titleLarge
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun CategoryOnboardingScreenPreview() {
    GastosTheme {
        CategoryOnboardingScreen(
            state =
                CategoryOnboardingUiState(
                    categories = DefaultCategories.ALL,
                    isLoading = false
                ),
            onToggleCategory = { _, _ -> },
            onConfirm = {}
        )
    }
}
