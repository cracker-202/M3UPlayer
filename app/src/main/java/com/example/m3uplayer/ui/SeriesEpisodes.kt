package com.example.m3uplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import androidx.tv.material3.MaterialTheme
import com.example.m3uplayer.data.Channel
import com.example.m3uplayer.data.SeriesShow

@Composable
fun SeriesEpisodes(
    show: SeriesShow,
    onDismiss: () -> Unit,
    onPlay: (List<Channel>, Int) -> Unit
) {
    val tv = isTelevision()
    val seasons = remember(show) {
        show.episodes.map { it.season }.distinct().sorted()
    }

    var selectedSeason by remember(show) {
        mutableIntStateOf(seasons.firstOrNull() ?: 1)
    }

    val episodes = remember(show, selectedSeason) {
        show.episodes.filter {
            it.season == selectedSeason
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false
        )
    ) {
        Column(
            modifier = Modifier
                .padding(if(tv) 16.dp else 4.dp)
                .widthIn(max = 850.dp)
                .fillMaxWidth()
                .fillMaxHeight(if(tv) 0.85f else 0.98f)
                .background(
                    SurfaceDark,
                    RoundedCornerShape(20.dp)
                )
                .padding(if(tv) 20.dp else 8.dp)
        ) {
            Text(
                text = show.name,
                color = Gold,
                maxLines = if(tv) 3 else 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                style = if(tv) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium
            )

            Spacer(Modifier.height(8.dp))

            Text(
                "${seasons.size} temporadas - ${show.episodes.size} capítulos",
                color = TextSecondary
            )

            Spacer(Modifier.height(if(tv) 16.dp else 4.dp))

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(seasons) { season ->
                    AdaptiveButton(
                        onClick = {
                            selectedSeason = season
                        }
                    ) {
                        Text(
                            if (selectedSeason == season)
                                "Temporada $season ✓"
                            else
                                "Temporada $season"
                        )
                    }
                }
            }

            Spacer(Modifier.height(if(tv) 16.dp else 4.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(episodes) { episode ->
                    AdaptiveButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val index = show.episodes.indexOf(episode)
                            if (index >= 0) {
                                onPlay(
                                    show.episodes.map { it.channel },
                                    index
                                )
                            }
                        }
                    ) {
                        Text(
                            "▶ ${episode.episode}. ${episode.title}"
                        )
                    }
                }
            }

            Spacer(Modifier.height(if(tv) 12.dp else 4.dp))

            AdaptiveButton(onClick = onDismiss) {
                Text("Volver")
            }
        }
    }
}

