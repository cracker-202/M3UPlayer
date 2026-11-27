package com.example.m3uplayer.data

data class SeriesEpisode(
    val channel: Channel,
    val season: Int,
    val episode: Int,
    val title: String
)

data class SeriesShow(
    val name: String,
    val logo: String?,
    val group: String,
    val episodes: List<SeriesEpisode>
)

object SeriesOrganizer {

    private val episodeRegex = Regex(
        """\bS(\d+)\s*E(\d+)\b""",
        RegexOption.IGNORE_CASE
    )

    private val seasonRegex = Regex(
        """\bS\d+\b""",
        RegexOption.IGNORE_CASE
    )

    fun organize(channels: List<Channel>): List<SeriesShow> {

        val grouped = linkedMapOf<Pair<String, String>, MutableList<SeriesEpisode>>()

        for (channel in channels) {

            val match = episodeRegex.find(channel.name)
                ?: continue

            val season = match.groupValues[1].toIntOrNull()
                ?: continue

            val episode = match.groupValues[2].toIntOrNull()
                ?: continue

            val prefix = channel.name
                .substring(0, match.range.first)
                .trim(' ', '-', ':', '|')

            val name = seasonRegex.split(prefix)
                .first()
                .trim(' ', '-', ':', '|')
                .ifBlank { prefix }
                .ifBlank { channel.name }

            val title = channel.name
                .substring(match.range.last + 1)
                .trim(' ', '-', ':', '|')
                .ifBlank { "Capítulo $episode" }

            val key = channel.group to name

            grouped.getOrPut(key) {
                mutableListOf()
            }.add(
                SeriesEpisode(
                    channel = channel,
                    season = season,
                    episode = episode,
                    title = title
                )
            )
        }

        return grouped.map { (key, episodes) ->

            val sorted = episodes.sortedWith(
                compareBy<SeriesEpisode> { it.season }
                    .thenBy { it.episode }
            )

            SeriesShow(
                name = key.second,
                logo = sorted.firstNotNullOfOrNull {
                    it.channel.logo
                },
                group = key.first,
                episodes = sorted
            )
        }
    }
}
