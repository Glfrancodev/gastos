package io.github.glfrancodev.gastos.ui.setup

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.glfrancodev.gastos.R

/** Resolved Spanish UI copy for a single [SetupStep]. */
internal data class SetupStepCopy(
    val title: String,
    val body: String,
    val actionLabel: String?,
    val helperNote: String? = null,
    val emphasizeAction: Boolean = false
)

@Composable
internal fun resolveSetupStepCopy(step: SetupStep): SetupStepCopy = when (step.id) {
    SetupStepId.ACCESSIBILITY -> resolveAccessibilityCopy(step.status)

    SetupStepId.RESTRICTED_SETTINGS -> resolveRestrictedSettingsCopy(step.detail)

    SetupStepId.MICROPHONE -> resolveMicrophoneCopy(step.detail)

    SetupStepId.UNUSED_APP_RESTRICTIONS -> resolveUnusedAppRestrictionsCopy(step.detail)

    SetupStepId.BANK_APPS -> resolveBankAppsCopy(step.detail)

    SetupStepId.SAMSUNG_BATTERY ->
        SetupStepCopy(
            title = stringResource(R.string.setup_step_samsung_battery_title),
            body = stringResource(R.string.setup_step_samsung_battery_body),
            actionLabel = stringResource(R.string.setup_step_samsung_battery_action)
        )

    SetupStepId.HIOS_POWER_SAVING ->
        SetupStepCopy(
            title = stringResource(R.string.setup_step_hios_power_saving_title),
            body = stringResource(R.string.setup_step_hios_power_saving_body),
            actionLabel = stringResource(R.string.setup_step_hios_power_saving_action)
        )

    SetupStepId.HIOS_AUTO_START ->
        SetupStepCopy(
            title = stringResource(R.string.setup_step_hios_auto_start_title),
            body = stringResource(R.string.setup_step_hios_auto_start_body),
            actionLabel = null
        )

    SetupStepId.HIOS_LOCK_RECENTS ->
        SetupStepCopy(
            title = stringResource(R.string.setup_step_hios_lock_recents_title),
            body = stringResource(R.string.setup_step_hios_lock_recents_body),
            actionLabel = null
        )

    SetupStepId.HIOS_POWER_BOOST ->
        SetupStepCopy(
            title = stringResource(R.string.setup_step_hios_power_boost_title),
            body = stringResource(R.string.setup_step_hios_power_boost_body),
            actionLabel = null
        )
}

@Composable
private fun resolveRestrictedSettingsCopy(detail: SetupStepDetail): SetupStepCopy {
    val alreadyEnabled = (detail as? SetupStepDetail.RestrictedSettings)?.accessibilityAlreadyEnabled == true
    return SetupStepCopy(
        title = stringResource(R.string.setup_step_restricted_title),
        body = stringResource(R.string.setup_step_restricted_body),
        actionLabel = stringResource(R.string.setup_step_restricted_action),
        helperNote =
            if (alreadyEnabled) {
                stringResource(R.string.setup_step_restricted_skipped_note)
            } else {
                null
            },
        emphasizeAction = false
    )
}

@Composable
private fun resolveAccessibilityCopy(status: SetupStepStatus): SetupStepCopy = SetupStepCopy(
    title = stringResource(R.string.setup_step_accessibility_title),
    body =
        if (status == SetupStepStatus.Done) {
            stringResource(R.string.setup_step_accessibility_done)
        } else {
            stringResource(R.string.setup_step_accessibility_pending)
        },
    actionLabel = stringResource(R.string.setup_step_accessibility_action)
)

@Composable
private fun resolveMicrophoneCopy(detail: SetupStepDetail): SetupStepCopy {
    val permissionState =
        (detail as? SetupStepDetail.Microphone)?.permissionState ?: MicrophonePermissionState.CAN_REQUEST
    return when (permissionState) {
        MicrophonePermissionState.GRANTED ->
            SetupStepCopy(
                title = stringResource(R.string.setup_step_microphone_title),
                body = stringResource(R.string.setup_step_microphone_done),
                actionLabel = null
            )

        MicrophonePermissionState.CAN_REQUEST ->
            SetupStepCopy(
                title = stringResource(R.string.setup_step_microphone_title),
                body = stringResource(R.string.setup_step_microphone_pending),
                actionLabel = stringResource(R.string.setup_step_microphone_action_request)
            )

        MicrophonePermissionState.PERMANENTLY_DENIED ->
            SetupStepCopy(
                title = stringResource(R.string.setup_step_microphone_title),
                body = stringResource(R.string.setup_step_microphone_permanently_denied),
                actionLabel = stringResource(R.string.setup_step_microphone_action_settings)
            )
    }
}

@Composable
private fun resolveUnusedAppRestrictionsCopy(detail: SetupStepDetail): SetupStepCopy {
    val restrictionsStatus =
        (detail as? SetupStepDetail.UnusedAppRestrictions)?.restrictionsStatus
            ?: UnusedAppRestrictionsStatus.UNKNOWN
    return when (restrictionsStatus) {
        UnusedAppRestrictionsStatus.EXEMPT ->
            SetupStepCopy(
                title = stringResource(R.string.setup_step_unused_restrictions_title),
                body = stringResource(R.string.setup_step_unused_restrictions_done),
                actionLabel = null
            )

        UnusedAppRestrictionsStatus.NOT_AVAILABLE ->
            SetupStepCopy(
                title = stringResource(R.string.setup_step_unused_restrictions_title),
                body = stringResource(R.string.setup_step_unused_restrictions_not_available),
                actionLabel = null
            )

        UnusedAppRestrictionsStatus.RESTRICTED ->
            SetupStepCopy(
                title = stringResource(R.string.setup_step_unused_restrictions_title),
                body = stringResource(R.string.setup_step_unused_restrictions_pending),
                actionLabel = stringResource(R.string.setup_step_unused_restrictions_action)
            )

        UnusedAppRestrictionsStatus.UNKNOWN ->
            SetupStepCopy(
                title = stringResource(R.string.setup_step_unused_restrictions_title),
                body = stringResource(R.string.setup_step_unused_restrictions_unknown),
                actionLabel = stringResource(R.string.setup_step_unused_restrictions_action)
            )
    }
}

@Composable
private fun resolveBankAppsCopy(detail: SetupStepDetail): SetupStepCopy {
    val count = (detail as? SetupStepDetail.BankApps)?.enabledInstalledCount
    val summary =
        when {
            count == null -> null
            count == 0 -> stringResource(R.string.setup_step_bank_apps_none_selected)
            else -> pluralStringResource(R.plurals.bank_apps_selected_count, count, count)
        }
    return SetupStepCopy(
        title = stringResource(R.string.setup_step_bank_apps_title),
        body = stringResource(R.string.setup_step_bank_apps_body),
        helperNote = summary,
        actionLabel = stringResource(R.string.setup_step_bank_apps_action)
    )
}
