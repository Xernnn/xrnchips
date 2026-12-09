package com.xern.xrnchips.domain

import kotlinx.serialization.Serializable

/*
 * Saved blind structures: the starting chips, the levels and what their lengths count, under a
 * name, so a night can start from "Quick" or "Deep" instead of typing the levels again.
 */

/** How many structures are kept. Saving one more drops the oldest. */
const val MAX_STRUCTURES = 12

@Serializable
data class Structure(
    val name: String,
    val startingChips: Int = 1000,
    val unit: DurationUnit = DurationUnit.MINUTES,
    val levels: List<BlindLevel> = listOf(BlindLevel()),
    val anteStyle: AnteStyle = AnteStyle.EVERYONE,
)

/** This setup's structure under [name]. The players and the bet limit are not part of it. */
fun GameSetup.structure(name: String): Structure = Structure(name.trim(), startingChips, unit, levels, anteStyle)

/** The setup with [structure] in place of its own, its players and bet limit kept. */
fun GameSetup.with(structure: Structure): GameSetup = copy(
    startingChips = structure.startingChips.coerceIn(1, MAX_CHIPS),
    unit = structure.unit,
    levels = structure.levels.take(MAX_LEVELS).ifEmpty { listOf(BlindLevel()) },
    anteStyle = structure.anteStyle,
)

/** Whether the setup is laid out as [structure] is. */
fun GameSetup.follows(structure: Structure): Boolean =
    startingChips == structure.startingChips && unit == structure.unit && levels == structure.levels && anteStyle == structure.anteStyle

/**
 * The list with [structure] kept: in place of one with the same name, whatever the capitals, or
 * else at the end, the oldest dropping off once there are [MAX_STRUCTURES].
 */
fun List<Structure>.keeping(structure: Structure): List<Structure> {
    val at = indexOfFirst { it.name.equals(structure.name, ignoreCase = true) }
    return if (at >= 0) toMutableList().apply { set(at, structure) } else (this + structure).takeLast(MAX_STRUCTURES)
}

fun List<Structure>.without(name: String): List<Structure> = filterNot { it.name.equals(name, ignoreCase = true) }
