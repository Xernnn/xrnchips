# Status

Version 0.6.1 (build 13); 0.5.4 (build 11) or earlier on the phone until rounds 6 and 8 ship. Unit tests last run on 9 December 2026.

## What has been tested

**Unit tests** (`./gradlew :app:testDebugUnitTest`, 85 tests, all passing).

- `EngineTest.sessionMatchesTheReference` replays an eight-hand session that was first played on
  the reference app (see below) with the same seats, stacks and moves. The stacks, bets, pots,
  turns, raise limits, shortcut amounts, blind levels and showdown lists it asserts were read off
  that app's screen, except at the three points where this app now does something else on purpose,
  which the test marks. It covers antes, a re-raise, a split pot with an odd chip, a player
  leaving, three buy-ins, a four-way all-in with two side pots, a one-chip all-in whose unmatched
  chips come back, heads-up play, a short all-in raise, adding chips after a fold, three blind
  increases, the end of the game and the final accounts.
- The other engine tests cover the raise rule (a short all-in, several that add up, a short bet
  after checks), pot limit, the big blind ante with a stack too short for it, buying back in and
  leaving when broke, a returning player's account, an eight-handed button move, splitting, folded
  chips in side pots, the minutes clock and time away from the app, the clock before the first deal,
  blinds posted from a stack too small for them, and calls and raises capped at what the others can
  match.
- `RandomPlayTest` plays 1,500 seeded games of random moves, from two to eight players with
  uneven stacks, antes, pot limit, the big blind ante and both kinds of clock, with players leaving,
  buying in, topping up and buying back in. After every step it checks that no chip is made or
  lost, that the results cancel out, that the turn is with someone who can act, that a round
  closes only when nobody able to bet owes anything, that calls and raises stay within the rules,
  and that the showdown's pots add up and each has a live winner.
- `StoreTest` covers a save being on the disk before it is reported saved, a failed write that
  leaves nothing half written, reading the saved games off the opening thread, saves and deletes
  made before that read is done, the autosave asked for as the app opens coming from the disk, and
  the player list and saved structures surviving a restart.
- `RosterTest` covers the player list: newest first, the length limit, one name whatever the
  capitals, and which names a seat is offered.
- `StructureTest` covers what a saved structure keeps and leaves, one from another version with no
  levels, saving over a name whatever the capitals, and the name's length.
- `WarningTest` covers the one-minute warning: once per level, time away, a one-minute level, a
  paused clock, the last level and levels counted in hands.
- `PayoutTest` covers the finishing order over several hands, two out in one hand, a rebuy and a
  returning player, the prizes and settle-up of a finished game, the pool split and an older save.
- `BackupTest` covers export and import: everything moving to a second phone and surviving a
  restart, a file imported twice or onto its own phone, files that are not backups, games that
  would break the table, names that are not the app's own, a full list of structures, a file too
  large to import or to export, and a failed write.
- `LoadFactsTest` checks that a saved game's card under Load groups its amounts as the table does.
- `ContinueTest` checks that Continue offers an unfinished autosave and not a finished game.
- `ReopenTest` covers what goes back on the table after Android ends the app in the background:
  the autosave with the time away counted on its clock (a level used up, a paused clock, a clock
  set back, a finished game), the dealer pick rather than the game before it, and nothing kept.
- `LedgerTest` covers settling up: that the payments square everyone, that they are as few as
  possible in a case where pairing the biggest loser with the biggest winner is not, 300 random
  sets of results, money that still adds up after rounding, and the shared settle-up text.
- `SetupTest` covers the Play screen's field rules, including what switching between hands and
  minutes does to the lengths.
- `FontTest` reads every font the app ships and checks that none draws "@" with the "&" outline,
  as MiSans Latin's static Bold and Heavy do; ExtraBold and Black come from the variable cut.

**By hand on an emulator** (Android 15, 1080 x 2400) with the debug build: the same session through
the real screens, plus the Play screen's fields and name dialog, every control of the raise dialog,
Manage (add chips refused and allowed, leave table, buy-in), Undo, Save, Load and resuming, Exit,
the winner dialog, an eight-player table, the minutes clock with pause and a level change, Back at
the table and in dialogs, holding versus tapping, hold time 0, and double tap. Settings, About and
Licenses were opened and looked at.

**The release build** (shrunk by R8, about 2 MB) on the same emulator, installed over the debug
build: it read the games the debug build had saved, resumed one, took a move, saved and listed it.
Also with this build: renaming and deleting a player, removing a level, deleting one save and all
saves, the felt picker and resetting the settings, the hand rankings, adding chips to a folded
player and undoing it, Restart, and Undo from the showdown.

**The table's motion** was checked from a screen recording of a call and a street change: the
stack and pot counting, the bets sliding into the pot and the card dropping onto the board.

**The ledger and the newer rules**, on the emulator with the debug build: Continue from the start
screen, the question before Reset, a three-way all-in after which one player bought back in for
less and one left, the results and the payments for that game, stacks in big blinds, the big blind
ante being posted, and the pot-limit cap in the raise dialog.

**On a phone** (Redmi Note 14 5G, Android 15): the app installs, starts and deals a hand.

## Not tested

- The sounds have not been listened to. They were only checked to be present, the right length and
  not clipped. That includes the two newest, for the blinds going up and for a new turn.
- Vibration.
- Screens narrower than 360 dp or with a large font scale.
- The changes of 2 December 2026 to the screens, the dealer pick's back arrow and the autosave
  written when the clock is paused and when the table is left, have only been compiled, and the
  dialog drawn in a preview. They have not been run on a phone or an emulator.
- The changes of 3 December 2026 have not been run on a phone or an emulator either: the table
  coming back after Android ends the app in the background (what goes back is unit tested; Android
  recreating the screens is not), Continue left out for a finished game, and the questions without
  sentences (drawn in previews).
- The round-6 features of 4 to 9 December 2026 have been unit tested and drawn in previews, not run
  on a phone: the player list's chips, saved structures, the one-minute warning's sound, buzz and
  amber countdown, payouts, the share sheet from Results, and Export and Import through the file
  picker (moving a file between two phones in particular).
- The library update of 4 December 2026 (Compose 1.13, Material3 1.5, lifecycle 2.11, Kotlin 2.5,
  target API 37) has not been run on a phone or an emulator, nor on Android 16 or 17. Every screen
  and sheet was drawn in a preview before and after and came out the same, and the tests, lint and
  the release build pass.

## Where it differs from the reference

xrnchips is modelled on Pocket Poker Chips 3.0.0 for Android and follows its screens, flows and
betting rules. It was written from that app's behaviour alone, and shares no code, art, sound or
font with it. The differences:

**On purpose**

- A player out of chips is asked whether to buy back in or leave. The reference removes them
  without asking, so a rebuy there means typing the player in again.
- The app keeps accounts and settles up. The reference has nothing of the kind.
- The raise rule is the usual one: an all-in for less than a full raise does not change the
  minimum and does not let players who have already acted raise again. The reference treats it as
  a full raise on both counts.
- Nobody is asked to call more, or offered a raise, beyond what someone else still in the hand
  could put in. The reference asks for the call and offers the raise, and the chips come back as a
  pot only their owner can win.
- Antes go into the main pot as dead money. The reference counts them as part of each player's
  bet, which comes to the same thing while everyone posts the same ante.
- Pot limit and the big blind ante are choices on the Play screen that the reference does not
  have, as are showing stacks in big blinds and the sound for a new turn.
- The player to act is named above the action buttons, and the blinds going up has a sound.
- The start screen has Continue while an unfinished game is in the autosave, and Reset on the Play
  screen asks first. The reference resets at once.
- Its own name, icon, colours, typeface, drawings, sounds and wording.
- No ads, so no Remove Ads button and no Restore Purchase. About has no Feedback, Rate App or
  Privacy Policy links, as there is no store listing and nothing is collected.
- Heads-up, the dealer always posts the small blind. The reference does the same except in the hand
  after the small blind's player left a three-handed table, where it made the dealer the big blind.
- The Back button works: it closes dialogs, goes back a screen, and opens the menu at the table.
  The reference ignores it everywhere.
- Action buttons are rounded rectangles that fill from the left while held, rather than round
  buttons with a ring.
- The player to act is marked harder than in the reference: a thick glowing ring and a mint tint
  on the seat, a mint name, and a mint "Ann's turn" pill over the action buttons (asked for after
  a play test on 7 November 2026).
- The blinds, the next level and what is left of the level are in the middle of the table above the
  board, where the reference has them in a box in the top right corner.
- Switching between hands and minutes sets every level's length to 4 hands or 15 minutes, and that
  is also the length the first added level gets. The reference keeps the numbers when the unit
  changes and starts at 30.
- A live player has no card marker. The reference shows two cards above the seat; here a player
  who folded is dimmed instead.
- Touching a number field clears it and shows the old value faintly, where the reference selects
  the old value. Typing replaces it either way.
- A Duration of 0 or nothing is refused. The reference keeps it.
- The notice that the blinds went up does not block the table while it shows.
- The status bar stays visible.

**Not known to match** (the reference was not probed for these)

- Whether its Undo takes back add chips, leave table and buy-in, and whether a loaded game can
  still be undone. Here both are true.
- Whether its Delete all removes the autosave. Here it does.
- How many blind levels it allows. Here 20.
- Its minimum raise after an all-in that added less than a big blind. Here the minimum is the size
  of the last bet or raise whatever it was, as the reference showed for a larger short all-in.
- Its default hold time, vibration and table colour on a fresh install. The values here are the
  ones found on a phone that had been in use.
- Whether a double tap replaces holding or adds to it. Here it adds, and holding kept working on
  the reference with double tap on.
