package io.github.glfrancodev.gastos.capture

/** Cuentas del botón flotante (plan, sección 3), separadas para testearlas sin Android. */
object FloatingButtonGeometry {
    /** Toque o arrastre: si el dedo se movió menos que el *touch slop* del sistema, es un toque. */
    fun isWithinTouchSlop(dx: Float, dy: Float, touchSlopPx: Int): Boolean =
        dx * dx + dy * dy < touchSlopPx.toFloat() * touchSlopPx

    /** Posición horizontal (borde izquierdo del botón) pegada al borde lateral más cercano. */
    fun snapX(x: Int, buttonWidth: Int, screenWidth: Int): Int =
        if (x + buttonWidth / 2 < screenWidth / 2) 0 else (screenWidth - buttonWidth).coerceAtLeast(0)

    /** Posición vertical dentro de la pantalla. */
    fun clampY(y: Int, buttonHeight: Int, screenHeight: Int): Int =
        y.coerceIn(0, (screenHeight - buttonHeight).coerceAtLeast(0))
}
