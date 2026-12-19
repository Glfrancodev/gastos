package io.github.glfrancodev.gastos.capture

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Rect
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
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
 * - Avisa cada nueva posición con [onMoved] (el servicio la guarda en DataStore) y arranca donde se
 *   la dejó ([attach]).
 * - Se oculta por uno o más motivos ([HideReason]); se muestra cuando no queda ninguno.
 *
 * Todo se usa desde el hilo principal.
 *
 * @param service el servicio de accesibilidad: solo su contexto puede crear esta superposición.
 * @param onMoved se llama al soltarlo después de arrastrarlo, con la posición ya pegada al borde.
 */
class FloatingButtonController(
    private val service: AccessibilityService,
    private val onTap: () -> Unit,
    private val onMoved: (Point) -> Unit = {}
) {
    /** Motivos para ocultar el botón. */
    enum class HideReason {
        /** Gastos está en primer plano. */
        OWN_APP_IN_FOREGROUND,

        /** Pantalla apagada o bloqueada. */
        KEYGUARD,

        /** Hay un gesto en curso: captura (para que no salga en la imagen), grabación y guardado. */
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
        ).apply {
            // LEFT y no START: x se cuenta siempre desde la izquierda (como rawX), también en RTL.
            @SuppressLint("RtlHardcoded")
            gravity = Gravity.TOP or Gravity.LEFT
        }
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
        val area = usableArea()
        val start = initialPosition ?: Point(area.right, (area.height() * INITIAL_Y_FRACTION).roundToInt())
        params.x = start.x
        params.y = start.y
        placeInside(area)
        val button =
            ImageView(service).apply {
                setImageResource(R.drawable.floating_button)
                contentDescription = service.getString(R.string.floating_button_description)
                alpha = IDLE_ALPHA
                setOnClickListener { onTap() }
                setOnTouchListener(DragTouchListener())
            }
        applyVisibility(button)
        windowManager.addView(button, params)
        view = button
    }

    /** Saca el botón de la pantalla. */
    fun detach() {
        try {
            view?.let { windowManager.removeViewImmediate(it) }
        } catch (e: IllegalArgumentException) {
            // Ya no estaba en pantalla (por ejemplo, el sistema la sacó al desconectar el servicio).
            Log.w(TAG, "El botón ya no estaba agregado", e)
        }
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
        if (!visible) {
            button.alpha = IDLE_ALPHA
            // Si se oculta en pleno arrastre (por ejemplo, se apagó la pantalla), puede no llegar
            // nunca el ACTION_UP: se termina el arrastre acá para que el servicio no quede
            // esperando, y el botón queda pegado al borde.
            if (isDragging) {
                isDragging = false
                placeInside(usableArea())
            }
        }
    }

    private fun snapToEdge(button: View) {
        placeInside(usableArea())
        windowManager.updateViewLayout(button, params)
    }

    private fun finishDrag(button: View) {
        snapToEdge(button)
        onMoved(Point(params.x, params.y))
    }

    /** Pega la posición actual al borde más cercano del área usable. */
    private fun placeInside(area: Rect) {
        params.x = FloatingButtonGeometry.snapX(params.x, sizePx, area.left, area.right)
        params.y = FloatingButtonGeometry.clampY(params.y, sizePx, area.top, area.bottom)
    }

    /** La pantalla sin las barras del sistema ni el recorte de la cámara. */
    private fun usableArea(): Rect {
        val metrics = windowManager.currentWindowMetrics
        val insets =
            metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
        val bounds = metrics.bounds
        return Rect(
            bounds.left + insets.left,
            bounds.top + insets.top,
            bounds.right - insets.right,
            bounds.bottom - insets.bottom
        )
    }

    private inner class DragTouchListener : View.OnTouchListener {
        private var downRawX = 0f
        private var downRawY = 0f
        private var startX = 0
        private var startY = 0

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            // Oculto, se ignora lo que quede del gesto: ni arrastre ni toque.
            if (hideReasons.isNotEmpty()) return true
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
                    if (isDragging) finishDrag(v) else v.performClick()
                    isDragging = false
                }

                MotionEvent.ACTION_CANCEL -> {
                    v.alpha = IDLE_ALPHA
                    if (isDragging) finishDrag(v)
                    isDragging = false
                }
            }
            return true
        }
    }

    private companion object {
        const val TAG = "FloatingButton"
        const val IDLE_ALPHA = 0.6f
        const val PRESSED_ALPHA = 1f

        /** Altura inicial: un poco arriba de la mitad, lejos de la barra de navegación. */
        const val INITIAL_Y_FRACTION = 0.4f
    }
}
