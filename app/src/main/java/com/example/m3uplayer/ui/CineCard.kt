package com.example.m3uplayer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Text
import androidx.compose.runtime.Composable
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import com.example.m3uplayer.security.DeviceActivation
import com.example.m3uplayer.data.Channel

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CineCard(
    channel: Channel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    onFocused: (Channel) -> Unit = {},
    displayTitle: String = channel.name,
    episodeLabel: String? = null
) {

    val context = LocalContext.current
    val logo = channel.logo
    val telegramPoster = logo?.startsWith("zorrillo://poster/") == true

    var posterUrl by remember(logo) {
        mutableStateOf(if (telegramPoster) null else logo)
    }

    LaunchedEffect(logo) {
        if (telegramPoster && logo != null) {
            try {
                posterUrl = PosterResolver.resolve(
                    context.applicationContext,
                    logo
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                posterUrl = null
            }
        }
    }

    val posterModel = remember(posterUrl, logo) {
        posterUrl?.let {
            ImageRequest.Builder(context)
                .data(it)
                .memoryCacheKey(logo)
                .diskCacheKey(logo)
                .build()
        }
    }

    val shape = RoundedCornerShape(16.dp)

    val television = isTelevision()

    val content: @Composable () -> Unit = {

        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .background(Color(0xFF292D38)),
                contentAlignment = Alignment.Center
            ) {
                SubcomposeAsyncImage(
                    model = posterModel,
                    contentDescription = channel.name,
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop,
                    loading = {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(Modifier.fillMaxWidth())
                        }
                    },
                    error = {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(Modifier.fillMaxWidth())
                        }
                    }
                )
            }

            if (progress != null) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .background(Color(0xFF42454C))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .height(5.dp)
                            .background(Color(0xFFE53935))
                    )
                }

                Text(
                    text = "${(progress.coerceIn(0f, 1f) * 100).toInt()}% reproducido",
                    color = Color(0xFFE53935),
                    modifier = Modifier.padding(8.dp)
                )
            }

            Text(
                text = displayTitle,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(12.dp)
            )

            if (episodeLabel != null) {
                Text(
                    text = episodeLabel,
                    color = Color(0xFFBBBBBB),
                    modifier = Modifier.padding(
                        start = 12.dp,
                        end = 12.dp,
                        bottom = 12.dp
                    )
                )
            }

        }
    }

    if (television) {
    Card(
        onClick = onClick,
        modifier = modifier.onFocusChanged {
            if (it.hasFocus) onFocused(channel)
        },
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Color(0xFF191C24)
        ),
        scale = CardDefaults.scale(focusedScale = 1.08f),
        border = CardDefaults.border(
            focusedBorder = Border(
                BorderStroke(3.dp, Color(0xFFD4A843)),
                shape = shape
            )
        )
    ) {
        content()
    }
    } else {
        androidx.compose.material3.Surface(
            modifier = modifier.combinedClickable(
                onClick = onClick,
            ),
            shape = shape,
            color = Color(0xFF191C24),
            contentColor = Color.White
        ) {
            Column {
                content()
            }
        }
    }
}
