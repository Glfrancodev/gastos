package io.github.glfrancodev.gastos.ui.categories

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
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
import io.github.glfrancodev.gastos.ui.theme.GastosTheme

private val BackButtonMinHeight = 48.dp
private val CategoryRowMinHeight = 64.dp

/** Pantalla Ajustes → Categorías conectada a [CategoriesSettingsViewModel]. */
@Composable
fun CategoriesSettingsRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    categoryRepository: CategoryRepository? = null
) {
    val context = LocalContext.current.applicationContext
    val resolvedRepository = categoryRepository ?: remember(context) { context.appContainer.categoryRepository }
    val factory =
        remember(resolvedRepository) {
            CategoriesSettingsViewModel.factory(categoryRepository = resolvedRepository)
        }
    val viewModel: CategoriesSettingsViewModel = viewModel(factory = factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    CategoriesSettingsScreen(
        state = state,
        onToggleCategory = viewModel::onToggleCategory,
        onBack = onBack,
        modifier = modifier
    )
}

/**
 * Pantalla sin estado de Ajustes → Categorías: permite habilitar y deshabilitar categorías sin
 * borrarlas (plan, sección 3; D6 y D12). "Otros" queda siempre activa.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesSettingsScreen(
    state: CategoriesSettingsUiState,
    onToggleCategory: (id: String, enabled: Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.categories_settings_title)) },
                navigationIcon = {
                    TextButton(
                        onClick = onBack,
                        modifier = Modifier.heightIn(min = BackButtonMinHeight)
                    ) {
                        Text(stringResource(R.string.settings_back))
                    }
                }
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
                    Text(stringResource(R.string.categories_loading))
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                CategoriesSettingsHeader(enabledCount = state.enabledCount)
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(state.categories, key = { it.id }) { category ->
                        CategorySettingsRow(
                            category = category,
                            onToggle = { enabled -> onToggleCategory(category.id, enabled) }
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoriesSettingsHeader(enabledCount: Int, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.categories_settings_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = pluralStringResource(R.plurals.categories_enabled_count, enabledCount, enabledCount),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun CategorySettingsRow(category: Category, onToggle: (Boolean) -> Unit, modifier: Modifier = Modifier) {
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
                role = Role.Switch,
                onValueChange = onToggle
            )
        }

    Row(
        modifier =
            rowModifier
                .fillMaxWidth()
                .heightIn(min = CategoryRowMinHeight)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = category.name, style = MaterialTheme.typography.titleMedium)
            if (category.isFixed) {
                Text(
                    text = stringResource(R.string.categories_settings_fixed_note),
                    style = MaterialTheme.typography.bodySmall,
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
            Switch(
                checked = category.enabled,
                onCheckedChange = null
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun CategoriesSettingsScreenPreview() {
    GastosTheme {
        val sampleCategories =
            DefaultCategories.ALL.map { category ->
                if (category.id == "ropa") category.copy(enabled = false) else category
            }
        CategoriesSettingsScreen(
            state =
                CategoriesSettingsUiState(
                    categories = sampleCategories,
                    enabledCount = sampleCategories.count { it.enabled },
                    isLoading = false
                ),
            onToggleCategory = { _, _ -> },
            onBack = {}
        )
    }
}
