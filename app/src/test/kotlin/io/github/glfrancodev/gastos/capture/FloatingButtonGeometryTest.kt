package io.github.glfrancodev.gastos.capture

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test

class FloatingButtonGeometryTest {
    @Test
    fun movementBelowTouchSlopIsATap() {
        assertThat(FloatingButtonGeometry.isWithinTouchSlop(3f, 4f, touchSlopPx = 6)).isTrue()
    }

    @Test
    fun movementAtOrAboveTouchSlopIsADrag() {
        assertThat(FloatingButtonGeometry.isWithinTouchSlop(3f, 4f, touchSlopPx = 5)).isFalse()
        assertThat(FloatingButtonGeometry.isWithinTouchSlop(0f, -20f, touchSlopPx = 8)).isFalse()
    }

    @Test
    fun snapsToNearestSideEdge() {
        fun snap(x: Int) = FloatingButtonGeometry.snapX(x, buttonWidth = 160, left = 0, right = 1080)
        assertThat(snap(100)).isEqualTo(0)
        assertThat(snap(700)).isEqualTo(920)
        assertThat(snap(5000)).isEqualTo(920)
        assertThat(snap(-300)).isEqualTo(0)
    }

    @Test
    fun snapsInsideSideInsets() {
        // En horizontal, el recorte de la cámara o la barra de navegación ocupan un costado.
        assertThat(FloatingButtonGeometry.snapX(10, buttonWidth = 160, left = 80, right = 2300)).isEqualTo(80)
        assertThat(FloatingButtonGeometry.snapX(2000, buttonWidth = 160, left = 80, right = 2300)).isEqualTo(2140)
    }

    @Test
    fun keepsButtonOffSystemBars() {
        // Barra de estado de 80 px arriba y de navegación de 130 px abajo, en 2400 px de alto.
        fun clamp(y: Int) = FloatingButtonGeometry.clampY(y, buttonHeight = 160, top = 80, bottom = 2270)
        assertThat(clamp(-50)).isEqualTo(80)
        assertThat(clamp(900)).isEqualTo(900)
        assertThat(clamp(2390)).isEqualTo(2110)
    }
}
