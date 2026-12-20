package io.github.glfrancodev.gastos.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.glfrancodev.gastos.capture.CaptureReadinessChecker
import io.github.glfrancodev.gastos.data.CategoryRepository
import io.github.glfrancodev.gastos.settings.SetupPreferencesStore
import io.github.glfrancodev.gastos.ui.captures.CapturesRoute
import io.github.glfrancodev.gastos.ui.categories.CategoriesSettingsRoute
import io.github.glfrancodev.gastos.ui.categories.CategoryOnboardingRoute
import io.github.glfrancodev.gastos.ui.diagnostics.DiagnosticsRoute
import io.github.glfrancodev.gastos.ui.expenses.ExpensesRoute
import io.github.glfrancodev.gastos.ui.export.ExportRoute
import io.github.glfrancodev.gastos.ui.home.HomeRoute
import io.github.glfrancodev.gastos.ui.settings.AiSettingsRoute
import io.github.glfrancodev.gastos.ui.settings.BankAppsRoute
import io.github.glfrancodev.gastos.ui.settings.SettingsScreen
import io.github.glfrancodev.gastos.ui.setup.SetupWizardRoute

/**
 * Top-level destinations of the app. A small saveable back stack keeps navigation simple and
 * dependency-free (YAGNI, plan principle 5) while allowing Bank Apps to return cleanly to either
 * Settings or the Setup Wizard.
 */
private enum class GastosDestination {
    HOME,
    EXPENSES,
    CATEGORY_ONBOARDING,
    SETTINGS,
    SETUP_WIZARD,
    BANK_APPS,
    CATEGORIES,
    CAPTURES,
    AI_SETTINGS,
    EXPORT,
    DIAGNOSTICS
}

private val BackStackSaver =
    listSaver<List<GastosDestination>, String>(
        save = { stack -> stack.map { it.name } },
        restore = { names ->
            names
                .mapNotNull { name -> GastosDestination.entries.firstOrNull { it.name == name } }
                .ifEmpty { listOf(GastosDestination.HOME) }
        }
    )

/**
 * Root navigation graph for Inicio, Mis gastos, elección inicial de categorías y Ajustes (Asistente
 * de instalación, Bancas, Categorías, Capturas, Inteligencia artificial, Exportar capturas,
 * Diagnóstico avanzado).
 */
@Composable
fun GastosNavigation(modifier: Modifier = Modifier) {
    GastosNavigationHost(modifier = modifier)
}

@Composable
internal fun GastosNavigationHost(
    modifier: Modifier = Modifier,
    readinessChecker: CaptureReadinessChecker? = null,
    setupPreferencesStore: SetupPreferencesStore? = null,
    categoryRepository: CategoryRepository? = null
) {
    var backStack by rememberSaveable(stateSaver = BackStackSaver) {
        mutableStateOf(listOf(GastosDestination.HOME))
    }
    var onboardingCompletedInSession by rememberSaveable { mutableStateOf(false) }

    fun navigateTo(destination: GastosDestination) {
        if (backStack.lastOrNull() != destination) {
            backStack = backStack + destination
        }
    }

    fun replaceRoot(destination: GastosDestination) {
        backStack = listOf(destination)
    }

    fun navigateBack() {
        if (backStack.size > 1) {
            backStack = backStack.dropLast(1)
        }
    }

    if (backStack.size > 1) {
        BackHandler(onBack = ::navigateBack)
    }

    val destination = backStack.lastOrNull() ?: GastosDestination.HOME
    when (destination) {
        GastosDestination.HOME ->
            HomeRoute(
                onOpenSettings = { navigateTo(GastosDestination.SETTINGS) },
                onOpenExpenses = { navigateTo(GastosDestination.EXPENSES) },
                onNeedsCategoriesOnboarding = {
                    if (!onboardingCompletedInSession) {
                        replaceRoot(GastosDestination.CATEGORY_ONBOARDING)
                    }
                },
                readinessChecker = readinessChecker,
                setupPreferencesStore = setupPreferencesStore,
                modifier = modifier
            )

        GastosDestination.EXPENSES -> ExpensesRoute(onBack = ::navigateBack, modifier = modifier)

        GastosDestination.CATEGORY_ONBOARDING ->
            CategoryOnboardingRoute(
                onComplete = {
                    onboardingCompletedInSession = true
                    replaceRoot(GastosDestination.HOME)
                },
                categoryRepository = categoryRepository,
                setupPreferencesStore = setupPreferencesStore,
                modifier = modifier
            )

        GastosDestination.SETTINGS ->
            SettingsScreen(
                onOpenSetupWizard = { navigateTo(GastosDestination.SETUP_WIZARD) },
                onOpenBankApps = { navigateTo(GastosDestination.BANK_APPS) },
                onOpenCategories = { navigateTo(GastosDestination.CATEGORIES) },
                onOpenCaptures = { navigateTo(GastosDestination.CAPTURES) },
                onOpenAiSettings = { navigateTo(GastosDestination.AI_SETTINGS) },
                onOpenExport = { navigateTo(GastosDestination.EXPORT) },
                onOpenDiagnostics = { navigateTo(GastosDestination.DIAGNOSTICS) },
                onBack = ::navigateBack,
                modifier = modifier
            )

        else ->
            SubScreen(
                destination = destination,
                onBack = ::navigateBack,
                onOpenBankApps = { navigateTo(GastosDestination.BANK_APPS) },
                categoryRepository = categoryRepository,
                modifier = modifier
            )
    }
}

/** Pantallas hijas de Ajustes que solo necesitan volver (la del asistente además abre Bancas). */
@Composable
private fun SubScreen(
    destination: GastosDestination,
    onBack: () -> Unit,
    onOpenBankApps: () -> Unit,
    categoryRepository: CategoryRepository?,
    modifier: Modifier = Modifier
) {
    when (destination) {
        GastosDestination.SETUP_WIZARD ->
            SetupWizardRoute(onOpenBankApps = onOpenBankApps, onBack = onBack, modifier = modifier)

        GastosDestination.BANK_APPS -> BankAppsRoute(onBack = onBack, modifier = modifier)

        GastosDestination.CATEGORIES ->
            CategoriesSettingsRoute(
                onBack = onBack,
                categoryRepository = categoryRepository,
                modifier = modifier
            )

        GastosDestination.CAPTURES -> CapturesRoute(onBack = onBack, modifier = modifier)

        GastosDestination.AI_SETTINGS -> AiSettingsRoute(onBack = onBack, modifier = modifier)

        GastosDestination.EXPORT -> ExportRoute(onBack = onBack, modifier = modifier)

        GastosDestination.DIAGNOSTICS -> DiagnosticsRoute(onBack = onBack, modifier = modifier)

        GastosDestination.HOME,
        GastosDestination.EXPENSES,
        GastosDestination.CATEGORY_ONBOARDING,
        GastosDestination.SETTINGS -> Unit
    }
}
