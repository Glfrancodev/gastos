package io.github.glfrancodev.gastos.ui.home

import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.Test

class HomeReadinessTest {
    @Test
    fun readyWhenAccessibilityAndMicrophoneAreAvailable() {
        val readiness = evaluateHomeReadiness(accessibilityEnabled = true, microphoneGranted = true)
        assertThat(readiness).isEqualTo(HomeReadiness.Ready)
    }

    @Test
    fun missingOnlyAccessibilityPrioritizesAccessibilitySettings() {
        val readiness = evaluateHomeReadiness(accessibilityEnabled = false, microphoneGranted = true)
        assertThat(readiness)
            .isEqualTo(
                HomeReadiness.NeedsAttention(
                    missing = listOf(MissingRequirement.ACCESSIBILITY_SERVICE),
                    primaryAction = HomePrimaryAction.OPEN_ACCESSIBILITY_SETTINGS
                )
            )
    }

    @Test
    fun missingOnlyMicrophonePrioritizesAppSettings() {
        val readiness = evaluateHomeReadiness(accessibilityEnabled = true, microphoneGranted = false)
        assertThat(readiness)
            .isEqualTo(
                HomeReadiness.NeedsAttention(
                    missing = listOf(MissingRequirement.MICROPHONE_PERMISSION),
                    primaryAction = HomePrimaryAction.OPEN_APP_SETTINGS
                )
            )
    }

    @Test
    fun missingBothListsBothAndPrioritizesAccessibility() {
        val readiness = evaluateHomeReadiness(accessibilityEnabled = false, microphoneGranted = false)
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
}
