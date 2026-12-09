package com.xern.xrnchips.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.xern.xrnchips.data.Settings
import com.xern.xrnchips.data.Store
import com.xern.xrnchips.domain.BlindLevel
import com.xern.xrnchips.domain.MAX_CHIPS
import com.xern.xrnchips.domain.GameSetup
import com.xern.xrnchips.domain.GameState
import com.xern.xrnchips.domain.Phase
import com.xern.xrnchips.domain.SetupPlayer
import com.xern.xrnchips.domain.Street
import com.xern.xrnchips.domain.advance
import com.xern.xrnchips.domain.award
import com.xern.xrnchips.domain.checkOrCall
import com.xern.xrnchips.domain.fold
import com.xern.xrnchips.domain.giveUp
import com.xern.xrnchips.domain.leave
import com.xern.xrnchips.domain.newGame
import com.xern.xrnchips.domain.raise
import com.xern.xrnchips.domain.settled
import com.xern.xrnchips.domain.structure
import com.xern.xrnchips.domain.tick
import com.xern.xrnchips.domain.withDealer
import java.nio.file.Files

// Screens rendered without a phone, debug builds only:
// android preview render "?:app" --fqn=com.xern.xrnchips.ui.PreviewsKt.<Name>

@Composable
private fun Frame(content: @Composable () -> Unit) {
    ChipsTheme(Settings()) { Box(Modifier.fillMaxSize().background(Ink.Black)) { content() } }
}

@Preview(name = "Start", widthDp = 393, heightDp = 852)
@Composable
fun StartPreview() = Frame { StartScreen(onContinue = {}, onPlay = {}, onLoad = {}, onSettings = {}, onAbout = {}) }

@Preview(name = "About", widthDp = 393, heightDp = 600)
@Composable
fun AboutPreview() = Frame { AboutScreen(onBack = {}, onLicenses = {}) }

/** Every weight the app uses, with an "@", which the static Bold and Heavy files draw as "&". */
@Preview(name = "Weights", widthDp = 393, heightDp = 380)
@Composable
fun WeightsPreview() = Frame {
    Column(Modifier.padding(20.dp)) {
        listOf(
            "Normal" to FontWeight.Normal,
            "Medium" to FontWeight.Medium,
            "SemiBold" to FontWeight.SemiBold,
            "Bold" to FontWeight.Bold,
            "ExtraBold" to FontWeight.ExtraBold,
            "Black" to FontWeight.Black,
        ).forEach { (name, weight) -> Text("@sam wins 1,250 · $name", style = type(24, weight)) }
    }
}

private val players = listOf(0 to "Alex", 1 to "Sam", 3 to "Jo", 4 to "Kim", 5 to "Lee", 7 to "Max")

/** Six made-up players on the flop: everyone called preflop, then the first to act bets. */
private val onTheFlop = run {
    var game = newGame(GameSetup(players = players.map { (seat, name) -> SetupPlayer(seat, name) })).withDealer(4)
    repeat(players.size) { if (game.phase == Phase.BETTING && game.street == Street.PREFLOP) game = game.checkOrCall() }
    repeat(3) { if (game.phase != Phase.BETTING) game = game.advance() }
    game.raise(40)
}

/** The game screen as GameScreen lays it out, without the model behind it. */
@Composable
private fun TableScreen(game: GameState) {
    val settings = Settings()
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 10.dp)) {
            MenuButton(enabled = true, onClick = {}, modifier = Modifier.align(Alignment.CenterStart))
            Text(streetTitle(game.street), Modifier.align(Alignment.Center), style = type(28, FontWeight.ExtraBold))
        }
        Table(game = game, felt = felt(settings.felt), inBlinds = settings.stacksInBlinds, onClock = {}, modifier = Modifier.weight(1f))
        ActionBar(game = game, settings = settings, enabled = true, onCheckOrCall = {}, onRaise = {}, onFold = {})
    }
}

@Preview(name = "Table", widthDp = 393, heightDp = 852)
@Composable
fun TablePreview() = Frame { TableScreen(onTheFlop) }

/** 45 seconds left of a 15-minute level: the countdown in amber. */
@Preview(name = "Last minute", widthDp = 393, heightDp = 852)
@Composable
fun LastMinutePreview() = Frame {
    val setup = GameSetup(
        levels = listOf(BlindLevel(10, 5, duration = 15), BlindLevel(20, 10)),
        players = players.map { (seat, name) -> SetupPlayer(seat, name) },
    )
    TableScreen(newGame(setup).withDealer(4).tick(15 * 60 - 45))
}

/** The dealer pick over an empty table, before the first hand. */
@Preview(name = "Dealer", widthDp = 393, heightDp = 852)
@Composable
fun DealerPreview() = Frame {
    val waiting = newGame(GameSetup(players = players.map { (seat, name) -> SetupPlayer(seat, name) }))
    DealerDialog(game = waiting, feltIndex = 0, onPick = {}, onRandom = {}, onBack = {})
}

/** A question before something that can't be undone: the longest of them, with its back arrow. */
@Preview(name = "Confirm", widthDp = 393, heightDp = 852)
@Composable
fun ConfirmPreview() = Frame { Confirm("Exit to the start screen?", onConfirm = {}, onClose = {}, onBack = {}) }

/** A store in a throwaway folder, holding the same made-up players. */
@Composable
private fun previewStore(): Store = remember {
    Store(Files.createTempDirectory("xrnchips-preview").toFile()).apply {
        updateSetup { it.copy(players = players.map { (seat, name) -> SetupPlayer(seat, name) }, payout = listOf(50, 30, 20)) }
        updateSettings { it.copy(price = 20) }
        keepStructure(GameSetup().structure("Quick"))
        keepStructure(GameSetup(startingChips = 5000).addLevel().addLevel().structure("Deep"))
        keepStructure(GameSetup(startingChips = 2000).structure("Heads-up"))
    }
}

@Preview(name = "Play", widthDp = 393, heightDp = 852)
@Composable
fun SetupPreview() = Frame { SetupScreen(previewStore(), feltIndex = 0, onBack = {}, onStart = {}) }

/** A seat being named, with names from earlier games to tap. */
@Preview(name = "Name", widthDp = 393, heightDp = 852)
@Composable
fun NamePreview() = Frame {
    NameDialog(
        initial = null,
        taken = { name -> name == "Kim" },
        known = listOf("Kim", "Alex", "Sam", "Jo", "Lee", "Max", "Robin", "Tess"),
        onSave = {},
        onDelete = {},
        onClose = {},
    )
}

/** Naming the structure on the Play screen. */
@Preview(name = "Structure", widthDp = 393, heightDp = 600)
@Composable
fun StructurePreview() = Frame { StructureDialog(initial = "Deep", onSave = {}, onClose = {}) }

/** Everyone folds to the last one in, and the next hand is dealt. */
private fun GameState.foldAround(): GameState {
    var s = this
    while (s.phase == Phase.BETTING) s = s.fold()
    return s.settled()
}

/** A tournament paid 50/30/20 played out: Kim leaves, then Jo, and the bigger stack of the last two wins it all in. */
private val finished = run {
    var s = newGame(
        GameSetup(
            players = listOf(SetupPlayer(0, "Alex"), SetupPlayer(2, "Sam"), SetupPlayer(4, "Jo"), SetupPlayer(6, "Kim")),
            payout = listOf(50, 30, 20),
        ),
    ).withDealer(0)
    s = s.leave(6).foldAround().leave(4).foldAround()
    s = s.raise(MAX_CHIPS).checkOrCall().settled()
    val big = s.players.maxBy { it.chips + it.total }.seat
    s = s.award(s.pots.map { listOf(big) }).advance()
    s.giveUp(s.players.first { it.seat != big }.seat)
}

@Preview(name = "Winner", widthDp = 393, heightDp = 852)
@Composable
fun WinnerPreview() = Frame {
    WinnerDialog(game = finished, price = 20, canUndo = true, onUndo = {}, onResults = {}, onRestart = {}, onExit = {})
}

@Preview(name = "Results", widthDp = 393, heightDp = 852)
@Composable
fun ResultsPreview() = Frame { ResultsDialog(game = finished, price = 20, onPrice = {}, onBack = {}, onClose = {}) }

/** Load with a saved game, and Import, Export and Delete all along the top. */
@Preview(name = "Load", widthDp = 393, heightDp = 600)
@Composable
fun LoadPreview() = Frame {
    // On the calling thread, so the save is there for the first frame.
    val store = remember {
        Store(Files.createTempDirectory("xrnchips-preview").toFile(), disk = { it.run() }).apply { save(onTheFlop, emptyList()) }
    }
    LoadScreen(store, onBack = {}, onPlay = {})
}
