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
        assertThat(FloatingButtonGeometry.snapX(x = 100, buttonWidth = 160, screenWidth = 1080)).isEqualTo(0)
        assertThat(FloatingButtonGeometry.snapX(x = 700, buttonWidth = 160, screenWidth = 1080)).isEqualTo(920)
        assertThat(FloatingButtonGeometry.snapX(x = 5000, buttonWidth = 160, screenWidth = 1080)).isEqualTo(920)
        assertThat(FloatingButtonGeometry.snapX(x = -300, buttonWidth = 160, screenWidth = 1080)).isEqualTo(0)
    }

    @Test
    fun keepsButtonInsideScreenVertically() {
        assertThat(FloatingButtonGeometry.clampY(y = -50, buttonHeight = 160, screenHeight = 2400)).isEqualTo(0)
        assertThat(FloatingButtonGeometry.clampY(y = 900, buttonHeight = 160, screenHeight = 2400)).isEqualTo(900)
        assertThat(FloatingButtonGeometry.clampY(y = 2390, buttonHeight = 160, screenHeight = 2400)).isEqualTo(2240)
    }
}
