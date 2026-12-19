package io.github.glfrancodev.gastos.ui.home

import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.Test

class HomeReadinessTest {
    @Test
    fun readyWhenServiceIsConnectedOrWithinGraceAndMicrophoneIsGranted() {
        assertThat(
            evaluateHomeReadiness(
                accessibilityEnabled = true,
                serviceConnected = true,
                microphoneGranted = true,
                accessibilityWasEverEnabled = true
            )
        ).isEqualTo(HomeReadiness.Ready)

        // Si el servicio acaba de conectarse antes de que se refleje en Settings, ya está listo.
        assertThat(
            evaluateHomeReadiness(
                accessibilityEnabled = false,
                serviceConnected = true,
                microphoneGranted = true,
                accessibilityWasEverEnabled = false
            )
        ).isEqualTo(HomeReadiness.Ready)

        // Mientras dura el período de gracia de reconexión, no dispara aviso falso.
        assertThat(
            evaluateHomeReadiness(
                accessibilityEnabled = true,
                serviceConnected = false,
                microphoneGranted = true,
                accessibilityWasEverEnabled = true,
                serviceConnectionGraceExpired = false
            )
        ).isEqualTo(HomeReadiness.Ready)
    }

    @Test
    fun neverConfiguredMissingOnlyAccessibilityPrioritizesAccessibilitySettings() {
        val readiness =
            evaluateHomeReadiness(
                accessibilityEnabled = false,
                serviceConnected = false,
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
    fun missingOnlyMicrophonePrioritizesAppSettingsWhenServiceIsConnected() {
        val readiness =
            evaluateHomeReadiness(
                accessibilityEnabled = true,
                serviceConnected = true,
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
                serviceConnected = false,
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
        assertThat(
            evaluateHomeReadiness(
                accessibilityEnabled = false,
                serviceConnected = false,
                microphoneGranted = true,
                accessibilityWasEverEnabled = true
            )
        ).isEqualTo(HomeReadiness.ServiceTurnedOff)

        assertThat(
            evaluateHomeReadiness(
                accessibilityEnabled = false,
                serviceConnected = false,
                microphoneGranted = false,
                accessibilityWasEverEnabled = true
            )
        ).isEqualTo(HomeReadiness.ServiceTurnedOff)
    }

    @Test
    fun serviceTurnedOffWhenEnabledInSettingsButNotConnectedAfterGracePeriod() {
        assertThat(
            evaluateHomeReadiness(
                accessibilityEnabled = true,
                serviceConnected = false,
                microphoneGranted = true,
                accessibilityWasEverEnabled = true,
                serviceConnectionGraceExpired = true
            )
        ).isEqualTo(HomeReadiness.ServiceTurnedOff)

        // Incluso sin marca previa (ej. actualización desde versión anterior), si no conecta tras
        // la gracia muestra el aviso.
        assertThat(
            evaluateHomeReadiness(
                accessibilityEnabled = true,
                serviceConnected = false,
                microphoneGranted = false,
                accessibilityWasEverEnabled = false,
                serviceConnectionGraceExpired = true
            )
        ).isEqualTo(HomeReadiness.ServiceTurnedOff)
    }
}
