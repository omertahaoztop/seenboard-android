package tr.omertahaoztop.seenboard

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class StringsParityTest {
    private fun load(dir: String, tag: String): Map<String, Element> {
        val file = File("src/main/res/$dir/strings.xml")
        assertTrue("missing ${file.path}", file.exists())
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(file).getElementsByTagName(tag)
        return (0 until nodes.length).associate {
            val node = nodes.item(it) as Element
            node.getAttribute("name") to node
        }
    }

    @Test
    fun keysMatchInBothLanguages() {
        val en = load("values", "string")
        val tr = load("values-tr", "string")
        assertEquals(en.keys, tr.keys)
        (en.values + tr.values).forEach {
            assertTrue("empty value for ${it.getAttribute("name")}", it.textContent.isNotBlank())
        }
    }

    @Test
    fun pluralsMatchInBothLanguages() {
        val en = load("values", "plurals")
        val tr = load("values-tr", "plurals")
        assertEquals(en.keys, tr.keys)
        (en.values + tr.values).forEach { plural ->
            val name = plural.getAttribute("name")
            val items = plural.getElementsByTagName("item")
            val quantities = (0 until items.length).map {
                val item = items.item(it) as Element
                assertTrue("empty $name/${item.getAttribute("quantity")}", item.textContent.isNotBlank())
                item.getAttribute("quantity")
            }
            assertTrue("$name has no 'other' quantity", "other" in quantities)
        }
    }

    @Test
    fun turkishCopySaysTokenNotJeton() {
        load("values-tr", "string").values.forEach {
            assertFalse(it.getAttribute("name"), it.textContent.contains("jeton", ignoreCase = true))
        }
    }
}
