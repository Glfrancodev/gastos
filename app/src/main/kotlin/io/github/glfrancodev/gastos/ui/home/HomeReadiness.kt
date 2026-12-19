package io.github.glfrancodev.gastos.ui.home

/**
 * Requisito que todavía falta para que el botón flotante funcione de punta a punta.
 */
enum class MissingRequirement {
    ACCESSIBILITY_SERVICE,
    MICROPHONE_PERMISSION
}

/**
 * Acción principal única que muestra Inicio cuando falta algo o cuando el botón se apagó.
 */
enum class HomePrimaryAction {
    OPEN_ACCESSIBILITY_SETTINGS,
    OPEN_APP_SETTINGS
}

/**
 * Estado de alto nivel del botón flotante en la pantalla de Inicio.
 */
sealed interface HomeReadiness {
    data object Ready : HomeReadiness

    /**
     * El servicio de accesibilidad estuvo activo alguna vez pero ahora está apagado (por ejemplo,
     * porque HiOS o el ahorro de energía lo cerraron).
     */
    data class ServiceTurnedOff(val microphoneAlsoMissing: Boolean = false) : HomeReadiness

    /**
     * Todavía falta terminar la configuración inicial (nunca estuvo activo o falta micrófono).
     */
    data class NeedsAttention(val missing: List<MissingRequirement>, val primaryAction: HomePrimaryAction) :
        HomeReadiness
}

/**
 * Regla pura que traduce los chequeos en vivo y la marca de uso previo al estado de Inicio.
 *
 * - Si el servicio de accesibilidad estuvo activo alguna vez y ahora está apagado, prioriza el
 *   aviso de recuperación [HomeReadiness.ServiceTurnedOff].
 * - Si nunca se configuró y faltan los dos requisitos, prioriza accesibilidad porque sin ella el
 *   botón flotante no puede aparecer.
 */
fun evaluateHomeReadiness(
    accessibilityEnabled: Boolean,
    microphoneGranted: Boolean,
    accessibilityWasEverEnabled: Boolean = false
): HomeReadiness {
    if (accessibilityEnabled && microphoneGranted) return HomeReadiness.Ready
    if (!accessibilityEnabled && accessibilityWasEverEnabled) {
        return HomeReadiness.ServiceTurnedOff(microphoneAlsoMissing = !microphoneGranted)
    }
    val missing =
        buildList {
            if (!accessibilityEnabled) add(MissingRequirement.ACCESSIBILITY_SERVICE)
            if (!microphoneGranted) add(MissingRequirement.MICROPHONE_PERMISSION)
        }
    val primaryAction =
        if (!accessibilityEnabled) {
            HomePrimaryAction.OPEN_ACCESSIBILITY_SETTINGS
        } else {
            HomePrimaryAction.OPEN_APP_SETTINGS
        }
    return HomeReadiness.NeedsAttention(missing = missing, primaryAction = primaryAction)
}
