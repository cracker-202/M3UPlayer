package com.example.m3uplayer.data

object CatalogClassifier {

    private val seriesKeys = listOf(
        "serie", "series", "teleserie",
        "novela", "anime", "temporada",
        "episodio", "capitulo"
    )

    private val movieKeys = listOf(
        "vod", "pelicula", "película",
        "filme", "movie", "cine", "estreno"
    )

    fun isSeries(channel: Channel): Boolean {
        val group = channel.group.lowercase()
        return seriesKeys.any { it in group }
    }

    fun isMovie(channel: Channel): Boolean {
        val group = channel.group.lowercase()
        return seriesKeys.none { it in group } &&
            movieKeys.any { it in group }
    }

    fun movies(channels: List<Channel>): List<Channel> =
        channels.filter(::isMovie)

    fun series(channels: List<Channel>): List<Channel> =
        channels.filter(::isSeries)

    fun classify(channels: List<Channel>):
        Pair<List<Channel>, List<Channel>> {

        val movies = ArrayList<Channel>()
        val series = ArrayList<Channel>()
        val groups = HashMap<String, Int>()

        for (channel in channels) {
            val type = groups.getOrPut(channel.group) {
                val group = channel.group.lowercase()
                when {
                    seriesKeys.any { it in group } -> 2
                    movieKeys.any { it in group } -> 1
                    else -> 0
                }
            }

            when (type) {
                1 -> movies.add(channel)
                2 -> series.add(channel)
            }
        }

        return movies to series
    }
}
