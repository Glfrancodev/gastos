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
    /** Todavía se está leyendo el estado guardado en DataStore; Inicio no muestra avisos. */
    data object Loading : HomeReadiness

    data object Ready : HomeReadiness

    /**
     * El servicio de accesibilidad estuvo activo alguna vez y ahora está apagado, o figura
     * habilitado en Ajustes pero no se conectó tras el período de gracia (caso típico de HiOS).
     */
    data object ServiceTurnedOff : HomeReadiness

    /**
     * Todavía falta terminar la configuración inicial (nunca estuvo activo o falta micrófono).
     */
    data class NeedsAttention(val missing: List<MissingRequirement>, val primaryAction: HomePrimaryAction) :
        HomeReadiness
}

/**
 * Regla pura que traduce los chequeos en vivo, la conexión real del servicio y la marca de uso
 * previo al estado de Inicio.
 *
 * - Si el servicio figura habilitado en Ajustes pero sigue desconectado después del período de
 *   gracia, o si estuvo activo alguna vez y ahora está apagado, devuelve
 *   [HomeReadiness.ServiceTurnedOff].
 * - Si nunca se configuró y faltan los dos requisitos, prioriza accesibilidad porque sin ella el
 *   botón flotante no puede aparecer.
 */
fun evaluateHomeReadiness(
    accessibilityEnabled: Boolean,
    serviceConnected: Boolean,
    microphoneGranted: Boolean,
    accessibilityWasEverEnabled: Boolean = false,
    serviceConnectionGraceExpired: Boolean = false
): HomeReadiness {
    val effectivelyEnabled = accessibilityEnabled || serviceConnected
    val hungAfterGrace = accessibilityEnabled && !serviceConnected && serviceConnectionGraceExpired
    return when {
        hungAfterGrace || (!effectivelyEnabled && accessibilityWasEverEnabled) ->
            HomeReadiness.ServiceTurnedOff

        effectivelyEnabled && microphoneGranted -> HomeReadiness.Ready

        else -> {
            val missing =
                buildList {
                    if (!effectivelyEnabled) add(MissingRequirement.ACCESSIBILITY_SERVICE)
                    if (!microphoneGranted) add(MissingRequirement.MICROPHONE_PERMISSION)
                }
            val primaryAction =
                if (!effectivelyEnabled) {
                    HomePrimaryAction.OPEN_ACCESSIBILITY_SETTINGS
                } else {
                    HomePrimaryAction.OPEN_APP_SETTINGS
                }
            HomeReadiness.NeedsAttention(missing = missing, primaryAction = primaryAction)
        }
    }
}
