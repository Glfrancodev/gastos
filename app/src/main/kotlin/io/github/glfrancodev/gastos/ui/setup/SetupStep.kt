package io.github.glfrancodev.gastos.ui.setup

/**
 * Runtime permission state for `RECORD_AUDIO` in the setup wizard.
 */
enum class MicrophonePermissionState {
    /** Permission is currently granted (✓). */
    GRANTED,

    /** Permission is missing and can still be requested with the system dialog. */
    CAN_REQUEST,

    /**
     * Permission was previously denied and `shouldShowRequestPermissionRationale` is `false`, so
     * Android will no longer show the runtime dialog and the user must enable it in App Info.
     */
    PERMANENTLY_DENIED
}

/**
 * Pure rule distinguishing first-time prompt from permanent denial for `RECORD_AUDIO`.
 *
 * Before the first request, Android also returns `shouldShowRationale == false`, so
 * [hasRequestedBefore] is required to avoid sending the user to App Info prematurely.
 */
fun evaluateMicrophonePermissionState(
    granted: Boolean,
    hasRequestedBefore: Boolean,
    shouldShowRationale: Boolean
): MicrophonePermissionState = when {
    granted -> MicrophonePermissionState.GRANTED
    hasRequestedBefore && !shouldShowRationale -> MicrophonePermissionState.PERMANENTLY_DENIED
    else -> MicrophonePermissionState.CAN_REQUEST
}

/**
 * Ordered steps of the installation wizard.
 *
 * F3 (`feat/f3-ajustes-hios`) can extend this enum and append steps in [buildSetupSteps] without
 * restructuring the screen.
 */
enum class SetupStepId {
    RESTRICTED_SETTINGS,
    ACCESSIBILITY,
    MICROPHONE,
    UNUSED_APP_RESTRICTIONS,
    BANK_APPS,
    SAMSUNG_BATTERY
}

/**
 * Visual status badge for a setup step.
 */
sealed interface SetupStepStatus {
    /** Requirement is verified and satisfied (✓). */
    data object Done : SetupStepStatus

    /** Requirement is verified and still missing (✗). */
    data object Pending : SetupStepStatus

    /** Informational step without a live check (no ✓/✗). */
    data object Instruction : SetupStepStatus
}

/**
 * Action invoked by a step's button.
 */
sealed interface SetupStepAction {
    data object OpenAppDetails : SetupStepAction

    data object OpenAccessibilitySettings : SetupStepAction

    data object RequestMicrophonePermission : SetupStepAction

    data object OpenUnusedAppRestrictions : SetupStepAction

    data object OpenBankApps : SetupStepAction

    data object OpenBatterySettings : SetupStepAction
}

/**
 * Step-specific dynamic metadata used to format descriptions and button labels.
 */
sealed interface SetupStepDetail {
    data object None : SetupStepDetail

    data class RestrictedSettings(val accessibilityAlreadyEnabled: Boolean) : SetupStepDetail

    data class Microphone(val permissionState: MicrophonePermissionState) : SetupStepDetail

    data class UnusedAppRestrictions(val restrictionsStatus: UnusedAppRestrictionsStatus) : SetupStepDetail

    data class BankApps(val enabledInstalledCount: Int?) : SetupStepDetail
}

/**
 * Immutable UI model for a single step card in the setup wizard.
 */
data class SetupStep(
    val id: SetupStepId,
    val status: SetupStepStatus,
    val action: SetupStepAction?,
    val detail: SetupStepDetail = SetupStepDetail.None
)

/**
 * Pure builder assembling the ordered list of setup steps from live system and app state.
 */
fun buildSetupSteps(
    accessibilityEnabled: Boolean,
    microphoneState: MicrophonePermissionState,
    unusedAppRestrictionsStatus: UnusedAppRestrictionsStatus,
    enabledBankAppsCount: Int?
): List<SetupStep> = listOf(
    SetupStep(
        id = SetupStepId.RESTRICTED_SETTINGS,
        status = SetupStepStatus.Instruction,
        action = SetupStepAction.OpenAppDetails,
        detail = SetupStepDetail.RestrictedSettings(accessibilityAlreadyEnabled = accessibilityEnabled)
    ),
    SetupStep(
        id = SetupStepId.ACCESSIBILITY,
        status = if (accessibilityEnabled) SetupStepStatus.Done else SetupStepStatus.Pending,
        action = if (accessibilityEnabled) null else SetupStepAction.OpenAccessibilitySettings
    ),
    buildMicrophoneStep(microphoneState),
    buildUnusedAppRestrictionsStep(unusedAppRestrictionsStatus),
    buildBankAppsStep(enabledBankAppsCount),
    SetupStep(
        id = SetupStepId.SAMSUNG_BATTERY,
        status = SetupStepStatus.Instruction,
        action = SetupStepAction.OpenBatterySettings
    )
)

private fun buildMicrophoneStep(microphoneState: MicrophonePermissionState): SetupStep = SetupStep(
    id = SetupStepId.MICROPHONE,
    status =
        if (microphoneState == MicrophonePermissionState.GRANTED) {
            SetupStepStatus.Done
        } else {
            SetupStepStatus.Pending
        },
    action =
        when (microphoneState) {
            MicrophonePermissionState.GRANTED -> null
            MicrophonePermissionState.CAN_REQUEST -> SetupStepAction.RequestMicrophonePermission
            MicrophonePermissionState.PERMANENTLY_DENIED -> SetupStepAction.OpenAppDetails
        },
    detail = SetupStepDetail.Microphone(permissionState = microphoneState)
)

private fun buildUnusedAppRestrictionsStep(status: UnusedAppRestrictionsStatus): SetupStep = SetupStep(
    id = SetupStepId.UNUSED_APP_RESTRICTIONS,
    status =
        when (status) {
            UnusedAppRestrictionsStatus.EXEMPT -> SetupStepStatus.Done
            UnusedAppRestrictionsStatus.RESTRICTED -> SetupStepStatus.Pending
            UnusedAppRestrictionsStatus.UNAVAILABLE -> SetupStepStatus.Instruction
        },
    action =
        if (status == UnusedAppRestrictionsStatus.EXEMPT) {
            null
        } else {
            SetupStepAction.OpenUnusedAppRestrictions
        },
    detail = SetupStepDetail.UnusedAppRestrictions(restrictionsStatus = status)
)

private fun buildBankAppsStep(enabledBankAppsCount: Int?): SetupStep = SetupStep(
    id = SetupStepId.BANK_APPS,
    status =
        when {
            enabledBankAppsCount == null -> SetupStepStatus.Instruction
            enabledBankAppsCount > 0 -> SetupStepStatus.Done
            else -> SetupStepStatus.Pending
        },
    action = SetupStepAction.OpenBankApps,
    detail = SetupStepDetail.BankApps(enabledInstalledCount = enabledBankAppsCount)
)
