package com.postpole.wheelfile.ui

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.ui.pro.PAYWALL_NUMBERS_TAG
import com.postpole.wheelfile.ui.pro.PAYWALL_PRO_TAG
import com.postpole.wheelfile.ui.pro.PAYWALL_REMOVE_ADS_TAG
import com.postpole.wheelfile.ui.pro.PAYWALL_SERVICES_TAG
import com.postpole.wheelfile.ui.pro.PaywallActions
import com.postpole.wheelfile.ui.pro.PaywallNumbers
import com.postpole.wheelfile.ui.pro.PaywallScreen
import com.postpole.wheelfile.ui.pro.PaywallState
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaywallNumbersUiTest {
    @get:Rule val rule = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun paywall(state: PaywallState, fontScale: Float? = null) = rule.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale ?: density.fontScale)) {
            WheelfileTheme(darkTheme = false) { PaywallScreen(state, PaywallActions({}, {}, {}, {})) }
        }
    }

    private fun free(numbers: PaywallNumbers) =
        PaywallState(proPrice = "Play price", removeAdsPrice = "Play price", numbers = numbers)

    @Test @Config(qualifiers = "en") fun freeUser_seesBothLinesWithTheirNumbers() {
        paywall(free(PaywallNumbers.build(87, 3, 5)))
        rule.onNodeWithText("Your logs so far: 87 entries across 3 vehicles.").assertExists()
        rule.onNodeWithText("5 services ready for your PDF service history.").assertExists()
    }

    @Test @Config(qualifiers = "en") fun singular_usesOneForms() {
        paywall(free(PaywallNumbers.build(1, 1, 1)))
        rule.onNodeWithText("Your logs so far: 1 entry across 1 vehicle.").assertExists()
        rule.onNodeWithText("1 service ready for your PDF service history.").assertExists()
    }

    @Test @Config(qualifiers = "ja") fun japanese_usesOtherOnly() {
        paywall(free(PaywallNumbers.build(1, 1, 1)))
        rule.onNodeWithTag(PAYWALL_NUMBERS_TAG).assertExists()
        rule.onNodeWithTag(PAYWALL_SERVICES_TAG).assertExists()
    }

    @Test fun newUser_seesNeitherLine() {
        paywall(free(PaywallNumbers.build(0, 0, 0)))
        rule.onAllNodesWithTag(PAYWALL_NUMBERS_TAG).assertCountEquals(0)
        rule.onAllNodesWithTag(PAYWALL_SERVICES_TAG).assertCountEquals(0)
    }

    @Test fun entriesButNoServices_hidesServicesLine() {
        paywall(free(PaywallNumbers.build(4, 1, 0)))
        rule.onNodeWithTag(PAYWALL_NUMBERS_TAG).assertExists()
        rule.onAllNodesWithTag(PAYWALL_SERVICES_TAG).assertCountEquals(0)
    }

    @Test fun proOwner_seesNeitherLine() {
        paywall(PaywallState(ownsPro = true, adsHidden = true, numbers = PaywallNumbers.build(87, 3, 5)))
        rule.onAllNodesWithTag(PAYWALL_NUMBERS_TAG).assertCountEquals(0)
        rule.onAllNodesWithTag(PAYWALL_SERVICES_TAG).assertCountEquals(0)
    }

    @Test fun removeAdsOwner_seesTheScreenAsToday() {
        paywall(PaywallState(adsHidden = true, proPrice = "Play price", numbers = PaywallNumbers.build(87, 3, 5)))
        rule.onAllNodesWithTag(PAYWALL_NUMBERS_TAG).assertCountEquals(0)
        rule.onAllNodesWithTag(PAYWALL_SERVICES_TAG).assertCountEquals(0)
    }

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun fontScale2_linesWrapInsideTheScreen() {
        paywall(free(PaywallNumbers.build(87, 3, 5)), fontScale = 2f)
        listOf(PAYWALL_NUMBERS_TAG, PAYWALL_SERVICES_TAG).forEach {
            val b = rule.onNodeWithTag(it).getUnclippedBoundsInRoot()
            assertTrue("$it within 360dp: $b", b.left >= 0.dp && b.right <= 360.dp)
        }
    }

    private fun cardBottoms(): List<Dp> =
        listOf(PAYWALL_REMOVE_ADS_TAG, PAYWALL_PRO_TAG).map { rule.onNodeWithTag(it).getUnclippedBoundsInRoot().bottom }

    /** The numbers lines come after the Buy cards, so no long locale can push the Buy buttons down the screen. */
    private fun numbersComeAfterTheBuyCards() {
        paywall(free(PaywallNumbers.build(1234, 12, 345)), fontScale = 2f)
        val cardsBottom = cardBottoms().max()
        listOf(PAYWALL_NUMBERS_TAG, PAYWALL_SERVICES_TAG).forEach {
            val top = rule.onNodeWithTag(it).getUnclippedBoundsInRoot().top
            assertTrue("$it ($top) is below the Buy cards ($cardsBottom)", top >= cardsBottom)
        }
    }

    @Test @Config(qualifiers = "de-w360dp-h640dp-xhdpi") fun de_numbersAreBelowTheBuyCards() = numbersComeAfterTheBuyCards()
    @Test @Config(qualifiers = "fr-w360dp-h640dp-xhdpi") fun fr_numbersAreBelowTheBuyCards() = numbersComeAfterTheBuyCards()
    @Test @Config(qualifiers = "pt-rBR-w360dp-h640dp-xhdpi")
    fun ptBr_numbersAreBelowTheBuyCards() = numbersComeAfterTheBuyCards()
}
