package io.github.glfrancodev.gastos.buildlogic

/**
 * App version from its name (`MAJOR.MINOR.PATCH`, for example `1.2.3`).
 *
 * It lives in `buildSrc` (and not in `app/build.gradle.kts`) so it can be unit tested.
 */
object AppVersion {
    /** Version of local and CI builds (no tag). */
    const val DEV_VERSION_NAME = "0.0.0-dev"

    private const val VERSION_PARTS = 3 // MAJOR.MINOR.PATCH
    private const val MAJOR_FACTOR = 10_000
    private const val MINOR_FACTOR = 100
    private const val MAX_MINOR_OR_PATCH = MINOR_FACTOR - 1
    private const val MAX_VERSION_CODE = 2_100_000_000L // Android's upper limit.

    /**
     * `versionCode = MAJOR·10000 + MINOR·100 + PATCH`, always growing between releases.
     * Whatever comes after a dash (`-dev`, `-beta.1`) is ignored. The minimum is 1.
     *
     * @throws IllegalArgumentException if the name is not `X.Y.Z` (ASCII digits, no leading
     * zeros: `0.01.0` would collide with `0.1.0`), or if MINOR or PATCH are over 99 (two
     * different versions would end up with the same code).
     */
    fun versionCode(versionName: String): Int {
        val parts = versionName.substringBefore('-').split('.')
        require(parts.size == VERSION_PARTS && parts.all(::isPlainNumber)) {
            "Invalid version '$versionName': expected MAJOR.MINOR.PATCH (for example 1.2.3)"
        }
        val (major, minor, patch) = parts.map { it.toLongOrNull() ?: Long.MAX_VALUE }
        require(minor <= MAX_MINOR_OR_PATCH && patch <= MAX_MINOR_OR_PATCH) {
            "Invalid version '$versionName': MINOR and PATCH cannot be over $MAX_MINOR_OR_PATCH"
        }
        require(major <= MAX_VERSION_CODE / MAJOR_FACTOR - 1) {
            "Invalid version '$versionName': MAJOR is too big"
        }
        return (major * MAJOR_FACTOR + minor * MINOR_FACTOR + patch).toInt().coerceAtLeast(1)
    }

    private fun isPlainNumber(part: String): Boolean =
        part.isNotEmpty() && part.all { it in '0'..'9' } && (part == "0" || !part.startsWith('0'))
}
