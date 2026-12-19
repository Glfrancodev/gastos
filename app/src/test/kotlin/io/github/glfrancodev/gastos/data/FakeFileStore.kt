package io.github.glfrancodev.gastos.data

import java.io.File
import java.io.IOException

/** [FileStore] en memoria para los tests. */
class FakeFileStore : FileStore {
    /** Archivos cuyo borrado falla con [IOException]. */
    val failingDeletes = mutableSetOf<Pair<FileKind, String>>()
    val preparedOutputs = mutableListOf<Pair<FileKind, String>>()
    val files = mutableMapOf<Pair<FileKind, String>, ByteArray>()

    override fun resolve(kind: FileKind, name: String): File = File("/fake/${kind.directoryName}/$name")

    override suspend fun prepareOutput(kind: FileKind, name: String): File {
        preparedOutputs += kind to name
        return resolve(kind, name)
    }

    override suspend fun write(kind: FileKind, name: String, bytes: ByteArray) {
        files[kind to name] = bytes
    }

    override suspend fun delete(kind: FileKind, name: String): Boolean {
        if (kind to name in failingDeletes) throw IOException("fake failure")
        files.remove(kind to name)
        return true
    }
}
