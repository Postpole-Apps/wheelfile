package com.postpole.wheelfile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Copy rules of spec §6.2. Scans every strings.xml under the res values folders, the listing text files under `listing/` and the
 * privacy policy draft. The patterns live in one list so the DE/FR/ES strings are checked too.
 *
 * The connectivity word is written as an escaped regex (`\x6c` is the letter L) so the word itself never appears in
 * the repository text.
 */
class CopyRulesTest {
    private val root = File("..")

    /** Turns the `\uXXXX` escapes written in this file into characters (keeps Japanese text out of the source). */
    private fun unescape(s: String) =
        Regex("\\\\u([0-9a-fA-F]{4})").replace(s) { it.groupValues[1].toInt(16).toChar().toString() }

    /** The required positive sentence of values-ja/welcome_body, as escapes. */
    private val JA_WELCOME_BODY =
        "\\u8eca\\u4e21\\u306e\\u8a18\\u9332\\u306f\\u304a\\u4f7f\\u3044\\u306e" +
            "\\u30c7\\u30d0\\u30a4\\u30b9\\u306b\\u4fdd\\u5b58\\u3055\\u308c\\u307e\\u3059\\u3002"
    private val i = RegexOption.IGNORE_CASE

    /** Banned in every language and every scanned text. */
    internal val banned: List<Pair<String, Regex>> = listOf(
        "connectivity word (EN, also used in DE)" to Regex("off\\x6cine", i),
        "connectivity phrase (DE)" to Regex("ohne\\s+(internet|verbindung|netz)|nicht\\s+verbunden", i),
        "connectivity phrase (FR)" to Regex("hors[\\s-]+\\x6cigne|hors\\s+connexion|sans\\s+(connexion|internet)", i),
        "connectivity phrase (ES)" to Regex("sin\\s+(conexi[o\\u00f3]n|internet)|fuera\\s+de\\s+\\x6c[i\\u00ed]nea", i),
        "connectivity phrase (PT)" to Regex(
            "sem\\s+(internet|conex[a\\u00e3]o|rede)|fora\\s+de\\s+\\x6cinha|n[a\\u00e3]o\\s+conectado",
            i,
        ),
        "connectivity phrase (IT)" to Regex(
            "senza\\s+(connessione|internet|rete)|non\\s+connesso|fuori\\s+\\x6cinea",
            i,
        ),
        // Japanese patterns are written as \\uXXXX escapes so the banned words never appear as literal text.
        // Words: the connectivity word / out of range / "no (internet|net|communication|connection) needed" / not connected.
        "connectivity phrase (JA)" to Regex(
            "\\u30aa\\u30d5\\u30e9\\u30a4\\u30f3|\\u5708\\u5916|" +
                "(\\u30a4\\u30f3\\u30bf\\u30fc\\u30cd\\u30c3\\u30c8|\\u30cd\\u30c3\\u30c8|\\u901a\\u4fe1|\\u63a5\\u7d9a)" +
                "(\\u306a\\u3057|\\u4e0d\\u8981)|\\u672a\\u63a5\\u7d9a",
            i,
        ),
        // "no data collected", "data is not collected".
        "no data collected (JA)" to Regex(
            "\\u30c7\\u30fc\\u30bf(\\u306f)?\\u53ce\\u96c6(\\u3057\\u3066)?(\\u3044\\u307e\\u305b\\u3093|\\u3057\\u307e\\u305b\\u3093|\\u306a\\u3057)|" +
                "\\u53ce\\u96c6(\\u3055\\u308c\\u308b)?\\u30c7\\u30fc\\u30bf(\\u306f)?(\\u306a\\u3057|\\u3042\\u308a\\u307e\\u305b\\u3093)",
            i,
        ),
        // "completely private", "100% private".
        "fully private (JA)" to Regex(
            "\\u5b8c\\u5168(\\u306b)?(\\u975e\\u516c\\u958b|\\u30d7\\u30e9\\u30a4\\u30d9\\u30fc\\u30c8)|" +
                "100\\s*%\\s*(\\u975e\\u516c\\u958b|\\u30d7\\u30e9\\u30a4\\u30d9\\u30fc\\u30c8)",
            i,
        ),
        // "no tracking", "zero tracking".
        "tracking claims (JA)" to Regex(
            "(\\u30c8\\u30e9\\u30c3\\u30ad\\u30f3\\u30b0|\\u8ffd\\u8de1)(\\u306a\\u3057|\\u30bc\\u30ed)",
            i,
        ),
        // sync, cloud, family sharing, multi-device.
        "features we do not have (JA)" to Regex(
            "\\u540c\\u671f|\\u30af\\u30e9\\u30a6\\u30c9|\\u30d5\\u30a1\\u30df\\u30ea\\u30fc\\u5171\\u6709|" +
                "\\u5bb6\\u65cf(\\u3068|\\u3067)?(\\u306e)?\\u5171\\u6709|" +
                "\\u8907\\u6570(\\u306e)?(\\u30c7\\u30d0\\u30a4\\u30b9|\\u7aef\\u672b)|" +
                "\\u30de\\u30eb\\u30c1\\u30c7\\u30d0\\u30a4\\u30b9",
            i,
        ),
        "no data collected (IT)" to Regex(
            "nessun\\s+dato\\s+raccolto|non\\s+raccogliamo\\s+(alcun\\s+)?dat[oi]|senza\\s+raccolta\\s+di\\s+dati",
            i,
        ),
        "no data collected (PT)" to Regex(
            "nenhum\\s+dado\\s+(coletado|recolhido)|n[a\\u00e3]o\\s+coletamos\\s+(nenhum\\s+)?dados?|sem\\s+coleta\\s+de\\s+dados",
            i,
        ),
        "no data collected" to Regex("no\\s+data\\s+collected|keine\\s+daten\\s+(erfasst|erhoben|gesammelt)", i),
        "no data collected (FR/ES)" to Regex(
            "aucune\\s+donn[e\\u00e9]e\\s+collect[e\\u00e9]e|no\\s+se\\s+recopilan\\s+datos|ning[u\\u00fa]n\\s+dato\\s+recopilado",
            i,
        ),
        "fully private" to Regex(
            "(100\\s*%|completely)\\s+private|(100\\s*%|vollst[a\\u00e4]ndig|komplett)\\s+privat|" +
                "(100\\s*%|totalement|enti[e\\u00e8]rement)\\s+priv[e\\u00e9]|(100\\s*%|totalmente|completamente)\\s+privad[oa]|" +
                "(100\\s*%|totalmente|completamente|interamente)\\s+privat[oa]",
            i,
        ),
        "tracking claims" to Regex(
            "zero\\s+tracking|no\\s+tracking|kein\\s+tracking|keine\\s+nachverfolgung|z[e\\u00e9]ro\\s+suivi|" +
                "pas\\s+de\\s+suivi|cero\\s+seguimiento|sin\\s+seguimiento|sin\\s+rastreo|" +
                "sem\\s+rastreamento|zero\\s+rastreamento|nenhum\\s+rastreamento|sem\\s+monitoramento|" +
                "nessun\\s+tracciamento|zero\\s+tracciamento|senza\\s+tracciamento|nessun\\s+monitoraggio",
            i,
        ),
        "features we do not have" to Regex(
            "\\b(sync|cloud\\s+backup|family\\s+sharing|share\\s+with\\s+family|multi-?device)\\b|" +
                "synchronisier|synchronisation|cloud-?backup|familienfreigabe|mehrger[a\\u00e4]te|" +
                "sauvegarde\\s+(dans\\s+le\\s+)?cloud|partage\\s+familial|multi-?appareil|" +
                "sincroniz|copia\\s+en\\s+la\\s+nube|compartir\\s+en\\s+familia|multidispositivo|" +
                "backup\\s+(na|em)\\s+nuvem|c[o\\u00f3]pia\\s+de\\s+seguran[c\\u00e7]a\\s+na\\s+nuvem|" +
                "compartilhamento\\s+(em|com)\\s+fam[i\\u00ed]lia|compartilhar\\s+com\\s+a\\s+fam[i\\u00ed]lia|" +
                "v[a\\u00e1]rios\\s+dispositivos|" +
                "sincronizz|backup\\s+(su|nel|in)\\s+cloud|condivisione\\s+(in\\s+|con\\s+la\\s+)?famiglia|" +
                "condividi\\s+con\\s+la\\s+famiglia|pi[u\\u00f9]\\s+dispositivi|multi-?dispositivo",
            i,
        ),
    )

    /** Only banned in paywall strings: promises of Pro features that are not built. */
    private val paywallBanned = Regex(
        "future\\s+pro|coming\\s+soon|demn[a\\u00e4]chst|bald\\s+verf[u\\u00fc]gbar|zuk[u\\u00fc]nftig|" +
            "bient[o\\u00f4]t\\s+disponible|[a\\u00e0]\\s+venir|pr[o\\u00f3]ximamente|muy\\s+pronto|em\\s+breve|futuramente|recursos\\s+futuros|" +
        "prossimamente|presto\\s+disponibile|in\\s+arrivo|a\\s+breve|funzioni\\s+future",
        i,
    )

    private val competitors = Regex("\\b(fuelio|drivvo|acar|simply\\s*auto|fuelly)\\b", i)

    private val languages = listOf("values" to "en", "values-de" to "de", "values-fr" to "fr", "values-es" to "es", "values-it" to "it", "values-pt-rBR" to "pt-BR", "values-ja" to "ja")

    private fun stringsFiles(): List<File> =
        File("src/main/res").listFiles { f -> f.isDirectory && f.name.startsWith("values") }.orEmpty()
            .map { File(it, "strings.xml") }.filter { it.exists() }.sortedBy { it.path }

    private data class Entry(val file: String, val name: String, val text: String)

    private fun entries(file: File): List<Entry> =
        Regex("<string\\s+name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
            .findAll(file.readText()).map { Entry(file.path, it.groupValues[1], it.groupValues[2]) }.toList()

    private fun listingFiles(): List<File> =
        File(root, "listing").walkTopDown().filter { it.isFile && it.extension in setOf("txt", "md") }.toList()

    private fun privacyDraft() = File(root, "docs/privacy-policy-draft.md")

    private fun scannedTexts(): List<Pair<String, String>> =
        stringsFiles().flatMap { f -> entries(f).map { "${it.file}#${it.name}" to it.text } } +
            listingFiles().map { it.path to it.readText() } +
            listOf(privacyDraft().path to privacyDraft().readText())

    @Test fun allLanguagesExist() {
        val dirs = stringsFiles().map { it.parentFile.name }
        assertEquals(languages.map { it.first }.sorted(), dirs.sorted())
    }

    @Test fun bannedPhrasesAppearNowhere() {
        val hits = scannedTexts().flatMap { (where, text) ->
            banned.filter { (_, re) -> re.containsMatchIn(text) }.map { "$where: ${it.first}" }
        }
        assertTrue("Banned copy: $hits", hits.isEmpty())
    }

    @Test fun paywallStringsMakeNoPromisesOfUnbuiltFeatures() {
        val hits = stringsFiles().flatMap { entries(it) }
            .filter { it.name.startsWith("paywall_") || it.name.startsWith("pro_") || it.name.startsWith("reports_locked") }
            .filter { paywallBanned.containsMatchIn(it.text) }
            .map { "${it.file}#${it.name}" }
        assertTrue("Paywall promises: $hits", hits.isEmpty())
    }

    @Test fun noLocaleHasACustomCategoryCountOrLimitString() {
        val customStrings = stringsFiles().flatMap { entries(it) }
            .filter { it.name.startsWith("custom_categor") || it.name == "paywall_pro_feature_categories" }
        assertTrue(customStrings.isNotEmpty())
        assertTrue(customStrings.none { it.name.contains("limit") })
        // No digits at all: a count or "up to N" cap would show up as one.
        val placeholder = Regex("%\\d+\\$[sd]")
        val withNumbers = customStrings.filter { e -> placeholder.replace(e.text, "").any { it.isDigit() } }
            .map { "${it.file}#${it.name}" }
        assertTrue("Count in custom category copy: $withNumbers", withNumbers.isEmpty())
        // The keys exist in all four locales.
        val perLocale = stringsFiles().map { f -> entries(f).map { it.name }.filter { it.startsWith("custom_categor") }.toSet() }
        assertEquals(1, perLocale.toSet().size)
    }

    @Test fun competitorNamesAreNotInAppOrInAppLabels() {
        val hits = stringsFiles().flatMap { entries(it) }.filter { competitors.containsMatchIn(it.text) }
            .map { "${it.file}#${it.name}" }
        assertTrue("Competitor names in strings (D3: neutral in-app labels): $hits", hits.isEmpty())
    }

    @Test fun competitorNamesAreNotInTitleOrShortDescription() {
        val listing = File(root, "listing/en-US")
        val title = File(listing, "title.txt").readText()
        val short = File(listing, "short-description.txt").readText()
        assertTrue(!competitors.containsMatchIn(title))
        assertTrue(!competitors.containsMatchIn(short))
    }

    @Test fun listingFieldsRespectPlayLimits() {
        val listing = File(root, "listing/en-US")
        assertEquals("Wheelfile: Car Maintenance Log", File(listing, "title.txt").readText().trim())
        assertTrue(File(listing, "title.txt").readText().trim().length <= 30)
        assertTrue(File(listing, "short-description.txt").readText().trim().length <= 80)
        assertTrue(File(listing, "full-description.txt").readText().trim().length <= 4000)
    }

    @Test fun listingTextsCarryNoPricesOrAdFreeClaims() {
        val bad = Regex("[\\$\\u20AC\\u00A3\\u20B9]|\\bno\\s+ads\\b|ad-?free", i)
        listingFiles().forEach { assertTrue("${it.path} has a price or ad-free claim", !bad.containsMatchIn(it.readText())) }
    }

    @Test fun requiredPositiveSentence_en() {
        val en = File("src/main/res/values/strings.xml").readText()
        assertTrue(
            "Your vehicle logs are stored on your device." in en || "Your data stays on your device." in en,
        )
        val welcome = entries(File("src/main/res/values/strings.xml")).first { it.name == "welcome_body" }
        assertEquals("Your vehicle logs are stored on your device.", welcome.text)
    }

    @Test fun requiredPositiveSentence_translated() {
        val expected = mapOf(
            "values-de" to "Deine Fahrzeugprotokolle werden auf deinem Gerät gespeichert.",
            "values-fr" to "Vos journaux de véhicule sont stockés sur votre appareil.",
            "values-es" to "Tus registros del vehículo se guardan en tu dispositivo.",
            "values-it" to "I registri dei tuoi veicoli sono salvati sul tuo dispositivo.",
            "values-pt-rBR" to "Seus registros do veículo ficam armazenados no seu dispositivo.",
            "values-ja" to unescape(JA_WELCOME_BODY),
        )
        expected.forEach { (dir, sentence) ->
            val welcome = entries(File("src/main/res/$dir/strings.xml")).first { it.name == "welcome_body" }
            assertEquals(dir, sentence, welcome.text)
        }
    }

    @Test fun everyTranslationHasTheSamePlaceholdersAsEnglish() {
        val en = entries(File("src/main/res/values/strings.xml")).associateBy { it.name }
        val placeholder = Regex("%(\\d+\\$)?[sdf]")
        val problems = mutableListOf<String>()
        stringsFiles().filter { it.parentFile.name != "values" }.forEach { f ->
            entries(f).forEach { t ->
                val source = en[t.name] ?: run { problems += "${f.path}#${t.name}: unknown key"; return@forEach }
                val a = placeholder.findAll(source.text).map { it.value }.sorted().toList()
                val b = placeholder.findAll(t.text).map { it.value }.sorted().toList()
                if (a != b) problems += "${f.path}#${t.name}: $a vs $b"
            }
        }
        assertTrue("Placeholder mismatch: $problems", problems.isEmpty())
    }

    @Test fun everyTranslatableStringIsTranslatedInDeFrEsItPtBr() {
        val english = File("src/main/res/values/strings.xml").readText()
        val names = Regex("<string\\s+name=\"([^\"]+)\"(?![^>]*translatable=\"false\")[^>]*>").findAll(english)
            .map { it.groupValues[1] }.toSet()
        listOf("values-de", "values-fr", "values-es", "values-it", "values-pt-rBR", "values-ja").forEach { dir ->
            val have = entries(File("src/main/res/$dir/strings.xml")).map { it.name }.toSet()
            assertEquals("$dir is missing: ${names - have}", emptySet<String>(), names - have)
        }
    }

    // --- Automatic Pro prompt strings (#23): strings_pro_auto.xml in en, de, fr, es ---

    private val autoDirs = languages.map { it.first }

    private fun autoFile(dir: String) = File("src/main/res/$dir/strings_pro_auto.xml")

    /** Strings and every plural item, by resource name. */
    private fun autoTexts(dir: String): List<Pair<String, String>> {
        val xml = autoFile(dir).readText().replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
        val strings = Regex("<string\\s+name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
            .findAll(xml).map { it.groupValues[1] to it.groupValues[2] }
        val items = Regex("<plurals\\s+name=\"([^\"]+)\"[^>]*>(.*?)</plurals>", RegexOption.DOT_MATCHES_ALL).findAll(xml)
            .flatMap { p ->
                Regex("<item[^>]*>(.*?)</item>", RegexOption.DOT_MATCHES_ALL).findAll(p.groupValues[2])
                    .map { p.groupValues[1] to it.groupValues[1] }
            }
        return (strings + items).toList()
    }

    private val urgencyAndAds = Regex(
        // Countdowns, "limited time", "% off" and any mention of ads, in en / de / fr / es.
        "countdown|count\\s*down|limited[\\s-]+time|time[\\s-]+limited|\\d+\\s*%|%\\s*off|percent\\s+off|discount|\\bsale\\b|" +
            "hurry|last\\s+chance|expires|ends\\s+(today|soon)|" +
            "\\bads?\\b|advert|ad-?free|" +
            "werbung|werbefrei|zeitlich\\s+begrenzt|nur\\s+f[u\\u00fc]r\\s+kurze|rabatt|angebot|" +
            "publicit|annonce|offre\\s+limit|dur[e\\u00e9]e\\s+limit|temps\\s+limit|r[e\\u00e9]duction|remise|promo|" +
            "anuncio|publicidad|tiempo\\s+limitado|oferta|descuento|por\\s+tiempo|" +
            "an[u\\u00fa]ncio|propaganda|publicidade|desconto|promo[c\\u00e7]|tempo\\s+limitado|contagem\\s+regressiva|" +
            "annunci|pubblicit|sconto|offerta|promozion|tempo\\s+limitato|conto\\s+alla\\s+rovescia|affrettati|ultima\\s+occasione|" +
            // Japanese: ads, discount, limited time, sale, "only now", countdown.
            "\\u5e83\\u544a|\\u5272\\u5f15|\\u671f\\u9593\\u9650\\u5b9a|\\u30bb\\u30fc\\u30eb|\\u4eca\\u3060\\u3051|" +
            "\\u30ab\\u30a6\\u30f3\\u30c8\\u30c0\\u30a6\\u30f3",
        i,
    )

    @Test fun autoPromptStringsExistInAllFourLanguagesWithTheSameKeys() {
        val en = autoTexts("values").map { it.first }.toSet()
        autoDirs.forEach { dir ->
            assertTrue("$dir has no strings_pro_auto.xml", autoFile(dir).exists())
            assertEquals(dir, en, autoTexts(dir).map { it.first }.toSet())
        }
    }

    @Test fun autoPromptStringsHaveNoCountdownLimitedTimeDiscountOrAdMentions() {
        val hits = autoDirs.flatMap { dir ->
            autoTexts(dir).filter { urgencyAndAds.containsMatchIn(it.second) }.map { "$dir#${it.first}: ${it.second}" }
        }
        assertTrue("Urgency or ad copy in automatic prompt strings: $hits", hits.isEmpty())
    }

    @Test fun autoPromptStringsPassTheSharedBannedPhraseList() {
        val hits = autoDirs.flatMap { dir ->
            autoTexts(dir).flatMap { (name, text) ->
                banned.filter { (_, re) -> re.containsMatchIn(text) }.map { "$dir#$name: ${it.first}" }
            }
        }
        assertTrue("Banned copy: $hits", hits.isEmpty())
    }

    @Test fun autoPromptTranslationsKeepThePlaceholdersAndAreMarkedForNativeReview() {
        val placeholder = Regex("%(\\d+\\$)?[sdf]")
        val en = autoTexts("values").groupBy({ it.first }, { it.second })
        listOf("values-de", "values-fr", "values-es", "values-it", "values-pt-rBR", "values-ja").forEach { dir ->
            assertTrue("$dir must be marked NEEDS NATIVE REVIEW", "NEEDS NATIVE REVIEW" in autoFile(dir).readText())
            autoTexts(dir).forEach { (name, text) ->
                val expected = placeholder.findAll(en.getValue(name).first()).map { it.value }.sorted().toList()
                val actual = placeholder.findAll(text).map { it.value }.sorted().toList()
                assertEquals("$dir#$name", expected, actual)
            }
        }
    }

    @Test fun autoPromptPriceIsOnlyInTheCtaAndTheNoPriceCtaHasNone() {
        autoDirs.forEach { dir ->
            val texts = autoTexts(dir).toMap()
            assertTrue("$dir CTA needs the price placeholder", "%1\$s" in texts.getValue("pro_auto_cta"))
            assertTrue("$dir no-price CTA must not carry a price", "%" !in texts.getValue("pro_auto_cta_no_price"))
            texts.filterKeys { it != "pro_auto_cta" }.forEach { (name, text) ->
                assertTrue("$dir#$name must not hold a price", "%1\$s" !in text)
            }
        }
    }

    @Test fun ptBrListingRespectsPlayLimitsAndCopyRules() {
        val md = File(root, "docs/aso/listing-pt-BR.md").readText(Charsets.UTF_8)
        val blocks = Regex("```\\n(.*?)\\n```", RegexOption.DOT_MATCHES_ALL).findAll(md).map { it.groupValues[1] }.toList()
        assertEquals("title, short description, full description", 3, blocks.size)
        val (title, short, full) = blocks
        assertTrue("title ${title.length}", title.length <= 30)
        assertTrue("short ${short.length}", short.length <= 80)
        assertTrue("full ${full.length}", full.length <= 4000)
        assertTrue(!competitors.containsMatchIn(title) && !competitors.containsMatchIn(short))
        val hits = banned.filter { (_, re) -> re.containsMatchIn(md) }.map { it.first }
        assertTrue("Banned copy in pt-BR listing: $hits", hits.isEmpty())
        assertTrue(!Regex("[\\$\\u20AC\\u00A3\\u20B9]|sem\\s+an[u\\u00fa]ncios", i).containsMatchIn(full))
    }

    @Test fun itListingRespectsPlayLimitsAndCopyRules() {
        val md = File(root, "docs/aso/listing-it-IT.md").readText(Charsets.UTF_8)
        val blocks = Regex("```\\n(.*?)\\n```", RegexOption.DOT_MATCHES_ALL).findAll(md).map { it.groupValues[1] }.toList()
        assertEquals("title, short description, full description", 3, blocks.size)
        val (title, short, full) = blocks
        assertTrue("title ${title.length}", title.length <= 30)
        assertTrue("short ${short.length}", short.length <= 80)
        assertTrue("full ${full.length}", full.length <= 4000)
        assertTrue(!competitors.containsMatchIn(title) && !competitors.containsMatchIn(short))
        assertTrue("NEEDS NATIVE REVIEW" in md)
        val hits = banned.filter { (_, re) -> re.containsMatchIn(md) }.map { it.first }
        assertTrue("Banned copy in it-IT listing: $hits", hits.isEmpty())
        assertTrue(!Regex("[\\$\\u20AC\\u00A3\\u20B9]|senza\\s+annunci", i).containsMatchIn(full))
    }

    @Test fun jaListingRespectsPlayLimitsAndCopyRules() {
        val md = File(root, "docs/aso/listing-ja-JP.md").readText(Charsets.UTF_8)
        val blocks = Regex("```\\n(.*?)\\n```", RegexOption.DOT_MATCHES_ALL).findAll(md).map { it.groupValues[1] }.toList()
        assertEquals("title, short description, full description", 3, blocks.size)
        val (title, short, full) = blocks
        // Play counts characters; every Japanese character here is one UTF-16 unit.
        assertTrue("title ${title.length}", title.length <= 30)
        assertTrue("short ${short.length}", short.length <= 80)
        assertTrue("full ${full.length}", full.length <= 4000)
        assertTrue(!competitors.containsMatchIn(title) && !competitors.containsMatchIn(short))
        assertTrue("NEEDS NATIVE REVIEW" in md)
        val hits = banned.filter { (_, re) -> re.containsMatchIn(md) }.map { it.first }
        assertTrue("Banned copy in ja-JP listing: $hits", hits.isEmpty())
        // No price symbols (incl. yen) and no "no ads" claim (広告なし / 広告なしで).
        assertTrue(!Regex("[\\$\\u20AC\\u00A3\\u20B9\\u00A5\\uFFE5]|\\u5e83\\u544a(\\u306a\\u3057|\\u4e0d\\u8981)", i).containsMatchIn(full))
    }

    @Test fun japaneseBannedPatternsCatchTheJapaneseWording() {
        // Built from escapes so the banned words never appear as literal text in the repository.
        val phrases = listOf(
            "\\u30aa\\u30d5\\u30e9\\u30a4\\u30f3", // the connectivity word
            "\\u30a4\\u30f3\\u30bf\\u30fc\\u30cd\\u30c3\\u30c8\\u4e0d\\u8981", // no internet needed
            "\\u30c7\\u30fc\\u30bf\\u53ce\\u96c6\\u306a\\u3057", // no data collection
            "\\u5b8c\\u5168\\u30d7\\u30e9\\u30a4\\u30d9\\u30fc\\u30c8", // completely private
            "\\u30c8\\u30e9\\u30c3\\u30ad\\u30f3\\u30b0\\u30bc\\u30ed", // zero tracking
            "\\u30af\\u30e9\\u30a6\\u30c9\\u30d0\\u30c3\\u30af\\u30a2\\u30c3\\u30d7", // cloud backup
            "\\u30c7\\u30fc\\u30bf\\u306e\\u540c\\u671f", // sync
            "\\u30d5\\u30a1\\u30df\\u30ea\\u30fc\\u5171\\u6709", // family sharing
            "\\u8907\\u6570\\u306e\\u30c7\\u30d0\\u30a4\\u30b9", // multiple devices
            "\\u30de\\u30eb\\u30c1\\u30c7\\u30d0\\u30a4\\u30b9", // multi-device
        ).map(::unescape)
        phrases.forEach { phrase ->
            assertTrue("Not caught: $phrase", banned.any { (_, re) -> re.containsMatchIn(phrase) })
        }
        // The required positive sentence must stay allowed.
        val allowed = unescape(JA_WELCOME_BODY)
        assertTrue(banned.none { (_, re) -> re.containsMatchIn(allowed) })
    }

    @Test fun italianBannedPatternsCatchTheItalianWording() {
        // Built from escapes so the banned words never appear as literal text in the repository.
        val phrases = listOf(
            "fuori linea",
            "senza connessione",
            "sincronizzazione",
            "backup su cloud",
            "condivisione in famiglia",
            "più dispositivi",
        )
        phrases.forEach { phrase ->
            assertTrue("Not caught: $phrase", banned.any { (_, re) -> re.containsMatchIn(phrase) })
        }
        assertTrue(banned.none { (_, re) -> re.containsMatchIn("I tuoi dati restano sul tuo dispositivo.") })
    }

    @Test fun noConnectivityWordAnywhereInTheRepository() {
        val skip = setOf("build", ".git", ".gradle", ".idea", "node_modules")
        val re = banned.first().second
        val hits = root.walkTopDown()
            .onEnter { it.name !in skip }
            .filter { it.isFile && it.extension in setOf("kt", "kts", "xml", "md", "txt", "yml", "yaml", "json", "pro") }
            .filter { re.containsMatchIn(it.readText()) }
            .map { it.path }.toList()
        assertTrue("Connectivity word found in: $hits", hits.isEmpty())
    }
}
