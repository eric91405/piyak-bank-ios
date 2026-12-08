package com.minseo.piyakbank.platform

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.minseo.piyakbank.R
import com.minseo.piyakbank.core.DomainEngine
import com.minseo.piyakbank.core.WatchAction
import com.minseo.piyakbank.core.WorkActions
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Work buttons outside the app's screens, against the real notification shade, broadcast receiver,
 * widget views and quick settings panel of the isolated QA app. Only synthetic work is written.
 */
@RunWith(AndroidJUnit4::class)
class WorkOutsideFlowsTest {
    private lateinit var app: PiyakApplication
    private lateinit var repository: PiyakRepository
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Before fun setup() = runBlocking {
        app = ApplicationProvider.getApplicationContext()
        assumeTrue("Synthetic work requires the separate UI QA package", app.packageName == "com.minseo.piyakbank.uitest")
        if (Build.VERSION.SDK_INT >= 33) instrumentation.uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.POST_NOTIFICATIONS)
        repository = app.repository
        repository.refresh()
        fixture(progress = true)
    }

    @After fun cleanup() = runBlocking {
        // Turning the setting off also takes the notification down.
        if (this@WorkOutsideFlowsTest::repository.isInitialized) fixture(progress = false)
    }

    private suspend fun fixture(progress: Boolean) {
        repository.mutate("합성 근무 검증") { prior, clock ->
            PersistentState(DomainEngine.fresh(clock), UserSettings(wage = 12_000, onboarded = true, progressNotification = progress), revision = prior.revision)
        }
        assertNull(repository.ui.value.error)
        repository.clearMessage()
    }

    private suspend fun <T : Any> eventually(what: String, read: suspend () -> T?): T {
        repeat(100) { read()?.let { return it }; delay(100) }
        throw AssertionError("기다렸지만 일어나지 않았어요: $what")
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText() }

    private fun posted(): Notification? = app.getSystemService(NotificationManager::class.java).activeNotifications.firstOrNull { it.id == 8 }?.notification
    private fun Notification.title() = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
    private fun Notification.text() = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
    private fun Notification.buttons() = actions.orEmpty().map { it.title.toString() }

    /** The widget exactly as the launcher would inflate it. */
    private fun widgetButton(state: PersistentState): Button {
        lateinit var button: Button
        instrumentation.runOnMainSync {
            button = PiyakWidget.views(app, state, repository.clock()).apply(app, FrameLayout(app)).findViewById(R.id.widget_action)
        }
        return button
    }

    @Test fun theWidgetOffersTheNextStepButNeverFinishing(): Unit = runBlocking {
        val idle = repository.snapshot()
        val start = widgetButton(idle)
        assertEquals(View.VISIBLE, start.visibility)
        assertEquals("근무 시작", start.text.toString())
        assertEquals("기본 시급으로 근무 시작", start.contentDescription.toString())
        assertEquals("No button before the first setup", View.GONE, widgetButton(idle.copy(settings = idle.settings.copy(onboarded = false))).visibility)
        val working = idle.copy(data = DomainEngine.start(idle.data, idle.settings.wage, repository.clock()))
        assertEquals("잠깐 쉬기", widgetButton(working).text.toString())
        val resting = working.copy(data = DomainEngine.pause(working.data, repository.clock()))
        assertEquals("다시 일하기", widgetButton(resting).text.toString())
        assertEquals("Drawing the widget writes nothing", idle, repository.snapshot())
    }

    @Test fun aShiftRunsFromTheWidgetAndTheNotificationAndAStaleButtonChangesNothing(): Unit = runBlocking {
        assertTrue("The QA device must allow this app's notifications", WorkProgressNotifier.available(app))
        assertNull(posted())
        val idle = repository.snapshot()

        // The widget's own button starts the shift at the default wage.
        val start = widgetButton(idle)
        instrumentation.runOnMainSync { start.performClick() }
        val started = eventually("위젯 버튼이 근무를 시작") { repository.snapshot().takeIf { it.data.active != null } }
        assertEquals(12_000, started.data.active!!.segments.last().hourlyWage)
        val live = eventually("근무 중 알림이 뜸") { posted()?.takeIf { it.title() == "삐약이와 근무 중" } }
        assertEquals("시급 12,000원 · 휴식 제외 근무 시간", live.text())
        assertEquals(listOf("잠깐 쉬기", "근무 마치기"), live.buttons())
        assertTrue(live.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertFalse("The lock screen version leaves the money out", live.publicVersion.text().orEmpty().contains("원"))

        // The same start button, still drawn for the bank before the shift, is refused.
        val stale = WorkActions.shown(idle.instanceId, idle.data)
        OutsideWork.run(app, WatchAction.START, stale)
        OutsideWork.run(app, WatchAction.PAUSE, stale)
        repository.snapshot().data.let { assertEquals(started.data.active!!.id, it.active!!.id); assertTrue(it.active!!.tracking.working); assertEquals(started.data.active!!.segments.size, it.active!!.segments.size) }

        live.actions[0].actionIntent.send()
        eventually("알림의 잠깐 쉬기가 저장됨") { repository.snapshot().takeIf { it.data.active?.tracking?.working == false } }
        val resting = eventually("쉬는 중 알림으로 바뀜") { posted()?.takeIf { it.title() == "쉬는 중" } }
        assertEquals(listOf("다시 일하기", "근무 마치기"), resting.buttons())

        resting.actions[0].actionIntent.send()
        eventually("알림의 다시 일하기가 저장됨") { repository.snapshot().takeIf { it.data.active?.tracking?.working == true } }
        val again = eventually("근무 중 알림으로 돌아옴") { posted()?.takeIf { it.title() == "삐약이와 근무 중" } }

        again.actions[1].actionIntent.send()
        val finished = eventually("알림의 근무 마치기가 저장됨") { repository.snapshot().takeIf { it.data.active == null } }
        assertEquals(1, finished.data.records.size)
        assertEquals(started.data.active!!.id, finished.data.records.single().id)
        val result = eventually("결과 알림으로 바뀜") { posted()?.takeIf { it.title() == "근무를 저장했어요" } }
        assertTrue(result.text().orEmpty().endsWith("(세전 예상)"))
        assertTrue(result.buttons().isEmpty())
        assertEquals(0, result.flags and Notification.FLAG_ONGOING_EVENT)

        // Turning the setting off takes the result down as well.
        fixture(progress = false)
        eventually("설정을 끄면 알림이 내려감") { if (posted() == null) Unit else null }
    }

    @Test fun theQuickSettingsTileTurnsWorkOnAndOff(): Unit = runBlocking {
        val tile = ComponentName(app, WorkTileService::class.java).flattenToString()
        shell("cmd statusbar add-tile $tile")
        try {
            shell("cmd statusbar expand-settings")
            val idle = repository.snapshot()
            eventually("타일이 지금의 쉬는 날을 그림") {
                WorkTileService.drawn(app)?.takeIf { it.first == WatchAction.START && it.second == WorkActions.shown(idle.instanceId, idle.data) }
            }
            shell("cmd statusbar click-tile $tile")
            val started = eventually("타일을 켜면 근무를 시작") { repository.snapshot().takeIf { it.data.active != null } }
            eventually("타일이 근무 중을 그림") {
                WorkTileService.drawn(app)?.takeIf { it.first == WatchAction.FINISH && it.second == WorkActions.shown(started.instanceId, started.data) }
            }
            shell("cmd statusbar click-tile $tile")
            val finished = eventually("타일을 끄면 근무를 마침") { repository.snapshot().takeIf { it.data.active == null } }
            assertEquals(started.data.active!!.id, finished.data.records.single().id)
            eventually("타일이 다시 쉬는 날을 그림") { WorkTileService.drawn(app)?.takeIf { it.first == WatchAction.START } }
        } finally {
            shell("cmd statusbar collapse")
            shell("cmd statusbar remove-tile $tile")
        }
    }
}
