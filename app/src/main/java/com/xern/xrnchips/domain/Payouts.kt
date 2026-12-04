package com.xern.xrnchips.domain

/*
 * Payouts for a tournament: everyone pays the buy-in (the price of a starting stack, and again for
 * each rebuy), and the pool goes to the best places by fixed shares. Places come from the order
 * players lost their seats, the first out finishing last.
 */

/** The ways the pool can be split, as the Play screen offers them: off, winner takes all, two places, three. */
val PAYOUTS: List<List<Int>> = listOf(emptyList(), listOf(100), listOf(65, 35), listOf(50, 30, 20))

/** A paid place: 1 for the winner. [name] is null while that place is still being played for. */
data class Prize(val place: Int, val name: String?, val amount: Int)

/**
 * Everyone who has played, best place first. The bottom places fill from the first player out;
 * once the game is over the winner is first and the others still at the table follow, more
 * chips first, then the bigger stack when the last hand was dealt. Places not yet played out
 * are null.
 */
fun GameState.places(): List<String?> {
    fun known(name: String) = ledger.firstOrNull { it.name.equals(name, ignoreCase = true) }?.name ?: name
    val top = if (phase != Phase.GAME_OVER) {
        emptyList()
    } else {
        val rest = players.filter { it.seat != winner }.sortedWith(compareByDescending<Player> { it.chips }.thenByDescending { it.dealt })
        (listOfNotNull(player(winner)) + rest).map { known(it.name) }
    }
    val bottom = out.reversed().map(::known).filter { name -> top.none { it.equals(name, ignoreCase = true) } }
    val open = (ledger.size - top.size - bottom.size).coerceAtLeast(0)
    return top + List(open) { null } + bottom
}

/**
 * [pool] split by [shares] over no more places than there are [entrants], the shares scaled up
 * when there are fewer. Amounts are whole units, rounded down; what that leaves goes to first.
 */
fun prizePool(pool: Int, shares: List<Int>, entrants: Int): List<Int> {
    val paid = shares.take(entrants.coerceAtLeast(0))
    val total = paid.sum()
    if (pool <= 0 || total <= 0) return emptyList()
    val amounts = paid.map { (pool.toLong() * it / total).toInt() }.toMutableList()
    amounts[0] += pool - amounts.sum()
    return amounts
}

/** What everyone paid in money, when a starting stack costs [price]. */
fun GameState.pool(price: Int): Int = ledger.sumOf { worth(it.paidIn, price, setup.startingChips) }

/** The paid places with who holds them so far. Empty when the game is not paid by places or has no price. */
fun GameState.prizes(price: Int): List<Prize> {
    if (setup.payout.isEmpty() || price <= 0) return emptyList()
    val places = places()
    return prizePool(pool(price), setup.payout, ledger.size).mapIndexed { i, amount -> Prize(i + 1, places.getOrNull(i), amount) }
}

/**
 * Everyone's result in money once the game is over and every paid place has a name: their prize
 * less what they paid. They add up to zero, for [settle]. Null until then.
 */
fun GameState.prizeResults(price: Int): List<Pair<String, Int>>? {
    if (phase != Phase.GAME_OVER) return null
    val prizes = prizes(price)
    if (prizes.isEmpty() || prizes.any { it.name == null }) return null
    return ledger.map { account ->
        val won = prizes.filter { it.name.equals(account.name, ignoreCase = true) }.sumOf { it.amount }
        account.name to won - worth(account.paidIn, price, setup.startingChips)
    }
}
