package io.github.eyalshimshi.betterstips.util

import kotlin.math.abs

/**
 * An answer's likes and dislikes, apart (v0.27, D-213). Stips sends how many voted on it (`votes_count`) and the sum of
 * their votes (`votes_score`), so up = (count + score) / 2 and down = (count − score) / 2, exactly; numbers that don't
 * add up give nothing, never a guess. The idea is from MIC986's Stips++ extension. Pure.
 */
object VoteCounts {
    data class Split(val up: Int, val down: Int)

    /** The likes and dislikes, or null when Stips didn't say how many voted or the numbers don't add up. */
    fun split(count: Int?, score: Int): Split? {
        val c = count ?: return null
        if (c < 0 || abs(score) > c || (c + score) % 2 != 0) return null
        return Split((c + score) / 2, (c - score) / 2)
    }

    /** How many voted once your vote went from [from] to [to] (each 1, −1 or 0): a vote added or taken back counts. */
    fun countAfter(count: Int?, from: Int, to: Int): Int? =
        count?.let { it + (if (to != 0) 1 else 0) - (if (from != 0) 1 else 0) }
}
