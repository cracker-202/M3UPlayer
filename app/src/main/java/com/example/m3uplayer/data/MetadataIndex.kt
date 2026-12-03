package com.example.m3uplayer.data

import org.json.JSONObject

object MetadataIndex {

    private data class Index(
        val movies: Map<String, String>,
        val series: Map<String, String>,
        val movieDetails: Map<String, JSONObject> = emptyMap(),
        val seriesDetails: Map<String, JSONObject> = emptyMap()
    )

    @Volatile
    private var current = Index(emptyMap(), emptyMap())

    private fun searchable(data: JSONObject): String {
        val values = mutableListOf<String>()

        for (field in listOf(
            "titulos",
            "actores",
            "generos",
            "directores",
            "temas",
            "guionistas",
            "paises"
        )) {
            val array = data.optJSONArray(field) ?: continue

            for (i in 0 until array.length()) {
                values.add(array.optString(i))
            }
        }

        for (field in listOf(
            "titulo_catalogo",
            "ano_catalogo",
            "estreno",
            "descripcion_es",
            "descripcion_en"
        )) {
            values.add(data.optString(field))
        }

        return SmartSearch.normalize(
            values.joinToString(" ")
        )
    }

    fun load(json: JSONObject) {
        val movies = mutableMapOf<String, String>()
        val series = mutableMapOf<String, String>()

        val movieDetails = mutableMapOf<String, JSONObject>()
        val seriesDetails = mutableMapOf<String, JSONObject>()

        val movieData = json.getJSONObject("peliculas")
        val seriesData = json.getJSONObject("series")

        for (key in movieData.keys()) {
            val item = movieData.optJSONObject(key) ?: continue
            movies[key] = searchable(item)
            movieDetails[key] = item
        }

        val ambiguous = mutableSetOf<String>()

        for (key in seriesData.keys()) {
            val item = seriesData.optJSONObject(key) ?: continue
            val normalized = SmartSearch.normalize(key)

            if (normalized in series) {
                ambiguous.add(normalized)
            } else {
                series[normalized] = searchable(item)
                seriesDetails[normalized] = item
            }
        }

        ambiguous.forEach {
            series.remove(it)
            seriesDetails.remove(it)
        }

        current = Index(
            movies.toMap(),
            series.toMap(),
            movieDetails.toMap(),
            seriesDetails.toMap()
        )
    }

    fun movieText(channel: Channel): String {
        val prefix = "zorrillo://video/"

        if (!channel.url.startsWith(prefix)) return ""

        val id = channel.url
            .removePrefix(prefix)
            .substringBefore('?')
            .substringBefore('/')

        return current.movies[id].orEmpty()
    }

    fun seriesText(name: String): String {
        return current.series[
            SmartSearch.normalize(name)
        ].orEmpty()
    }

    fun details(
        channel: Channel,
        isSeries: Boolean
    ): JSONObject? {
        if (isSeries) {
            return current.seriesDetails[
                SmartSearch.normalize(channel.name)
            ]
        }

        val prefix = "zorrillo://video/"
        if (!channel.url.startsWith(prefix)) return null

        val id = channel.url
            .removePrefix(prefix)
            .substringBefore('?')
            .substringBefore('/')

        return current.movieDetails[id]
    }

    fun movieCount(): Int = current.movies.size

    fun seriesCount(): Int = current.series.size
}
