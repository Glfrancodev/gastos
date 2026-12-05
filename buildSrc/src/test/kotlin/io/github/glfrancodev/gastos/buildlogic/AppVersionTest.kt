package io.github.glfrancodev.gastos.buildlogic

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.hasMessage
import assertk.assertions.isEqualTo
import assertk.assertions.isGreaterThan
import assertk.assertions.isInstanceOf
import org.junit.Test

class AppVersionTest {
    @Test
    fun `computes versionCode as major times 10000 plus minor times 100 plus patch`() {
        assertThat(AppVersion.versionCode("0.1.0")).isEqualTo(100)
        assertThat(AppVersion.versionCode("1.0.0")).isEqualTo(10_000)
        assertThat(AppVersion.versionCode("1.2.3")).isEqualTo(10_203)
        assertThat(AppVersion.versionCode("12.34.56")).isEqualTo(123_456)
        assertThat(AppVersion.versionCode("1.99.99")).isEqualTo(19_999)
    }

    @Test
    fun `versionCode is never below 1`() {
        assertThat(AppVersion.versionCode("0.0.0")).isEqualTo(1)
        assertThat(AppVersion.versionCode(AppVersion.DEV_VERSION_NAME)).isEqualTo(1)
    }

    @Test
    fun `ignores what comes after the dash`() {
        assertThat(AppVersion.versionCode("1.2.3-beta.1")).isEqualTo(10_203)
        assertThat(AppVersion.versionCode("1.2.3-dev")).isEqualTo(10_203)
    }

    @Test
    fun `grows with every release`() {
        val versions = listOf("0.1.0", "0.2.0", "0.5.0", "0.5.1", "1.0.0", "1.0.1", "1.1.0", "2.0.0")
        val codes = versions.map(AppVersion::versionCode)

        codes.zipWithNext().forEach { (previous, next) -> assertThat(next).isGreaterThan(previous) }
    }

    @Test
    fun `rejects names that are not major dot minor dot patch`() {
        listOf("", "1", "1.2", "1.2.3.4", "a.b.c", "1.2.x", "v1.2.3", "1..3", "-1.2.3", "1.-2.3", "1.2.3 ").forEach {
            assertFailure { AppVersion.versionCode(it) }.isInstanceOf<IllegalArgumentException>()
        }
    }

    @Test
    fun `rejects leading zeros and non ASCII digits because codes would collide`() {
        listOf("0.01.0", "01.2.3", "1.2.03", "00.0.0", "1.٢.3").forEach {
            assertFailure { AppVersion.versionCode(it) }.isInstanceOf<IllegalArgumentException>()
        }
    }

    @Test
    fun `rejects minor or patch over 99 because codes would collide`() {
        assertFailure { AppVersion.versionCode("1.100.0") }
            .hasMessage("Invalid version '1.100.0': MINOR and PATCH cannot be over 99")
        assertFailure { AppVersion.versionCode("1.0.100") }.isInstanceOf<IllegalArgumentException>()
    }

    @Test
    fun `rejects numbers that overflow`() {
        assertFailure { AppVersion.versionCode("210000.0.0") }.isInstanceOf<IllegalArgumentException>()
        assertFailure { AppVersion.versionCode("99999999999999999999.0.0") }.isInstanceOf<IllegalArgumentException>()
    }
}
