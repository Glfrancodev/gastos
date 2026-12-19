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
                previouslyDenied = false,
                shouldShowRationale = false
            )
        ).isEqualTo(MicrophonePermissionState.CAN_REQUEST)

        // First denial: rationale becomes true, so the runtime dialog can still be requested.
        assertThat(
            evaluateMicrophonePermissionState(
                granted = false,
                previouslyDenied = true,
                shouldShowRationale = true
            )
        ).isEqualTo(MicrophonePermissionState.CAN_REQUEST)

        // Permanent denial: previously denied AND rationale is false.
        assertThat(
            evaluateMicrophonePermissionState(
                granted = false,
                previouslyDenied = true,
                shouldShowRationale = false
            )
        ).isEqualTo(MicrophonePermissionState.PERMANENTLY_DENIED)

        // Granted always wins regardless of previous flags.
        assertThat(
            evaluateMicrophonePermissionState(
                granted = true,
                previouslyDenied = true,
                shouldShowRationale = false
            )
        ).isEqualTo(MicrophonePermissionState.GRANTED)
        assertThat(
            evaluateMicrophonePermissionState(
                granted = true,
                previouslyDenied = false,
                shouldShowRationale = false
            )
        ).isEqualTo(MicrophonePermissionState.GRANTED)
    }

    @Test
    fun buildSetupStepsReturnsOrderedStepsIncludingSamsungBatteryOnSamsung() {
        val steps =
            buildSetupSteps(
                accessibilityEnabled = false,
                microphoneState = MicrophonePermissionState.CAN_REQUEST,
                unusedAppRestrictionsStatus = UnusedAppRestrictionsStatus.RESTRICTED,
                enabledBankAppsCount = 0,
                deviceManufacturer = "Samsung"
            )

        assertThat(steps.map { it.id })
            .containsExactly(
                SetupStepId.ACCESSIBILITY,
                SetupStepId.RESTRICTED_SETTINGS,
                SetupStepId.MICROPHONE,
                SetupStepId.UNUSED_APP_RESTRICTIONS,
                SetupStepId.BANK_APPS,
                SetupStepId.SAMSUNG_BATTERY
            )

        val byId = steps.associateBy { it.id }

        // Step 1: Accessibility comes first so Android 13+ reveals restricted settings on attempt.
        assertThat(byId.getValue(SetupStepId.ACCESSIBILITY).status).isEqualTo(SetupStepStatus.Pending)
        assertThat(byId.getValue(SetupStepId.ACCESSIBILITY).action)
            .isEqualTo(SetupStepAction.OpenAccessibilitySettings)

        // Step 2: Restricted settings is always an instruction (never ✓/✗).
        assertThat(byId.getValue(SetupStepId.RESTRICTED_SETTINGS).status).isEqualTo(SetupStepStatus.Instruction)
        assertThat(byId.getValue(SetupStepId.RESTRICTED_SETTINGS).action).isEqualTo(SetupStepAction.OpenAppDetails)
        assertThat(byId.getValue(SetupStepId.RESTRICTED_SETTINGS).detail)
            .isEqualTo(SetupStepDetail.RestrictedSettings(accessibilityAlreadyEnabled = false))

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

        // Step 6: Samsung battery shown only on Samsung devices.
        assertThat(byId.getValue(SetupStepId.SAMSUNG_BATTERY).status).isEqualTo(SetupStepStatus.Instruction)
        assertThat(byId.getValue(SetupStepId.SAMSUNG_BATTERY).action).isEqualTo(SetupStepAction.OpenBatterySettings)
    }

    @Test
    fun buildSetupStepsIncludesHiosStepsOnTecnoInfinixAndItel() {
        val transsionManufacturers =
            listOf(
                "TECNO",
                "tecno",
                "Tecno",
                "TECNO MOBILE LIMITED",
                "Infinix",
                "INFINIX MOBILITY LIMITED",
                "itel",
                "ITEL",
                "itel mobile limited",
                "Transsion",
                "TRANSSION HOLDINGS"
            )

        transsionManufacturers.forEach { manufacturer ->
            val steps =
                buildSetupSteps(
                    accessibilityEnabled = false,
                    microphoneState = MicrophonePermissionState.CAN_REQUEST,
                    unusedAppRestrictionsStatus = UnusedAppRestrictionsStatus.RESTRICTED,
                    enabledBankAppsCount = 1,
                    deviceManufacturer = manufacturer
                )

            assertThat(steps.map { it.id })
                .containsExactly(
                    SetupStepId.ACCESSIBILITY,
                    SetupStepId.RESTRICTED_SETTINGS,
                    SetupStepId.MICROPHONE,
                    SetupStepId.UNUSED_APP_RESTRICTIONS,
                    SetupStepId.BANK_APPS,
                    SetupStepId.HIOS_POWER_SAVING,
                    SetupStepId.HIOS_AUTO_START,
                    SetupStepId.HIOS_LOCK_RECENTS,
                    SetupStepId.HIOS_POWER_BOOST
                )

            val byId = steps.associateBy { it.id }
            assertThat(byId.getValue(SetupStepId.HIOS_POWER_SAVING).status).isEqualTo(SetupStepStatus.Instruction)
            assertThat(byId.getValue(SetupStepId.HIOS_POWER_SAVING).action)
                .isEqualTo(SetupStepAction.OpenBatterySettings)

            assertThat(byId.getValue(SetupStepId.HIOS_AUTO_START).status).isEqualTo(SetupStepStatus.Instruction)
            assertThat(byId.getValue(SetupStepId.HIOS_AUTO_START).action).isNull()

            assertThat(byId.getValue(SetupStepId.HIOS_LOCK_RECENTS).status).isEqualTo(SetupStepStatus.Instruction)
            assertThat(byId.getValue(SetupStepId.HIOS_LOCK_RECENTS).action).isNull()

            assertThat(byId.getValue(SetupStepId.HIOS_POWER_BOOST).status).isEqualTo(SetupStepStatus.Instruction)
            assertThat(byId.getValue(SetupStepId.HIOS_POWER_BOOST).action).isNull()
        }
    }

    @Test
    fun buildSetupStepsOmitsVendorStepsOnOtherManufacturers() {
        val otherManufacturers = listOf("Google", "Xiaomi", "motorola", "", "Multitel", "Satecno")

        otherManufacturers.forEach { manufacturer ->
            val steps =
                buildSetupSteps(
                    accessibilityEnabled = false,
                    microphoneState = MicrophonePermissionState.CAN_REQUEST,
                    unusedAppRestrictionsStatus = UnusedAppRestrictionsStatus.RESTRICTED,
                    enabledBankAppsCount = 1,
                    deviceManufacturer = manufacturer
                )

            assertThat(steps.map { it.id })
                .containsExactly(
                    SetupStepId.ACCESSIBILITY,
                    SetupStepId.RESTRICTED_SETTINGS,
                    SetupStepId.MICROPHONE,
                    SetupStepId.UNUSED_APP_RESTRICTIONS,
                    SetupStepId.BANK_APPS
                )
        }
    }

    @Test
    fun buildSetupStepsReflectsCompletedAndEdgeStates() {
        val steps =
            buildSetupSteps(
                accessibilityEnabled = true,
                microphoneState = MicrophonePermissionState.PERMANENTLY_DENIED,
                unusedAppRestrictionsStatus = UnusedAppRestrictionsStatus.UNKNOWN,
                enabledBankAppsCount = 3,
                deviceManufacturer = "samsung"
            )
        val byId = steps.associateBy { it.id }

        // Accessibility Done hides its action button.
        assertThat(byId.getValue(SetupStepId.ACCESSIBILITY).status).isEqualTo(SetupStepStatus.Done)
        assertThat(byId.getValue(SetupStepId.ACCESSIBILITY).action).isNull()

        // Restricted settings remains Instruction without ✓/✗, noting accessibility is already active.
        assertThat(byId.getValue(SetupStepId.RESTRICTED_SETTINGS).status).isEqualTo(SetupStepStatus.Instruction)
        assertThat(byId.getValue(SetupStepId.RESTRICTED_SETTINGS).detail)
            .isEqualTo(SetupStepDetail.RestrictedSettings(accessibilityAlreadyEnabled = true))

        // Permanently denied microphone routes to App Details Settings instead of RequestPermission.
        assertThat(byId.getValue(SetupStepId.MICROPHONE).status).isEqualTo(SetupStepStatus.Pending)
        assertThat(byId.getValue(SetupStepId.MICROPHONE).action).isEqualTo(SetupStepAction.OpenAppDetails)

        // Unknown unused app restrictions (ERROR) falls back to Instruction with action still available.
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
    fun buildSetupStepsMarksFeatureNotAvailableAndExemptAsDoneWithoutButton() {
        val notAvailableSteps =
            buildSetupSteps(
                accessibilityEnabled = true,
                microphoneState = MicrophonePermissionState.GRANTED,
                unusedAppRestrictionsStatus = UnusedAppRestrictionsStatus.NOT_AVAILABLE,
                enabledBankAppsCount = null,
                deviceManufacturer = "Google"
            )
        val notAvailable = notAvailableSteps.first { it.id == SetupStepId.UNUSED_APP_RESTRICTIONS }
        assertThat(notAvailable.status).isEqualTo(SetupStepStatus.Done)
        assertThat(notAvailable.action).isNull()

        val exemptSteps =
            buildSetupSteps(
                accessibilityEnabled = true,
                microphoneState = MicrophonePermissionState.GRANTED,
                unusedAppRestrictionsStatus = UnusedAppRestrictionsStatus.EXEMPT,
                enabledBankAppsCount = null,
                deviceManufacturer = "Google"
            )
        val exempt = exemptSteps.first { it.id == SetupStepId.UNUSED_APP_RESTRICTIONS }
        assertThat(exempt.status).isEqualTo(SetupStepStatus.Done)
        assertThat(exempt.action).isNull()
    }
}
