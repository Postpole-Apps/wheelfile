package com.postpole.wheelfile

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every string and plural in values/ (except translatable="false") exists in values-ja, in every resource file, with the
 * same format placeholders. Japanese has only the `other` plural quantity.
 */
class JaStringParityTest {
    private val res = File("src/main/res")
    private val placeholder = Regex("%(\\d+\\$)?[sdf]")

    private fun xml(dir: String, file: String): String? =
        File(res, "$dir/$file").takeIf { it.exists() }?.readText()?.replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")

    private fun names(dir: String, file: String, tag: String, includeNonTranslatable: Boolean): Set<String> {
        val text = xml(dir, file) ?: return emptySet()
        return Regex("<$tag\\s+([^>]*)>").findAll(text)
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

    @Test fun everyFileEnglishHasExistsInJapanese() {
        val english = File(res, "values").listFiles().orEmpty().filter { it.name.startsWith("strings") }.map { it.name }
        english.forEach { assertTrue("values-ja/$it is missing", File(res, "values-ja/$it").exists()) }
    }

    @Test fun pluralsUseOnlyTheOtherQuantity() {
        val files = File(res, "values-ja").listFiles().orEmpty().filter { it.name.startsWith("strings") }
        var seen = 0
        files.forEach { f ->
            Regex("<plurals\\s+name=\"([^\"]+)\"[^>]*>(.*?)</plurals>", RegexOption.DOT_MATCHES_ALL)
                .findAll(f.readText()).forEach { p ->
                    seen++
                    val quantities = Regex("quantity=\"(\\w+)\"").findAll(p.groupValues[2]).map { it.groupValues[1] }.toList()
                    assertEquals("${f.name}#${p.groupValues[1]}", listOf("other"), quantities)
                }
        }
        assertTrue(seen > 0)
    }

    @Test fun placeholdersAndArgumentsMatchEnglish() {
        val problems = mutableListOf<String>()
        File(res, "values").listFiles().orEmpty().filter { it.name.startsWith("strings") }.forEach { enFile ->
            val ja = xml("values-ja", enFile.name) ?: return@forEach
            val en = xml("values", enFile.name)!!
            // Strings and every plural item are compared by resource name; plural items are merged per name.
            fun texts(x: String): Map<String, Set<String>> {
                val out = mutableMapOf<String, MutableSet<String>>()
                Regex("<string\\s+name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL).findAll(x).forEach {
                    out.getOrPut(it.groupValues[1]) { mutableSetOf() } += placeholder.findAll(it.groupValues[2]).map { m -> m.value }.sorted().joinToString()
                }
                Regex("<plurals\\s+name=\"([^\"]+)\"[^>]*>(.*?)</plurals>", RegexOption.DOT_MATCHES_ALL).findAll(x).forEach { p ->
                    Regex("<item[^>]*>(.*?)</item>", RegexOption.DOT_MATCHES_ALL).findAll(p.groupValues[2]).forEach {
                        out.getOrPut(p.groupValues[1]) { mutableSetOf() } += placeholder.findAll(it.groupValues[1]).map { m -> m.value }.sorted().joinToString()
                    }
                }
                return out
            }
            val source = texts(en)
            texts(ja).forEach { (name, sets) ->
                val expected = source[name] ?: return@forEach
                if (sets != expected) problems += "${enFile.name}#$name: $expected vs $sets"
            }
        }
        assertTrue("Placeholder mismatch: $problems", problems.isEmpty())
    }
}
