package com.minseo.piyakbank.ui

import androidx.test.platform.app.InstrumentationRegistry
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.minseo.piyakbank.core.*
import com.minseo.piyakbank.platform.PersistentState
import com.minseo.piyakbank.platform.PiyakApplication
import com.minseo.piyakbank.platform.PiyakRepository
import com.minseo.piyakbank.platform.PiyakViewModel
import com.minseo.piyakbank.platform.UserSettings
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement

/**
 * The 1.2 places on the real home screen: where the chick lives, 갈 곳 and what each spot
 * sells, through the ViewModel and SQLite commits of the separate `.uitest` package.
 *
 * Run: ./gradlew -PpiyakUiTest=true :app:connectedUiTestAndroidTest
 * The chick does not move here (움직임 꺼짐), so a spot opens at once; the walk itself and the
 * scene's pixels are covered by the choreography tests and SceneRenderingTest, not by these.
 */
@RunWith(AndroidJUnit4::class)
class PlaceFlowsTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    private val qaOnly = TestRule { base, _: Description ->
        object : Statement() {
            override fun evaluate() {
                val app = ApplicationProvider.getApplicationContext<PiyakApplication>()
                assumeTrue("UI fixture tests require the opt-in .uitest package; normal app data is untouched", app.packageName == QA_PACKAGE)
                base.evaluate()
            }
        }
    }
    @get:Rule val rules: RuleChain = RuleChain.outerRule(qaOnly).around(compose)
    private lateinit var repository: PiyakRepository
    private lateinit var viewModel: PiyakViewModel
    private val models = ViewModelStore()

    private fun launch(place: String = Places.DEFAULT, size: DpSize? = null, fixture: (ClockSample) -> AppState = ::funded): AppState {
        val app = ApplicationProvider.getApplicationContext<PiyakApplication>()
        check(app.packageName == QA_PACKAGE) { "Refusing to replace a non-QA app database" }
        repository = app.repository
        runBlocking {
            repository.refresh()
            repository.mutate("합성 UI 검증 데이터") { previous, clock ->
                check(app.packageName == QA_PACKAGE)
                val data = fixture(clock)
                DomainEngine.validate(data)
                PersistentState(data = data, settings = UserSettings(onboarded = true, animationEnabled = false, place = place), revision = previous.revision)
            }
        }
        assertNull("Fixture must commit before the UI starts", repository.ui.value.error)
        repository.clearMessage()
        val initial = repository.ui.value.data!!
        compose.runOnUiThread {
            viewModel = PiyakViewModel(app)
            models.put("ui-test", viewModel)
        }
        compose.setContent {
            if (size == null) PiyakApp(viewModel, onExport = {}, onRequestNotifications = {})
            // A window of this size without changing the emulator or the user's system settings.
            else DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) { PiyakApp(viewModel, onExport = {}, onRequestNotifications = {}) }
        }
        compose.waitForIdle()
        return initial
    }

    @After fun releaseViewModel() {
        if (::viewModel.isInitialized) compose.runOnUiThread { models.clear() }
    }

    private fun snapshot(): PersistentState = runBlocking { repository.snapshot() }
    private fun waitFor(what: String, condition: (PersistentState) -> Boolean) {
        try {
            compose.waitUntil(timeoutMillis = 10_000) {
                val ui = repository.ui.value
                ui.error != null || (!ui.busy && ui.data != null && condition(PersistentState(ui.data!!, ui.settings)))
            }
        } catch (e: ComposeTimeoutException) {
            val ui = repository.ui.value
            throw AssertionError("$what did not happen: busy=${ui.busy}, error=${ui.error}, place=${ui.settings.place}, layouts=${ui.settings.layouts}", e)
        }
        assertNull("$what must not report an error", repository.ui.value.error)
        compose.waitForIdle()
    }
    /** A button on a sheet or an alert (dialog windows), or on a confirmation popover (a popup window). */
    private fun dialogButton(label: String) = compose.onNode(hasText(label) and hasClickAction() and hasAnyAncestor(isDialog() or isPopup()))
    /** The sheet's 닫기, a text button in its toolbar as on iPhone. */
    private fun closeSheet() = compose.onNode(hasText("닫기") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
    private fun described(text: String) = compose.onNode(hasContentDescription(text, substring = true) and hasClickAction())
    private fun openPlaces() = described("삐약이가 지낼 곳 고르기").performScrollTo().performClick()
    /** 갈 곳 is a popover beside its button; picking a spot closes it and opens what is there. */
    private fun openSpot(title: String) {
        described("삐약이가 갈 곳 고르기").performScrollTo().performClick()
        compose.onNodeWithText("어디로 갈까?").assertExists()
        described("$title.").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("어디로 갈까?").assertDoesNotExist()
    }
    private fun placeRow(title: String) = compose.onNode(hasText(title) and hasClickAction() and hasAnyAncestor(isDialog()))
    private fun entries(prefix: String) = snapshot().data.ledger.filter { it.relatedId.startsWith(prefix) }

    @Test fun aLockedPlaceCannotBeOpenedWithoutPointsAndNothingIsSaved() {
        val original = launch(fixture = DomainEngine::fresh)
        assertEquals(0L, DomainEngine.balance(original))
        openPlaces()
        compose.onNodeWithText("삐약이가 지낼 곳").assertExists()
        placeRow("텃밭 농장").performScrollTo().performClick()
        compose.onNodeWithText("포인트가 조금 부족해요").assertExists()
        dialogButton("확인").performClick()
        compose.onNodeWithText("포인트가 조금 부족해요").assertDoesNotExist()
        assertEquals(original.ledger, snapshot().data.ledger)
        assertEquals(Places.DEFAULT, snapshot().settings.place)

        // The street is free from the start.
        placeRow("상점가 골목").performScrollTo().performClick()
        waitFor("going to the street") { it.settings.place == "street" }
        compose.onNodeWithText("삐약이가 지낼 곳").assertDoesNotExist()
        assertEquals(original.ledger, snapshot().data.ledger)
        described("지금 상점가 골목").assertExists()
    }

    @Test fun aPlaceIsPaidForOnceAndThenFreeToComeBackTo() {
        val original = launch()
        val balance = DomainEngine.balance(original)
        assertTrue("Fixture earns enough to open a place", balance >= 3_000)
        openPlaces()
        placeRow("텃밭 농장").performScrollTo().performClick()
        compose.onNodeWithText("텃밭 농장 열기").assertExists()
        // As on iOS 26 the confirmation has no 취소 row: leaving it cancels, and the list stays open.
        // The popover is a window over the sheet's, which Espresso's own back cannot pick: the key goes to it straight.
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
        compose.onNodeWithText("텃밭 농장 열기").assertDoesNotExist()
        compose.onNodeWithText("삐약이가 지낼 곳").assertExists()
        assertEquals(original.ledger, snapshot().data.ledger)

        placeRow("텃밭 농장").performScrollTo().performClick()
        dialogButton("3,000 P로 열고 가기").performClick()
        waitFor("opening the farm") { it.settings.place == "farm" }
        compose.onNodeWithText("삐약이가 지낼 곳").assertDoesNotExist()
        val opened = snapshot()
        assertEquals(listOf(-3_000L), entries(PlaceUnlock.PREFIX).map { it.amount })
        assertEquals("place.farm", entries(PlaceUnlock.PREFIX).single().relatedId)
        assertEquals(balance - 3_000, DomainEngine.balance(opened.data))
        assertEquals(DomainEngine.level(original), DomainEngine.level(opened.data))
        DomainEngine.validate(opened.data)

        openPlaces()
        placeRow("우리 방").performScrollTo().performClick()
        waitFor("going home") { it.settings.place == "room" }
        openPlaces()
        placeRow("텃밭 농장").performScrollTo().performClick()
        waitFor("coming back to the farm") { it.settings.place == "farm" }
        // No second confirmation and no second charge.
        compose.onNodeWithText("텃밭 농장 열기").assertDoesNotExist()
        assertEquals(opened.data.ledger, snapshot().data.ledger)
    }

    @Test fun theSnackCartSellsOneSnackForPointsAndLeavesLevelAndItemsAlone() {
        val original = launch(place = "street")
        val balance = DomainEngine.balance(original)
        openSpot("간식 수레")
        compose.onNodeWithText("맛 도감 0 / ${SnackStall.all.size}").assertExists()
        described("호떡, 150 P").performScrollTo().performClick()
        dialogButton("호떡 사 주기 · 150 P").assertIsEnabled().performClick()
        waitFor("buying a snack") { state -> state.data.ledger.any { it.relatedId == "snack.hotteok" } }
        // The cart closes and the chick eats; nothing but the ledger changed.
        compose.onNodeWithText("간식 수레").assertDoesNotExist()
        val saved = snapshot().data
        assertEquals(listOf(-150L), entries(SnackStall.PREFIX).map { it.amount })
        assertEquals(balance - 150, DomainEngine.balance(saved))
        assertEquals(DomainEngine.level(original), DomainEngine.level(saved))
        assertEquals(original.owned, saved.owned)
        assertEquals(original.receipts, saved.receipts)

        openSpot("자판기")
        compose.onNodeWithText("맛 도감 1 / ${SnackStall.all.size}").assertExists()
        closeSheet()
        compose.onNodeWithText("자판기").assertDoesNotExist()
        assertEquals(saved.ledger, snapshot().data.ledger)
    }

    @Test fun theGardenPlantsOneSeedAndWaitsForTimerWork() {
        val original = launch(place = "farm") { clock -> DomainEngine.unlockPlace(funded(clock), "farm", clock) }
        val balance = DomainEngine.balance(original)
        openSpot("내 텃밭")
        compose.onNodeWithText("수확 도감 0 / ${Garden.crops.size}").assertExists()
        // The middle of the first seeds shows above the buy bar, also on a short phone where half the
        // screen cannot hold it (the sheet goes on to full height there): a tap on a card picks it and
        // never lands on the bar's 상추 씨앗 심기.
        val card = described("당근 씨앗, 150 P").fetchSemanticsNode().boundsInWindow
        val bar = dialogButton("상추 씨앗 심기 · 100 P").fetchSemanticsNode().boundsInWindow
        assertTrue("the middle of seed card $card is under the buy bar $bar", card.center.y < bar.top)
        described("당근 씨앗, 150 P").performScrollTo().performClick()
        assertEquals(balance, DomainEngine.balance(snapshot().data))
        dialogButton("당근 씨앗 심기 · 150 P").assertIsEnabled().performClick()
        waitFor("planting") { state -> state.data.ledger.any { it.relatedId == "seed.carrot" } }
        compose.onNodeWithText("내 텃밭").assertDoesNotExist()
        val planted = snapshot().data
        assertEquals(balance - 150, DomainEngine.balance(planted))
        assertEquals("carrot", Garden.planting(planted)?.crop?.id)
        assertEquals(0L, Garden.planting(planted)?.grownMillis)

        // The plot is taken: no second seed, and nothing to pick until the timer has run.
        openSpot("내 텃밭")
        compose.onNodeWithText("당근 자라는 중").assertExists()
        dialogButton("아직 자라는 중이에요").assertIsNotEnabled()
        compose.onNodeWithText("당근 씨앗 심기 · 150 P").assertDoesNotExist()
        closeSheet()
        assertEquals(planted.ledger, snapshot().data.ledger)
    }

    /**
     * As on iPhone, planting is answered by the scene and a haptic alone: no banner comes up, so
     * in a short window the room's own buttons are free at once, without waiting anything out.
     */
    @Test fun plantingShowsNoBannerAndLeavesTheRoomButtonsFreeInAShortWindow() {
        launch(place = "farm", size = DpSize(411.dp, 600.dp)) { clock -> DomainEngine.unlockPlace(funded(clock), "farm", clock) }
        openSpot("내 텃밭")
        described("당근 씨앗, 150 P").performScrollTo().performClick()
        dialogButton("당근 씨앗 심기 · 150 P").assertIsEnabled().performClick()
        waitFor("planting") { state -> state.data.ledger.any { it.relatedId == "seed.carrot" } }
        compose.onNodeWithText("씨앗을 심었어요. 근무 타이머를 켜고 일하면 자라요.").assertDoesNotExist()
        for (button in listOf("삐약이가 지낼 곳 고르기", "삐약이가 갈 곳 고르기")) described(button).performScrollTo().assertIsEnabled()
        openSpot("내 텃밭")
        compose.onNodeWithText("당근 자라는 중").assertExists()
        closeSheet()
    }

    @Test fun theFurnitureSpotMovesTheFurnitureForFree() {
        val original = launch()
        openSpot("큰 가구 자리")
        compose.onNodeWithText("놓는 자리").assertExists()
        described("창가. 큰 가구는 창문 아래").performScrollTo().performClick()
        waitFor("choosing a layout") { it.settings.layouts == "room=window" }
        compose.onNodeWithText("큰 가구는 창문 아래, 소품은 왼쪽 앞. 고르면 바로 바뀌고 포인트는 들지 않아요.").assertExists()
        closeSheet()
        compose.onNodeWithText("놓는 자리").assertDoesNotExist()
        val saved = snapshot()
        assertEquals(original.ledger, saved.data.ledger)
        assertEquals(original.owned, saved.data.owned)
        assertEquals("window", Rooms.layout("room", saved.settings.layouts).id)
    }

    @Test fun aPlacePropIsBoughtAndSetOutAtItsOwnPlace() {
        val original = launch(place = "street")
        val balance = DomainEngine.balance(original)
        val prop = Catalog.items.filter { it.slot == DecorSlot.streetProp }.minBy { it.price }
        assertTrue("Fixture can afford the cheapest street prop", balance >= prop.price)
        openSpot("골목 소품 자리")
        compose.onNode(hasContentDescription(prop.name, substring = true) and hasClickAction() and hasAnyAncestor(isDialog())).performScrollTo().performClick()
        compose.onNodeWithText("마음에 드나요?").assertExists()
        // As on iPhone: 포인트로 데려오기 asks once in a popover beside it, then buys and sets it out.
        dialogButton("포인트로 데려오기").performScrollTo().performClick()
        compose.onNodeWithText("${prop.price.toLong().points()}로 데려올까요?").assertExists()
        dialogButton("구매하고 꾸미기").performClick()
        waitFor("buying the prop") { state -> state.data.owned.any { it.catalogId == prop.id && it.equipped } }
        // Bought at the spot: the preview and the shelf both close so the place shows it.
        compose.onNodeWithText("마음에 드나요?").assertDoesNotExist()
        compose.onNodeWithText("골목 소품 자리").assertDoesNotExist()
        val saved = snapshot().data
        assertEquals(balance - prop.price, DomainEngine.balance(saved))
        assertEquals(DomainEngine.level(original), DomainEngine.level(saved))
        DomainEngine.validate(saved)
    }

    private companion object {
        const val QA_PACKAGE = "com.minseo.piyakbank.uitest"

        /** Two eight-hour timer shifts on earlier days, through the domain: 4,800 P each. */
        fun funded(clock: ClockSample): AppState {
            val hour = 3_600_000L
            val first = ClockSample(clock.wallMillis - 72 * hour, 10_000, "synthetic-place-fixture")
            fun at(delta: Long) = first.copy(wallMillis = first.wallMillis + delta, elapsedMillis = first.elapsedMillis + delta)
            var state = DomainEngine.start(DomainEngine.fresh(first), 10_000, first, "synthetic-shift-1")
            state = DomainEngine.finish(state, at(8 * hour))
            state = DomainEngine.start(state, 10_000, at(30 * hour), "synthetic-shift-2")
            return DomainEngine.finish(state, at(38 * hour))
        }
    }
}
