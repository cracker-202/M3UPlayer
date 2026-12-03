package com.example.m3uplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.m3uplayer.data.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException

@Composable
fun CinemaBackdrop(
    channel: Channel?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val logo = channel?.logo

    var image by remember {
        mutableStateOf<ImageRequest?>(null)
    }

    LaunchedEffect(logo) {
        if (logo.isNullOrBlank()) {
            image = null
        } else {
            delay(350L)

            try {
                val url = if (
                    logo.startsWith("zorrillo://poster/")
                ) {
                    PosterResolver.resolve(
                        context.applicationContext,
                        logo
                    )
                } else logo

                image = url?.let {
                    ImageRequest.Builder(context)
                        .data(it)
                        .memoryCacheKey("backdrop:$logo")
                        .diskCacheKey(logo)
                        .size(960, 540)
                        .crossfade(450)
                        .build()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                image = null
            }
        }
    }

    Box(
        modifier = modifier.background(Color.Black)
    ) {
        AsyncImage(
            model = image,
            contentDescription = null,
            modifier = Modifier.matchParentSize(),
            contentScale = ContentScale.Crop,
            alpha = 1f
        )

        Box(
            Modifier.matchParentSize().background(
                Brush.horizontalGradient(
                    colors = listOf(
                        Color.Black,
                        Color.Black.copy(alpha = 0.35f),
                        Color.Transparent
                    )
                )
            )
        )

        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.08f),
                        Bg
                    )
                )
            )
        )
    }
}
