package io.github.glfrancodev.gastos.capture

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import org.junit.Test

class ForegroundAppDetectorTest {
    private fun app(pkg: String?, layer: Int, active: Boolean = false) =
        WindowCandidate(isApplication = true, layer = layer, isActive = active, packageName = pkg)

    private fun system(pkg: String, layer: Int, active: Boolean = false) =
        WindowCandidate(isApplication = false, layer = layer, isActive = active, packageName = pkg)

    @Test
    fun noWindows_returnsNull() {
        assertThat(ForegroundAppDetector.pick(emptyList())).isNull()
    }

    @Test
    fun onlySystemWindows_returnsNull() {
        val windows = listOf(system("com.android.systemui", 10, active = true), system("com.teclado", 20))
        assertThat(ForegroundAppDetector.pick(windows)).isNull()
    }

    @Test
    fun ignoresKeyboardAndSystemUiAboveTheApp() {
        val windows =
            listOf(
                system("com.teclado", layer = 30, active = true),
                system("com.android.systemui", layer = 20),
                app("com.banca", layer = 5)
            )
        assertThat(ForegroundAppDetector.pick(windows)).isEqualTo(2)
    }

    @Test
    fun withoutActiveApp_picksHighestLayer() {
        val windows = listOf(app("com.abajo", layer = 1), app("com.arriba", layer = 7), app("com.medio", layer = 3))
        assertThat(ForegroundAppDetector.pick(windows)).isEqualTo(1)
    }

    @Test
    fun activeAppWinsOverHigherLayer() {
        // Pantalla dividida o ventana flotante: gana la que se tocó por última vez.
        val windows = listOf(app("com.flotante", layer = 9), app("com.banca", layer = 2, active = true))
        assertThat(ForegroundAppDetector.pick(windows)).isEqualTo(1)
    }

    @Test
    fun ignoresAppWindowsWithoutPackage() {
        val windows = listOf(app(null, layer = 9, active = true), app("com.banca", layer = 2))
        assertThat(ForegroundAppDetector.pick(windows)).isEqualTo(1)
    }
}
