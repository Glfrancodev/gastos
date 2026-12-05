package io.github.glfrancodev.gastos.buildlogic

/**
 * App version from its name: `MAJOR.MINOR.PATCH` (stable, for example `1.2.3`), a beta
 * `MAJOR.MINOR.PATCH-beta.N` (for example `1.2.3-beta.1`), or the local/CI build `0.0.0-dev`.
 *
 * It lives in `buildSrc` (and not in `app/build.gradle.kts`) so it can be unit tested.
 */
object AppVersion {
    /** Version of local and CI builds (no tag). */
    const val DEV_VERSION_NAME = "0.0.0-dev"

    /** Highest beta number: 99 is the stage of the stable version. */
    const val MAX_BETA = 98

    private const val VERSION_PARTS = 3 // MAJOR.MINOR.PATCH
    private const val MAJOR_FACTOR = 10_000L
    private const val MINOR_FACTOR = 100L
    private const val STAGE_FACTOR = 100L
    private const val MAX_MINOR_OR_PATCH = MINOR_FACTOR - 1
    private const val STABLE_STAGE = 99L
    private const val DEV_STAGE = 0L
    private const val MAX_VERSION_CODE = 2_100_000_000L // Android's upper limit.
    private const val BETA_PREFIX = "beta."
    private const val DEV_SUFFIX = "dev"

    /**
     * `versionCode = (MAJOR·10000 + MINOR·100 + PATCH)·100 + STAGE`, where STAGE is `N` for
     * `-beta.N` (1–98), 99 for the stable version and 0 for `-dev`. So every beta grows, the
     * stable version sits above its betas, and the next version sits above everything before.
     * The minimum is 1.
     *
     * @throws IllegalArgumentException if the name is not one of the accepted forms (ASCII digits,
     * no leading zeros: `0.01.0` would collide with `0.1.0`), if MINOR or PATCH are over 99, if the
     * beta number is not 1–98, or if MAJOR is too big for Android's limit.
     */
    fun versionCode(versionName: String): Int {
        val core = versionName.substringBefore('-')
        val suffix = if ('-' in versionName) versionName.substringAfter('-') else null
        val parts = core.split('.')
        require(parts.size == VERSION_PARTS && parts.all(::isPlainNumber)) {
            "Invalid version '$versionName': expected MAJOR.MINOR.PATCH (for example 1.2.3)"
        }
        val (major, minor, patch) = parts.map { it.toLongOrNull() ?: Long.MAX_VALUE }
        require(minor <= MAX_MINOR_OR_PATCH && patch <= MAX_MINOR_OR_PATCH) {
            "Invalid version '$versionName': MINOR and PATCH cannot be over $MAX_MINOR_OR_PATCH"
        }
        require(major < MAX_VERSION_CODE / (MAJOR_FACTOR * STAGE_FACTOR)) {
            "Invalid version '$versionName': MAJOR is too big"
        }
        val stage = stageOf(versionName, suffix)
        val code = (major * MAJOR_FACTOR + minor * MINOR_FACTOR + patch) * STAGE_FACTOR + stage
        return code.toInt().coerceAtLeast(1)
    }

    private fun stageOf(versionName: String, suffix: String?): Long {
        if (suffix == null) return STABLE_STAGE
        if (suffix == DEV_SUFFIX) return DEV_STAGE
        val beta = suffix.removePrefix(BETA_PREFIX)
        require(suffix.startsWith(BETA_PREFIX) && isPlainNumber(beta)) {
            "Invalid version '$versionName': the only suffixes are -beta.N and -dev"
        }
        val number = beta.toLongOrNull() ?: Long.MAX_VALUE
        require(number in 1..MAX_BETA) {
            "Invalid version '$versionName': the beta number must be 1 to $MAX_BETA"
        }
        return number
    }

    private fun isPlainNumber(part: String): Boolean =
        part.isNotEmpty() && part.all { it in '0'..'9' } && (part == "0" || !part.startsWith('0'))
}
