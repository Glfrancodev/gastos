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
    fun `stable versionCode is major minor patch times 100 plus 99`() {
        assertThat(AppVersion.versionCode("0.1.0")).isEqualTo(10_099)
        assertThat(AppVersion.versionCode("0.2.0")).isEqualTo(20_099)
        assertThat(AppVersion.versionCode("1.0.0")).isEqualTo(1_000_099)
        assertThat(AppVersion.versionCode("1.2.3")).isEqualTo(1_020_399)
        assertThat(AppVersion.versionCode("12.34.56")).isEqualTo(12_345_699)
        assertThat(AppVersion.versionCode("1.99.99")).isEqualTo(1_999_999)
    }

    @Test
    fun `beta versionCode ends in the beta number`() {
        assertThat(AppVersion.versionCode("0.2.0-beta.1")).isEqualTo(20_001)
        assertThat(AppVersion.versionCode("0.2.0-beta.2")).isEqualTo(20_002)
        assertThat(AppVersion.versionCode("1.2.3-beta.98")).isEqualTo(1_020_398)
    }

    @Test
    fun `dev builds have the lowest code`() {
        assertThat(AppVersion.versionCode(AppVersion.DEV_VERSION_NAME)).isEqualTo(1)
        assertThat(AppVersion.versionCode("0.0.0")).isEqualTo(99)
    }

    @Test
    fun `grows with every beta and release`() {
        val versions =
            listOf(
                "0.1.0",
                "0.2.0-beta.1",
                "0.2.0-beta.2",
                "0.2.0-beta.10",
                "0.2.0",
                "0.2.1-beta.1",
                "0.2.1",
                "0.3.0",
                "1.0.0-beta.1",
                "1.0.0",
                "1.0.1",
                "2.0.0"
            )
        val codes = versions.map(AppVersion::versionCode)

        codes.zipWithNext().forEach { (previous, next) -> assertThat(next).isGreaterThan(previous) }
    }

    @Test
    fun `v0_1_0 published with the old formula still updates`() {
        // v0.1.0 salió con MAJOR·10000 + MINOR·100 + PATCH = 100: todo lo nuevo tiene que quedar arriba.
        assertThat(AppVersion.versionCode("0.1.1-beta.1")).isGreaterThan(100)
    }

    @Test
    fun `rejects names that are not major dot minor dot patch`() {
        listOf("", "1", "1.2", "1.2.3.4", "a.b.c", "1.2.x", "v1.2.3", "1..3", "-1.2.3", "1.-2.3", "1.2.3 ").forEach {
            assertFailure { AppVersion.versionCode(it) }.isInstanceOf<IllegalArgumentException>()
        }
    }

    @Test
    fun `rejects suffixes other than beta N and dev`() {
        listOf("1.2.3-rc.1", "1.2.3-beta", "1.2.3-beta.", "1.2.3-beta.x", "1.2.3-alpha.1", "1.2.3-", "1.2.3-beta.1-dev")
            .forEach {
                assertFailure { AppVersion.versionCode(it) }.isInstanceOf<IllegalArgumentException>()
            }
    }

    @Test
    fun `rejects beta numbers outside 1 to 98`() {
        assertFailure { AppVersion.versionCode("1.2.3-beta.0") }
            .hasMessage("Invalid version '1.2.3-beta.0': the beta number must be 1 to 98")
        assertFailure { AppVersion.versionCode("1.2.3-beta.99") }.isInstanceOf<IllegalArgumentException>()
        assertFailure { AppVersion.versionCode("1.2.3-beta.01") }.isInstanceOf<IllegalArgumentException>()
        assertFailure { AppVersion.versionCode("1.2.3-beta.99999999999999999999") }
            .hasMessage("Invalid version '1.2.3-beta.99999999999999999999': the beta number must be 1 to 98")
        assertFailure { AppVersion.versionCode("1.2.3-beta.١") }.isInstanceOf<IllegalArgumentException>()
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
    fun `rejects majors over Android's limit`() {
        assertThat(AppVersion.versionCode("2099.99.99")).isEqualTo(2_099_999_999)
        assertFailure { AppVersion.versionCode("2100.0.0") }.isInstanceOf<IllegalArgumentException>()
        assertFailure { AppVersion.versionCode("99999999999999999999.0.0") }.isInstanceOf<IllegalArgumentException>()
    }
}
