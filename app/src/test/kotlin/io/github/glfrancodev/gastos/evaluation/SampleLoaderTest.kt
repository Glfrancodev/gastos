package io.github.glfrancodev.gastos.evaluation

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.doesNotContain
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import io.github.glfrancodev.gastos.data.Category
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SampleLoaderTest {
    @get:Rule val temp = TemporaryFolder()

    private fun writeSample(root: File, folderName: String, captureJson: String, expectedJson: String? = null): File {
        val dir = File(root, folderName).apply { mkdirs() }
        File(dir, SampleLoader.CAPTURE_JSON).writeText(captureJson, Charsets.UTF_8)
        if (expectedJson != null) {
            File(dir, SampleLoader.EXPECTED_JSON).writeText(expectedJson, Charsets.UTF_8)
        }
        return dir
    }

    private fun seedTwoValidAndOneUnlabeled(root: File): File {
        val sampleA = writeSample(
            root = root,
            folderName = "cap-01",
            captureJson =
                """{"id":"cap-01","createdAt":1734652800000,"bankAppId":"com.bancounion.unimovilplus",""" +
                    """"screenshotFile":"cap-01.png","screenText":null,"ocrText":"","transcriptText":null,""" +
                    """"audioFile":"cap-01.m4a","audioDurationMs":4500,"ocrError":"empty_image"}""",
            expectedJson = """{"items":[{"amountCents":2500,"category":"Mercado/comida","payee":"Doña Rosa"}]}"""
        )
        File(sampleA, "cap-01.m4a").writeBytes(byteArrayOf(1, 2, 3))

        val sampleB = writeSample(
            root = root,
            folderName = "cap-02",
            captureJson =
                """{"id":"cap-02","createdAtLocal":"2026-12-20T10:30:00-04:00","audioFile":"cap-02.m4a",""" +
                    """"audioDurationMs":3000,"ocrText":null,"transcriptText":""}""",
            expectedJson = """{"items":[]}"""
        )
        File(File(sampleB, "audio").apply { mkdirs() }, "cap-02.m4a").writeBytes(byteArrayOf(4, 5))
        writeSample(root, "cap-03-unlabeled", """{"id":"cap-03","createdAt":1734652800000}""", expectedJson = null)
        File(root, ".hidden").mkdirs()
        return sampleB
    }

    @Test
    fun loadsValidSamplesPreservingNullVsEmptyOcrAndTranscript() {
        val root = temp.newFolder("samples")
        val sampleB = seedTwoValidAndOneUnlabeled(root)

        val loaded = SampleLoader.load(root)

        assertThat(loaded.totalAvailableLabeled).isEqualTo(2)
        assertThat(loaded.unlabeledCount).isEqualTo(1)
        assertThat(loaded.samples.map { it.captureId }).containsExactly("cap-01", "cap-02")

        val first = loaded.samples[0]
        assertThat(first.capture.ocrText).isEqualTo("")
        assertThat(first.capture.transcriptText).isNull()
        assertThat(first.ocrError).isEqualTo("empty_image")
        assertThat(first.audioFile).isNotNull()
        assertThat(first.expectedItems.single()).isEqualTo(
            ExpectedItem(amountCents = 2500L, categoryId = "mercado_comida", payee = "Doña Rosa")
        )

        val second = loaded.samples[1]
        assertThat(second.capture.ocrText).isNull()
        assertThat(second.capture.transcriptText).isEqualTo("")
        assertThat(second.audioFile).isEqualTo(File(sampleB, "audio/cap-02.m4a"))
        assertThat(second.expectedItems).isEmpty()
    }

    @Test
    fun matchesCategoryByNameCaseInsensitiveOrById() {
        val root = temp.newFolder("samples")
        writeSample(
            root = root,
            folderName = "cap-cat",
            captureJson = """{"id":"cap-cat","createdAt":1734652800000}""",
            expectedJson = """
                {
                  "items": [
                    { "amountCents": 1000, "category": "servicios (luz, agua, internet)" },
                    { "amountCents": 1500, "category": "transporte" },
                    { "amountCents": 500, "category": "Otros" }
                  ]
                }
            """.trimIndent()
        )

        val loaded = SampleLoader.load(root)

        assertThat(loaded.samples.single().expectedItems.map { it.categoryId })
            .containsExactly("servicios", "transporte", Category.OTHER_ID)
    }

    @Test
    fun respectsLimitInSortedOrderAndKeepsTotalAvailableCount() {
        val root = temp.newFolder("samples")
        for (id in listOf("c", "a", "b")) {
            writeSample(root, id, """{"id":"$id","createdAt":1734652800000}""", """{"items":[]}""")
        }

        val loaded = SampleLoader.load(root, limit = 2)

        assertThat(loaded.totalAvailableLabeled).isEqualTo(3)
        assertThat(loaded.samples.map { it.captureId }).containsExactly("a", "b")
    }

    @Test
    fun supportsCustomCategoriesFileAndRejectsPathTraversalAudio() {
        val root = temp.newFolder("samples")
        File(root, SampleLoader.CATEGORIES_JSON).writeText(
            """[{"id":"cafeteria","name":"Cafetería"},{"id":"otros","name":"Otros"}]""",
            Charsets.UTF_8
        )
        writeSample(
            root = root,
            folderName = "cap-1",
            captureJson = """{"id":"cap-1","createdAt":1734652800000,"audioFile":"../escape.m4a"}""",
            expectedJson = """{"items":[{"amountCents":1200,"category":"Cafetería"}]}"""
        )

        val loaded = SampleLoader.load(root)

        val sample = loaded.samples.single()
        assertThat(sample.categories).hasSize(2)
        assertThat(sample.expectedItems.single().categoryId).isEqualTo("cafeteria")
        assertThat(sample.audioFile).isNull()
    }

    @Test
    fun failsClearlyWithoutLeakingPersonalDataOnInvalidExpectedJson() {
        val root = temp.newFolder("samples")
        writeSample(
            root = root,
            folderName = "cap-bad",
            captureJson = """{"id":"cap-bad","createdAt":1734652800000,"screenText":"Comprobante secreto"}""",
            expectedJson = """
                {
                  "items": [
                    { "amountCents": 98765, "category": "CategoriaFantasmaPrivada", "payee": "Juan Privado" }
                  ]
                }
            """.trimIndent()
        )

        val error = assertFailure { SampleLoader.load(root) }
            .isInstanceOf<SampleLoadException>()
            .let {
                try {
                    SampleLoader.load(root)
                    error("unreachable")
                } catch (e: SampleLoadException) {
                    e
                }
            }

        assertThat(error.message!!).doesNotContain("98765")
        assertThat(error.message!!).doesNotContain("Juan Privado")
        assertThat(error.message!!).doesNotContain("CategoriaFantasmaPrivada")
        assertThat(error.message!!).doesNotContain("Comprobante secreto")
    }

    @Test
    fun failsWhenSamplesDirectoryIsMissingOrCaptureJsonIsMissing() {
        assertFailure { SampleLoader.load(File(temp.root, "no-existe")) }
            .isInstanceOf<SampleLoadException>()

        val root = temp.newFolder("samples")
        val broken = File(root, "cap-orphan").apply { mkdirs() }
        File(broken, SampleLoader.EXPECTED_JSON).writeText("""{"items":[]}""", Charsets.UTF_8)

        assertFailure { SampleLoader.load(root) }
            .isInstanceOf<SampleLoadException>()
    }
}
