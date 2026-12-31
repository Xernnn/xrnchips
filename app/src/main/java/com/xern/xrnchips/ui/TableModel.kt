package com.xern.xrnchips.ui

import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.xern.xrnchips.ChipsApp
import com.xern.xrnchips.data.SavedGame
import com.xern.xrnchips.data.Sfx
import com.xern.xrnchips.data.stateAt
import com.xern.xrnchips.domain.BlindLevel
import com.xern.xrnchips.domain.ElapsedSeconds
import com.xern.xrnchips.domain.GameSetup
import com.xern.xrnchips.domain.GameState
import com.xern.xrnchips.domain.Phase
import com.xern.xrnchips.domain.Street
import com.xern.xrnchips.domain.addChips
import com.xern.xrnchips.domain.addPlayer
import com.xern.xrnchips.domain.advance
import com.xern.xrnchips.domain.award
import com.xern.xrnchips.domain.checkOrCall
import com.xern.xrnchips.domain.fold
import com.xern.xrnchips.domain.giveUp
import com.xern.xrnchips.domain.leave
import com.xern.xrnchips.domain.newGame
import com.xern.xrnchips.domain.options
import com.xern.xrnchips.domain.raise
import com.xern.xrnchips.domain.reachedWarning
import com.xern.xrnchips.domain.rebuy
import com.xern.xrnchips.domain.restarted
import com.xern.xrnchips.domain.tick
import com.xern.xrnchips.domain.togglePause
import com.xern.xrnchips.domain.withDealer
import com.xern.xrnchips.domain.withLedger
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/**
 * What goes back on the table when Android has ended the app in the background while it was open,
 * with what Undo can step back through: the dealer pick as it was, as a game is first autosaved at
 * its first deal, or else the autosave with the time since it was written counted on its clock.
 * Null when there is neither.
 */
internal fun reopened(dealerPick: GameState?, autosave: SavedGame?, now: Long): Pair<GameState, List<GameState>>? = when {
    dealerPick != null -> dealerPick to emptyList()
    autosave != null -> autosave.stateAt(now) to autosave.history
    else -> null
}

/**
 * The game on the table. Players' moves go through the rules in the domain package; this class
 * paces the steps the table takes by itself (dealing a street, paying a pot, starting the next
 * hand), keeps what Undo can go back to, runs the level clock and saves after every move.
 */
class TableModel(app: Application, saved: SavedStateHandle) : AndroidViewModel(app) {
    private val chips = app as ChipsApp
    val store get() = chips.store
    private val main = Handler(Looper.getMainLooper())
    private val json = Json { ignoreUnknownKeys = true }

    var game by mutableStateOf<GameState?>(null)
        private set

    /** True while the table is playing out a street change or a payout, and takes no input. */
    var busy by mutableStateOf(false)
        private set

    var canUndo by mutableStateOf(false)
        private set

    /** Set for a moment when a hand opens a new blind level. */
    var raisedBlinds by mutableStateOf<BlindLevel?>(null)
        private set

    /** Counts each time the level clock goes into its last minute; the table buzzes when it moves. */
    var warnings by mutableIntStateOf(0)
        private set

    private val history = ArrayList<GameState>()
    private var stepping: Job? = null
    private var notice: Job? = null

    /** Whether the autosave still holds another game than the one on the table, which its first autosave replaces. */
    private var another = false

    /**
     * The dealer pick that was open when Android ended the app, from the state Android keeps with
     * the screens: the autosave still holds the game before it. Used once, by [reopen].
     */
    private var dealerPick: GameState? = saved.get<Bundle>(DEALER_PICK)?.getString(STATE)?.let { text ->
        runCatching { json.decodeFromString(GameState.serializer(), text) }.getOrNull()
    }

    init {
        saved.setSavedStateProvider(DEALER_PICK) {
            Bundle().apply {
                putString(STATE, game?.takeIf { it.phase == Phase.DEALER }?.let { json.encodeToString(GameState.serializer(), it) })
            }
        }
        viewModelScope.launch {
            // Counted in real time: the phone holds this loop while the app is left for another.
            val elapsed = ElapsedSeconds(SystemClock.elapsedRealtime())
            while (true) {
                delay(1000)
                val seconds = elapsed.since(SystemClock.elapsedRealtime())
                val now = game ?: continue
                val next = now.tick(seconds)
                if (next !== now) {
                    game = next
                    if (next.reachedWarning(now)) {
                        play(Sfx.WARN)
                        warnings++
                    }
                }
            }
        }
    }

    fun start(setup: GameSetup) {
        store.rememberPlayers(setup.players.map { it.name })
        open(newGame(setup), emptyList(), another = true)
    }

    fun resume(saved: SavedGame) = open(saved.state.withLedger(), saved.history, another = !saved.auto)

    /** Back to the dealer pick with the players and stacks the game began with. */
    fun restart() {
        val now = game ?: return
        open(now.restarted(), emptyList(), another = true)
    }

    /**
     * Puts back the table Android ended the app with in the background, as [reopened] has it. [done]
     * is told, on the main thread, whether there was a game to put back.
     */
    fun reopen(done: (Boolean) -> Unit) {
        store.autosaved { autosave ->
            main.post {
                if (game == null) reopened(dealerPick, autosave, System.currentTimeMillis())?.let { (state, past) -> open(state, past, another = dealerPick != null) }
                dealerPick = null
                done(game != null)
            }
        }
    }

    fun close() {
        // The clock has run on since the last move: the autosave keeps where it stands, as leaving the app does.
        autosave()
        stepping?.cancel()
        notice?.cancel()
        game = null
        history.clear()
        canUndo = false
        busy = false
        raisedBlinds = null
    }

    fun dealer(seat: Int) = act(record = false) { it.withDealer(seat) }

    fun fold() = act(Sfx.FOLD) { it.fold() }

    fun checkOrCall() {
        val check = game?.options()?.check ?: return
        act(if (check) Sfx.CHECK else Sfx.CHIPS) { it.checkOrCall() }
    }

    fun raise(amount: Int) = act(Sfx.CHIPS) { it.raise(amount) }

    fun award(winners: List<List<Int>>) = act(Sfx.WIN) { it.award(winners) }

    fun addPlayer(seat: Int, name: String, chips: Int) {
        store.rememberPlayers(listOf(name))
        act { it.addPlayer(seat, name, chips) }
    }

    fun addChips(seat: Int, amount: Int) = act { it.addChips(seat, amount) }

    fun leave(seat: Int) = act { it.leave(seat) }

    fun rebuy(seat: Int, chips: Int) = act { it.rebuy(seat, chips) }

    fun giveUp(seat: Int) = act { it.giveUp(seat) }

    /** A pause is kept like a move, so Continue finds the clock stopped where it was stopped. */
    fun togglePause() {
        val now = game ?: return
        val next = now.togglePause()
        if (next == now) return
        game = next
        autosave()
    }

    /** Steps back one move. The level clock keeps the time it has now unless the blinds change with it. */
    fun undo() {
        val now = game ?: return
        if (busy || history.isEmpty()) return
        val back = history.removeAt(history.lastIndex)
        game = if (back.levelIndex == now.levelIndex) back.copy(secondsLeft = now.secondsLeft, paused = now.paused) else back
        canUndo = history.isNotEmpty()
        settle()
    }

    /** [done] is told, on the main thread, whether the game reached the disk. False when there's no game. */
    fun save(done: (Boolean) -> Unit): Boolean {
        val now = game ?: return false
        store.save(now, history) { ok -> main.post { done(ok) } }
        return true
    }

    /** The clock moves without a move being made, so the autosave is refreshed when the app is left. */
    fun flush() = autosave()

    private fun open(state: GameState, past: List<GameState>, another: Boolean) {
        this.another = another
        stepping?.cancel()
        history.clear()
        history.addAll(past)
        canUndo = history.isNotEmpty()
        raisedBlinds = null
        game = state
        settle()
    }

    private fun act(sound: Sfx? = null, record: Boolean = true, change: (GameState) -> GameState) {
        val before = game ?: return
        if (busy) return
        val after = change(before)
        if (after == before) return
        if (record) {
            history += before
            if (history.size > MAX_HISTORY) history.removeAt(0)
            canUndo = true
        }
        sound?.let(::play)
        game = after
        arrived(before, after)
        settle()
    }

    /**
     * What a new state calls for besides being shown: the notice and sound of a higher blind
     * level, applause at the end, and, if wanted, a note for the player whose turn it now is.
     */
    private fun arrived(before: GameState, after: GameState) {
        if (after.phase == Phase.GAME_OVER && before.phase != Phase.GAME_OVER) play(Sfx.APPLAUSE)
        if (after.hand != before.hand && after.levelUp) {
            announce(after.level)
            play(Sfx.LEVEL)
        }
        val turnMoved = after.phase == Phase.BETTING &&
            (before.phase != Phase.BETTING || before.active != after.active || before.hand != after.hand || before.street != after.street)
        if (turnMoved && store.settings.value.turnSound) {
            // A beat later, so it does not land on top of the chips or the cards.
            viewModelScope.launch {
                delay(TURN_CUE_DELAY)
                play(Sfx.TURN)
            }
        }
    }

    /** Plays out ROUND_END and HAND_END one step at a time so each can be seen, then saves. */
    private fun settle() {
        stepping?.cancel()
        if (game?.phase.let { it != Phase.ROUND_END && it != Phase.HAND_END }) {
            busy = false
            autosave()
            return
        }
        busy = true
        stepping = viewModelScope.launch {
            // The last move stays on screen for a moment; a board run out with nobody left to bet goes quicker.
            var pause = STREET_PAUSE
            while (true) {
                when (game?.phase) {
                    Phase.ROUND_END -> {
                        delay(pause)
                        pause = RUNOUT_PAUSE
                        val now = game ?: break
                        val next = now.advance()
                        when {
                            next.phase == Phase.HAND_END -> play(Sfx.WIN)
                            next.street == Street.FLOP && now.street != Street.FLOP -> play(Sfx.DEAL)
                            next.street != now.street -> play(Sfx.CARD)
                        }
                        game = next
                        arrived(now, next)
                    }
                    Phase.HAND_END -> {
                        delay(PAYOUT_PAUSE)
                        pause = STREET_PAUSE
                        val now = game ?: break
                        val next = now.advance()
                        game = next
                        arrived(now, next)
                    }
                    else -> break
                }
            }
            busy = false
            autosave()
        }
    }

    private fun announce(level: BlindLevel) {
        notice?.cancel()
        raisedBlinds = level
        notice = viewModelScope.launch {
            delay(NOTICE_TIME)
            raisedBlinds = null
        }
    }

    /** Also in the middle of a step: opening the game again plays the step out. The dealer pick isn't kept here. */
    private fun autosave() {
        val now = game ?: return
        if (now.phase == Phase.DEALER) return
        if (another) store.autosaveAnother(now, history) else store.autosave(now, history)
        another = false
    }

    private fun play(sfx: Sfx) {
        if (store.settings.value.sound) chips.sounds.play(sfx)
    }

    private companion object {
        const val MAX_HISTORY = 200
        const val STREET_PAUSE = 650L
        const val RUNOUT_PAUSE = 280L
        const val PAYOUT_PAUSE = 1500L
        const val NOTICE_TIME = 2200L
        const val TURN_CUE_DELAY = 300L
        const val DEALER_PICK = "dealerPick"
        const val STATE = "state"
    }
}
