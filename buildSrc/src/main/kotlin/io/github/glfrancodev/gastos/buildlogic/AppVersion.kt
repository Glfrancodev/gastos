package io.github.glfrancodev.gastos.buildlogic

/**
 * Versión de la app a partir del nombre (`MAJOR.MINOR.PATCH`, por ejemplo `1.2.3`).
 *
 * Vive en `buildSrc` (y no en `app/build.gradle.kts`) para poder probarla con tests.
 */
object AppVersion {
    /** Versión de los builds locales y del CI (sin tag). */
    const val DEV_VERSION_NAME = "0.0.0-dev"

    private const val VERSION_PARTS = 3 // MAJOR.MINOR.PATCH
    private const val MAJOR_FACTOR = 10_000
    private const val MINOR_FACTOR = 100
    private const val MAX_MINOR_OR_PATCH = MINOR_FACTOR - 1
    private const val MAX_VERSION_CODE = 2_100_000_000L // Tope de Google Play y de Android.

    /**
     * `versionCode = MAJOR·10000 + MINOR·100 + PATCH`, siempre creciente entre releases.
     * Lo que va después de un guion (`-dev`, `-beta.1`) no cuenta. El mínimo es 1.
     *
     * @throws IllegalArgumentException si el nombre no tiene la forma `X.Y.Z`, o si MINOR o
     * PATCH pasan de 99 (dos versiones distintas terminarían con el mismo código).
     */
    fun versionCode(versionName: String): Int {
        val parts = versionName.substringBefore('-').split('.')
        require(parts.size == VERSION_PARTS && parts.all { it.isNotEmpty() && it.all(Char::isDigit) }) {
            "Versión inválida '$versionName': se espera MAJOR.MINOR.PATCH (por ejemplo 1.2.3)"
        }
        val (major, minor, patch) = parts.map { it.toLongOrNull() ?: Long.MAX_VALUE }
        require(minor <= MAX_MINOR_OR_PATCH && patch <= MAX_MINOR_OR_PATCH) {
            "Versión inválida '$versionName': MINOR y PATCH no pueden pasar de $MAX_MINOR_OR_PATCH"
        }
        require(major <= MAX_VERSION_CODE / MAJOR_FACTOR - 1) {
            "Versión inválida '$versionName': MAJOR demasiado grande"
        }
        return (major * MAJOR_FACTOR + minor * MINOR_FACTOR + patch).toInt().coerceAtLeast(1)
    }
}
