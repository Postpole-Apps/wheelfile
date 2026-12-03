package com.postpole.wheelfile

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Per-app language (spec §2.10): the declared locales must match the translations the app ships. */
class LocaleConfigTest {
    private val res = File("src/main/res")

    private fun parse(file: File) = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        .newDocumentBuilder().parse(file).documentElement

    @Test
    fun localeConfigListsExactlyTheShippedLocales() {
        val declared = parse(File(res, "xml/locales_config.xml")).getElementsByTagName("locale").let { nodes ->
            (0 until nodes.length).map { (nodes.item(it) as org.w3c.dom.Element).getAttribute("android:name") }.toSet()
        }
        val shipped = res.listFiles().orEmpty()
            .filter { it.isDirectory && File(it, "strings.xml").exists() }
            .mapNotNull { dir ->
                when {
                    dir.name == "values" -> "en"
                    dir.name.startsWith("values-") && dir.name.removePrefix("values-").length == 2 -> dir.name.removePrefix("values-")
                    else -> null // values-night and other qualifiers are not languages
                }
            }.toSet()
        assertEquals(setOf("en", "de", "fr", "es"), declared)
        assertEquals(shipped, declared)
    }

    @Test
    fun manifestDeclaresLocaleConfig() {
        val application = parse(File("src/main/AndroidManifest.xml")).getElementsByTagName("application").item(0)
            as org.w3c.dom.Element
        assertEquals("@xml/locales_config", application.getAttribute("android:localeConfig"))
        assertTrue(File(res, "xml/locales_config.xml").exists())
    }
}
