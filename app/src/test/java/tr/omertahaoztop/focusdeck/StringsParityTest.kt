package tr.omertahaoztop.focusdeck

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StringsParityTest {
    private fun load(dir: String): Map<String, String> {
        val file = File("src/main/res/$dir/strings.xml")
        assertTrue("missing ${file.path}", file.exists())
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(file).getElementsByTagName("string")
        return (0 until nodes.length).associate {
            val node = nodes.item(it)
            node.attributes.getNamedItem("name").nodeValue to node.textContent
        }
    }

    @Test
    fun keysMatchInBothLanguages() {
        val en = load("values")
        val tr = load("values-tr")
        assertEquals(en.keys, tr.keys)
        (en + tr).forEach { (key, value) ->
            assertTrue("empty value for $key", value.isNotBlank())
        }
    }
}
