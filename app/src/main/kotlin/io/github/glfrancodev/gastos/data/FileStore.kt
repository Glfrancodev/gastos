package io.github.glfrancodev.gastos.data

import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Tipos de archivo que guarda la app, cada uno en su carpeta privada (`filesDir/<carpeta>/`). */
enum class FileKind(val directoryName: String) {
    SCREENSHOT("captures"),
    AUDIO("audio")
}

/** Validación de nombres de archivo: simples, sin separadores de ruta ni caracteres nulos. */
object FileNames {
    fun isValid(name: String): Boolean =
        name.isNotBlank() && name != "." && name != ".." && '/' !in name && '\\' !in name && '\u0000' !in name

    fun require(name: String) {
        require(isValid(name)) { "Invalid file name" }
    }
}

/** Almacenamiento de los archivos de las capturas. Los nombres son simples, sin separadores de ruta. */
interface FileStore {
    /** Solo calcula la ruta de [name]: no crea carpetas ni archivos y el archivo puede no existir. */
    fun resolve(kind: FileKind, name: String): File

    /**
     * Prepara la salida de un archivo que escribe otro componente: crea la carpeta padre y devuelve
     * el archivo (todavía sin crear).
     * @throws java.io.IOException si la carpeta no queda creada.
     */
    suspend fun prepareOutput(kind: FileKind, name: String): File

    suspend fun write(kind: FileKind, name: String, bytes: ByteArray)

    /** @return `true` si el archivo ya no existe al terminar (incluye el caso de que no existiera). */
    suspend fun delete(kind: FileKind, name: String): Boolean
}

/** [FileStore] sobre una carpeta raíz (en la app, `filesDir`). Usa [ioDispatcher] para tocar el disco. */
class DiskFileStore(private val root: File, private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO) :
    FileStore {
    override fun resolve(kind: FileKind, name: String): File {
        FileNames.require(name)
        return File(File(root, kind.directoryName), name)
    }

    override suspend fun prepareOutput(kind: FileKind, name: String): File {
        val file = resolve(kind, name)
        withContext(ioDispatcher) {
            val parent = file.parentFile
            val ready = parent != null && (parent.isDirectory || parent.mkdirs() || parent.isDirectory)
            if (!ready) {
                throw IOException("Cannot create directory for ${kind.directoryName}")
            }
        }
        return file
    }

    /** Escritura atómica: temporal en la misma carpeta y renombre; si falla, se borra el temporal. */
    override suspend fun write(kind: FileKind, name: String, bytes: ByteArray) {
        val file = prepareOutput(kind, name)
        withContext(ioDispatcher) {
            val temp = File(file.parentFile, "$name.tmp")
            try {
                temp.writeBytes(bytes)
                if (!temp.renameTo(file)) throw IOException("Cannot move file into place")
            } finally {
                if (temp.exists()) temp.delete()
            }
        }
    }

    override suspend fun delete(kind: FileKind, name: String): Boolean {
        val file = resolve(kind, name)
        return withContext(ioDispatcher) { !file.exists() || file.delete() }
    }
}
