package com.postpole.wheelfile

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every string and plural in values/ (except translatable="false") exists in values-pt-rBR, in every resource file. */
class PtBrStringParityTest {
    private val res = File("src/main/res")

    private fun names(dir: String, file: String, tag: String, includeNonTranslatable: Boolean): Set<String> {
        val f = File(res, "$dir/$file")
        if (!f.exists()) return emptySet()
        val xml = f.readText().replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
        return Regex("<$tag\\s+([^>]*)>").findAll(xml)
            .map { it.groupValues[1] }
            .filter { includeNonTranslatable || "translatable=\"false\"" !in it }
            .mapNotNull { Regex("name=\"([^\"]+)\"").find(it)?.groupValues?.get(1) }
            .toSet()
    }

    private fun parity(file: String) {
        for (tag in listOf("string", "plurals")) {
            val en = names("values", file, tag, includeNonTranslatable = false)
            val pt = names("values-pt-rBR", file, tag, includeNonTranslatable = true)
            assertTrue("$file <$tag> missing in pt-BR: ${en - pt}", (en - pt).isEmpty())
            assertTrue("$file <$tag> unknown in pt-BR: ${pt - en}", (pt - en).isEmpty())
        }
    }

    @Test fun mainStringsHaveEveryKey() = parity("strings.xml")

    @Test fun proAutoStringsHaveEveryKey() = parity("strings_pro_auto.xml")

    @Test fun deleteDataStringsHaveEveryKey() = parity("strings_delete_data.xml")

    @Test fun pluralsKeepTheRequiredQuantities() {
        val xml = File(res, "values-pt-rBR/strings.xml").readText()
        val plurals = Regex("<plurals\\s+name=\"([^\"]+)\">(.*?)</plurals>", RegexOption.DOT_MATCHES_ALL).findAll(xml).toList()
        assertTrue(plurals.isNotEmpty())
        plurals.forEach { p ->
            val quantities = Regex("quantity=\"(\\w+)\"").findAll(p.groupValues[2]).map { it.groupValues[1] }.toSet()
            assertTrue("${p.groupValues[1]} needs one and other", quantities.containsAll(setOf("one", "other")))
            assertEquals("${p.groupValues[1]} has a quantity pt does not use", emptySet<String>(), quantities - setOf("one", "many", "other"))
        }
    }
}
