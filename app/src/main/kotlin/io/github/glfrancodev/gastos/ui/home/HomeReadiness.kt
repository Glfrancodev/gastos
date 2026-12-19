package io.github.glfrancodev.gastos.ui.home

/**
 * Requirement that is currently missing for the floating button to work end to end.
 */
enum class MissingRequirement {
    ACCESSIBILITY_SERVICE,
    MICROPHONE_PERMISSION
}

/**
 * Single primary action shown on Home when something is missing.
 */
enum class HomePrimaryAction {
    OPEN_ACCESSIBILITY_SETTINGS,
    OPEN_APP_SETTINGS
}

/**
 * High-level status of the floating button shown on Home.
 */
sealed interface HomeReadiness {
    data object Ready : HomeReadiness

    data class NeedsAttention(val missing: List<MissingRequirement>, val primaryAction: HomePrimaryAction) :
        HomeReadiness
}

/**
 * Pure rule mapping live system checks to the Home readiness state.
 *
 * When both requirements are missing, accessibility takes priority because the floating button
 * cannot appear without it.
 */
fun evaluateHomeReadiness(accessibilityEnabled: Boolean, microphoneGranted: Boolean): HomeReadiness {
    val missing =
        buildList {
            if (!accessibilityEnabled) add(MissingRequirement.ACCESSIBILITY_SERVICE)
            if (!microphoneGranted) add(MissingRequirement.MICROPHONE_PERMISSION)
        }
    if (missing.isEmpty()) return HomeReadiness.Ready
    val primaryAction =
        if (!accessibilityEnabled) {
            HomePrimaryAction.OPEN_ACCESSIBILITY_SETTINGS
        } else {
            HomePrimaryAction.OPEN_APP_SETTINGS
        }
    return HomeReadiness.NeedsAttention(missing = missing, primaryAction = primaryAction)
}
