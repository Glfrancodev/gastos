package io.github.glfrancodev.gastos.ui.home

import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.Test

class HomeReadinessTest {
    @Test
    fun readyWhenAccessibilityAndMicrophoneAreAvailable() {
        assertThat(
            evaluateHomeReadiness(
                accessibilityEnabled = true,
                microphoneGranted = true,
                accessibilityWasEverEnabled = false
            )
        ).isEqualTo(HomeReadiness.Ready)

        assertThat(
            evaluateHomeReadiness(
                accessibilityEnabled = true,
                microphoneGranted = true,
                accessibilityWasEverEnabled = true
            )
        ).isEqualTo(HomeReadiness.Ready)
    }

    @Test
    fun neverConfiguredMissingOnlyAccessibilityPrioritizesAccessibilitySettings() {
        val readiness =
            evaluateHomeReadiness(
                accessibilityEnabled = false,
                microphoneGranted = true,
                accessibilityWasEverEnabled = false
            )
        assertThat(readiness)
            .isEqualTo(
                HomeReadiness.NeedsAttention(
                    missing = listOf(MissingRequirement.ACCESSIBILITY_SERVICE),
                    primaryAction = HomePrimaryAction.OPEN_ACCESSIBILITY_SETTINGS
                )
            )
    }

    @Test
    fun missingOnlyMicrophonePrioritizesAppSettingsEvenIfAccessibilityWasEverEnabled() {
        val readiness =
            evaluateHomeReadiness(
                accessibilityEnabled = true,
                microphoneGranted = false,
                accessibilityWasEverEnabled = true
            )
        assertThat(readiness)
            .isEqualTo(
                HomeReadiness.NeedsAttention(
                    missing = listOf(MissingRequirement.MICROPHONE_PERMISSION),
                    primaryAction = HomePrimaryAction.OPEN_APP_SETTINGS
                )
            )
    }

    @Test
    fun neverConfiguredMissingBothListsBothAndPrioritizesAccessibility() {
        val readiness =
            evaluateHomeReadiness(
                accessibilityEnabled = false,
                microphoneGranted = false,
                accessibilityWasEverEnabled = false
            )
        assertThat(readiness)
            .isEqualTo(
                HomeReadiness.NeedsAttention(
                    missing =
                        listOf(
                            MissingRequirement.ACCESSIBILITY_SERVICE,
                            MissingRequirement.MICROPHONE_PERMISSION
                        ),
                    primaryAction = HomePrimaryAction.OPEN_ACCESSIBILITY_SETTINGS
                )
            )
    }

    @Test
    fun serviceTurnedOffWhenPreviouslyEnabledAndNowDisabled() {
        val readiness =
            evaluateHomeReadiness(
                accessibilityEnabled = false,
                microphoneGranted = true,
                accessibilityWasEverEnabled = true
            )
        assertThat(readiness).isEqualTo(HomeReadiness.ServiceTurnedOff(microphoneAlsoMissing = false))
    }

    @Test
    fun serviceTurnedOffNotesMissingMicrophoneWhenBothAreOffAfterSetup() {
        val readiness =
            evaluateHomeReadiness(
                accessibilityEnabled = false,
                microphoneGranted = false,
                accessibilityWasEverEnabled = true
            )
        assertThat(readiness).isEqualTo(HomeReadiness.ServiceTurnedOff(microphoneAlsoMissing = true))
    }
}
