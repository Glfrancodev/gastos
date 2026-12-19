package io.github.glfrancodev.gastos.ui.home

/**
 * Requirement that is currently missing for the floating button to work end to end.
 */
enum class MissingRequirement {
    ACCESSIBILITY_SERVICE,
    MICROPHONE_PERMISSION
}

/**
 * High-level status of the floating button shown on Home.
 */
sealed interface HomeReadiness {
    data object Ready : HomeReadiness

    data class NeedsAttention(val missing: List<MissingRequirement>) : HomeReadiness
}

/**
 * Pure rule mapping live system checks to the Home readiness state.
 *
 * When anything is missing, Home shows what is missing and directs the user to the installation
 * setup wizard so restricted settings, accessibility, microphone and auto-revoke are handled in
 * order.
 */
fun evaluateHomeReadiness(accessibilityEnabled: Boolean, microphoneGranted: Boolean): HomeReadiness {
    val missing =
        buildList {
            if (!accessibilityEnabled) add(MissingRequirement.ACCESSIBILITY_SERVICE)
            if (!microphoneGranted) add(MissingRequirement.MICROPHONE_PERMISSION)
        }
    return if (missing.isEmpty()) {
        HomeReadiness.Ready
    } else {
        HomeReadiness.NeedsAttention(missing = missing)
    }
}
