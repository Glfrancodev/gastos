package io.github.glfrancodev.gastos.capture

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.graphics.Point
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageView
import io.github.glfrancodev.gastos.R
import kotlin.math.roundToInt

/**
 * Botón flotante translúcido (plan, sección 3) dibujado como superposición de accesibilidad
 * (`TYPE_ACCESSIBILITY_OVERLAY`, ADR 0002).
 *
 * - Círculo de 56 dp visibles con un área táctil de 64 dp.
 * - 60 % de opacidad en reposo y 100 % mientras se toca.
 * - Arrastrable: si el dedo se mueve menos que el *touch slop*, es un toque; si no, un arrastre.
 *   Al soltarlo se pega al borde lateral más cercano.
 * - Recuerda su posición mientras el servicio está vivo (F2 la guarda en DataStore).
 * - Se oculta por uno o más motivos ([HideReason]); se muestra cuando no queda ninguno.
 *
 * Todo se usa desde el hilo principal.
 *
 * @param service el servicio de accesibilidad: solo su contexto puede crear esta superposición.
 */
class FloatingButtonController(private val service: AccessibilityService, private val onTap: () -> Unit) {
    /** Motivos para ocultar el botón. */
    enum class HideReason {
        /** Gastos está en primer plano. */
        OWN_APP_IN_FOREGROUND,

        /** Pantalla apagada o bloqueada. */
        KEYGUARD,

        /** Se está sacando la captura (para que el botón no salga en la imagen); en F2, grabando. */
        CAPTURING
    }

    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val touchSlop = ViewConfiguration.get(service).scaledTouchSlop
    private val sizePx = service.resources.getDimensionPixelSize(R.dimen.floating_button_touch_size)
    private val hideReasons = mutableSetOf<HideReason>()
    private val params =
        WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
    private var view: ImageView? = null

    /** `true` mientras se arrastra: el servicio no recalcula la visibilidad en ese momento. */
    var isDragging: Boolean = false
        private set

    /** Posición actual (borde superior izquierdo, en píxeles), o `null` si no está agregado. */
    val position: Point?
        get() = view?.let { Point(params.x, params.y) }

    /** Agrega el botón a la pantalla. Si [initialPosition] es `null`, arranca en el borde derecho. */
    // Lint pide sobrescribir performClick en la vista; no hace falta: el listener de toques llama a
    // performClick() cuando el gesto es un toque, y el OnClickListener cubre a TalkBack.
    @SuppressLint("ClickableViewAccessibility")
    fun attach(initialPosition: Point? = null) {
        if (view != null) return
        val screen = windowManager.currentWindowMetrics.bounds
        val start = initialPosition ?: Point(screen.width(), (screen.height() * INITIAL_Y_FRACTION).roundToInt())
        params.x = FloatingButtonGeometry.snapX(start.x, sizePx, screen.width())
        params.y = FloatingButtonGeometry.clampY(start.y, sizePx, screen.height())
        val button =
            ImageView(service).apply {
                setImageResource(R.drawable.floating_button)
                contentDescription = service.getString(R.string.floating_button_description)
                alpha = IDLE_ALPHA
                setOnClickListener { onTap() }
                setOnTouchListener(DragTouchListener())
            }
        view = button
        applyVisibility(button)
        windowManager.addView(button, params)
    }

    /** Saca el botón de la pantalla. */
    fun detach() {
        view?.let { windowManager.removeViewImmediate(it) }
        view = null
        isDragging = false
    }

    /** Oculta o vuelve a mostrar el botón por [reason]. No hace nada si no cambia. */
    fun setHidden(reason: HideReason, hidden: Boolean) {
        val changed = if (hidden) hideReasons.add(reason) else hideReasons.remove(reason)
        val button = view
        if (changed && button != null) {
            applyVisibility(button)
            windowManager.updateViewLayout(button, params)
        }
    }

    /** Reubica el botón tras un cambio de pantalla (por ejemplo, al girar el celular). */
    fun onScreenChanged() {
        val button = view ?: return
        snapToEdge(button)
    }

    private fun applyVisibility(button: View) {
        val visible = hideReasons.isEmpty()
        button.visibility = if (visible) View.VISIBLE else View.GONE
        // Oculto, deja pasar los toques a la app de abajo (la ventana sigue ocupando su lugar).
        params.flags =
            if (visible) {
                params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            } else {
                params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            }
        if (!visible) button.alpha = IDLE_ALPHA
    }

    private fun snapToEdge(button: View) {
        val screen = windowManager.currentWindowMetrics.bounds
        params.x = FloatingButtonGeometry.snapX(params.x, sizePx, screen.width())
        params.y = FloatingButtonGeometry.clampY(params.y, sizePx, screen.height())
        windowManager.updateViewLayout(button, params)
    }

    private inner class DragTouchListener : View.OnTouchListener {
        private var downRawX = 0f
        private var downRawY = 0f
        private var startX = 0
        private var startY = 0

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    isDragging = false
                    v.alpha = PRESSED_ALPHA
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!isDragging && !FloatingButtonGeometry.isWithinTouchSlop(dx, dy, touchSlop)) {
                        isDragging = true
                    }
                    if (isDragging) {
                        params.x = startX + dx.roundToInt()
                        params.y = startY + dy.roundToInt()
                        windowManager.updateViewLayout(v, params)
                    }
                }

                MotionEvent.ACTION_UP -> {
                    v.alpha = IDLE_ALPHA
                    if (isDragging) snapToEdge(v) else v.performClick()
                    isDragging = false
                }

                MotionEvent.ACTION_CANCEL -> {
                    v.alpha = IDLE_ALPHA
                    if (isDragging) snapToEdge(v)
                    isDragging = false
                }
            }
            return true
        }
    }

    private companion object {
        const val IDLE_ALPHA = 0.6f
        const val PRESSED_ALPHA = 1f

        /** Altura inicial: un poco arriba de la mitad, lejos de la barra de navegación. */
        const val INITIAL_Y_FRACTION = 0.4f
    }
}
