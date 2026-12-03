package com.example.cardguesser.game

import com.example.cardguesser.data.WordEntry
import kotlin.random.Random

data class WordResult(val entry: WordEntry, val guessed: Boolean)

/** One round: a shuffled deck, the word currently shown and the answers given so far. */
class GameRound(entries: List<WordEntry>, random: Random = Random.Default) {
    private val deck = entries.shuffled(random)
    private var index = 0
    private var answered = false
    private val results = mutableListOf<WordResult>()

    /** The word currently on screen, or null once the deck is exhausted. */
    val current: WordEntry? get() = deck.getOrNull(index)

    /** Records the answer for the current word. Ignored if it was already answered. */
    fun mark(guessed: Boolean) {
        val word = current ?: return
        if (answered) return
        results += WordResult(word, guessed)
        answered = true
    }

    /** Moves to the next word and returns it, or null when there are no words left. */
    fun next(): WordEntry? {
        if (index < deck.size) index++
        answered = false
        return current
    }

    /** How many words the player has answered so far. */
    val answeredCount: Int get() = results.size

    /**
     * Ends the round. A word still on screen when the time runs out (or the round is left) counts
     * as not guessed; the results screen lets the players fix it if they got it right.
     */
    fun finish(): List<WordResult> {
        val word = current
        if (word != null && !answered) {
            results += WordResult(word, guessed = false)
            answered = true
        }
        return results.toList()
    }
}
