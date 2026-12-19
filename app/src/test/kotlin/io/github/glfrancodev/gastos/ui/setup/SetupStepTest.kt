package io.github.glfrancodev.gastos.ui.setup

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import org.junit.Test

class SetupStepTest {
    @Test
    fun microphonePermissionStateDistinguishesFirstRequestFromPermanentDenial() {
        // Before the first request, Android returns shouldShowRationale == false.
        assertThat(
            evaluateMicrophonePermissionState(
                granted = false,
                hasRequestedBefore = false,
                shouldShowRationale = false
            )
        ).isEqualTo(MicrophonePermissionState.CAN_REQUEST)

        // First denial: rationale becomes true, so the runtime dialog can still be requested.
        assertThat(
            evaluateMicrophonePermissionState(
                granted = false,
                hasRequestedBefore = true,
                shouldShowRationale = true
            )
        ).isEqualTo(MicrophonePermissionState.CAN_REQUEST)

        // Permanent denial: requested before AND rationale is false.
        assertThat(
            evaluateMicrophonePermissionState(
                granted = false,
                hasRequestedBefore = true,
                shouldShowRationale = false
            )
        ).isEqualTo(MicrophonePermissionState.PERMANENTLY_DENIED)

        // Granted always wins regardless of previous flags.
        assertThat(
            evaluateMicrophonePermissionState(
                granted = true,
                hasRequestedBefore = true,
                shouldShowRationale = false
            )
        ).isEqualTo(MicrophonePermissionState.GRANTED)
        assertThat(
            evaluateMicrophonePermissionState(
                granted = true,
                hasRequestedBefore = false,
                shouldShowRationale = false
            )
        ).isEqualTo(MicrophonePermissionState.GRANTED)
    }

    @Test
    fun buildSetupStepsReturnsOrderedStepsForFreshInstall() {
        val steps =
            buildSetupSteps(
                accessibilityEnabled = false,
                microphoneState = MicrophonePermissionState.CAN_REQUEST,
                unusedAppRestrictionsStatus = UnusedAppRestrictionsStatus.RESTRICTED,
                enabledBankAppsCount = 0
            )

        assertThat(steps.map { it.id })
            .containsExactly(
                SetupStepId.RESTRICTED_SETTINGS,
                SetupStepId.ACCESSIBILITY,
                SetupStepId.MICROPHONE,
                SetupStepId.UNUSED_APP_RESTRICTIONS,
                SetupStepId.BANK_APPS,
                SetupStepId.SAMSUNG_BATTERY
            )

        val byId = steps.associateBy { it.id }

        // Step 1: Restricted settings is always an instruction (never ✓/✗).
        assertThat(byId.getValue(SetupStepId.RESTRICTED_SETTINGS).status).isEqualTo(SetupStepStatus.Instruction)
        assertThat(byId.getValue(SetupStepId.RESTRICTED_SETTINGS).action).isEqualTo(SetupStepAction.OpenAppDetails)
        assertThat(byId.getValue(SetupStepId.RESTRICTED_SETTINGS).detail)
            .isEqualTo(SetupStepDetail.RestrictedSettings(accessibilityAlreadyEnabled = false))

        // Step 2: Accessibility pending with settings action.
        assertThat(byId.getValue(SetupStepId.ACCESSIBILITY).status).isEqualTo(SetupStepStatus.Pending)
        assertThat(byId.getValue(SetupStepId.ACCESSIBILITY).action)
            .isEqualTo(SetupStepAction.OpenAccessibilitySettings)

        // Step 3: Microphone pending with runtime RequestPermission action.
        assertThat(byId.getValue(SetupStepId.MICROPHONE).status).isEqualTo(SetupStepStatus.Pending)
        assertThat(byId.getValue(SetupStepId.MICROPHONE).action)
            .isEqualTo(SetupStepAction.RequestMicrophonePermission)

        // Step 4: Auto-revoke pending with unused app restrictions action.
        assertThat(byId.getValue(SetupStepId.UNUSED_APP_RESTRICTIONS).status).isEqualTo(SetupStepStatus.Pending)
        assertThat(byId.getValue(SetupStepId.UNUSED_APP_RESTRICTIONS).action)
            .isEqualTo(SetupStepAction.OpenUnusedAppRestrictions)

        // Step 5: Bank apps pending when 0 installed banks are enabled.
        assertThat(byId.getValue(SetupStepId.BANK_APPS).status).isEqualTo(SetupStepStatus.Pending)
        assertThat(byId.getValue(SetupStepId.BANK_APPS).action).isEqualTo(SetupStepAction.OpenBankApps)

        // Step 6: Samsung battery is always an instruction with a safe settings shortcut.
        assertThat(byId.getValue(SetupStepId.SAMSUNG_BATTERY).status).isEqualTo(SetupStepStatus.Instruction)
        assertThat(byId.getValue(SetupStepId.SAMSUNG_BATTERY).action).isEqualTo(SetupStepAction.OpenBatterySettings)
    }

    @Test
    fun buildSetupStepsReflectsCompletedAndEdgeStates() {
        val steps =
            buildSetupSteps(
                accessibilityEnabled = true,
                microphoneState = MicrophonePermissionState.PERMANENTLY_DENIED,
                unusedAppRestrictionsStatus = UnusedAppRestrictionsStatus.UNAVAILABLE,
                enabledBankAppsCount = 3
            )
        val byId = steps.associateBy { it.id }

        // Restricted settings remains Instruction without ✓/✗, noting accessibility is already active.
        assertThat(byId.getValue(SetupStepId.RESTRICTED_SETTINGS).status).isEqualTo(SetupStepStatus.Instruction)
        assertThat(byId.getValue(SetupStepId.RESTRICTED_SETTINGS).detail)
            .isEqualTo(SetupStepDetail.RestrictedSettings(accessibilityAlreadyEnabled = true))

        // Accessibility Done hides its action button.
        assertThat(byId.getValue(SetupStepId.ACCESSIBILITY).status).isEqualTo(SetupStepStatus.Done)
        assertThat(byId.getValue(SetupStepId.ACCESSIBILITY).action).isNull()

        // Permanently denied microphone routes to App Details Settings instead of RequestPermission.
        assertThat(byId.getValue(SetupStepId.MICROPHONE).status).isEqualTo(SetupStepStatus.Pending)
        assertThat(byId.getValue(SetupStepId.MICROPHONE).action).isEqualTo(SetupStepAction.OpenAppDetails)

        // Unavailable unused app restrictions falls back to Instruction (no ✓/✗) with action still available.
        assertThat(byId.getValue(SetupStepId.UNUSED_APP_RESTRICTIONS).status).isEqualTo(SetupStepStatus.Instruction)
        assertThat(byId.getValue(SetupStepId.UNUSED_APP_RESTRICTIONS).action)
            .isEqualTo(SetupStepAction.OpenUnusedAppRestrictions)

        // Banks Done keeps the action button so the user can adjust the selection anytime.
        assertThat(byId.getValue(SetupStepId.BANK_APPS).status).isEqualTo(SetupStepStatus.Done)
        assertThat(byId.getValue(SetupStepId.BANK_APPS).action).isEqualTo(SetupStepAction.OpenBankApps)
        assertThat(byId.getValue(SetupStepId.BANK_APPS).detail)
            .isEqualTo(SetupStepDetail.BankApps(enabledInstalledCount = 3))
    }

    @Test
    fun buildSetupStepsMarksMicrophoneAndUnusedRestrictionsDoneWithoutButtons() {
        val steps =
            buildSetupSteps(
                accessibilityEnabled = true,
                microphoneState = MicrophonePermissionState.GRANTED,
                unusedAppRestrictionsStatus = UnusedAppRestrictionsStatus.EXEMPT,
                enabledBankAppsCount = null
            )
        val byId = steps.associateBy { it.id }

        assertThat(byId.getValue(SetupStepId.MICROPHONE).status).isEqualTo(SetupStepStatus.Done)
        assertThat(byId.getValue(SetupStepId.MICROPHONE).action).isNull()

        assertThat(byId.getValue(SetupStepId.UNUSED_APP_RESTRICTIONS).status).isEqualTo(SetupStepStatus.Done)
        assertThat(byId.getValue(SetupStepId.UNUSED_APP_RESTRICTIONS).action).isNull()

        assertThat(byId.getValue(SetupStepId.BANK_APPS).status).isEqualTo(SetupStepStatus.Instruction)
        assertThat(byId.getValue(SetupStepId.BANK_APPS).action).isEqualTo(SetupStepAction.OpenBankApps)
    }
}
