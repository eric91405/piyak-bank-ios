package com.minseo.piyakbank.platform

import android.app.Application
import android.os.SystemClock
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.minseo.piyakbank.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

data class UiState(
    val data: AppState? = null,
    val settings: UserSettings = UserSettings(),
    val now: Long = System.currentTimeMillis(),
    val busy: Boolean = false,
    val error: String? = null,
    val message: String? = null,
    val actionRevision: Long = 0,
    val timerStage: String = "",
)

class PiyakApplication : Application() {
    val repository: PiyakRepository by lazy { PiyakRepository(this) }
    override fun onCreate() { super.onCreate(); repository.initialize() }
}

class PiyakRepository(
    private val app: Application,
    private val db: BankDatabase = BankDatabase(app),
    private val progress: (PersistentState, Long) -> Unit = { state, now -> WorkProgressNotifier.synchronize(app, state, now) },
    // Last, so a test can pass its own as the trailing lambda.
    private val reminders: (PersistentState, Boolean) -> Unit = { state, delivered -> ReminderScheduler.synchronize(app, state, delivered) },
) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val systemMutex = Mutex()
    private var current: PersistentState? = null
    private val unknownBoot = "unverified-${UUID.randomUUID()}"
    private val mutable = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = mutable
    fun clock(): ClockSample {
        val boot = runCatching { Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, -1) }.getOrDefault(-1)
        return ClockSample(System.currentTimeMillis(), SystemClock.elapsedRealtime(), if (boot >= 0) "boot:$boot" else unknownBoot)
    }
    fun initialize() { scope.launch { refresh() } }
    suspend fun refresh() = withContext(Dispatchers.IO) {
        val refreshed = mutex.withLock {
            try {
                var state = db.read()
                if (state == null) {
                    // A new bank starts at this year's minimum wage; onboarding lets it be changed.
                    val now = clock()
                    state = PersistentState(DomainEngine.fresh(now), UserSettings(wage = EarningsCalculator.defaultWage(now.wallMillis)))
                    db.save(state, null)
                }
                val checked = DomainEngine.checkpoint(state.data, clock())
                if (checked != state.data) {
                    val next = state.copy(data = checked, revision = Math.addExact(state.revision, 1))
                    db.save(next, state.revision); state = next
                }
                current = state
                publish(state)
                true
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { showError(e); false }
        }
        if (refreshed) synchronizeSystem()
    }
    private fun publish(state: PersistentState) {
        val stage = WatchCommandPolicy.stageToken(state.instanceId, state.data)
        mutable.update { it.copy(data = state.data, settings = state.settings, now = clock().wallMillis, timerStage = stage) }
    }
    fun tick() {
        scope.launch {
            mutex.withLock {
                val state = current ?: return@withLock
                val sample = clock()
                try { mutable.update { it.copy(data = DomainEngine.projectActive(state.data, sample), now = sample.wallMillis) } }
                catch (e: Exception) { showError(e) }
            }
        }
    }
    suspend fun mutate(message: String, action: (PersistentState, ClockSample) -> PersistentState) = withContext(Dispatchers.IO) {
        val committed = mutex.withLock {
            try {
                mutable.update { it.copy(busy = true, error = null, message = null) }
                val prior = db.read() ?: error("저장소를 먼저 열어 주세요.")
                val next = action(prior, clock()).copy(revision = Math.addExact(prior.revision, 1))
                db.save(next, prior.revision)
                current = next
                publish(next)
                mutable.update { it.copy(busy = false, message = message.ifEmpty { null }, actionRevision = it.actionRevision + 1) }
                true
            } catch (e: CancellationException) {
                mutable.update { it.copy(busy = false) }
                throw e
            } catch (e: Exception) { showError(e); false }
        }
        if (committed) synchronizeSystem()
    }
    suspend fun updateWage(value: Int) = mutate("") { state, _ -> SettingsPolicy.wage(state, value) }
    suspend fun updateNotifications(enabled: Boolean) = mutate("") { state, _ -> SettingsPolicy.notifications(state, enabled) }
    suspend fun updateAnimation(enabled: Boolean) = mutate("") { state, _ -> SettingsPolicy.animation(state, enabled) }
    suspend fun updateReminderMinutes(value: Int) = mutate("") { state, _ -> SettingsPolicy.reminderMinutes(state, value) }
    /** A settings intent with nothing to announce: the screen itself shows the change. */
    suspend fun updateQuietly(change: (PersistentState) -> PersistentState) = mutate("") { state, _ -> change(state) }
    /**
     * Bookkeeping nobody asked for, such as which badges were already celebrated. It leaves the
     * message on screen and the busy state alone, and a failed write is simply tried again later:
     * nothing is published unless the database took it.
     */
    suspend fun record(change: (PersistentState) -> PersistentState): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val prior = db.read() ?: return@withLock false
                val changed = change(prior)
                if (changed == prior) return@withLock true
                val next = changed.copy(revision = Math.addExact(prior.revision, 1))
                db.save(next, prior.revision)
                current = next
                publish(next)
                true
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { false }
        }
    }
    /**
     * A work button outside the app's own screens (the ongoing notification, the widget, the quick
     * settings tile). `shown` is the work that button was drawn for; the latest commit decides.
     * Returns what to tell the user; a refusal is thrown and nothing is saved.
     */
    suspend fun external(action: WatchAction, shown: WorkActions.Shown): String = withContext(Dispatchers.IO) {
        val message = mutex.withLock {
            val prior = db.read() ?: error(WorkActions.unavailable)
            val outcome = WorkActions.apply(prior.data, prior.instanceId, prior.settings.onboarded, prior.settings.wage, action, shown, clock())
            val next = prior.copy(data = outcome.data, revision = Math.addExact(prior.revision, 1))
            db.save(next, prior.revision)
            current = next
            publish(next)
            outcome.message
        }
        synchronizeSystem()
        message
    }
    private fun showError(e: Exception) { mutable.update { it.copy(busy = false, error = describe(e)) } }
    fun clearError() { mutable.update { it.copy(error = null) } }
    /** Shows a failure outside the store (a file that could not be written) in the app's alert. */
    fun report(message: String) { mutable.update { it.copy(error = message) } }
    fun clearMessage() { mutable.update { it.copy(message = null) } }
    suspend fun snapshot(): PersistentState = withContext(Dispatchers.IO) { mutex.withLock { db.read() ?: error("데이터 준비 중이에요.") } }
    private suspend fun synchronizeSystem() = systemMutex.withLock {
        val state = mutex.withLock { current } ?: return@withLock
        // Side effects never turn a successful database commit into a failed money operation.
        try { reminders(state, false) } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { }
        try { progress(state, clock().wallMillis) } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { }
        try { PiyakWidget.updateAll(app, state, clock()) } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { }
        try { WearSync.publish(app, state, clock()) } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { }
        currentCoroutineContext().ensureActive()
    }
    /** An alarm cannot publish an older working snapshot after a pause/disable commit. */
    suspend fun deliverReminder() = withContext(Dispatchers.IO) {
        systemMutex.withLock {
            mutex.withLock stateLock@ {
                val state = db.read() ?: return@stateLock
                reminders(state, true)
            }
        }
    }
    suspend fun watchCommand(command: JSONObject): PersistentState = withContext(Dispatchers.IO) {
        val result = mutex.withLock {
            val prior = db.read() ?: error("휴대폰에서 앱을 먼저 열어 주세요.")
            val now = clock()
            fun text(key: String) = (command.get(key) as? String) ?: error("명령 형식이 올바르지 않아요.")
            val created = command.get("created")
            require(created is Long || created is Int)
            val parsed = WatchCommand(text("id"), text("instance"), text("session"), text("stage"), WatchAction.valueOf(text("action").uppercase(java.util.Locale.ROOT)), (created as Number).toLong())
            val context = WatchCommandContext(prior.instanceId, prior.settings.onboarded, prior.data, prior.processedCommands)
            if (WatchCommandPolicy.validate(parsed, context, now.wallMillis) == CommandDecision.DUPLICATE) return@withLock prior
            val data = when (parsed.action) {
                WatchAction.START -> DomainEngine.start(prior.data, prior.settings.wage, now)
                WatchAction.PAUSE -> DomainEngine.pause(prior.data, now)
                WatchAction.RESUME -> DomainEngine.resume(prior.data, prior.settings.wage, now)
                WatchAction.FINISH -> DomainEngine.finish(prior.data, now)
            }
            val next = prior.copy(data = data, revision = Math.addExact(prior.revision, 1), processedCommands = (prior.processedCommands + parsed.id).takeLast(200))
            db.save(next, prior.revision)
            current = next; publish(next)
            next
        }
        synchronizeSystem()
        result
    }
    suspend fun export(kind: String): String {
        val s = snapshot()
        fun cell(v: Any?): String {
            var text = v?.toString() ?: ""
            if (text.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) text = "'$text"
            return "\"${text.replace("\"", "\"\"")}\""
        }
        fun row(vararg values: Any?) = values.joinToString(",", transform = ::cell)
        val zone = ZoneId.systemDefault()
        fun date(value: Long) = Instant.ofEpochMilli(value).atZone(zone).toOffsetDateTime().toString()
        val lines = if (kind == "points") {
            listOf(row("ID", "일시", "종류", "포인트", "관련 ID")) + s.data.ledger.map { row(it.id, date(it.createdMillis), it.kind.name, it.amount, it.relatedId) }
        } else {
            listOf(row("기록 ID", "시작", "종료", "시급", "기록 전체 예상 수익(원)", "상태")) +
                s.data.records.flatMap { record -> record.segments.mapIndexed { i, segment -> row(record.id, date(segment.startMillis), segment.endMillis?.let(::date), segment.hourlyWage, if (i == 0) EarningsCalculator.total(record.segments, clock().wallMillis) else "", "완료") } }
        }
        return "\uFEFF" + lines.joinToString("\r\n") + "\r\n"
    }
    companion object {
        /** What to tell the user when something was refused or could not be saved. */
        fun describe(e: Exception): String = when (e) {
            is DomainException -> e.code.messageKorean
            is IllegalArgumentException, is IllegalStateException -> e.message ?: "저장된 기록을 확인하지 못했어요. 원본은 보존됩니다."
            else -> "저장하거나 읽지 못했어요. 기존 기록은 보존됩니다. 저장 공간을 확인하고 다시 시도해 주세요."
        }
    }
}

/** iOS's alert title when a change could not be saved. */
const val GENERAL_FAILURE = "변경을 완료하지 못했어요"

class PiyakViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as PiyakApplication).repository
    val ui = repository.ui
    private var ticker: Job? = null
    fun visible(value: Boolean) {
        ticker?.cancel()
        if (value) ticker = viewModelScope.launch {
            repository.refresh()
            var seconds = 0
            while (isActive) { delay(1_000); repository.tick(); if (++seconds % 15 == 0) repository.refresh() }
        } else repository.scope.launch { repository.refresh() }
    }
    /** The title of the alert a failed change shows, named after what was being done as on iPhone. */
    var errorTitle: String = GENERAL_FAILURE
        private set
    /** A failure outside the store, in the app's alert under its own title (iOS session.errorMessage). */
    fun reportFailure(message: String, title: String = GENERAL_FAILURE) { errorTitle = title; repository.report(message) }
    private fun act(message: String, title: String = GENERAL_FAILURE, block: (PersistentState, ClockSample) -> PersistentState) {
        errorTitle = title
        viewModelScope.launch { repository.mutate(message, block) }
    }
    /** [progress] turns the running-shift notification on in the same save, once the system allows it. */
    fun onboard(wage: Int, progress: Boolean = false) = act("") { s, _ ->
        s.copy(settings = s.settings.copy(wage = wage, onboarded = true, progressNotification = progress || s.settings.progressNotification).also { it.validate() })
    }
    // iOS confirms these with a haptic and the scene alone; no banner.
    private fun timerAction(message: String, action: WatchAction, expectedSession: String, expectedStage: String) = act(message) { s, t ->
        s.copy(data = PhoneCommandPolicy.apply(s.data, s.instanceId, s.settings.onboarded, s.settings.wage,
            action, expectedSession, expectedStage, t))
    }
    /**
     * Starts with the wage typed in the 출근 준비 sheet, as on iPhone: the shift uses it, and it is
     * kept as the wage for the next shift in the same save. Without one, the saved wage is used.
     */
    fun start(expectedStage: String, wage: Int? = null) = act("") { s, t ->
        val chosen = if (wage == null || wage == s.settings.wage) s else SettingsPolicy.wage(s, wage)
        chosen.copy(data = PhoneCommandPolicy.apply(chosen.data, chosen.instanceId, chosen.settings.onboarded, chosen.settings.wage,
            WatchAction.START, "", expectedStage, t))
    }
    fun pause(expectedSession: String, expectedStage: String) = timerAction("", WatchAction.PAUSE, expectedSession, expectedStage)
    fun resume(expectedSession: String, expectedStage: String) = timerAction("", WatchAction.RESUME, expectedSession, expectedStage)
    fun finish(expectedSession: String, expectedStage: String) = timerAction("", WatchAction.FINISH, expectedSession, expectedStage)
    fun purchase(id: String) = act("", "변경하지 못했어요") { s, t -> s.copy(data = DomainEngine.purchase(s.data, id, t)) }
    fun equip(id: String) = act("", "변경하지 못했어요") { s, _ -> s.copy(data = DomainEngine.equip(s.data, id)) }
    fun unequip(slot: DecorSlot) = act("", "변경하지 못했어요") { s, _ -> s.copy(data = DomainEngine.unequip(s.data, slot)) }
    fun updateWage(value: Int) { errorTitle = GENERAL_FAILURE; viewModelScope.launch { repository.updateWage(value) } }
    fun updateNotifications(enabled: Boolean) { errorTitle = GENERAL_FAILURE; viewModelScope.launch { repository.updateNotifications(enabled) } }
    fun updateAnimation(enabled: Boolean) { errorTitle = GENERAL_FAILURE; viewModelScope.launch { repository.updateAnimation(enabled) } }
    fun updateReminderMinutes(value: Int) { errorTitle = GENERAL_FAILURE; viewModelScope.launch { repository.updateReminderMinutes(value) } }
    fun addRecord(segments: List<Segment>) = act("", "기록을 저장하지 못했어요") { s, t -> s.copy(data = DomainEngine.addRecord(s.data, segments, t)) }
    fun editRecord(id: String, revision: Long, segments: List<Segment>) = act("", "기록을 저장하지 못했어요") { s, t -> s.copy(data = DomainEngine.editRecord(s.data, id, revision, segments, t)) }
    fun deleteRecord(id: String, revision: Long) = act("", "기록을 저장하지 못했어요") { s, _ -> s.copy(data = DomainEngine.deleteRecord(s.data, id, revision)) }
    fun reset() = act("") { s, t -> PersistentState(DomainEngine.fresh(t), UserSettings(wage = EarningsCalculator.defaultWage(t.wallMillis)), revision = s.revision) }
    private fun quietly(change: (PersistentState) -> PersistentState) { errorTitle = GENERAL_FAILURE; viewModelScope.launch { repository.updateQuietly(change) } }
    /** Paying for a place and going there are one saved step: the ledger and the place move together. */
    fun unlockPlace(id: String) = act("", "열지 못했어요") { s, t ->
        SettingsPolicy.place(s.copy(data = DomainEngine.unlockPlace(s.data, id, t)), id)
    }
    fun goTo(place: String) = quietly { SettingsPolicy.place(it, place) }
    fun chooseLayout(room: String, layout: String) = quietly { SettingsPolicy.layout(it, room, layout) }
    fun buySnack(id: String) = act("", "사지 못했어요") { s, t -> s.copy(data = DomainEngine.buySnack(s.data, id, t)) }
    fun plant(id: String) = act("", "텃밭을 바꾸지 못했어요") { s, t -> s.copy(data = DomainEngine.plant(s.data, id, t)) }
    fun harvest() = act("", "텃밭을 바꾸지 못했어요") { s, t -> s.copy(data = DomainEngine.harvest(s.data, t)) }
    fun updateAllowance(enabled: Boolean) = quietly { SettingsPolicy.allowance(it, enabled) }
    fun updateFirstWeekday(value: Int) = quietly { SettingsPolicy.firstWeekday(it, value) }
    fun updatePayday(value: Int) = quietly { SettingsPolicy.payday(it, value) }
    fun updatePeriodStart(value: Int) = quietly { SettingsPolicy.periodStart(it, value) }
    fun updateGoal(value: Int) = quietly { SettingsPolicy.goal(it, value) }
    fun updateProgressNotification(enabled: Boolean) = quietly { SettingsPolicy.progressNotification(it, enabled) }
    fun badgesSeen(ids: Set<String>) { viewModelScope.launch { repository.record { SettingsPolicy.badgesSeen(it, ids) } } }
    fun clearMessage() = repository.clearMessage()
    fun clearError() = repository.clearError()
    fun refresh() { viewModelScope.launch { repository.refresh() } }
}
