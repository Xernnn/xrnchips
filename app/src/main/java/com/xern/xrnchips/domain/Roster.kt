package com.xern.xrnchips.domain

/*
 * The player list: the names of everyone who has played, newest first, so a seat can be filled
 * with a tap instead of typing the same names every night.
 */

/** How many names the player list keeps. The one not seen for longest drops off first. */
const val KNOWN_PLAYERS = 40

/**
 * The list after a game with [names]: those first, in the order given, then everyone else as
 * before. A name is one person whatever the capitals, and the newest spelling is kept.
 */
fun List<String>.remembering(names: List<String>): List<String> {
    val fresh = names.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
    return (fresh + filter { old -> fresh.none { it.equals(old, ignoreCase = true) } }).take(KNOWN_PLAYERS)
}

fun List<String>.forgetting(name: String): List<String> = filterNot { it.equals(name.trim(), ignoreCase = true) }

/**
 * The names to offer for a seat: the ones that start with what has been typed and are not
 * [taken], without the one already typed in full.
 */
fun List<String>.offered(typed: String, taken: (String) -> Boolean): List<String> {
    val start = typed.trim()
    return filter { !taken(it) && it.startsWith(start, ignoreCase = true) && !it.equals(start, ignoreCase = true) }
}
