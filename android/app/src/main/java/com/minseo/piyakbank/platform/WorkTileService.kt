package com.minseo.piyakbank.platform

import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.minseo.piyakbank.R
import com.minseo.piyakbank.core.WatchAction
import com.minseo.piyakbank.core.WorkActions
import com.minseo.piyakbank.core.WorkShortcuts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The quick settings tile, Android's counterpart of the Control Center toggle: turning it on starts
 * a shift at the default wage, turning it off finishes the shift. The tile is redrawn from what is
 * saved every time the panel opens, and a tap acts only on the work the tile was last drawn for.
 */
class WorkTileService : TileService() {
    private val app get() = applicationContext as PiyakApplication

    override fun onStartListening() { app.repository.scope.launch { draw(refresh = true) } }

    override fun onClick() {
        val drawn = drawn(this)
        // Nothing was drawn yet, or the tile was unavailable: show the saved state, change nothing.
        if (drawn == null) { app.repository.scope.launch { draw(refresh = true) }; return }
        val run = Runnable { app.repository.scope.launch { OutsideWork.run(app, drawn.first, drawn.second); draw(refresh = false) } }
        // Finishing saves the shift and credits points: the system asks for the unlock first.
        if (drawn.first == WatchAction.FINISH && isLocked) unlockAndRun(run) else run.run()
    }

    private suspend fun draw(refresh: Boolean) {
        val repository = app.repository
        val state = try { if (refresh) repository.refresh(); repository.snapshot() }
            catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { null }
        val look = state?.let { WorkShortcuts.tile(it.data, it.settings.onboarded) }
        withContext(Dispatchers.Main) {
            // The panel may have closed while the state was read.
            val tile = try { qsTile } catch (_: Exception) { null } ?: return@withContext
            val label = getString(R.string.tile_label)
            val status = look?.status ?: "앱에서 기록을 확인해 주세요"
            tile.state = when { look?.action == null -> Tile.STATE_UNAVAILABLE; look.on -> Tile.STATE_ACTIVE; else -> Tile.STATE_INACTIVE }
            tile.label = label
            tile.contentDescription = "$label, $status"
            if (Build.VERSION.SDK_INT >= 29) tile.subtitle = status
            if (Build.VERSION.SDK_INT >= 30) tile.stateDescription = status
            // Remember the work this tile now stands for before it can be tapped.
            val edit = getSharedPreferences(STORE, Context.MODE_PRIVATE).edit().clear()
            val action = look?.action
            if (state != null && action != null) {
                val shown = WorkActions.shown(state.instanceId, state.data)
                edit.putString("action", action.name).putString("session", shown.session).putString("stage", shown.stage)
            }
            edit.apply()
            try { tile.updateTile() } catch (_: Exception) { }
        }
    }

    companion object {
        private const val STORE = "work_tile"

        /** The action the tile offered when it was last drawn, and the work it was drawn for. */
        internal fun drawn(context: Context): Pair<WatchAction, WorkActions.Shown>? = try {
            val prefs = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
            val action = WatchAction.entries.firstOrNull { it.name == prefs.getString("action", null) }
            val stage = prefs.getString("stage", null)
            if (action == null || stage == null) null else action to WorkActions.Shown(prefs.getString("session", null).orEmpty(), stage)
        } catch (_: ClassCastException) { null }
    }
}
