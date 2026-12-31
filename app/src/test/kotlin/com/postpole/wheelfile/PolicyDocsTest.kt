package com.postpole.wheelfile

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Ties `docs/merged-manifest.md` and `docs/data-safety.md` (copied into Play Console by the owner) to what the app
 * really declares. Reads repository files only; the docs folder comes from the `wheelfile.docsDir` test property set in
 * `app/build.gradle.kts`.
 */
@RunWith(RobolectricTestRunner::class)
class PolicyDocsTest {
    private fun doc(name: String): String {
        val dir = System.getProperty("wheelfile.docsDir")
        assertTrue(
            "Test property wheelfile.docsDir is not set; run the test through Gradle (app/build.gradle.kts sets it).",
            !dir.isNullOrBlank(),
        )
        val file = File(dir, name)
        assertTrue("Policy document not found: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    /** Permissions in the merged manifest of the build under test (the debug variant). */
    private fun declared(): Set<String> {
        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        return info.requestedPermissions.orEmpty().toSet()
    }

    @Test fun mergedManifestDocListsExactlyTheDeclaredPermissions() {
        val diff = PolicyDocParsing.comparePermissions(declared(), doc("merged-manifest.md"), context.packageName)
        assertTrue(
            "docs/merged-manifest.md is out of step with the merged manifest. " +
                "Declared but not documented: ${diff.missing}. Documented but not declared: ${diff.extra}.",
            diff.isClean,
        )
    }

    @Test fun adIdIsListedAndNeverMarkedRemoved() {
        val md = doc("merged-manifest.md")
        assertTrue("AD_ID is not declared by the manifest", PolicyDocParsing.AD_ID in declared())
        assertTrue("merged-manifest.md must list ${PolicyDocParsing.AD_ID}", PolicyDocParsing.adIdRow(md) != null)
        assertTrue("merged-manifest.md marks AD_ID as removed", !PolicyDocParsing.adIdMarkedRemoved(md))
        assertTrue("data-safety.md must mention AD_ID", "AD_ID" in doc("data-safety.md"))
    }

    @Test fun dataSafetyNamesTheGa4AndCrashlyticsDataTypesAndKeepsLogsOnDevice() {
        val md = doc("data-safety.md")
        val missing = PolicyDocParsing.requiredDataTypes.filterNot { md.contains(it, ignoreCase = true) }
        assertTrue("data-safety.md no longer names these collected data types: $missing", missing.isEmpty())
        assertTrue("data-safety.md must name Crashlytics and GA4", "Crashlytics" in md && "GA4" in md)
        assertTrue(
            "data-safety.md must state that vehicle logs stay on the device",
            PolicyDocParsing.vehicleLogsStayOnDevice.containsMatchIn(md),
        )
    }

    @Test fun policyDocsCarryNoBannedConnectivityWording() {
        // The connectivity patterns of CopyRulesTest (the other banned lists are marketing-copy rules; data-safety.md
        // legitimately says that cloud backup is excluded).
        val banned = CopyRulesTest().banned.filter { it.first.startsWith("connectivity") }
        assertTrue(banned.isNotEmpty())
        val hits = listOf("merged-manifest.md", "data-safety.md").flatMap { name ->
            val text = doc(name)
            banned.filter { (_, re) -> re.containsMatchIn(text) }.map { "$name: ${it.first}" }
        }
        assertTrue("Banned copy in policy documents: $hits", hits.isEmpty())
    }

    // --- Parsing helper, on small in-memory samples ---

    private val sample = """
        # Sample
        ## Permissions
        | Permission | From | Why |
        |---|---|---|
        | `INTERNET` | app | x |
        | `com.google.android.gms.permission.AD_ID` | app | Kept ON (never remove) |
        | `<package>.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | core | x |
        | `WAKE_LOCK` | lib | listed but not declared |

        ## Other
        | `android.permission.FOREGROUND_SERVICE` | not a permission row |
    """.trimIndent()

    @Test fun parserReportsMissingExtraAndMatchingPermissions() {
        val declared = setOf(
            "android.permission.INTERNET", // matching
            "com.google.android.gms.permission.AD_ID", // matching
            "com.example.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION", // matching via <package>
            "android.permission.POST_NOTIFICATIONS", // missing from the doc
        )
        val diff = PolicyDocParsing.comparePermissions(declared, sample, "com.example.app")
        assertEquals(setOf("android.permission.POST_NOTIFICATIONS"), diff.missing)
        assertEquals(setOf("android.permission.WAKE_LOCK"), diff.extra)
        assertTrue(!diff.isClean)
    }

    @Test fun parserIgnoresRowsOutsideThePermissionsSection() {
        assertTrue("android.permission.FOREGROUND_SERVICE" !in PolicyDocParsing.documentedPermissions(sample, "p"))
    }

    @Test fun parserDetectsAdIdRemoval() {
        assertTrue(!PolicyDocParsing.adIdMarkedRemoved(sample))
        val removed = "| `com.google.android.gms.permission.AD_ID` | app | removed with tools:node=\"remove\" |"
        assertTrue(PolicyDocParsing.adIdMarkedRemoved(removed))
        assertEquals(null, PolicyDocParsing.adIdRow("| `INTERNET` | app | x |"))
    }
}

/** Reads the permission table of `merged-manifest.md`. */
internal object PolicyDocParsing {
    const val AD_ID = "com.google.android.gms.permission.AD_ID"

    /** Data types the app collects through GA4 and Crashlytics (names as in the Play Console Data safety form). */
    val requiredDataTypes = listOf("App interactions", "Crash logs", "Diagnostics", "Device or other IDs")

    val vehicleLogsStayOnDevice = Regex(
        "vehicle logs[^|]*?stored\\s+on\\s+the\\s+device[^|]*?not\\s+collected",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )

    data class Diff(val missing: Set<String>, val extra: Set<String>) {
        val isClean get() = missing.isEmpty() && extra.isEmpty()
    }

    /** Backticked names in the first column of the "## Permissions" table, expanded to full permission names. */
    fun documentedPermissions(markdown: String, packageName: String): Set<String> {
        val lines = markdown.lines().dropWhile { it.trim() != "## Permissions" }.drop(1).takeWhile { !it.startsWith("## ") }
        return lines.filter { it.trimStart().startsWith("|") }
            .map { it.trim().trim('|').split('|').first() }
            .flatMap { cell -> Regex("`([^`]+)`").findAll(cell).map { it.groupValues[1] }.toList() }
            .map { name ->
                when {
                    name.startsWith("<package>.") -> packageName + name.removePrefix("<package>")
                    '.' in name -> name
                    else -> "android.permission.$name"
                }
            }.toSet()
    }

    fun comparePermissions(declared: Set<String>, markdown: String, packageName: String): Diff {
        val documented = documentedPermissions(markdown, packageName)
        return Diff(missing = declared - documented, extra = documented - declared)
    }

    fun adIdRow(markdown: String): String? =
        markdown.lines().firstOrNull { it.trimStart().startsWith("|") && AD_ID in it }

    /** True when the AD_ID row says removed / the remove node marker. "never remove(d)" and "not removed" are fine. */
    fun adIdMarkedRemoved(markdown: String): Boolean {
        val row = adIdRow(markdown) ?: return false
        val cleaned = row.replace(Regex("(never|not|without)\\s+remov\\w*", RegexOption.IGNORE_CASE), "")
        return Regex("remov", RegexOption.IGNORE_CASE).containsMatchIn(cleaned)
    }
}
