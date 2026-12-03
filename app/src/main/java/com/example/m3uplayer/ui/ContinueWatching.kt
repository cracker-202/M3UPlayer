package com.example.m3uplayer.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.example.m3uplayer.data.Channel
import com.example.m3uplayer.data.SeriesOrganizer
import com.example.m3uplayer.data.CatalogClassifier
import android.content.Context
import android.content.SharedPreferences

@Composable
fun ContinueWatching(
    channels: List<Channel>,
    adultsUnlocked: Boolean,
    query: String,
    onPlay: (Channel) -> Unit
) {
    val context = LocalContext.current

    val prefs = remember {
        context.getSharedPreferences(
            "zorrillo_playback_progress",
            Context.MODE_PRIVATE
        )
    }

    var revision by remember { mutableStateOf(0) }

    DisposableEffect(prefs) {
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
                revision++
            }

        prefs.registerOnSharedPreferenceChangeListener(listener)

        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    val history = remember(
        channels, adultsUnlocked, query, revision
    ) {
        val allowed = channels
            .distinctBy { it.id }
            .filter {
                adultsUnlocked || !isAdultChannel(it)
            }

        val shows = SeriesOrganizer.organize(
            allowed.filter {
                CatalogClassifier.isSeries(it)
            }
        )

        val seriesKeys = shows.flatMap { show ->
            show.episodes.map { episode ->
                episode.channel.id to
                    ("series:" + show.group + ":" + show.name)
            }
        }.toMap()

        allowed
            .filter {
                val key = seriesKeys[it.id]
                val latest = key?.let { seriesKey ->
                    prefs.getString(
                        "last_" + seriesKey, null
                    )
                }

                if (latest != null) {
                    latest == it.id &&
                        prefs.getLong(
                            "updated:" + it.id, 0L
                        ) > 0L
                } else {
                    prefs.getLong(it.id, 0L) > 0L
                }
            }
            .sortedByDescending {
                prefs.getLong("updated:" + it.id, 0L)
            }
            .distinctBy {
                seriesKeys[it.id] ?: ("item:" + it.id)
            }
            .filter {
                it.name.contains(
                    query.trim(), ignoreCase = true
                )
            }
    }

    val seriesInfo = remember(channels) {
        SeriesOrganizer.organize(
            channels.filter {
                CatalogClassifier.isSeries(it)
            }
        ).flatMap { show ->
            show.episodes.map { episode ->
                episode.channel.id to
                    (show.name to episode)
            }
        }.toMap()
    }

    if (history.isEmpty()) {
        Box(
            Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "No tienes contenido pendiente.",
                color = TextSecondary
            )
        }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            contentPadding = PaddingValues(18.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(history, key = { it.id }) { channel ->
                val position = prefs.getLong(channel.id, 0L)
                val duration = prefs.getLong(
                    "duration:" + channel.id, 0L
                )

                val progress = if (duration > 0L) {
                    (position.toDouble() / duration)
                        .toFloat().coerceIn(0f, 1f)
                } else null

                CineCard(
                    channel = channel,
                    displayTitle = seriesInfo[channel.id]
                        ?.first ?: channel.name,
                    episodeLabel = seriesInfo[channel.id]
                        ?.second?.let {
                            "Temporada ${it.season} - Episodio ${it.episode}"
                        },
                    progress = progress,
                    onClick = { onPlay(channel) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
