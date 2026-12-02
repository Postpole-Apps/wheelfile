package com.postpole.wheelfile.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.postpole.wheelfile.ads.AdScreen
import com.postpole.wheelfile.ads.AdSlotState
import com.postpole.wheelfile.ads.AdUnits
import com.postpole.wheelfile.ads.AdsConfig
import com.postpole.wheelfile.ads.BannerLoad
import com.postpole.wheelfile.data.VehicleData
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.economy.VehicleStatsCalculator
import com.postpole.wheelfile.ui.garage.GarageActions
import com.postpole.wheelfile.ui.garage.GarageScreen
import com.postpole.wheelfile.ui.garage.GarageUiState
import com.postpole.wheelfile.ui.pro.PAYWALL_PRO_TAG
import com.postpole.wheelfile.ui.pro.PaywallActions
import com.postpole.wheelfile.ui.pro.PaywallScreen
import com.postpole.wheelfile.ui.pro.PaywallState
import com.postpole.wheelfile.ui.theme.Sizes
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import com.postpole.wheelfile.ui.vehicle.VehicleDetailActions
import com.postpole.wheelfile.ui.vehicle.VehicleDetailScreen
import com.postpole.wheelfile.ui.vehicle.VehicleDetailUiState
import com.postpole.wheelfile.ui.vehicle.VehicleTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Banners appear only on Garage (with at least one vehicle) and the History, Documents and Reports tabs
 * (DECISIONS.md items 2-5, spec §5.2). Everything on the never-list is ad-free, and the slot collapses on no fill.
 *
 * Screens that take a banner slot are rendered with a marker in the slot, so the test sees exactly where the app
 * would put an ad. Screens that have no slot parameter at all (forms, Settings, import, paywall...) must not
 * reference the ad composables, which a source check pins down.
 */
@RunWith(RobolectricTestRunner::class)
class AdPlacementTest {
    @get:Rule val rule = createComposeRule()

    private val marker = "AdSlot"
    private val noGarageActions = GarageActions({}, {}, {}, {}, { _, _ -> }, {})

    private fun vehicle() = Vehicle(
        id = 1, name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", createdAt = 1, updatedAt = 1,
    )

    private fun vehicleData(): VehicleData {
        val v = vehicle()
        return VehicleData(v, emptyList(), emptyList(), emptyList(), VehicleStatsCalculator.compute(v, emptyList()))
    }

    private fun garage(state: GarageUiState) = rule.setContent {
        WheelfileTheme(darkTheme = false) {
            GarageScreen(state, noGarageActions, adSlot = { Box(Modifier.testTag(marker)) })
        }
    }

    private fun detail(tab: VehicleTab) = rule.setContent {
        WheelfileTheme(darkTheme = false) {
            VehicleDetailScreen(
                state = VehicleDetailUiState(data = vehicleData(), switcher = listOf(vehicle()), loaded = true),
                actions = VehicleDetailActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}),
                historyAdSlot = { Box(Modifier.testTag("$marker-history")) },
                documentsAdSlot = { Box(Modifier.testTag("$marker-documents")) },
                reportsAdSlot = { Box(Modifier.testTag("$marker-reports")) },
                initialTab = tab,
            )
        }
    }

    // ---- Where a banner is allowed ----

    @Test fun garageWithAVehicle_hasTheBanner() {
        garage(GarageUiState.Content(listOf(vehicleData()), emptyList(), 1))
        rule.onNodeWithTag(marker).assertExists()
    }

    @Test fun emptyAndLoadingGarage_haveNoBanner() {
        garage(GarageUiState.Empty)
        rule.onNodeWithTag(marker).assertDoesNotExist()
    }

    @Test fun loadingGarage_hasNoBanner() {
        garage(GarageUiState.Loading)
        rule.onNodeWithTag(marker).assertDoesNotExist()
    }

    @Test fun overviewTab_hasNoBanner() {
        detail(VehicleTab.OVERVIEW)
        listOf("history", "documents", "reports").forEach { rule.onNodeWithTag("$marker-$it").assertDoesNotExist() }
    }

    @Test fun historyTab_hasExactlyTheHistoryBanner() = onlyBanner(VehicleTab.HISTORY, "history")

    @Test fun documentsTab_hasExactlyTheDocumentsBanner() = onlyBanner(VehicleTab.DOCUMENTS, "documents")

    @Test fun reportsTab_hasExactlyTheReportsBanner() = onlyBanner(VehicleTab.REPORTS, "reports")

    private fun onlyBanner(tab: VehicleTab, expected: String) {
        detail(tab)
        listOf("history", "documents", "reports").forEach {
            val node = rule.onNodeWithTag("$marker-$it")
            if (it == expected) node.assertExists() else node.assertDoesNotExist()
        }
    }

    @Test fun paywall_hasNoBanner() {
        rule.setContent {
            WheelfileTheme(darkTheme = false) {
                PaywallScreen(PaywallState(proPrice = "p", removeAdsPrice = "r"), PaywallActions({}, {}, {}, {}))
            }
        }
        rule.onNodeWithTag(PAYWALL_PRO_TAG).assertExists()
        rule.onNodeWithTag(marker).assertDoesNotExist()
    }

    // ---- The never-list: no ad code at all ----

    private val mainSrc = File("src/main/kotlin/com/postpole/wheelfile")

    private fun usesBannerSlot(file: File): Boolean =
        Regex("\\bAdSlot\\(|\\bAdScreen\\.|InterstitialAd|AdView\\b").containsMatchIn(file.readText())

    @Test fun onlyGarageAndVehicleDetailPlaceBanners() {
        val uses = mainSrc.walkTopDown().filter { it.isFile && it.extension == "kt" && "/ads/" !in it.path }
            .filter(::usesBannerSlot).map { it.name }.toSet()
        // GarageScreen places the Garage banner, VehicleDetailScreen the three tab banners; the preview is debug only.
        assertEquals(setOf("GarageScreen.kt", "VehicleDetailScreen.kt", "AdPreviewScreen.kt"), uses)
    }

    @Test fun neverListScreens_doNotReferenceAds() {
        val neverList = listOf(
            "ui/vehicle/OnboardingScreens.kt", // Welcome, Add vehicle
            "ui/entry/EntryFormScreen.kt", // fill-up and charge
            "ui/entry/RecordFormScreen.kt", // service and expense
            "ui/reminder/RemindersScreen.kt",
            "ui/reminder/ReminderFormScreen.kt",
            "ui/document/DocumentFormScreen.kt",
            "ui/document/DocumentDetail.kt",
            "ui/importer/ImportScreen.kt",
            "ui/settings/SettingsScreen.kt", // Settings, privacy options, export, backup, restore, units, currency
            "ui/pro/ProScreen.kt", // paywall
            "ui/report/PdfReportViewModel.kt", // PDF share
        )
        neverList.forEach { path ->
            val file = File(mainSrc, path)
            assertTrue("$path is missing", file.exists())
            assertTrue("$path must not reference ad code", !usesBannerSlot(file))
        }
    }

    @Test fun interstitialIsOnlyShownFromTheBackToGarageFlow() {
        val callers = mainSrc.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { "onBackToGarage(" in it.readText() }.map { it.name }.toSet()
        assertEquals(setOf("Interstitial.kt", "VehicleDetailViewModel.kt"), callers)
    }

    // ---- Automatic Pro prompt placement walk (#23) ----

    private val day = 24L * 60 * 60 * 1_000
    private val install = 1_700_000_000_000L

    private class PromptWalk(val install: Long, val day: Long) {
        var now = install
        val policy = com.postpole.wheelfile.ads.ProPromptPolicy({ now }, com.postpole.wheelfile.ads.InMemoryProPromptStateStore())
        val config = com.postpole.wheelfile.ads.ProPromptConfig()

        fun sessions(n: Int, atDay: Int) {
            now = install + atDay * day
            repeat(n) { kotlinx.coroutines.runBlocking { policy.startSession(install) } }
        }

        fun qualify(
            trigger: com.postpole.wheelfile.ads.ProPromptTrigger,
            surface: com.postpole.wheelfile.ads.ProPromptSurface,
        ) = kotlinx.coroutines.runBlocking { policy.qualify(trigger, surface) }

        fun decide(
            trigger: com.postpole.wheelfile.ads.ProPromptTrigger,
            access: com.postpole.wheelfile.ads.ProAccess = com.postpole.wheelfile.ads.ProAccess.FREE,
        ) = kotlinx.coroutines.runBlocking { policy.evaluate(trigger, config, access) }
    }

    private val allTriggers = com.postpole.wheelfile.ads.ProPromptTrigger.entries
    private val sheet = com.postpole.wheelfile.ads.ProPromptSurface.SHEET
    private val card = com.postpole.wheelfile.ads.ProPromptSurface.CARD

    @Test fun noAutoPrompt_atLaunch_inSession1_orInDays1to3() {
        val walk = PromptWalk(install, day)
        walk.sessions(1, atDay = 0)
        allTriggers.forEach { walk.qualify(it, sheet) }
        // Session 1 on day 0.
        allTriggers.forEach { assertTrue(!walk.decide(it).shouldShow) }
        // Later sessions inside the first 3 days.
        walk.sessions(3, atDay = 2)
        allTriggers.forEach { assertTrue("$it on day 2", !walk.decide(it).shouldShow) }
    }

    @Test fun autoPrompt_isAllowedAfterDay3AndSession3_forFreeUsers() {
        val walk = PromptWalk(install, day)
        walk.sessions(3, atDay = 4)
        walk.qualify(com.postpole.wheelfile.ads.ProPromptTrigger.SERVICE_LOGGED, sheet)
        assertTrue(walk.decide(com.postpole.wheelfile.ads.ProPromptTrigger.SERVICE_LOGGED).shouldShow)
    }

    @Test fun noAutoPrompt_inAPumpSession() {
        val walk = PromptWalk(install, day)
        walk.sessions(3, atDay = 4)
        walk.policy.onSaved(com.postpole.wheelfile.ads.SaveKind.FILL_UP)
        allTriggers.forEach { walk.qualify(it, sheet) }
        allTriggers.forEach { assertTrue("$it in a pump session", !walk.decide(it).shouldShow) }
    }

    @Test fun noAutoPrompt_inAnInterstitialSession() {
        val walk = PromptWalk(install, day)
        walk.sessions(3, atDay = 4)
        walk.policy.onInterstitialShown()
        allTriggers.forEach { walk.qualify(it, sheet) }
        allTriggers.forEach { assertTrue("$it after an interstitial", !walk.decide(it).shouldShow) }
    }

    @Test fun noAutoPrompt_forProOwners() {
        val walk = PromptWalk(install, day)
        walk.sessions(3, atDay = 4)
        allTriggers.forEach { walk.qualify(it, sheet) }
        allTriggers.forEach {
            val outcome = walk.decide(it, com.postpole.wheelfile.ads.ProAccess.PRO)
            assertTrue("$it for a Pro owner", !outcome.shouldShow)
        }
    }

    @Test fun removeAdsOwners_neverGetASheet_onlyACard() {
        val walk = PromptWalk(install, day)
        walk.sessions(3, atDay = 4)
        allTriggers.forEach { walk.qualify(it, sheet) }
        allTriggers.forEach {
            val outcome = walk.decide(it, com.postpole.wheelfile.ads.ProAccess.REMOVE_ADS)
            assertTrue("$it must not be a sheet for remove_ads", outcome.surface != sheet)
            assertEquals(card, outcome.surface)
        }
    }

    @Test fun autoPromptUi_isOnlyReferencedFromRestPointScreens() {
        val users = mainSrc.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { f -> listOf("ProPromptCard(", "ProPromptSheet(").any { it in f.readText() } }
            .map { it.name }.toSet()
        // The card and sheet are defined in ProPromptUi and hosted by Garage and the vehicle detail tabs only.
        assertEquals(setOf("ProPromptUi.kt", "GarageScreen.kt", "VehicleDetailScreen.kt", "ReportsTab.kt"), users)
    }

    @Test fun neverListScreens_doNotReferenceAutoProPrompts() {
        val neverList = listOf(
            "ui/vehicle/OnboardingScreens.kt",
            "ui/entry/EntryFormScreen.kt",
            "ui/entry/RecordFormScreen.kt",
            "ui/reminder/RemindersScreen.kt",
            "ui/reminder/ReminderFormScreen.kt",
            "ui/document/DocumentFormScreen.kt",
            "ui/document/DocumentDetail.kt",
            "ui/importer/ImportScreen.kt",
            "ui/settings/SettingsScreen.kt",
            "ui/pro/ProScreen.kt",
            "ui/report/PdfReportViewModel.kt",
        )
        neverList.forEach { path ->
            val text = File(mainSrc, path).readText()
            listOf("ProPromptCard", "ProPromptSheet", "ProPromptCoordinator", "onRestPoint").forEach {
                assertTrue("$path must not reference $it", it !in text)
            }
        }
    }

    // ---- Slot behaviour ----

    @Test fun slotCollapsesOnNoFillAndWhenAdsAreHidden() {
        assertEquals(0.dp, AdSlotState.height(allowed = true, load = BannerLoad.NO_FILL))
        assertEquals(0.dp, AdSlotState.height(allowed = false, load = BannerLoad.LOADED))
        assertEquals(Sizes.adSlotTotal, AdSlotState.height(allowed = true, load = BannerLoad.LOADING))
    }

    @Test fun bannersNeedConsentConfigAndNoEntitlement() {
        val c = AdsConfig.DEFAULTS
        assertTrue(AdSlotState.bannersAllowed(canRequestAds = true, config = c, adsHidden = false))
        assertTrue(!AdSlotState.bannersAllowed(canRequestAds = false, config = c, adsHidden = false))
        assertTrue(!AdSlotState.bannersAllowed(canRequestAds = true, config = c, adsHidden = true))
        assertTrue(!AdSlotState.bannersAllowed(canRequestAds = true, config = c.copy(bannerEnabled = false), adsHidden = false))
    }

    @Test fun everyBannerScreenHasItsOwnUnitAndNothingElseDoes() {
        assertEquals(setOf(AdScreen.GARAGE, AdScreen.HISTORY, AdScreen.DOCUMENTS, AdScreen.REPORTS), AdScreen.entries.toSet())
        assertEquals(AdUnits.DEBUG.bannerGarage, AdUnits.current.banner(AdScreen.GARAGE))
    }
}
