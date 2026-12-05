package io.github.glfrancodev.gastos.capture

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isLessThanOrEqualTo
import org.junit.Test

class ScreenTextReaderTest {
    private data class Node(
        override val text: CharSequence? = null,
        override val contentDescription: CharSequence? = null,
        override val isPassword: Boolean = false,
        val kids: List<Node> = emptyList()
    ) : TextNode {
        override fun children(): List<TextNode> = kids
    }

    @Test
    fun readsTextInScreenOrder() {
        val root =
            Node(
                kids =
                    listOf(
                        Node(text = "Pago realizado"),
                        Node(kids = listOf(Node(text = "Bs 25,50"), Node(text = "Destinatario: Tienda"))),
                        Node(text = "Listo")
                    )
            )
        assertThat(ScreenTextReader.read(root))
            .isEqualTo("Pago realizado\nBs 25,50\nDestinatario: Tienda\nListo")
    }

    @Test
    fun includesContentDescriptionAndSkipsBlanksAndRepeats() {
        val root =
            Node(
                kids =
                    listOf(
                        Node(text = "  ", contentDescription = "Monto Bs 10"),
                        Node(text = "Monto Bs 10", contentDescription = "Monto Bs 10"),
                        Node(text = " Fecha ", contentDescription = "05/12/2026")
                    )
            )
        assertThat(ScreenTextReader.read(root)).isEqualTo("Monto Bs 10\nFecha\n05/12/2026")
    }

    @Test
    fun skipsPasswordFields() {
        val root = Node(kids = listOf(Node(text = "Clave"), Node(text = "secreta", isPassword = true)))
        assertThat(ScreenTextReader.read(root)).isEqualTo("Clave")
    }

    @Test
    fun skipsEverythingInsideAPasswordContainer() {
        // Campo de PIN armado como contenedor de contraseña con un nodo (sin marcar) por dígito.
        val pin = Node(isPassword = true, kids = listOf(Node(text = "4"), Node(contentDescription = "7")))
        val root = Node(kids = listOf(Node(text = "PIN"), pin, Node(text = "Confirmar")))
        assertThat(ScreenTextReader.read(root)).isEqualTo("PIN\nConfirmar")
    }

    @Test
    fun respectsNodeLimit() {
        val root = Node(kids = (1..10).map { Node(text = "n$it") })
        // La raíz cuenta como nodo visitado.
        assertThat(ScreenTextReader.read(root, maxNodes = 4)).isEqualTo("n1\nn2\nn3")
    }

    @Test
    fun respectsCharLimit() {
        val root = Node(kids = (1..100).map { Node(text = "texto largo $it") })
        assertThat(ScreenTextReader.read(root, maxChars = 50).length).isLessThanOrEqualTo(50)
    }
}
