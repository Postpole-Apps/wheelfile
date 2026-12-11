package com.postpole.wheelfile.ui

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.R
import com.postpole.wheelfile.ads.ProPromptTrigger
import com.postpole.wheelfile.ui.pro.PAYWALL_PRO_TAG
import com.postpole.wheelfile.ui.pro.PAYWALL_SAMPLE_TAG
import com.postpole.wheelfile.ui.pro.PaywallActions
import com.postpole.wheelfile.ui.pro.PaywallScreen
import com.postpole.wheelfile.ui.pro.PaywallState
import com.postpole.wheelfile.ui.pro.ProPromptSheet
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The paywall leads with the PDF service history and shows the sample page to people who don't own Pro. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaywallPdfLeadTest {
    @get:Rule val rule = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun paywall(state: PaywallState = PaywallState(proPrice = "Play price", removeAdsPrice = "Play price"), fontScale: Float? = null) =
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale ?: density.fontScale)) {
                WheelfileTheme(darkTheme = false) { PaywallScreen(state, PaywallActions({}, {}, {}, {})) }
            }
        }

    private fun top(res: Int) = rule.onNodeWithText(context.getString(res)).getUnclippedBoundsInRoot().top

    @Test fun proCard_listsPdfFirst_afterIncludesLine() {
        paywall()
        val tops = listOf(
            R.string.paywall_pro_includes,
            R.string.paywall_pro_feature_pdf,
            R.string.paywall_pro_feature_vehicles,
            R.string.paywall_pro_feature_attachments,
            R.string.paywall_pro_feature_charts,
        ).map { top(it) }
        assertEquals(tops.sorted(), tops)
        assertEquals(tops.toSet().size, tops.size)
    }

    private fun assertPdfLabelMatchesPrompt() {
        assertEquals(context.getString(R.string.pro_benefit_service_pdf), context.getString(R.string.paywall_pro_feature_pdf))
    }

    @Test @Config(qualifiers = "en") fun proCard_pdfLabel_isTheServiceHistoryText() {
        assertEquals("PDF service history for resale or your mechanic", context.getString(R.string.paywall_pro_feature_pdf))
        assertPdfLabelMatchesPrompt()
    }

    @Test @Config(qualifiers = "de") fun proCard_pdfLabel_isTheServiceHistoryText_de() = assertPdfLabelMatchesPrompt()

    @Test @Config(qualifiers = "fr") fun proCard_pdfLabel_isTheServiceHistoryText_fr() = assertPdfLabelMatchesPrompt()

    @Test @Config(qualifiers = "es") fun proCard_pdfLabel_isTheServiceHistoryText_es() = assertPdfLabelMatchesPrompt()

    @Test fun sample_isShown_forFreeUser_andForRemoveAdsOwner() {
        paywall(PaywallState(proPrice = "Play price", removeAdsPrice = "Play price"))
        rule.onNodeWithTag(PAYWALL_SAMPLE_TAG).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.paywall_sample_caption)).assertExists()
    }

    @Test fun sample_isShown_forRemoveAdsOwner() {
        paywall(PaywallState(adsHidden = true, proPrice = "Play price"))
        rule.onNodeWithTag(PAYWALL_SAMPLE_TAG).assertExists()
    }

    @Test fun sample_isHidden_forProOwner() {
        paywall(PaywallState(ownsPro = true, adsHidden = true))
        rule.onNodeWithTag(PAYWALL_SAMPLE_TAG).assertDoesNotExist()
        rule.onAllNodesWithText(context.getString(R.string.paywall_sample_caption)).assertCountEquals(0)
    }

    @Test fun sample_hasSingleContentDescription_andHidesInnerText() {
        paywall()
        val cd = context.getString(R.string.paywall_sample_cd)
        rule.onNodeWithContentDescription(cd).assertExists().assertContentDescriptionEquals(cd)
        rule.onAllNodesWithText(context.getString(R.string.pro_auto_sample_title)).assertCountEquals(0)
    }

    @Test fun sample_isShown_whenPriceIsNull_andProductUnavailable() {
        paywall(PaywallState(proPrice = null, removeAdsPrice = null, unavailable = true))
        rule.onNodeWithTag(PAYWALL_SAMPLE_TAG).assertExists()
        rule.onNodeWithContentDescription(context.getString(R.string.paywall_sample_cd)).assertExists()
    }

    @Test fun sample_containsNoPriceText() {
        val strings = listOf(
            R.string.paywall_sample_caption,
            R.string.paywall_sample_cd,
            R.string.pro_auto_sample_title,
            R.string.pro_auto_sample_badge,
        ).map { context.getString(it) }
        val price = Regex("[$€£]|\\d\\s?(USD|EUR|GBP)|(USD|EUR|GBP)\\s?\\d")
        strings.forEach { assertFalse("price-like text in '$it'", price.containsMatchIn(it)) }
    }

    @Test @Config(qualifiers = "w840dp-h900dp")
    fun sample_widthCappedAt420dp_onTablet() {
        paywall()
        val caption = rule.onNodeWithText(context.getString(R.string.paywall_sample_caption)).getUnclippedBoundsInRoot()
        val page = rule.onNodeWithContentDescription(context.getString(R.string.paywall_sample_cd)).getUnclippedBoundsInRoot()
        assertTrue("page width ${page.width}", page.width <= 420.dp + 1.dp)
        assertTrue("page is centred, not at the caption's left edge: $page $caption", page.left > caption.left)
    }

    @Test fun fontScale2_proCardWrapsAndNothingIsClipped() {
        paywall(fontScale = 2f)
        val card = rule.onNodeWithTag(PAYWALL_PRO_TAG).getUnclippedBoundsInRoot()
        val pdf = rule.onNodeWithText(context.getString(R.string.paywall_pro_feature_pdf)).getUnclippedBoundsInRoot()
        assertTrue("pdf line inside the card: $pdf $card", pdf.left >= card.left && pdf.right <= card.right && pdf.bottom <= card.bottom)
        assertTrue("the line wraps over several lines: $pdf", pdf.height > 40.dp)
        rule.onNodeWithTag(PAYWALL_SAMPLE_TAG).assertExists()
    }

    @Test @Config(qualifiers = "w360dp-h800dp-xhdpi")
    fun width360dp_noHorizontalOverflow() {
        paywall()
        val card = rule.onNodeWithTag(PAYWALL_PRO_TAG).getUnclippedBoundsInRoot()
        val sample = rule.onNodeWithTag(PAYWALL_SAMPLE_TAG).getUnclippedBoundsInRoot()
        assertTrue("card within 360dp: $card", card.left >= 0.dp && card.right <= 360.dp)
        assertTrue("sample within 360dp: $sample", sample.left >= 0.dp && sample.right <= 360.dp)
    }

    @Test fun proPromptSheet_stillShowsSamplePage() {
        rule.setContent {
            WheelfileTheme(darkTheme = false) {
                ProPromptSheet(ProPromptTrigger.SERVICE_LOGGED, count = 10, price = null, onCta = {}, onDismiss = {})
            }
        }
        rule.onNodeWithText(context.getString(R.string.pro_auto_sample_title)).assertExists()
    }

    @Test fun paywallStrings_existInEnDeFrEs() {
        val keys = listOf(R.string.paywall_sample_caption, R.string.paywall_sample_cd)
        val en = keys.map { context.getString(it) }
        assertTrue(en.all { it.isNotBlank() })
        assertNotEquals(en[0], en[1])
    }

    @Test @Config(qualifiers = "de") fun paywallStrings_exist_de() = localizedDiffersFromEnglish("de")

    @Test @Config(qualifiers = "fr") fun paywallStrings_exist_fr() = localizedDiffersFromEnglish("fr")

    @Test @Config(qualifiers = "es") fun paywallStrings_exist_es() = localizedDiffersFromEnglish("es")

    private fun localizedDiffersFromEnglish(tag: String) {
        listOf(R.string.paywall_sample_caption, R.string.paywall_sample_cd).forEach {
            val text = context.getString(it)
            assertTrue("$tag missing $it", text.isNotBlank())
            assertNotEquals("$tag falls back to English for $it", "Sample", text.take(6))
        }
    }
}
