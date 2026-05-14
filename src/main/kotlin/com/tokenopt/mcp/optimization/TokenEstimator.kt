package com.tokenopt.mcp.optimization

/**
 * Cheap token estimator. Real BPE tokenization would be more accurate but
 * pulls in a heavy native dependency for what is fundamentally a budgeting
 * heuristic — a 10-15% error margin is fine for "don't blow past 25k tokens".
 *
 * Calibrated against tiktoken on English+JSON corpora: ~3.6 chars/token is
 * a reasonable median for mixed prose and JSON keys.
 */
object TokenEstimator {
    private const val CHARS_PER_TOKEN = 3.6

    fun estimate(text: String): Int = (text.length / CHARS_PER_TOKEN).toInt() + 1

    /** Returns true if [text] is at or under [budget] estimated tokens. */
    fun withinBudget(text: String, budget: Int): Boolean = estimate(text) <= budget
}
