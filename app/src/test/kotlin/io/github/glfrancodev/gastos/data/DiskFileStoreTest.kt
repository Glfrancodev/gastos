package io.github.glfrancodev.gastos.data

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isInstanceOf
import assertk.assertions.isTrue
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class DiskFileStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private fun store() = DiskFileStore(folder.root, UnconfinedTestDispatcher())

    @Test
    fun writesEachKindInItsOwnDirectory() = runTest {
        val store = store()
        store.write(FileKind.SCREENSHOT, "a.png", byteArrayOf(1, 2))
        store.write(FileKind.AUDIO, "a.m4a", byteArrayOf(3))
        assertThat(store.resolve(FileKind.SCREENSHOT, "a.png").parentFile?.name).isEqualTo("captures")
        assertThat(store.resolve(FileKind.AUDIO, "a.m4a").parentFile?.name).isEqualTo("audio")
        assertThat(store.resolve(FileKind.SCREENSHOT, "a.png").readBytes().toList()).isEqualTo(listOf<Byte>(1, 2))
    }

    @Test
    fun deleteRemovesTheFileAndToleratesMissingOnes() = runTest {
        val store = store()
        store.write(FileKind.AUDIO, "a.m4a", byteArrayOf(1))
        assertThat(store.delete(FileKind.AUDIO, "a.m4a")).isTrue()
        assertThat(store.resolve(FileKind.AUDIO, "a.m4a").exists()).isFalse()
        assertThat(store.delete(FileKind.AUDIO, "a.m4a")).isTrue()
    }

    @Test
    fun overwritesAndLeavesNoTemporaryFile() = runTest {
        val store = store()
        store.write(FileKind.AUDIO, "a.m4a", byteArrayOf(1, 2, 3))
        store.write(FileKind.AUDIO, "a.m4a", byteArrayOf(9))
        val file = store.resolve(FileKind.AUDIO, "a.m4a")
        assertThat(file.readBytes().toList()).isEqualTo(listOf<Byte>(9))
        assertThat(file.parentFile?.list()?.toList()).isEqualTo(listOf("a.m4a"))
    }

    @Test
    fun prepareOutputCreatesTheDirectoryButNotTheFile() = runTest {
        val file = store().prepareOutput(FileKind.AUDIO, "a.m4a")
        assertThat(file.parentFile?.isDirectory).isEqualTo(true)
        assertThat(file.exists()).isFalse()
    }

    @Test
    fun resolveDoesNotCreateAnything() {
        val file = store().resolve(FileKind.AUDIO, "a.m4a")
        assertThat(file.parentFile?.exists()).isEqualTo(false)
    }

    @Test
    fun prepareOutputFailsWhenTheDirectoryCannotBeCreated() = runTest {
        // A regular file where the "audio" directory should be.
        folder.newFile("audio")
        assertFailure { store().prepareOutput(FileKind.AUDIO, "a.m4a") }.isInstanceOf(IOException::class)
    }

    @Test
    fun rejectsNamesThatEscapeTheDirectory() {
        val store = store()
        listOf("", ".", "..", "../x", "a/b", "a\\b", " ", "a\u0000b").forEach { name ->
            assertThrows(IllegalArgumentException::class.java) { store.resolve(FileKind.AUDIO, name) }
        }
    }
}
