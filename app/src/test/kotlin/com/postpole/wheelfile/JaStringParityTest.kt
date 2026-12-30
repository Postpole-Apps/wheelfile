package com.postpole.wheelfile

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every string and plural in values/ (except translatable="false") exists in values-ja, in every resource file. */
class JaStringParityTest {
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
            val ja = names("values-ja", file, tag, includeNonTranslatable = true)
            assertTrue("$file <$tag> missing in ja: ${en - ja}", (en - ja).isEmpty())
            assertTrue("$file <$tag> unknown in ja: ${ja - en}", (ja - en).isEmpty())
        }
    }

    @Test fun mainStringsHaveEveryKey() = parity("strings.xml")

    @Test fun proAutoStringsHaveEveryKey() = parity("strings_pro_auto.xml")

    @Test fun deleteDataStringsHaveEveryKey() = parity("strings_delete_data.xml")

    @Test fun backupBeforeDestructiveStringsHaveEveryKey() = parity("strings_backup_before_destructive.xml")

    @Test fun everyResourceFileOfEnglishHasAJapaneseTwin() {
        val en = File(res, "values").listFiles().orEmpty().filter { it.name.startsWith("strings") }.map { it.name }
        en.forEach { assertTrue("values-ja/$it is missing", File(res, "values-ja/$it").exists()) }
    }

    /** Japanese has the "other" quantity only; an "one" item would never be picked and lint flags it. */
    @Test fun pluralsUseOnlyTheOtherQuantity() {
        val plurals = Regex("<plurals\\s+name=\"([^\"]+)\">(.*?)</plurals>", RegexOption.DOT_MATCHES_ALL)
        val files = File(res, "values-ja").listFiles().orEmpty().filter { it.name.startsWith("strings") }
        val all = files.flatMap { f -> plurals.findAll(f.readText()).toList() }
        assertTrue(all.isNotEmpty())
        all.forEach { p ->
            val quantities = Regex("quantity=\"(\\w+)\"").findAll(p.groupValues[2]).map { it.groupValues[1] }.toList()
            assertEquals("${p.groupValues[1]} must have exactly the other quantity", listOf("other"), quantities)
        }
    }

    /** Arguments keep their positions: the same format specifiers as English, only the order in the text may move. */
    @Test fun formatSpecifiersMatchEnglish() {
        val spec = Regex("%(\\d+\\$)?[sdf]")
        fun specs(dir: String, file: String): Set<String> {
            val xml = File(res, "$dir/$file").readText().replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
            return spec.findAll(xml).map { it.value }.toSet()
        }
        listOf("strings.xml", "strings_pro_auto.xml", "strings_delete_data.xml", "strings_backup_before_destructive.xml").forEach {
            assertEquals(it, specs("values", it), specs("values-ja", it))
        }
    }
}
