package io.github.glfrancodev.gastos.capture

/**
 * Cuentas del botón flotante (plan, sección 3), separadas para testearlas sin Android.
 *
 * Las posiciones son del borde superior izquierdo del botón, en píxeles de pantalla. El área
 * usable es la pantalla sin las barras del sistema ni el recorte de la cámara.
 */
object FloatingButtonGeometry {
    /** Toque o arrastre: si el dedo se movió menos que el *touch slop* del sistema, es un toque. */
    fun isWithinTouchSlop(dx: Float, dy: Float, touchSlopPx: Int): Boolean =
        dx * dx + dy * dy < touchSlopPx.toFloat() * touchSlopPx

    /** Posición horizontal pegada al borde lateral más cercano del área usable `[left, right)`. */
    fun snapX(x: Int, buttonWidth: Int, left: Int, right: Int): Int {
        val maxX = (right - buttonWidth).coerceAtLeast(left)
        return if (x + buttonWidth / 2 < (left + right) / 2) left else maxX
    }

    /** Posición vertical dentro del área usable `[top, bottom)`. */
    fun clampY(y: Int, buttonHeight: Int, top: Int, bottom: Int): Int =
        y.coerceIn(top, (bottom - buttonHeight).coerceAtLeast(top))
}
