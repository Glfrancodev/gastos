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
    fun missingOnlyAccessibilityListsAccessibility() {
        val readiness = evaluateHomeReadiness(accessibilityEnabled = false, microphoneGranted = true)
        assertThat(readiness)
            .isEqualTo(
                HomeReadiness.NeedsAttention(
                    missing = listOf(MissingRequirement.ACCESSIBILITY_SERVICE)
                )
            )
    }

    @Test
    fun missingOnlyMicrophoneListsMicrophone() {
        val readiness = evaluateHomeReadiness(accessibilityEnabled = true, microphoneGranted = false)
        assertThat(readiness)
            .isEqualTo(
                HomeReadiness.NeedsAttention(
                    missing = listOf(MissingRequirement.MICROPHONE_PERMISSION)
                )
            )
    }

    @Test
    fun missingBothListsBothRequirements() {
        val readiness = evaluateHomeReadiness(accessibilityEnabled = false, microphoneGranted = false)
        assertThat(readiness)
            .isEqualTo(
                HomeReadiness.NeedsAttention(
                    missing =
                        listOf(
                            MissingRequirement.ACCESSIBILITY_SERVICE,
                            MissingRequirement.MICROPHONE_PERMISSION
                        )
                )
            )
    }
}
