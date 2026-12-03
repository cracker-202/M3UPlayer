package com.example.m3uplayer.data

import java.text.Normalizer
import java.util.Locale

object SmartSearch {

    private val accents = Regex("\\p{M}+")
    private val symbols = Regex("[^\\p{L}\\p{N}]+")
    private val spaces = Regex("\\s+")

    fun normalize(text: String): String {
        return Normalizer.normalize(
            text.lowercase(Locale.ROOT),
            Normalizer.Form.NFD
        )
            .replace(accents, "")
            .replace(symbols, " ")
            .replace(spaces, " ")
            .trim()
    }

    private fun distance(a: String, b: String): Int {
        val d = Array(a.length + 1) {
            IntArray(b.length + 1)
        }

        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j

        for (i in 1..a.length) {
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1

                d[i][j] = minOf(
                    d[i - 1][j] + 1,
                    d[i][j - 1] + 1,
                    d[i - 1][j - 1] + cost
                )

                if (i > 1 && j > 1 &&
                    a[i - 1] == b[j - 2] &&
                    a[i - 2] == b[j - 1]
                ) {
                    d[i][j] = minOf(
                        d[i][j],
                        d[i - 2][j - 2] + 1
                    )
                }
            }
        }

        return d[a.length][b.length]
    }

    fun score(query: String, title: String): Int {
        val q = normalize(query)
        val t = normalize(title)

        if (q.isEmpty()) return 1
        if (t.isEmpty()) return 0

        if (q == t) return 1000
        if (t.startsWith(q)) return 900
        if (t.contains(q)) return 800

        if (q.replace(" ", "") == t.replace(" ", "")) {
            return 850
        }

        val words = q.split(" ")
        val targets = t.split(" ")

        var total = 0

        for (word in words) {
            var best = 0

            for (target in targets) {
                val points = when {
                    word == target -> 100
                    target.startsWith(word) -> 85
                    word.length >= 3 &&
                        target.contains(word) -> 75

                    word.length >= 3 &&
                        word.length <= 40 &&
                        target.length <= 40 &&
                        kotlin.math.abs(
                            word.length - target.length
                        ) <= 2 -> {

                        val diff = distance(word, target)

                        val limit = when {
                            word.length <= 5 -> 1
                            else -> 2
                        }

                        if (diff <= limit) {
                            65 - diff * 10
                        } else 0
                    }

                    else -> 0
                }

                best = maxOf(best, points)
            }

            if (best == 0) return 0
            total += best
        }

        return total / words.size * 5
    }

    fun metadataScore(query: String, metadata: String): Int {
        val q = normalize(query)

        if (q.isEmpty() || metadata.isBlank()) return 0

        val words = q.split(" ")
        val targets = metadata.split(" ").toHashSet()

        var total = 0

        for (word in words) {
            val points = when {
                word in targets -> 100

                word.all { it.isDigit() } -> 0

                word.length >= 3 &&
                    targets.any { it.startsWith(word) } -> 75

                else -> 0
            }

            if (points == 0) return 0
            total += points
        }

        return total / words.size * 6
    }

    fun combinedScore(
        query: String,
        title: String,
        metadata: String
    ): Int {
        val titleScore = score(query, title)

        if (metadata.isBlank()) return titleScore

        val combined = normalize(title) + " " + metadata

        return maxOf(
            titleScore,
            metadataScore(query, combined)
        )
    }

    fun matches(query: String, title: String): Boolean {
        return score(query, title) > 0
    }

    fun rank(
        channels: List<Channel>,
        query: String,
        includeGroup: Boolean = false
    ): List<Channel> {

        if (query.isBlank()) return channels

        return channels.mapNotNull { channel ->


            val groupScore = if (includeGroup) {
                score(query, channel.group) / 2
            } else 0

            val metadata = MetadataIndex.movieText(channel)

            val result = maxOf(
                combinedScore(
                    query,
                    channel.name,
                    metadata
                ),
                groupScore
            )

            if (result > 0) {
                channel to result
            } else null
        }
            .sortedByDescending { it.second }
            .map { it.first }
    }
}
