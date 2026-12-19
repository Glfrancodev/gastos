package io.github.glfrancodev.gastos.data

import java.io.File

/** [FileStore] en memoria para los tests. */
class FakeFileStore : FileStore {
    val files = mutableMapOf<Pair<FileKind, String>, ByteArray>()

    override fun resolve(kind: FileKind, name: String): File = File("/fake/${kind.directoryName}/$name")

    override suspend fun write(kind: FileKind, name: String, bytes: ByteArray) {
        files[kind to name] = bytes
    }

    override suspend fun delete(kind: FileKind, name: String): Boolean {
        files.remove(kind to name)
        return true
    }
}
