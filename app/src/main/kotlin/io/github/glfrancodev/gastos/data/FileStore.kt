package io.github.glfrancodev.gastos.data

import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Tipos de archivo que guarda la app, cada uno en su carpeta privada (`filesDir/<carpeta>/`). */
enum class FileKind(val directoryName: String) {
    SCREENSHOT("captures"),
    AUDIO("audio")
}

/** Almacenamiento de los archivos de las capturas. Los nombres son simples, sin separadores de ruta. */
interface FileStore {
    /** Archivo (que puede no existir todavía) para [name]; sirve para que `MediaRecorder` escriba directo. */
    fun resolve(kind: FileKind, name: String): File

    suspend fun write(kind: FileKind, name: String, bytes: ByteArray)

    /** @return `true` si el archivo ya no existe al terminar (incluye el caso de que no existiera). */
    suspend fun delete(kind: FileKind, name: String): Boolean
}

/** [FileStore] sobre una carpeta raíz (en la app, `filesDir`). Usa [ioDispatcher] para tocar el disco. */
class DiskFileStore(private val root: File, private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO) :
    FileStore {
    override fun resolve(kind: FileKind, name: String): File {
        require(name.isNotEmpty() && name != "." && name != ".." && '/' !in name && '\\' !in name) {
            "Invalid file name"
        }
        return File(File(root, kind.directoryName), name)
    }

    override suspend fun write(kind: FileKind, name: String, bytes: ByteArray) {
        val file = resolve(kind, name)
        withContext(ioDispatcher) {
            file.parentFile?.mkdirs()
            file.writeBytes(bytes)
        }
    }

    override suspend fun delete(kind: FileKind, name: String): Boolean {
        val file = resolve(kind, name)
        return withContext(ioDispatcher) { !file.exists() || file.delete() }
    }
}
