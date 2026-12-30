package com.postpole.wheelfile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.text.Normalizer

/**
 * Play length limits and copy rules for the store text drafts in `docs/aso/` (`listing-*.md` and `screenshot-captions.md`).
 *
 * Only the text inside code blocks is store text. The prose around it (research notes, visual briefs) names the things
 * that must stay out of the listing, so it is not scanned. The banned-wording patterns are the ones in [CopyRulesTest]
 * (read through reflection so there is one list), plus the Play limits: title 30, short description 80, full description
 * 4000 and screenshot captions 40, counted as Python `len()` on the NFC string. Where a heading states a count, such as
 * `(27/30 chars)`, it has to match.
 */
class AsoLimitsTest {
    private val asoDir = File("../docs/aso")

    private val titleLimit = 30
    private val shortLimit = 80
    private val fullLimit = 4000
    private val captionLimit = 40

    private data class Field(val kind: String, val declared: Int?, val text: String)

    /** Python `len()` of the NFC string. */
    private fun len(s: String): Int {
        val n = Normalizer.normalize(s, Normalizer.Form.NFC)
        return n.codePointCount(0, n.length)
    }

    private val fieldRegex = Regex(
        "(?m)^## (Title|Short description|Full description)\\b([^\\n]*)\\n\\s*```\\n(.*?)\\n```",
        RegexOption.DOT_MATCHES_ALL,
    )
    private val captionRegex = Regex(
        "(?m)^#{2,4} [^\\n]*\\((\\d+)/$captionLimit\\)\\s*\\n\\s*```\\n(.*?)\\n```",
        RegexOption.DOT_MATCHES_ALL,
    )
    private val codeBlockRegex = Regex("(?m)^```\\n(.*?)\\n```", RegexOption.DOT_MATCHES_ALL)
    private val declaredCount = Regex("\\((\\d+)/\\d+")

    /** The first block under each of the three listing headings (alternatives sit under other headings). */
    private fun listingFields(md: String): List<Field> =
        fieldRegex.findAll(md).distinctBy { it.groupValues[1] }.map {
            Field(it.groupValues[1], declaredCount.find(it.groupValues[2])?.groupValues?.get(1)?.toInt(), it.groupValues[3])
        }.toList()

    /** Problems with the title, short description and full description of one listing file. */
    private fun listingProblems(name: String, md: String): List<String> {
        val fields = listingFields(md)
        val problems = mutableListOf<String>()
        val limits = mapOf("Title" to titleLimit, "Short description" to shortLimit, "Full description" to fullLimit)
        for ((kind, limit) in limits) {
            val field = fields.firstOrNull { it.kind == kind }
            if (field == null) {
                problems += "$name: no $kind block"
                continue
            }
            val actual = len(field.text)
            if (actual > limit) problems += "$name: $kind is $actual characters, limit $limit"
            if (field.declared != null && field.declared != actual) {
                problems += "$name: $kind heading says ${field.declared} but it is $actual"
            }
        }
        return problems
    }

    /** Problems with the screenshot captions: over 40 characters, or a heading count that is wrong. */
    private fun captionProblems(name: String, md: String): List<String> =
        captionRegex.findAll(md).flatMap { m ->
            val actual = len(m.groupValues[2])
            val declared = m.groupValues[1].toInt()
            listOfNotNull(
                if (actual > captionLimit) "$name: caption \"${m.groupValues[2]}\" is $actual characters, limit $captionLimit" else null,
                if (actual != declared) "$name: caption \"${m.groupValues[2]}\" heading says $declared but it is $actual" else null,
            )
        }.toList()

    /** Banned-wording hits in the code blocks (the store text) of one file. */
    private fun bannedProblems(name: String, md: String): List<String> {
        val storeText = codeBlockRegex.findAll(md).map { it.groupValues[1] }.toList()
        return storeText.flatMap { block ->
            banned.filter { (_, re) -> re.containsMatchIn(block) }
                .map { "$name: banned wording (${it.first}) in \"${block.lineSequence().first().take(60)}\"" }
        }
    }

    /** The shared list from CopyRulesTest, so a new pattern there applies here too. */
    @Suppress("UNCHECKED_CAST")
    private val banned: List<Pair<String, Regex>> by lazy {
        val field = CopyRulesTest::class.java.getDeclaredField("banned")
        field.isAccessible = true
        field.get(CopyRulesTest()) as List<Pair<String, Regex>>
    }

    private fun listingFiles() = asoDir.listFiles { f -> f.name.startsWith("listing-") && f.extension == "md" }.orEmpty()
        .sortedBy { it.name }

    private fun captionsFile() = File(asoDir, "screenshot-captions.md")

    private fun read(f: File) = f.readText(Charsets.UTF_8)

    // --- The real files ---

    @Test fun allSevenListingsAreFound() {
        assertEquals(
            listOf("de-DE", "en-US", "es-ES", "fr-FR", "it-IT", "ja-JP", "pt-BR"),
            listingFiles().map { it.name.removePrefix("listing-").removeSuffix(".md") },
        )
    }

    @Test fun everyListingRespectsThePlayLimitsAndItsStatedCounts() {
        val problems = listingFiles().flatMap { listingProblems(it.name, read(it)) }
        assertTrue("Listing limits: $problems", problems.isEmpty())
    }

    @Test fun screenshotCaptionsRespectTheLimitAndTheirStatedCounts() {
        val md = read(captionsFile())
        assertEquals("seven languages with eight captions each", 56, captionRegex.findAll(md).count())
        val problems = captionProblems(captionsFile().name, md)
        assertTrue("Caption limits: $problems", problems.isEmpty())
    }

    @Test fun listingsAndCaptionsPassTheBannedWordingPatterns() {
        val problems = (listingFiles() + captionsFile()).flatMap { bannedProblems(it.name, read(it)) }
        assertTrue("Banned wording: $problems", problems.isEmpty())
    }

    @Test fun newTranslatedFilesAreMarkedForNativeReview() {
        listOf("listing-de-DE.md", "listing-fr-FR.md", "listing-es-ES.md").forEach {
            assertTrue("$it must start with NEEDS NATIVE REVIEW", "NEEDS NATIVE REVIEW" in read(File(asoDir, it)).take(200))
        }
        assertTrue("NEEDS NATIVE REVIEW" in read(captionsFile()))
    }

    @Test fun spanishListingSaysEs419CanReuseIt() {
        assertTrue("es-419" in read(File(asoDir, "listing-es-ES.md")))
    }

    // --- In-memory samples: each failing case is caught, and a good file is not flagged ---

    private fun sample(title: String, short: String, full: String, titleNote: String = "", shortNote: String = "") =
        "## Title$titleNote\n\n```\n$title\n```\n\n## Short description$shortNote\n\n```\n$short\n```\n\n" +
            "## Full description\n\n```\n$full\n```\n"

    @Test fun sampleWithinLimitsPasses() {
        val md = sample("t".repeat(30), "s".repeat(80), "f".repeat(4000), " (30/30 chars)", " (80/80 chars)")
        assertEquals(emptyList<String>(), listingProblems("ok", md))
        assertEquals(emptyList<String>(), bannedProblems("ok", md))
    }

    @Test fun sampleTitleOver30IsCaught() {
        val problems = listingProblems("s", sample("t".repeat(31), "short", "full"))
        assertEquals(1, problems.size)
        assertTrue(problems.single(), "Title is 31" in problems.single())
    }

    @Test fun sampleShortDescriptionOver80IsCaught() {
        val problems = listingProblems("s", sample("title", "s".repeat(81), "full"))
        assertEquals(1, problems.size)
        assertTrue(problems.single(), "Short description is 81" in problems.single())
    }

    @Test fun sampleFullDescriptionOver4000IsCaught() {
        val problems = listingProblems("s", sample("title", "short", "f".repeat(4001)))
        assertEquals(1, problems.size)
        assertTrue(problems.single(), "Full description is 4001" in problems.single())
    }

    @Test fun sampleWrongStatedCountIsCaught() {
        val problems = listingProblems("s", sample("12345", "short", "full", titleNote = " (7/30 chars)"))
        assertEquals(1, problems.size)
        assertTrue(problems.single(), "heading says 7 but it is 5" in problems.single())
    }

    @Test fun sampleMissingBlockIsCaught() {
        val problems = listingProblems("s", "## Title\n\n```\nonly a title\n```\n")
        assertEquals(2, problems.size)
    }

    @Test fun sampleCountsAreCodePointsOfTheNfcString() {
        // "e" + combining acute is one character once normalised, like Python's len() on an NFC string.
        val decomposed = "é".repeat(30)
        assertEquals(emptyList<String>(), listingProblems("s", sample(decomposed, "short", "full")))
        // A character outside the BMP counts once, not as two UTF-16 units.
        assertEquals(emptyList<String>(), listingProblems("s", sample("🚗".repeat(30), "short", "full")))
    }

    @Test fun sampleCaptionOver40IsCaught() {
        val md = "## 1. Garage (41/40)\n\n```\n${"c".repeat(41)}\n```\n"
        val problems = captionProblems("c", md)
        assertEquals(1, problems.size)
        assertTrue(problems.single(), "is 41 characters" in problems.single())
        assertEquals(emptyList<String>(), captionProblems("c", "### de 1. Garage (40/40)\n\n```\n${"c".repeat(40)}\n```\n"))
    }

    @Test fun sampleCaptionWithWrongStatedCountIsCaught() {
        val problems = captionProblems("c", "## 1. Garage (10/40)\n\n```\nshort\n```\n")
        assertEquals(1, problems.size)
        assertTrue(problems.single(), "heading says 10 but it is 5" in problems.single())
    }

    @Test fun sampleBannedWordingIsCaughtInEveryLanguage() {
        // Built from fragments so the banned phrases do not appear as literal text in the repository.
        val phrases = listOf(
            "off" + "line",
            "Daten " + "ohne Internet",
            "Utilisable " + "hors ligne",
            "Funciona " + "sin conexión",
            "Cloud" + "-Backup für alles",
            "Mehrger" + "äte-Nutzung",
            "Synchronisa" + "tion des données",
            "Sincroniza" + "ción en la nube",
            "backup " + "na nuvem",
            "backup " + "su cloud",
            "multi" + "-device",
        )
        phrases.forEach { phrase ->
            val md = "## Title\n\n```\n$phrase\n```\n"
            assertTrue("Not caught: $phrase", bannedProblems("b", md).isNotEmpty())
        }
    }

    @Test fun sampleBannedWordingInProseOutsideCodeBlocksIsIgnored() {
        // Visual briefs and research notes may name what must stay out of the store text.
        val md = "Do not claim ${"cloud" + " sync"} here.\n\n```\nYour data is stored on your device.\n```\n"
        assertFalse(bannedProblems("p", md).isNotEmpty())
    }
}
