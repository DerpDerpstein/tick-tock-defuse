package com.ticktockpasscode.model

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject
import java.security.SecureRandom
import kotlin.math.min

object FuzzyMatcher {
    private val leadingArticleRegex = Regex("^(a|an|the)\\s+")
    private val punctuationRegex = Regex("[^a-z0-9\\s]")
    private val multiSpaceRegex = Regex("\\s+")

    fun normalize(input: String): String {
        val cleaned = input
            .lowercase()
            .replace(punctuationRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
        return cleaned.replace(leadingArticleRegex, "").trim()
    }

    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)

        for (i in 1..a.length) {
            curr[0] = i
            val ca = a[i - 1]
            for (j in 1..b.length) {
                val cost = if (ca == b[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }

    fun isMatch(target: String, guess: String, maxDistance: Int = 2): Boolean {
        val normTarget = normalize(target)
        val normGuess = normalize(guess)
        if (normTarget.isEmpty() || normGuess.isEmpty()) return false
        if (normTarget == normGuess) return true
        return levenshtein(normTarget, normGuess) <= maxDistance
    }
}

class PhraseBank(
    private val entries: List<PhraseEntry>,
    private val prefs: SharedPreferences? = null
) {
    private val secureRandom = SecureRandom()
    private val lock = Any()
    private val usedPhrases: MutableSet<String> = loadUsedPhrases()

    private fun loadUsedPhrases(): MutableSet<String> {
        val saved = prefs?.getStringSet(KEY_USED_PHRASES, emptySet()) ?: emptySet()
        return saved.toMutableSet()
    }

    private fun saveUsedPhrasesLocked() {
        prefs?.edit()?.putStringSet(KEY_USED_PHRASES, usedPhrases.toSet())?.apply()
    }

    private fun <T> secureShuffle(items: List<T>): MutableList<T> {
        val list = items.toMutableList()
        for (i in list.lastIndex downTo 1) {
            val j = secureRandom.nextInt(i + 1)
            val tmp = list[i]
            list[i] = list[j]
            list[j] = tmp
        }
        return list
    }

    /**
     * Draws [count] phrases from a persistent non-repeating shuffled deck (backed by
     * SharedPreferences + SecureRandom). Every phrase in the 1,824-phrase bank is played
     * once before the deck resets, and consecutive rounds avoid repeating the same category.
     */
    fun drawRandomSet(count: Int): List<PhraseEntry> {
        if (entries.isEmpty() || count <= 0) return emptyList()
        synchronized(lock) {
            val result = ArrayList<PhraseEntry>(count)
            var lastCategory: String? = null

            while (result.size < count) {
                var pool = entries.filter { it.phrase !in usedPhrases }
                if (pool.isEmpty()) {
                    // Entire bank exhausted — reset history (keeping current match phrases excluded)
                    val currentMatch = result.map { it.phrase }.toSet()
                    usedPhrases.clear()
                    usedPhrases.addAll(currentMatch)
                    pool = entries.filter { it.phrase !in usedPhrases }.ifEmpty { entries }
                }

                val shuffled = secureShuffle(pool)
                // Prefer a different category than the previous round when available
                val pickIdx = shuffled.indexOfFirst { it.category != lastCategory }.takeIf { it >= 0 } ?: 0
                val chosen = shuffled[pickIdx]
                result.add(chosen)
                usedPhrases.add(chosen.phrase)
                lastCategory = chosen.category
            }

            saveUsedPhrasesLocked()
            return result
        }
    }

    fun drawOne(exclude: Set<String> = emptySet()): PhraseEntry {
        synchronized(lock) {
            var pool = entries.filter { it.phrase !in usedPhrases && it.phrase !in exclude }
            if (pool.isEmpty()) {
                usedPhrases.clear()
                pool = entries.filter { it.phrase !in exclude }.ifEmpty { entries }
            }
            val chosen = pool[secureRandom.nextInt(pool.size)]
            usedPhrases.add(chosen.phrase)
            saveUsedPhrasesLocked()
            return chosen
        }
    }

    val size: Int get() = entries.size

    companion object {
        private const val PREFS_NAME = "tick_tock_phrase_history"
        private const val KEY_USED_PHRASES = "used_phrases"

        fun loadFromAssets(context: Context): PhraseBank {
            val jsonText = context.assets.open("phrases.json").bufferedReader().use { it.readText() }
            val root = JSONObject(jsonText)
            val arr = root.getJSONArray("phrases")
            val list = ArrayList<PhraseEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                val phrase = item.getString("phrase").trim().uppercase()
                val category = item.optString("category", "PASSCODE").trim()
                if (phrase.any { it in 'A'..'Z' }) {
                    list.add(PhraseEntry(phrase = phrase, category = category))
                }
            }
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return PhraseBank(list, prefs)
        }
    }
}
