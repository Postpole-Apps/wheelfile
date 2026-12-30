package com.postpole.wheelfile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.text.Normalizer

/**
 * Store text limits and wording for the drafts in `docs/aso/`.
 *
 * Reads every `listing-*.md` and `screenshot-captions.md` and checks, on the text inside the code blocks (the
 * paste-ready fields; the notes around them quote banned words on purpose):
 *  - title <= 30, short description <= 80, full description <= 4000 characters;
 *  - captions <= 40 characters;
 *  - the count written next to each heading matches the real count (Python `len()` on the NFC string);
 *  - none of the banned-wording patterns of [CopyRulesTest], plus a few cloud-style words for every language.
 *
 * The checks are plain functions over a string, so each failing case is tested with an in-memory sample.
 */
class AsoLimitsTest {
    private val root = File("..")
    private val asoDir = File(root, "docs/aso")
    private val fence = Regex("```\\n(.*?)\\n```", RegexOption.DOT_MATCHES_ALL)

    /** Length as Python `len()` gives it: code points of the NFC form. */
    private fun len(s: String): Int {
        val nfc = Normalizer.normalize(s, Normalizer.Form.NFC)
        return nfc.codePointCount(0, nfc.length)
    }

    /** The real patterns of [CopyRulesTest] (a private list there, so read it instead of copying it). */
    @Suppress("UNCHECKED_CAST")
    private val copyRulesPatterns: List<Pair<String, Regex>> =
        CopyRulesTest::class.java.getDeclaredField("banned").let {
            it.isAccessible = true
            it.get(CopyRulesTest()) as List<Pair<String, Regex>>
        }

    /** Wording the issue bans in every language, on top of [CopyRulesTest]: cloud and sync. */
    private val extraPatterns: List<Pair<String, Regex>> = listOf(
        "cloud wording" to Regex(
            "\\bcloud\\b|\\bnuage\\b|\\bnube\\b|\\bnuvem\\b|\\bwolke\\b|\\bsync\\b|\\u30af\\u30e9\\u30a6\\u30c9",
            RegexOption.IGNORE_CASE,
        ),
    )

    private val patterns = copyRulesPatterns + extraPatterns

    private val competitors = Regex("\\b(fuelio|drivvo|acar|simply\\s*auto|fuelly)\\b", RegexOption.IGNORE_CASE)

    private fun bannedHits(md: String): List<String> {
        val blocks = fence.findAll(md).map { it.groupValues[1] }.toList()
        return patterns.filter { (_, re) -> blocks.any { re.containsMatchIn(it) } }.map { it.first }
    }

    private val listingField =
        Regex("^## (Title|Short description|Full description)([^\\n]*)\\n\\n```\\n(.*?)\\n```", setOf(RegexOption.MULTILINE, RegexOption.DOT_MATCHES_ALL))
    private val headingCount = Regex("\\((\\d+)/(\\d+)")

    /** Problems of one listing file. Empty means fine. */
    private fun listingProblems(name: String, md: String): List<String> {
        val fields = listingField.findAll(md).associate { it.groupValues[1] to (it.groupValues[2] to it.groupValues[3]) }
        val problems = mutableListOf<String>()
        val limits = mapOf("Title" to 30, "Short description" to 80, "Full description" to 4000)
        limits.forEach { (field, limit) ->
            val (heading, text) = fields[field] ?: run { problems += "$name: no $field block"; return@forEach }
            val actual = len(text)
            if (actual > limit) problems += "$name: $field is $actual, limit $limit"
            val stated = headingCount.find(heading)?.groupValues?.get(1)?.toInt()
            // Some older drafts give only the limit for the full description; a stated "N/M" count must be right.
            if (stated == null) {
                if (field != "Full description") problems += "$name: $field heading has no count"
            } else if (stated != actual) problems += "$name: $field heading says $stated, real count is $actual"
        }
        fields["Title"]?.let { if (competitors.containsMatchIn(it.second)) problems += "$name: competitor name in title" }
        fields["Short description"]?.let { if (competitors.containsMatchIn(it.second)) problems += "$name: competitor name in short description" }
        bannedHits(md).forEach { problems += "$name: banned wording ($it)" }
        return problems
    }

    private val captionBlock = Regex("^#{2,4} [^\\n]*\\((\\d+)/40\\)\\n\\n```\\n(.*?)\\n```", setOf(RegexOption.MULTILINE, RegexOption.DOT_MATCHES_ALL))

    /** Problems of the captions file: every caption <= 40, every stated count right, banned wording. */
    private fun captionProblems(name: String, md: String): List<String> {
        val problems = mutableListOf<String>()
        captionBlock.findAll(md).forEach { m ->
            val stated = m.groupValues[1].toInt()
            val text = m.groupValues[2]
            val actual = len(text)
            if (actual > 40) problems += "$name: caption \"$text\" is $actual, limit 40"
            if (stated != actual) problems += "$name: caption \"$text\" says $stated, real count is $actual"
            if (competitors.containsMatchIn(text)) problems += "$name: competitor name in caption \"$text\""
        }
        bannedHits(md).forEach { problems += "$name: banned wording ($it)" }
        return problems
    }

    private fun listings() = asoDir.listFiles { f -> f.name.startsWith("listing-") && f.extension == "md" }.orEmpty().sortedBy { it.name }

    // --- The real files ---

    @Test fun everyListingFileIsWithinPlayLimitsAndCopyRules() {
        val files = listings()
        val names = files.map { it.name }
        listOf("en-US", "it-IT", "pt-BR", "ja-JP", "de-DE", "fr-FR", "es-ES").forEach {
            assertTrue("listing-$it.md missing, found $names", "listing-$it.md" in names)
        }
        val problems = files.flatMap { listingProblems(it.name, it.readText(Charsets.UTF_8)) }
        assertTrue("Listing problems:\n${problems.joinToString("\n")}", problems.isEmpty())
    }

    @Test fun newListingsAreMarkedForNativeReview() {
        listOf("de-DE", "fr-FR", "es-ES").forEach {
            val md = File(asoDir, "listing-$it.md").readText(Charsets.UTF_8)
            assertTrue("$it: NEEDS NATIVE REVIEW must be near the top", "NEEDS NATIVE REVIEW" in md.lines().take(3).joinToString("\n"))
        }
    }

    @Test fun spanishListingSaysEs419CanReuseIt() {
        assertTrue("es-419" in File(asoDir, "listing-es-ES.md").readText(Charsets.UTF_8))
    }

    @Test fun captionsFileIsWithinLimitsAndCopyRules() {
        val md = File(asoDir, "screenshot-captions.md").readText(Charsets.UTF_8)
        val problems = captionProblems("screenshot-captions.md", md)
        assertTrue("Caption problems:\n${problems.joinToString("\n")}", problems.isEmpty())
    }

    @Test fun captionsExistInEveryShippedLanguageForAllEightScreens() {
        val md = File(asoDir, "screenshot-captions.md").readText(Charsets.UTF_8)
        assertEquals("English captions", 8, captionBlock.findAll(md.substringBefore("\n## Translated captions")).count())
        val translated = md.substringAfter("\n## Translated captions").substringBefore("\n## Order and counts")
        val sections = translated.split("\n### ").drop(1)
        assertEquals(listOf("de-DE", "fr-FR", "es-ES", "it-IT", "pt-BR", "ja-JP"), sections.map { it.lineSequence().first().trim() })
        sections.forEach { assertEquals(it.lineSequence().first(), 8, captionBlock.findAll(it).count()) }
    }

    // --- In-memory samples: each failing case must be caught ---

    private fun sampleListing(title: String, short: String, titleCount: Int = len(title), shortCount: Int = len(short)) =
        "## Title ($titleCount/30 chars)\n\n```\n$title\n```\n\n" +
            "## Short description ($shortCount/80 chars)\n\n```\n$short\n```\n\n" +
            "## Full description (10/4000 chars)\n\n```\nFull text.\n```\n"

    @Test fun sampleGoodListingPasses() {
        assertEquals(emptyList<String>(), listingProblems("ok", sampleListing("Wheelfile: Diario", "Registra repostajes.")))
    }

    @Test fun sampleTitleOver30Fails() {
        val title = "Wheelfile: Diario del coche y más" // 33
        assertEquals(33, len(title))
        val problems = listingProblems("t", sampleListing(title, "Short."))
        assertTrue(problems.toString(), problems.any { "Title is 33, limit 30" in it })
    }

    @Test fun sampleShortDescriptionOver80Fails() {
        val short = "a".repeat(81)
        val problems = listingProblems("s", sampleListing("Wheelfile", short))
        assertTrue(problems.toString(), problems.any { "Short description is 81, limit 80" in it })
    }

    @Test fun sampleWrongStatedCountFails() {
        val problems = listingProblems("c", sampleListing("Wheelfile", "Short.", titleCount = 12))
        assertTrue(problems.toString(), problems.any { "Title heading says 12, real count is 9" in it })
    }

    @Test fun sampleCountUsesNfcCodePoints() {
        // "e" + combining acute is two chars in UTF-16 but one after NFC, like Python len() on the NFC string.
        assertEquals(1, len("é"))
        // An emoji is one code point, two UTF-16 units.
        assertEquals(1, len("🚗"))
    }

    @Test fun sampleBannedWordingInAListingFails() {
        listOf(
            "Alles ohne Internet nutzbar.", // DE connectivity phrase
            "Sauvegarde cloud de vos données.", // cloud wording
            "Sincronización entre dispositivos.", // sync wording
            "Your cloud backup, always.",
            "Fuel log with multi-device use.",
        ).forEach { line ->
            val md = sampleListing("Wheelfile", "Short.").replace("Full text.", line)
            val problems = listingProblems("b", md)
            assertTrue("$line -> $problems", problems.any { "banned wording" in it })
        }
    }

    @Test fun sampleCompetitorNameInTitleFails() {
        val problems = listingProblems("n", sampleListing("Fuelio import", "Short."))
        assertTrue(problems.toString(), problems.any { "competitor name in title" in it })
    }

    @Test fun sampleBannedWordingOutsideCodeBlocksIsAllowed() {
        // The notes around the blocks may quote banned words, as the English caption notes do.
        val md = "Notes: never claim cloud sync.\n\n" + sampleListing("Wheelfile", "Short.")
        assertEquals(emptyList<String>(), listingProblems("notes", md))
    }

    private fun sampleCaption(text: String, count: Int = len(text)) = "## 1. Garage ($count/40)\n\n```\n$text\n```\n"

    @Test fun sampleCaptionOver40Fails() {
        val text = "x".repeat(41)
        val problems = captionProblems("cap", sampleCaption(text))
        assertTrue(problems.toString(), problems.any { "is 41, limit 40" in it })
    }

    @Test fun sampleCaptionWithWrongCountFails() {
        val problems = captionProblems("cap", sampleCaption("Your garage", count = 5))
        assertTrue(problems.toString(), problems.any { "says 5, real count is 11" in it })
    }

    @Test fun sampleCaptionWithBannedWordingFails() {
        val problems = captionProblems("cap", sampleCaption("Sync across devices"))
        assertTrue(problems.toString(), problems.any { "banned wording" in it })
    }

    @Test fun sampleGoodCaptionPasses() {
        assertEquals(emptyList<String>(), captionProblems("cap", sampleCaption("Your garage, at a glance")))
    }
}
