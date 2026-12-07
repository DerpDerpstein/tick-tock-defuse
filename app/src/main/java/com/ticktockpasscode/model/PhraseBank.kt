package com.ticktockpasscode.model

import android.content.Context
import org.json.JSONObject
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

class PhraseBank(private val entries: List<PhraseEntry>) {

    fun drawRandomSet(count: Int): List<PhraseEntry> {
        if (entries.isEmpty()) return emptyList()
        val shuffled = entries.shuffled()
        return if (count <= shuffled.size) {
            shuffled.take(count)
        } else {
            val result = mutableListOf<PhraseEntry>()
            while (result.size < count) {
                result.addAll(entries.shuffled())
            }
            result.take(count)
        }
    }

    val size: Int get() = entries.size

    companion object {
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
            return PhraseBank(list)
        }
    }
}
