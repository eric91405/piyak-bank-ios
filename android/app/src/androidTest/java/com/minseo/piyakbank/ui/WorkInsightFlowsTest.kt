package com.minseo.piyakbank.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
import java.time.ZoneId

/**
 * The 1.1 screens around the work record: the pay cards and 급여 계산, through the ViewModel
 * and SQLite commits of the separate `.uitest` package.
 *
 * Run: ./gradlew -PpiyakUiTest=true :app:connectedUiTestAndroidTest
 * The figures themselves are covered by the JVM tests of `PayEstimates` and `PayInsights`;
 * these check that each control saves its own field and that the cards follow the saved value.
 */
@RunWith(AndroidJUnit4::class)
class WorkInsightFlowsTest {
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

    private fun launch(settings: UserSettings = UserSettings(onboarded = true, animationEnabled = false), fixture: (ClockSample) -> AppState = ::worked): PersistentState {
        val app = ApplicationProvider.getApplicationContext<PiyakApplication>()
        check(app.packageName == QA_PACKAGE) { "Refusing to replace a non-QA app database" }
        repository = app.repository
        runBlocking {
            repository.refresh()
            repository.mutate("합성 UI 검증 데이터") { previous, clock ->
                check(app.packageName == QA_PACKAGE)
                val data = fixture(clock)
                DomainEngine.validate(data)
                PersistentState(data = data, settings = settings, revision = previous.revision)
            }
        }
        assertNull("Fixture must commit before the UI starts", repository.ui.value.error)
        repository.clearMessage()
        compose.runOnUiThread {
            viewModel = PiyakViewModel(app)
            models.put("ui-test", viewModel)
        }
        compose.setContent { PiyakApp(viewModel, onExport = {}, onRequestNotifications = {}) }
        compose.waitForIdle()
        return snapshot()
    }

    @After fun releaseViewModel() {
        if (::viewModel.isInitialized) compose.runOnUiThread { models.clear() }
    }

    /** Two finished timer shifts through the engine: two hours yesterday and one hour today. */
    private fun worked(clock: ClockSample): AppState {
        val hour = 3_600_000L
        val first = ClockSample(clock.wallMillis - 30 * hour, 10_000, "synthetic-insight-fixture")
        fun at(delta: Long) = first.copy(wallMillis = first.wallMillis + delta, elapsedMillis = first.elapsedMillis + delta)
        var state = DomainEngine.start(DomainEngine.fresh(first), 12_000, first, "synthetic-shift-1")
        state = DomainEngine.finish(state, at(2 * hour))
        state = DomainEngine.start(state, 12_000, at(28 * hour), "synthetic-shift-2")
        return DomainEngine.finish(state, at(29 * hour))
    }

    /** A first shift that has been running for two hours. */
    private fun firstShift(clock: ClockSample): AppState {
        val first = ClockSample(clock.wallMillis - 2 * 3_600_000L, 10_000, "synthetic-insight-fixture")
        return DomainEngine.start(DomainEngine.fresh(first), 12_000, first, "synthetic-first-shift")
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
            throw AssertionError("$what did not happen: busy=${ui.busy}, error=${ui.error}, pay=${ui.settings.pay}", e)
        }
        assertNull("$what must not report an error", repository.ui.value.error)
        compose.waitForIdle()
    }
    private fun verticalList() = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex) and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
    private fun tab(text: String) = compose.onNode(hasText(text) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))
    private fun inSheet(text: String) = compose.onNode(hasText(text) and hasClickAction() and hasAnyAncestor(isDialog()))
    /** A row of 급여 계산 wherever it is shown: the record tab's sheet or the settings tab's pushed page. */
    private fun row(text: String) = compose.onNode(hasText(text) and hasClickAction())
    /** A choice of the open iOS menu; a long menu (월급날 has 32) scrolls to it first. */
    private fun choose(text: String) {
        val item = hasText(text) and hasClickAction() and hasAnyAncestor(isPopup())
        if (compose.onAllNodes(item and hasAnyAncestor(hasScrollAction())).fetchSemanticsNodes().isNotEmpty()) compose.onNode(item).performScrollTo()
        compose.onNode(item).performClick()
    }
    private fun insights(): PayInsights = repository.ui.value.let { PayInsights.of(it.data!!, it.settings.pay, it.now, ZoneId.systemDefault()) }

    @Test fun historyShowsThisWeekAndThePaydayOnceADayIsChosen() {
        val original = launch()
        tab("기록").performClick()
        verticalList().performScrollToNode(hasText("이번 주"))
        compose.onNode(hasText(PayText.week(insights()))).assertExists()
        compose.onNode(hasText(PayText.allowanceNote)).assertExists()
        verticalList().performScrollToNode(hasText("월급날을 정해 보세요"))
        compose.onNode(hasText("월급날을 정해 보세요") and hasClickAction()).performClick()
        compose.onNodeWithText("급여 계산").assertExists()
        inSheet("월급날").performScrollTo().performClick()
        choose("매달 말일")
        waitFor("The payday") { it.settings.pay.payday == 31 }
        inSheet("정산 시작일").performScrollTo().performClick()
        choose("매달 25일")
        waitFor("The settlement start") { it.settings.pay.periodStart == 25 }
        // The sheet from the record tab closes with 완료 on the right, as on iPhone.
        inSheet("완료").performClick()
        compose.onNodeWithText("급여 계산").assertDoesNotExist()
        val shown = insights()
        verticalList().performScrollToNode(hasText("이번 정산 기간", substring = true))
        compose.onNodeWithText(PayText.dDay(shown.daysUntilPayday!!)).assertExists()
        // A narrow card writes "title · dates" on one line (iOS ViewThatFits), so these match parts of the row.
        compose.onNode(hasText("이번 정산 기간", substring = true) and hasText(PayText.range(shown.current.range), substring = true)).assertExists()
        compose.onNode(hasText("지난 정산 기간", substring = true) and hasText(PayText.range(shown.previous.range), substring = true)).assertExists()
        compose.onNodeWithText("월급날을 정해 보세요").assertDoesNotExist()
        // Only the two chosen fields changed; work, points and the other settings are as they were.
        val saved = snapshot()
        assertEquals(original.settings.copy(pay = original.settings.pay.copy(payday = 31, periodStart = 25)), saved.settings)
        assertEquals(original.data, saved.data)
    }

    @Test fun goalAndAllowanceAreSavedFromTheSettingsTab() {
        val original = launch(UserSettings(onboarded = true, animationEnabled = false, pay = PaySettings(payday = 10)))
        tab("설정").performClick()
        compose.onNodeWithText("급여 계산").performScrollTo().performClick()
        compose.onNode(hasSetTextAction()).performScrollTo().performTextReplacement("50000")
        compose.onNode(hasText("주휴수당 예상 보기") and isToggleable()).performScrollTo().performClick()
        waitFor("The allowance switch") { !it.settings.pay.allowanceEnabled }
        // The settings tab pushes 급여 계산 as a page, as on iPhone, so its rows are not in a dialog.
        row("한 주의 시작").performScrollTo().performClick()
        choose("일요일")
        waitFor("The first weekday") { it.settings.pay.firstWeekday == 1 }
        // Going back saves what was typed even before the pause after typing is over.
        compose.onNodeWithContentDescription("뒤로 가기").performClick()
        waitFor("The goal") { it.settings.pay.goal == 50_000 }
        val saved = snapshot()
        assertEquals(original.settings.copy(pay = PaySettings(allowanceEnabled = false, firstWeekday = 1, payday = 10, periodStart = 1, goal = 50_000)), saved.settings)
        assertEquals(original.data, saved.data)
        tab("기록").performClick()
        val shown = insights()
        verticalList().performScrollToNode(hasText("이번 주"))
        compose.onNode(hasText(PayText.allowanceNote)).assertDoesNotExist()
        verticalList().performScrollToNode(hasText(PayText.goal(shown)))
        compose.onNodeWithText(PayText.goal(shown)).assertExists()
        // The settings button on the card opens the same Form in a sheet; the tab bar keeps the only plain 설정.
        compose.onNodeWithContentDescription("급여 계산 설정").performClick()
        compose.onNode(hasSetTextAction()).assertTextContains("50000")
        inSheet("완료").performClick()
        tab("설정").assertExists()
    }

    @Test fun questCardsOpenTheRecordTabAndTheBadgesOfTheBook() {
        val original = launch()
        // Badges earned before this version are written down without a celebration.
        waitFor("The first look at the badges") { it.settings.seenBadges != null }
        compose.onNode(hasContentDescription(Quests.week(insights()).description) and hasClickAction()).performScrollTo().performClick()
        tab("기록").assertIsSelected()
        tab("삐약이").performClick()
        val stats = repository.ui.value.let { WorkStats.of(it.data!!, it.now, it.settings.pay.firstWeekday, ZoneId.systemDefault()) }
        compose.onNode(hasContentDescription(Quests.badge(stats).description) and hasClickAction()).performScrollTo().performClick()
        compose.onNode(hasText("근무 배지") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).assertIsSelected()
        // 도감과 배지 is pushed over Home as on iPhone; back returns to the room.
        compose.onNodeWithContentDescription("뒤로 가기").performClick()
        compose.onNodeWithContentDescription("뒤로 가기").assertDoesNotExist()
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithText("새 배지!").assertDoesNotExist()
        // Looking around saved nothing but which badges were already there.
        val saved = snapshot()
        assertEquals(original.data, saved.data)
        assertEquals(original.settings, saved.settings.copy(seenBadges = original.settings.seenBadges))
    }

    @Test fun finishingTheFirstShiftCelebratesItsBadgeOnceAndATapClosesIt() {
        launch(fixture = ::firstShift)
        waitFor("The first look at the badges") { it.settings.seenBadges != null }
        // The work controls stay fixed under the scrolling home, so there is nothing to scroll to.
        compose.onNodeWithText("근무 마치기").performClick()
        // As on iPhone the question is a popover over the screen, and the saved shift is told in an alert.
        compose.onNode(hasText("근무 마치기") and hasClickAction() and hasAnyAncestor(isPopup())).performClick()
        waitFor("The finished shift") { it.data.records.size == 1 }
        compose.onNodeWithText("오늘도 수고했어요!").assertExists()
        compose.onNode(hasText("삐약이와 계속하기") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        val balance = DomainEngine.balance(snapshot().data)
        // The card waits for the badge to be saved, then for the screen to settle.
        waitFor("The recorded badge") { it.settings.seenBadges?.contains(Milestone.firstShift.name) == true }
        compose.mainClock.advanceTimeBy(1_400)
        val card = compose.onNode(hasContentDescription(Celebration.Badge(Milestone.firstShift).announcement) and hasClickAction())
        card.assertExists()
        compose.onNodeWithText("새 배지!", useUnmergedTree = true).assertExists()
        card.performClick()
        compose.mainClock.advanceTimeBy(1_000)
        card.assertDoesNotExist()
        // It is not shown twice, and a badge is never worth points.
        compose.mainClock.advanceTimeBy(5_000)
        card.assertDoesNotExist()
        assertEquals(balance, DomainEngine.balance(snapshot().data))
        assertEquals(1, snapshot().data.records.size)
    }

    private companion object {
        const val QA_PACKAGE = "com.minseo.piyakbank.uitest"
    }
}
