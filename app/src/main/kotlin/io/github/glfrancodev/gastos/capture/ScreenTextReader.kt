package io.github.glfrancodev.gastos.capture

import android.view.accessibility.AccessibilityNodeInfo

/** Un nodo de la pantalla, reducido a lo que importa para leer su texto (testeable sin Android). */
interface TextNode {
    val text: CharSequence?
    val contentDescription: CharSequence?
    val isPassword: Boolean

    fun children(): List<TextNode>
}

/**
 * Junta el texto visible de una ventana recorriendo su árbol de accesibilidad: el texto de cada
 * nodo y su descripción (algunas apps, como las hechas con Flutter, ponen ahí el texto).
 *
 * - Recorre en profundidad y en orden, así el resultado sigue el orden de la pantalla.
 * - Saltea los campos de contraseña, con todo lo que tengan adentro.
 * - Descarta repeticiones seguidas (texto y descripción iguales, o nodos anidados con el mismo
 *   texto).
 * - Tiene topes de nodos y de caracteres para no trabar el hilo principal con pantallas enormes.
 */
object ScreenTextReader {
    const val MAX_NODES = 2_000
    const val MAX_CHARS = 20_000

    fun read(root: TextNode, maxNodes: Int = MAX_NODES, maxChars: Int = MAX_CHARS): String {
        val pieces = mutableListOf<String>()
        var chars = 0
        var visited = 0
        val pending = ArrayDeque<TextNode>().apply { addLast(root) }
        while (pending.isNotEmpty() && visited < maxNodes && chars < maxChars) {
            val node = pending.removeLast()
            visited++
            // Un campo de contraseña se saltea entero, con sus hijos (algunos campos de PIN son un
            // contenedor marcado como contraseña con un nodo por dígito).
            if (node.isPassword) continue
            chars += node.pieces().sumOf { pieces.appendIfNotRepeated(it) }
            // Al revés, para que el primer hijo salga primero de la pila.
            node.children().asReversed().forEach(pending::addLast)
        }
        return pieces.joinToString("\n").take(maxChars)
    }

    /** Lee el texto de una ventana real. */
    fun read(root: AccessibilityNodeInfo): String = read(AccessibilityTextNode(root))

    /** Agrega [piece] si no repite al último; devuelve los caracteres agregados (con el salto). */
    private fun MutableList<String>.appendIfNotRepeated(piece: String): Int {
        if (lastOrNull() == piece) return 0
        add(piece)
        return piece.length + 1
    }

    private fun TextNode.pieces(): List<String> = listOfNotNull(text, contentDescription)
        .map { it.toString().trim() }
        .filter { it.isNotEmpty() }
        .distinct()
}

private class AccessibilityTextNode(private val node: AccessibilityNodeInfo) : TextNode {
    override val text: CharSequence? get() = node.text
    override val contentDescription: CharSequence? get() = node.contentDescription
    override val isPassword: Boolean get() = node.isPassword

    override fun children(): List<TextNode> =
        (0 until node.childCount).mapNotNull { node.getChild(it) }.map(::AccessibilityTextNode)
}
