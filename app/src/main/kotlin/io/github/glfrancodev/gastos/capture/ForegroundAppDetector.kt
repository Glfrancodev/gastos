package io.github.glfrancodev.gastos.capture

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Lo que hace falta saber de una ventana para decidir cuál es la app en primer plano. Se separa de
 * [AccessibilityWindowInfo] para poder testear la regla sin Android.
 */
data class WindowCandidate(val isApplication: Boolean, val layer: Int, val isActive: Boolean, val packageName: String?)

/**
 * Regla para elegir la ventana de la app en primer plano (plan, sección 3). No alcanza con
 * `rootInActiveWindow`, que puede devolver el teclado, SystemUI o el propio botón.
 */
object ForegroundAppDetector {
    /**
     * Considera solo ventanas de aplicación con paquete conocido. Gana la activa (la que se tocó
     * por última vez: importa en pantalla dividida o con una ventana flotante) y, si ninguna lo
     * es, la de capa más alta.
     *
     * @return el índice de la elegida en [windows], o `null` si no hay ninguna ventana de app.
     */
    fun pick(windows: List<WindowCandidate>): Int? {
        val apps = windows.withIndex().filter { it.value.isApplication && it.value.packageName != null }
        val chosen = apps.firstOrNull { it.value.isActive } ?: apps.maxByOrNull { it.value.layer }
        return chosen?.index
    }
}

/** La app en primer plano y la raíz de su ventana (para leer el texto). */
class ForegroundApp(val packageName: String, val root: AccessibilityNodeInfo)

/**
 * Busca la app en primer plano entre las ventanas de `getWindows()`. Necesita
 * `flagRetrieveInteractiveWindows` y `canRetrieveWindowContent` en la configuración del servicio.
 */
fun AccessibilityService.findForegroundApp(): ForegroundApp? {
    val entries =
        windows.map { window ->
            val isApplication = window.type == AccessibilityWindowInfo.TYPE_APPLICATION
            // La raíz se pide solo para las ventanas de app: es una llamada al sistema por ventana.
            val root = if (isApplication) window.root else null
            val candidate =
                WindowCandidate(
                    isApplication = isApplication,
                    layer = window.layer,
                    isActive = window.isActive,
                    packageName = root?.packageName?.toString()
                )
            root to candidate
        }
    val index = ForegroundAppDetector.pick(entries.map { it.second }) ?: return null
    val (root, candidate) = entries[index]
    val packageName = candidate.packageName
    return if (root != null && packageName != null) ForegroundApp(packageName, root) else null
}
